#include "params.h"

namespace eq {

namespace {

struct Curve {
    std::array<Coeffs, kMaxBands> coeffs;
    int count = 0;
    double sampleRate;

    Curve(const Params& p, double rate) : sampleRate(rate) {
        for (const Band& raw : p.bands) {
            if (!raw.enabled) continue;
            const Band b = sanitize(raw);
            coeffs[count++] = design(b.type, b.freq, b.gainDb, b.q, rate);
        }
    }

    double power(double freq) const {
        const std::complex<double> z1 = std::polar(1.0, -2 * kPi * freq / sampleRate);
        double total = 1;
        for (int i = 0; i < count; ++i) total *= std::norm(coeffs[i].at(z1));
        return total;
    }
};

double powerToDb(double power) { return 10 * std::log10(std::max(power, 1e-30)); }

}  // namespace

double responseDb(const Params& p, double freq, double sampleRate) {
    return powerToDb(Curve(p, sampleRate).power(freq));
}

Derived derive(const Params& p, double sampleRate) {
    const Curve curve(p, sampleRate);
    constexpr int kPoints = 400;
    const double low = 10, high = 0.4999 * sampleRate;
    const double ratio = std::pow(high / low, 1.0 / (kPoints - 1));

    // Music has roughly equal energy per octave, so evenly spaced points on a log axis between
    // 20 Hz and 20 kHz give a fair estimate of the change in loudness.
    double peak = 0, energy = 0;
    int counted = 0;
    double best = low, freq = low;
    for (int i = 0; i < kPoints; ++i, freq *= ratio) {
        const double power = curve.power(freq);
        if (power > peak) { peak = power; best = freq; }
        if (freq >= 20 && freq <= 20000) { energy += power; ++counted; }
    }
    for (const Band& b : p.bands) {
        if (!b.enabled) continue;
        const double f = clampFrequency(sanitize(b).freq, sampleRate);
        const double power = curve.power(f);
        if (power > peak) { peak = power; best = f; }
    }
    // Narrow the peak down between its neighbours.
    double a = best / ratio, b = std::min(best * ratio, high);
    for (int i = 0; i < 30; ++i) {
        const double m1 = a + (b - a) / 3, m2 = b - (b - a) / 3;
        if (curve.power(m1) < curve.power(m2)) a = m1; else b = m2;
    }
    peak = std::max(peak, curve.power((a + b) / 2));

    Derived d;
    d.peakDb = powerToDb(peak);
    const double louder = powerToDb(energy / std::max(counted, 1));
    // Leaving room for the highest boost makes the whole song quieter. When loud, only undo the
    // average change, so raising the bass can't turn everything else down that far.
    d.preampDb = p.autoPreamp ? -std::max(0.0, p.loud ? louder : d.peakDb)
                              : std::clamp(std::isfinite(p.preampDb) ? p.preampDb : 0.0, -24.0, 12.0);
    if (p.levelMatch) {
        // Only ever turn the louder side down: boosting the quieter one could clip.
        const double change = louder + d.preampDb;
        d.wetTrimDb = -std::max(change, 0.0);
        d.dryTrimDb = std::min(change, 0.0);
    }
    if (p.loud) {
        d.wetTrimDb += kLoudDb;
        d.dryTrimDb += kLoudDb;
    }
    return d;
}

}  // namespace eq
