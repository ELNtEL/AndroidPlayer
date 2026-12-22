#pragma once
#include <algorithm>
#include <array>
#include <cmath>

namespace eq {

constexpr int kMaxChannels = 8;

/**
 * Look-ahead limiter. It delays the audio by about 1.5 ms so the gain can already be down when a
 * peak arrives, which avoids the distortion of simply clipping. Below the ceiling its gain is
 * exactly 1, so quiet material passes through unchanged.
 */
class Limiter {
public:
    static constexpr int kMaxDelay = 1024;
    // Full scale exactly. Anything lower would alter loud recordings even with a flat EQ.
    static constexpr double kCeiling = 1.0;

    void configure(double sampleRate, int channels) {
        channels_ = channels;
        delay_ = std::clamp(static_cast<int>(sampleRate * 0.0015), 8, kMaxDelay);
        release_ = 1 - std::exp(-1.0 / (sampleRate * 0.08));
        reset();
    }

    void reset() {
        audio_.fill(0);
        gains_.fill(1);
        head_ = tail_ = 0;
        envelope_ = 1;
        sum_ = delay_;
        reducing_ = 0;
        pos_ = 0;
        time_ = 0;
    }

    int delay() const { return delay_; }

    /** Replaces the frame with the one from `delay()` frames ago, gain applied. */
    inline void process(double* frame) {
        double peak = 0;
        for (int c = 0; c < channels_; ++c) peak = std::max(peak, std::abs(frame[c]));
        const double wanted = peak > kCeiling ? kCeiling / peak : 1.0;

        // Smallest gain wanted in the last delay+1 frames, kept as an increasing queue.
        while (tail_ != head_ && window_[wrap(tail_ - 1)].gain >= wanted) tail_ = wrap(tail_ - 1);
        window_[tail_] = {wanted, time_};
        tail_ = wrap(tail_ + 1);
        while (time_ - window_[head_].time > static_cast<unsigned>(delay_)) head_ = wrap(head_ + 1);
        const double held = window_[head_].gain;
        ++time_;

        // Rise slowly, but never above what the window allows.
        envelope_ += (1 - envelope_) * release_;
        if (envelope_ > 1 - 1e-7) envelope_ = 1;
        envelope_ = std::min(envelope_, held);

        // Averaging over the delay turns each step down into a ramp that ends as the peak arrives.
        double& slot = gains_[pos_];
        reducing_ += (envelope_ < 1) - (slot < 1);
        sum_ += envelope_ - slot;
        slot = envelope_;
        if (reducing_ == 0) sum_ = delay_;  // Exact again, so rounding errors can't build up
        const double gain = reducing_ == 0 ? 1.0 : sum_ / delay_;

        double* stored = &audio_[static_cast<size_t>(pos_) * kMaxChannels];
        for (int c = 0; c < channels_; ++c) {
            const double delayed = stored[c];
            stored[c] = frame[c];
            frame[c] = gain == 1.0 ? delayed : std::clamp(delayed * gain, -kCeiling, kCeiling);
        }
        pos_ = pos_ + 1 == delay_ ? 0 : pos_ + 1;
    }

private:
    struct Entry { double gain; unsigned time; };
    static constexpr int kWindow = 2048;  // Power of two, larger than kMaxDelay + 1
    static int wrap(int i) { return i & (kWindow - 1); }

    std::array<double, kMaxDelay * kMaxChannels> audio_{};
    std::array<double, kMaxDelay> gains_{};
    std::array<Entry, kWindow> window_{};
    int head_ = 0, tail_ = 0, pos_ = 0, delay_ = 64, channels_ = 2, reducing_ = 0;
    unsigned time_ = 0;
    double envelope_ = 1, sum_ = 64, release_ = 0;
};

}  // namespace eq
