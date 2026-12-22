#pragma once
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <complex>

#include "biquad.h"

namespace eq {

/**
 * The audio thread drops samples into a ring and a UI thread analyses the latest ones. Nothing
 * waits: if the UI is slow, samples are simply overwritten. Switched off, it costs one check.
 */
class Spectrum {
public:
    static constexpr int kSize = 4096;

    void setActive(bool active) { active_.store(active, std::memory_order_relaxed); }
    bool active() const { return active_.load(std::memory_order_relaxed); }

    inline void push(float mono) {
        const unsigned i = written_.load(std::memory_order_relaxed);
        ring_[i % kRing].store(mono, std::memory_order_relaxed);
        written_.store(i + 1, std::memory_order_release);
    }

    unsigned written() const { return written_.load(std::memory_order_acquire); }

    /**
     * Peak level per log-spaced column, in dBFS. Call from one thread that isn't the audio thread.
     * `delayFrames` looks back in time: audio is processed a little before it is heard.
     */
    void analyse(double sampleRate, double lowHz, double highHz, int delayFrames, float* outDb, int columns) {
        const unsigned end = written() - std::clamp(delayFrames, 0, kRing - 2 * kSize);
        for (int i = 0; i < kSize; ++i) {
            const double window = 0.5 - 0.5 * std::cos(2 * kPi * i / kSize);
            fft_[i] = window * ring_[(end - kSize + i) % kRing].load(std::memory_order_relaxed);
        }
        transform();
        const double binHz = sampleRate / kSize;
        for (int c = 0; c < columns; ++c) {
            const double from = lowHz * std::pow(highHz / lowHz, c / double(columns)) / binHz;
            const double to = lowHz * std::pow(highHz / lowHz, (c + 1) / double(columns)) / binHz;
            double level = 0;
            if (from < kSize / 2 - 1) {
                // Low columns are narrower than a bin, so interpolate there.
                const int bin = static_cast<int>(from);
                const double t = from - bin;
                level = std::abs(fft_[bin]) * (1 - t) + std::abs(fft_[bin + 1]) * t;
                for (int k = bin + 1; k < to && k < kSize / 2; ++k) level = std::max(level, std::abs(fft_[k]));
            }
            // A full-scale sine through a Hann window peaks at kSize / 4.
            outDb[c] = static_cast<float>(20 * std::log10(std::max(level / (kSize / 4.0), 1e-6)));
        }
    }

private:
    void transform() {
        for (int i = 1, j = 0; i < kSize; ++i) {
            int bit = kSize >> 1;
            for (; j & bit; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) std::swap(fft_[i], fft_[j]);
        }
        for (int len = 2; len <= kSize; len <<= 1) {
            const std::complex<double> step = std::polar(1.0, -2 * kPi / len);
            for (int i = 0; i < kSize; i += len) {
                std::complex<double> w = 1;
                for (int k = 0; k < len / 2; ++k) {
                    const auto a = fft_[i + k], b = fft_[i + k + len / 2] * w;
                    fft_[i + k] = a + b;
                    fft_[i + k + len / 2] = a - b;
                    w *= step;
                }
            }
        }
    }

    static constexpr int kRing = kSize * 32;
    std::array<std::atomic<float>, kRing> ring_{};
    std::atomic<unsigned> written_{0};
    std::atomic<bool> active_{false};
    std::array<std::complex<double>, kSize> fft_{};
};

}  // namespace eq
