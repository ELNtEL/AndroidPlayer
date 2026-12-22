#pragma once
#include <cstdint>

#include "limiter.h"
#include "params.h"
#include "spectrum.h"

namespace eq {

/**
 * Order: preamp -> 10 biquads -> bypass crossfade -> limiter -> dither -> 16-bit.
 *
 * Threads: setParams() from one control thread at a time. configure(), reset(), process() and
 * drain() from the audio thread, which never allocates, locks, logs or does I/O.
 */
class Engine {
public:
    void setParams(const Params& params) { incoming_.write(params); }

    void configure(int sampleRate, int channels);

    /** Forget all past audio: after a seek. Not between gapless tracks. */
    void reset();

    /**
     * Returns the number of frames written. That is fewer than went in for the first moments of a
     * stream, because of the limiter's delay; drain() returns the remainder. In == out is allowed.
     */
    int process(const int16_t* in, int16_t* out, int frames);
    int process(const float* in, float* out, int frames);

    /** Writes the delayed frames at the end of a stream. `out` needs room for pendingFrames(). */
    int drain(int16_t* out);
    int drain(float* out);
    int pendingFrames() const { return filled_; }

    int sampleRate() const { return publicRate_.load(std::memory_order_relaxed); }
    uint64_t framesProcessed() const { return totalFrames_.load(std::memory_order_relaxed); }
    Spectrum& spectrum() { return spectrum_; }

private:
    static constexpr int kBlock = 32;

    struct BandState {
        // What is heard now. These glide towards the target.
        double logFreq = 0, gainDb = 0, logQ = 0, mix = 0;
        FilterType type = FilterType::Peak;
        Coeffs coeffs;
        std::array<BiquadState, kMaxChannels> state{};
        bool moving = false;
    };

    template <typename S> int run(const S* in, S* out, int frames);
    template <typename S> int runDrain(S* out);
    template <typename S> void emit(const double* frame, S* out, bool exact);
    void takeParams();
    bool alwaysExact() const { return onlyExact_; }
    void snapToTargets();
    void processBlock(double (*wet)[kMaxChannels], const double (*dry)[kMaxChannels], int frames);

    TripleBuffer<Params> incoming_;
    Params params_{};
    Derived derived_{};
    std::array<BandState, kMaxBands> bands_{};
    Limiter limiter_;
    Spectrum spectrum_;

    double rate_ = 48000, glide_ = 0;
    int channels_ = 2;
    int filled_ = 0;  // Frames waiting in the limiter's delay
    bool justReset_ = true;
    double preamp_ = 1, wetGain_ = 0, dryGain_ = 1;
    int exactFrames_ = 0;     // How long the output has been an untouched copy of the input
    bool onlyExact_ = true;   // True if it always has been, since the last reset
    uint32_t random_ = 0x9E3779B9;
    std::atomic<int> publicRate_{48000};
    std::atomic<uint64_t> totalFrames_{0};
};

}  // namespace eq
