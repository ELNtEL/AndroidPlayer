#include "engine.h"

namespace eq {

namespace {

double dbToGain(double db) { return db == 0 ? 1.0 : std::pow(10.0, db / 20); }

/** Moves part of the way to the target, then lands on it exactly. Returns true while moving. */
bool glideTo(double& value, double target, double amount, double tolerance) {
    if (value == target) return false;
    value += (target - value) * amount;
    if (std::abs(target - value) <= tolerance) value = target;
    return true;
}

double toDouble(int16_t s) { return s / 32768.0; }
double toDouble(float s) { return s; }

}  // namespace

void Engine::configure(int sampleRate, int channels) {
    rate_ = sampleRate;
    channels_ = std::clamp(channels, 1, kMaxChannels);
    glide_ = 1 - std::exp(-kBlock / (rate_ * 0.012));
    publicRate_.store(sampleRate, std::memory_order_relaxed);
    limiter_.configure(rate_, channels_);
    incoming_.read();
    params_ = incoming_.current();
    derived_ = derive(params_, rate_);
    reset();
}

void Engine::reset() {
    for (BandState& b : bands_) b.state.fill({});
    limiter_.reset();
    filled_ = 0;
    justReset_ = true;  // Nothing has been heard yet, so there is nothing to glide from
    exactFrames_ = 0;
    onlyExact_ = true;
}

void Engine::takeParams() {
    if (incoming_.read()) {
        params_ = incoming_.current();
        derived_ = derive(params_, rate_);
    }
    if (justReset_) {
        snapToTargets();
        justReset_ = false;
    }
}

void Engine::snapToTargets() {
    for (int i = 0; i < kMaxBands; ++i) {
        const Band t = sanitize(params_.bands[i]);
        BandState& b = bands_[i];
        b.type = t.type;
        b.logFreq = std::log(t.freq);
        b.gainDb = t.gainDb;
        b.logQ = std::log(t.q);
        b.mix = t.enabled ? 1 : 0;
        b.coeffs = design(t.type, t.freq, t.gainDb, t.q, rate_);
    }
    preamp_ = dbToGain(derived_.preampDb);
    wetGain_ = params_.enabled ? dbToGain(derived_.wetTrimDb) : 0;
    dryGain_ = params_.enabled ? 0 : dbToGain(derived_.dryTrimDb);
}

void Engine::processBlock(double (*wet)[kMaxChannels], const double (*dry)[kMaxChannels], int frames) {
    const double step = 1.0 / frames;

    double preamp = preamp_;
    glideTo(preamp, dbToGain(derived_.preampDb), glide_, 1e-6);
    bool neutral = preamp_ == 1 && preamp == 1;
    for (int n = 0; n < frames; ++n) {
        const double g = preamp_ + (preamp - preamp_) * ((n + 1) * step);
        for (int c = 0; c < channels_; ++c) wet[n][c] = dry[n][c] * g;
    }
    preamp_ = preamp;

    for (int i = 0; i < kMaxBands; ++i) {
        const Band target = sanitize(params_.bands[i]);
        BandState& b = bands_[i];

        // A type can't be blended into another one, so fade the band out, switch, and fade in.
        const bool switching = target.type != b.type;
        const double mixTarget = target.enabled && !switching ? 1 : 0;
        if (b.mix == 0 && (switching || target.enabled)) {
            b.type = target.type;
            b.logFreq = std::log(target.freq);
            b.gainDb = target.gainDb;
            b.logQ = std::log(target.q);
            b.coeffs = design(target.type, target.freq, target.gainDb, target.q, rate_);
            b.state.fill({});
        }
        double mix = b.mix;
        glideTo(mix, b.mix == 0 && target.enabled ? 1 : mixTarget, glide_, 1e-4);
        if (b.mix == 0 && mix == 0) continue;

        bool moving = false;
        if (!switching) {
            moving |= glideTo(b.logFreq, std::log(target.freq), glide_, 1e-5);
            moving |= glideTo(b.gainDb, target.gainDb, glide_, 1e-4);
            moving |= glideTo(b.logQ, std::log(target.q), glide_, 1e-5);
        }
        const bool shelfOrPeak = b.type != FilterType::LowPass && b.type != FilterType::HighPass;
        if (moving || !shelfOrPeak || b.gainDb != 0) neutral = false;

        if (!moving && b.mix == 1 && mix == 1) {
            const Coeffs k = b.coeffs;
            for (int c = 0; c < channels_; ++c) {
                BiquadState s = b.state[c];
                for (int n = 0; n < frames; ++n) wet[n][c] = s.process(wet[n][c], k);
                b.state[c] = s;
            }
        } else {
            // Blend the coefficients sample by sample. Any mix of two stable biquads is stable.
            const Coeffs from = b.coeffs;
            const Coeffs to = moving ? design(b.type, std::exp(b.logFreq), b.gainDb, std::exp(b.logQ), rate_) : from;
            for (int n = 0; n < frames; ++n) {
                const double t = (n + 1) * step;
                const Coeffs k{from.b0 + (to.b0 - from.b0) * t, from.b1 + (to.b1 - from.b1) * t,
                               from.b2 + (to.b2 - from.b2) * t, from.a1 + (to.a1 - from.a1) * t,
                               from.a2 + (to.a2 - from.a2) * t};
                const double m = b.mix + (mix - b.mix) * t;
                for (int c = 0; c < channels_; ++c) {
                    const double x = wet[n][c];
                    wet[n][c] = x + m * (b.state[c].process(x, k) - x);
                }
            }
            b.coeffs = to;
        }
        b.mix = mix;
        for (int c = 0; c < channels_; ++c) {
            // Clears denormals, which are slow, and recovers if a broken file contained NaN.
            BiquadState& s = b.state[c];
            if (!(std::abs(s.s1) > 1e-25 && std::abs(s.s1) < 1e6)) s.s1 = 0;
            if (!(std::abs(s.s2) > 1e-25 && std::abs(s.s2) < 1e6)) s.s2 = 0;
        }
    }

    // The filters keep running while bypassed, so A/B switching is instant and click-free.
    double wetGain = wetGain_, dryGain = dryGain_;
    glideTo(wetGain, params_.enabled ? dbToGain(derived_.wetTrimDb) : 0, glide_, 1e-5);
    glideTo(dryGain, params_.enabled ? 0 : dbToGain(derived_.dryTrimDb), glide_, 1e-5);
    const bool still = wetGain == wetGain_ && dryGain == dryGain_;
    const bool exact = still && ((dryGain == 1 && wetGain == 0) || (neutral && wetGain == 1 && dryGain == 0));
    if (exact) {
        for (int n = 0; n < frames; ++n) std::copy(dry[n], dry[n] + channels_, wet[n]);
        exactFrames_ = std::min(exactFrames_ + frames, 1 << 20);
    } else {
        for (int n = 0; n < frames; ++n) {
            const double t = (n + 1) * step;
            const double w = wetGain_ + (wetGain - wetGain_) * t, d = dryGain_ + (dryGain - dryGain_) * t;
            for (int c = 0; c < channels_; ++c) {
                const double v = wet[n][c] * w + dry[n][c] * d;
                wet[n][c] = std::isfinite(v) ? v : 0;
            }
        }
        exactFrames_ = 0;
        onlyExact_ = false;
    }
    wetGain_ = wetGain;
    dryGain_ = dryGain;
}

template <>
void Engine::emit(const double* frame, float* out, bool) {
    for (int c = 0; c < channels_; ++c) out[c] = static_cast<float>(frame[c]);
}

template <>
void Engine::emit(const double* frame, int16_t* out, bool exact) {
    for (int c = 0; c < channels_; ++c) {
        double v = frame[c] * 32768.0;
        if (!exact) {
            // Triangular dither: two random values of up to half a step each. It turns rounding
            // errors, which follow the music and sound harsh, into a faint constant hiss.
            auto next = [this] {
                random_ ^= random_ << 13;
                random_ ^= random_ >> 17;
                random_ ^= random_ << 5;
                return random_ * (1.0 / 4294967296.0) - 0.5;
            };
            v += next() + next();
        }
        out[c] = static_cast<int16_t>(std::clamp(std::floor(v + 0.5), -32768.0, 32767.0));
    }
}

template <typename S>
int Engine::run(const S* in, S* out, int frames) {
    double dry[kBlock][kMaxChannels], wet[kBlock][kMaxChannels];
    int written = 0;
    const bool tap = spectrum_.active();
    takeParams();
    for (int done = 0; done < frames;) {
        const int count = std::min(kBlock, frames - done);
        for (int n = 0; n < count; ++n)
            for (int c = 0; c < channels_; ++c) dry[n][c] = toDouble(in[(done + n) * channels_ + c]);
        processBlock(wet, dry, count);
        for (int n = 0; n < count; ++n) {
            limiter_.process(wet[n]);
            if (filled_ < limiter_.delay()) {
                ++filled_;
                continue;
            }
            if (tap) {
                double mono = 0;
                for (int c = 0; c < channels_; ++c) mono += wet[n][c];
                spectrum_.push(static_cast<float>(mono / channels_));
            }
            // The delayed frame must come from an exact stretch too, not only the newest one.
            emit(wet[n], out + written * channels_, exactFrames_ > limiter_.delay() + kBlock || alwaysExact());
            ++written;
        }
        done += count;
    }
    totalFrames_.fetch_add(frames, std::memory_order_relaxed);
    return written;
}

template <typename S>
int Engine::runDrain(S* out) {
    const int count = filled_;
    for (int n = 0; n < count; ++n) {
        double silence[kMaxChannels] = {};
        limiter_.process(silence);
        emit(silence, out + n * channels_, exactFrames_ > limiter_.delay() + kBlock || alwaysExact());
    }
    // The filters keep their state here, so the next gapless track continues without a seam.
    filled_ = 0;
    return count;
}

int Engine::process(const int16_t* in, int16_t* out, int frames) { return run(in, out, frames); }
int Engine::process(const float* in, float* out, int frames) { return run(in, out, frames); }
int Engine::drain(int16_t* out) { return runDrain(out); }
int Engine::drain(float* out) { return runDrain(out); }

}  // namespace eq
