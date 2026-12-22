#pragma once
#include <algorithm>
#include <cmath>
#include <complex>

namespace eq {

constexpr double kPi = 3.14159265358979323846;

enum class FilterType : int { Peak = 0, LowShelf = 1, HighShelf = 2, LowPass = 3, HighPass = 4 };

/** Normalised so that a0 = 1. */
struct Coeffs {
    double b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0;

    /** The exact response at one frequency: H(z) with z on the unit circle. */
    std::complex<double> response(double freq, double sampleRate) const {
        return at(std::polar(1.0, -2 * kPi * freq / sampleRate));
    }

    std::complex<double> at(std::complex<double> z1) const {
        const std::complex<double> z2 = z1 * z1;
        return (b0 + b1 * z1 + b2 * z2) / (1.0 + a1 * z1 + a2 * z2);
    }
};

/** Keeps a band usable at low sample rates: at or above Nyquist the formulas break down. */
inline double clampFrequency(double freq, double sampleRate) {
    return std::clamp(freq, 10.0, 0.49 * sampleRate);
}

/** Robert Bristow-Johnson's Audio EQ Cookbook, Q variant for every type. */
inline Coeffs design(FilterType type, double freq, double gainDb, double q, double sampleRate) {
    const double w0 = 2 * kPi * clampFrequency(freq, sampleRate) / sampleRate;
    const double cosw = std::cos(w0);
    const double alpha = std::sin(w0) / (2 * std::max(q, 0.01));
    const double A = std::pow(10.0, gainDb / 40);
    double b0, b1, b2, a0, a1, a2;
    switch (type) {
        case FilterType::LowShelf: {
            const double s = 2 * std::sqrt(A) * alpha;
            b0 = A * ((A + 1) - (A - 1) * cosw + s);
            b1 = 2 * A * ((A - 1) - (A + 1) * cosw);
            b2 = A * ((A + 1) - (A - 1) * cosw - s);
            a0 = (A + 1) + (A - 1) * cosw + s;
            a1 = -2 * ((A - 1) + (A + 1) * cosw);
            a2 = (A + 1) + (A - 1) * cosw - s;
            break;
        }
        case FilterType::HighShelf: {
            const double s = 2 * std::sqrt(A) * alpha;
            b0 = A * ((A + 1) + (A - 1) * cosw + s);
            b1 = -2 * A * ((A - 1) + (A + 1) * cosw);
            b2 = A * ((A + 1) + (A - 1) * cosw - s);
            a0 = (A + 1) - (A - 1) * cosw + s;
            a1 = 2 * ((A - 1) - (A + 1) * cosw);
            a2 = (A + 1) - (A - 1) * cosw - s;
            break;
        }
        case FilterType::LowPass:
            b0 = (1 - cosw) / 2;
            b1 = 1 - cosw;
            b2 = b0;
            a0 = 1 + alpha;
            a1 = -2 * cosw;
            a2 = 1 - alpha;
            break;
        case FilterType::HighPass:
            b0 = (1 + cosw) / 2;
            b1 = -(1 + cosw);
            b2 = b0;
            a0 = 1 + alpha;
            a1 = -2 * cosw;
            a2 = 1 - alpha;
            break;
        case FilterType::Peak:
        default:
            b0 = 1 + alpha * A;
            b1 = -2 * cosw;
            b2 = 1 - alpha * A;
            a0 = 1 + alpha / A;
            a1 = b1;
            a2 = 1 - alpha / A;
            break;
    }
    return {b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0};
}

/** Transposed direct form II. Doubles, because low frequencies at high Q lose precision in floats. */
struct BiquadState {
    double s1 = 0, s2 = 0;

    inline double process(double x, const Coeffs& c) {
        const double y = c.b0 * x + s1;
        s1 = c.b1 * x - c.a1 * y + s2;
        s2 = c.b2 * x - c.a2 * y;
        return y;
    }
};

}  // namespace eq
