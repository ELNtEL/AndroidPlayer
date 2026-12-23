#pragma once
#include <array>
#include <atomic>

#include "biquad.h"

namespace eq {

/** Ten bands of the user's curve, then the three tone controls. Matches ENGINE_BANDS in EqModel.kt. */
constexpr int kMaxBands = 13;

/** How much louder "loud" plays. The limiter catches the peaks that no longer fit. */
constexpr double kLoudDb = 6;

struct Band {
    bool enabled = false;
    FilterType type = FilterType::Peak;
    double freq = 1000, gainDb = 0, q = 1;
};

struct Params {
    std::array<Band, kMaxBands> bands{};
    bool enabled = false;
    bool autoPreamp = false;
    bool levelMatch = false;
    bool loud = false;
    double preampDb = 0;
};

/** Values that follow from Params, but only at a known sample rate. */
struct Derived {
    double preampDb = 0;  // The preamp really applied
    double peakDb = 0;    // Highest point of the combined curve, without preamp
    double wetTrimDb = 0, dryTrimDb = 0;  // Level matching and loud
};

inline Band sanitize(Band b) {
    auto finite = [](double v, double fallback) { return std::isfinite(v) ? v : fallback; };
    b.freq = std::clamp(finite(b.freq, 1000), 20.0, 20000.0);
    b.gainDb = std::clamp(finite(b.gainDb, 0), -12.0, 12.0);
    b.q = std::clamp(finite(b.q, 1), 0.1, 10.0);
    return b;
}

/** Combined response of the enabled bands in dB, without preamp. Used by engine, graph and presets. */
double responseDb(const Params& p, double freq, double sampleRate);

Derived derive(const Params& p, double sampleRate);

/**
 * Hands the newest value from one writer thread to one reader thread. Neither side ever waits:
 * each owns a private slot and they swap through a third.
 */
template <typename T>
class TripleBuffer {
public:
    void write(const T& value) {
        slots_[writeSlot_] = value;
        writeSlot_ = shared_.exchange(writeSlot_ | kFresh, std::memory_order_acq_rel) & kIndexMask;
    }

    /** True if a new value arrived. */
    bool read() {
        if (!(shared_.load(std::memory_order_relaxed) & kFresh)) return false;
        readSlot_ = shared_.exchange(readSlot_, std::memory_order_acq_rel) & kIndexMask;
        return true;
    }

    const T& current() const { return slots_[readSlot_]; }

private:
    static constexpr int kFresh = 4, kIndexMask = 3;
    T slots_[3]{};
    std::atomic<int> shared_{1};
    int writeSlot_ = 0;  // Writer thread only
    int readSlot_ = 2;   // Reader thread only
};

}  // namespace eq
