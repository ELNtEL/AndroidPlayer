// Runs on the PC. Measures real audio going through the engine and compares it with theory.
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <memory>
#include <new>
#include <random>
#include <string>
#include <thread>
#include <vector>

#include "engine.h"

using namespace eq;

static std::atomic<bool> g_forbidAlloc{false};
static std::atomic<int> g_allocs{0};
void* operator new(size_t n) {
    if (g_forbidAlloc) ++g_allocs;
    if (void* p = std::malloc(n)) return p;
    throw std::bad_alloc();
}
void operator delete(void* p) noexcept { std::free(p); }
void operator delete(void* p, size_t) noexcept { std::free(p); }

static int g_failures = 0, g_checks = 0;
#define CHECK(cond, ...) do { ++g_checks; if (!(cond)) { ++g_failures; \
    std::printf("  FAIL line %d: %s  ", __LINE__, #cond); std::printf(__VA_ARGS__); std::printf("\n"); } } while (0)

// The cookbook's analog prototypes put through the bilinear transform directly, without using any
// of the engine's coefficient code. An error in design() therefore can't hide in both.
static double theoryDb(const Band& b, double freq, double rate) {
    const double A = std::pow(10.0, b.gainDb / 40), Q = b.q, rA = std::sqrt(A);
    const std::complex<double> s(0, std::tan(kPi * freq / rate) / std::tan(kPi * b.freq / rate));
    std::complex<double> h;
    switch (b.type) {
        case FilterType::Peak: h = (s * s + s * (A / Q) + 1.0) / (s * s + s / (A * Q) + 1.0); break;
        case FilterType::LowShelf: h = A * (s * s + rA / Q * s + A) / (A * s * s + rA / Q * s + 1.0); break;
        case FilterType::HighShelf: h = A * (A * s * s + rA / Q * s + 1.0) / (s * s + rA / Q * s + A); break;
        case FilterType::LowPass: h = 1.0 / (s * s + s / Q + 1.0); break;
        case FilterType::HighPass: h = s * s / (s * s + s / Q + 1.0); break;
    }
    return 20 * std::log10(std::abs(h));
}
static double theoryDb(const Params& p, double f, double rate) {
    double sum = p.preampDb;
    for (const Band& b : p.bands) if (b.enabled) sum += theoryDb(b, f, rate);
    return sum;
}

static Params withBands(std::initializer_list<Band> bands, double preamp = 0) {
    Params p; p.enabled = true; p.preampDb = preamp;
    int i = 0; for (const Band& b : bands) p.bands[i++] = b;
    return p;
}

template <typename S>
static std::vector<S> render(Engine& e, const std::vector<S>& in, int channels, int chunk = 1000) {
    std::vector<S> out(in.size());
    const int frames = int(in.size()) / channels; int w = 0;
    for (int i = 0; i < frames; i += chunk)
        w += e.process(&in[size_t(i) * channels], out.data() + size_t(w) * channels, std::min(chunk, frames - i));
    w += e.drain(out.data() + size_t(w) * channels);
    CHECK(w == frames, "%d != %d", w, frames);
    return out;
}

static double magnitudeAt(const std::vector<float>& x, double f, double rate) {
    const std::complex<double> step = std::polar(1.0, -2 * kPi * f / rate);
    std::complex<double> w = 1, sum = 0;
    for (size_t i = 0; i < x.size(); ++i) { sum += double(x[i]) * w; w *= step; if (i % 1024 == 0) w /= std::abs(w); }
    return std::abs(sum);
}

static const double kRates[] = {44100, 48000, 96000};

// Feeds an impulse through the engine and reads the response off the output.
static double worstImpulseError(const Params& p, double rate) {
    auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(int(rate), 1);
    // Long enough for the slowest filter (20 Hz, Q 10, +12 dB) to finish ringing.
    std::vector<float> x(size_t(rate * 4)); x[0] = 0.02f;  // Small, to stay clear of the limiter
    const auto y = render(*e, x, 1);
    double worst = 0;
    for (int i = 0; i < 60; ++i) {
        const double f = 20 * std::pow(1000.0, i / 59.0);
        const double want = theoryDb(p, f, rate);
        if (want < -70) continue;  // Below that, a low-pass leaves nothing worth measuring.
        worst = std::max(worst, std::abs(20 * std::log10(magnitudeAt(y, f, rate) / 0.02f) - want));
    }
    return worst;
}

static void responseEachType() {
    double worst = 0;
    for (double rate : kRates)
        for (int type = 0; type < 5; ++type)
            for (double f : {20.0, 1000.0, 20000.0})
                for (double g : {-12.0, 12.0})
                    for (double q : {0.1, 0.707, 10.0}) {
                        if (type >= 3 && g > 0) continue;
                        const double err = worstImpulseError(withBands({{true, FilterType(type), f, g, q}}), rate);
                        CHECK(err < 0.1, "type %d %g Hz %g dB Q %g at %g: %.4f dB", type, f, g, q, rate, err);
                        worst = std::max(worst, err);
                    }
    std::printf("  worst single-band error %.5f dB\n", worst);
}

static Params randomParams(std::mt19937& r, double lowGain = -12, double highGain = 12) {
    std::uniform_real_distribution<double> u(0, 1);
    Params p; p.enabled = true; p.preampDb = -6 * u(r);
    for (Band& b : p.bands) b = {true, FilterType(int(u(r) * 3)), 20 * std::pow(1000.0, u(r)),
                                 lowGain + (highGain - lowGain) * u(r), 0.3 * std::pow(30.0, u(r))};
    return p;
}

static void responseTenBands() {
    std::mt19937 r(7); double worst = 0;
    for (double rate : kRates)
        for (int i = 0; i < 12; ++i) worst = std::max(worst, worstImpulseError(randomParams(r, -8, 4), rate));
    CHECK(worst < 0.1, "%.4f", worst);
    std::printf("  worst ten-band error %.5f dB\n", worst);
}

// The path used on the phone: 16-bit in, dithered 16-bit out, with steady tones.
static void response16Bit() {
    double worst = 0;
    const Params p = withBands({{true, FilterType::LowShelf, 105, 5, 0.7}, {true, FilterType::Peak, 1000, -6, 1.4},
                                {true, FilterType::Peak, 3200, 4, 3}, {true, FilterType::HighShelf, 9000, -4, 0.7}}, -5);
    for (double rate : kRates)
        for (double f : {31.0, 105.0, 500.0, 1000.0, 3200.0, 9000.0, 17000.0}) {
            auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(int(rate), 2);
            const int n = int(rate) * 2, half = n / 2;
            std::vector<int16_t> x(size_t(n) * 2);
            for (int i = 0; i < n; ++i) x[i * 2] = x[i * 2 + 1] = int16_t(std::lround(9000 * std::sin(2 * kPi * f * i / rate)));
            const auto y = render(*e, x, 2);
            std::vector<float> a(half), b(half);  // Whole seconds, after settling: whole cycles
            for (int i = 0; i < half; ++i) { a[i] = x[size_t(i + half) * 2]; b[i] = y[size_t(i + half) * 2]; }
            const double got = 20 * std::log10(magnitudeAt(b, f, rate) / magnitudeAt(a, f, rate));
            worst = std::max(worst, std::abs(got - theoryDb(p, f, rate)));
        }
    CHECK(worst < 0.1, "%.4f", worst);
    std::printf("  worst 16-bit error %.5f dB\n", worst);
}

static void curveMatchesTheory() {
    std::mt19937 r(3); double worst = 0;
    for (int i = 0; i < 100; ++i) {
        Params p = randomParams(r); p.preampDb = 0;
        for (double rate : kRates) for (double f : {25.0, 440.0, 5000.0, 19000.0})
            worst = std::max(worst, std::abs(responseDb(p, f, rate) - theoryDb(p, f, rate)));
    }
    CHECK(worst < 1e-6, "%g", worst);
}

static std::vector<int16_t> noise16(int count, unsigned seed) {
    std::mt19937 r(seed); std::vector<int16_t> x(count);
    for (auto& s : x) s = int16_t(int(r() % 65536) - 32768);
    x[5] = -32768; x[6] = 32767;
    return x;
}

static void flatIsBitExact() {
    const auto x = noise16(200000, 1);  // Full scale, the hardest case for the limiter
    Params off; Params flat = withBands({}); Params zeroBands = withBands({});
    for (Band& b : zeroBands.bands) b = {true, FilterType::Peak, 1000, 0, 1};
    for (int rate : {44100, 48000, 96000, 192000}) for (const Params& p : {off, flat, zeroBands}) {
        auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(rate, 2);
        CHECK(render(*e, x, 2, 777) == x, "rate %d", rate);
    }
    // And again after having been anything but flat.
    auto e = std::make_unique<Engine>(); e->configure(48000, 2);
    e->setParams(withBands({{true, FilterType::Peak, 100, 12, 1}}));
    std::vector<int16_t> out(x.size());
    e->process(x.data(), out.data(), 50000);
    e->setParams(flat);
    for (int i = 0; i < 4; ++i) e->process(x.data(), out.data(), 50000);
    std::vector<int16_t> joined(x.begin() + (50000 - 72) * 2, x.begin() + 100000);
    joined.insert(joined.end(), x.begin(), x.begin() + 100000);
    std::vector<int16_t> late(100000); 
    e->process(x.data(), late.data(), 50000);
    CHECK(std::equal(late.begin(), late.end(), joined.begin()), "not exact after returning to flat");
}

static void limiterHoldsTheCeiling() {
    std::mt19937 r(5);
    for (int i = 0; i < 12; ++i) {
        Params p = randomParams(r, 0, 12); p.preampDb = 12;
        auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(48000, 2);
        std::vector<float> x(96000); std::uniform_real_distribution<float> u(-1, 1);
        for (size_t k = 0; k < x.size(); ++k) x[k] = (k / 9600) % 2 ? u(r) : 0.01f * u(r);
        float top = 0; for (float v : render(*e, x, 2)) top = std::max(top, std::abs(v));
        CHECK(top <= 1.0f, "%f", top);
        CHECK(top > 0.9f, "%f", top);
    }
    // The hard clamp must be a safety net, not the thing doing the limiting.
    Limiter l; l.configure(48000, 1);
    std::vector<double> in(48000), out;
    for (size_t k = 0; k < in.size(); ++k) in[k] = 3 * std::sin(2 * kPi * 200 * k / 48000.0);
    double energy = 0, distortion = 0;
    for (double v : in) { double f[kMaxChannels] = {v}; l.process(f); out.push_back(f[0]); }
    std::vector<float> tail(out.end() - 24000, out.end());
    for (float v : tail) energy += double(v) * v;
    const double fundamental = magnitudeAt(tail, 200, 48000) * 2 / tail.size();
    distortion = energy / tail.size() - fundamental * fundamental / 2;
    const double thd = 10 * std::log10(std::max(distortion, 1e-12) / (fundamental * fundamental / 2));
    std::printf("  limiter distortion at 10 dB reduction: %.1f dB\n", thd);
    CHECK(thd < -30, "%.1f", thd);
}

static void autoPreampPreventsOvers() {
    std::mt19937 r(11); double worst = 0;
    for (int i = 0; i < 300; ++i) {
        Params p = randomParams(r); p.autoPreamp = true;
        const double rate = kRates[i % 3];
        const Derived d = derive(p, rate);
        double top = -100;
        for (int k = 0; k < 6000; ++k) top = std::max(top, responseDb(p, 10 * std::pow(rate * 0.0499, k / 5999.0), rate));
        worst = std::max(worst, top + d.preampDb);
        CHECK(d.preampDb <= 0, "%f", d.preampDb);
    }
    std::printf("  highest point after auto preamp: %+.4f dB\n", worst);
    CHECK(worst < 0.01, "%f", worst);
}

static void levelMatching() {
    // Pink-like noise should come out equally loud with the EQ on and bypassed.
    Params p = withBands({{true, FilterType::LowShelf, 200, 9, 0.7}, {true, FilterType::Peak, 3000, 6, 1}});
    p.levelMatch = true;
    for (double preamp : {0.0, -12.0}) {
        p.preampDb = preamp; double level[2];
        for (int on = 0; on < 2; ++on) {
            p.enabled = on; auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(48000, 1);
            std::vector<float> x(480000);  // One tone per 1/10 octave from 20 Hz to 20 kHz
            for (int k = 0; k < 100; ++k) { const double w = 2 * kPi * 20 * std::pow(1000.0, k / 99.0) / 48000;
                for (size_t i = 0; i < x.size(); ++i) x[i] += float(0.002 * std::sin(w * i + k * k)); }
            double sum = 0; for (float v : render(*e, x, 1)) sum += double(v) * v; level[on] = 10 * std::log10(sum);
        }
        CHECK(std::abs(level[0] - level[1]) < 0.3, "differs by %.2f dB", level[1] - level[0]);
        const Derived d = derive(p, 48000); CHECK(d.wetTrimDb <= 0 && d.dryTrimDb <= 0, "must never boost");
    }
}

static void loudIsLouder() {
    // Real music has peaks well above its average level, like these decaying notes.
    std::vector<float> x(96000 * 5);
    for (size_t i = 0; i < x.size(); ++i) { const double t = (i % 24000) / 48000.0;
        x[i] = float(0.45 * std::exp(-t * 9) * std::sin(2 * kPi * 80 * t) + 0.25 * std::exp(-t * 4) * std::sin(2 * kPi * 440 * t)
                     + 0.08 * std::sin(2 * kPi * 1000 * i / 48000.0) + 0.05 * std::sin(2 * kPi * 3000 * i / 48000.0)); }
    auto level = [&](const Params& p) {
        auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(48000, 1);
        double sum = 0; float top = 0;
        for (float v : render(*e, x, 1)) { sum += double(v) * v; top = std::max(top, std::abs(v)); }
        CHECK(top <= 1.0f, "%f", top);
        return 10 * std::log10(sum);
    };
    const double plain = level(Params{});
    Params bass = withBands({{true, FilterType::LowShelf, 150, 6, 0.7}, {true, FilterType::HighShelf, 5000, 3, 0.7}});
    bass.autoPreamp = true;
    Params loudBass = bass, loudOff; loudBass.loud = loudOff.loud = true;
    const double a = level(bass) - plain, b = level(loudBass) - plain, c = level(loudOff) - plain;
    std::printf("  bass and treble raised: %+.1f dB, with loud: %+.1f dB, loud alone: %+.1f dB\n", a, b, c);
    CHECK(b > a + 5, "%.1f", b - a); CHECK(c > 4.5, "%.1f", c);
}

// A click is a burst of high frequencies. The third difference of a low tone is almost zero, so
// any jump in the waveform or its slope stands out.
static double roughness(const std::function<void(Engine&, int)>& change, Params start) {
    auto e = std::make_unique<Engine>(); e->setParams(start); e->configure(48000, 1);
    std::vector<float> x(480), y(1000); double worst = 0; std::vector<float> all;
    for (int block = 0; block < 300; ++block) {
        for (int i = 0; i < 480; ++i) x[i] = float(0.25 * std::sin(2 * kPi * 100 * (block * 480 + i) / 48000.0));
        change(*e, block);
        const int n = e->process(x.data(), y.data(), 480); all.insert(all.end(), y.begin(), y.begin() + n);
    }
    for (size_t i = 3; i < all.size(); ++i)
        worst = std::max(worst, std::abs(double(all[i]) - 3.0 * all[i - 1] + 3.0 * all[i - 2] - all[i - 3]));
    return worst;
}

static void noClicks() {
    const Params base = withBands({{true, FilterType::Peak, 100, 9, 1}, {true, FilterType::LowShelf, 300, 4, 0.7}}, -6);
    const double still = roughness([](Engine&, int) {}, base);
    struct { const char* name; std::function<void(Engine&, int)> change; } cases[] = {
        {"drag", [=](Engine& e, int b) { Params p = base; p.bands[0].freq = 60 + (b * 37) % 900;
                                         p.bands[0].gainDb = 12 * std::sin(b * 0.3); p.bands[0].q = 0.3 + (b % 20) * 0.4; e.setParams(p); }},
        {"bypass", [=](Engine& e, int b) { Params p = base; p.enabled = (b / 5) % 2; e.setParams(p); }},
        {"type", [=](Engine& e, int b) { Params p = base; p.bands[0].type = FilterType((b / 15) % 5); e.setParams(p); }},
        {"band on/off", [=](Engine& e, int b) { Params p = base; p.bands[0].enabled = (b / 5) % 2; e.setParams(p); }},
        {"preamp", [=](Engine& e, int b) { Params p = base; p.preampDb = b % 2 ? -12 : 0; e.setParams(p); }},
        {"loud", [=](Engine& e, int b) { Params p = base; p.loud = (b / 5) % 2; e.setParams(p); }},
        {"preset", [=](Engine& e, int b) { std::mt19937 r(b / 10); Params p = randomParams(r, -12, 6); p.preampDb = -12; e.setParams(p); }}};
    // For scale: what switching abruptly at a peak of the wave would do.
    const double click = 0.25 * (std::pow(10.0, 3 / 20.0) - 1);
    for (auto& c : cases) {
        const double r = roughness(c.change, base);
        std::printf("  %-12s %.6f (steady %.6f, a hard switch %.3f)\n", c.name, r, still, click);
        CHECK(r < 0.003, "%s: %f", c.name, r);
    }
}

static void gaplessAndSeek() {
    const Params p = withBands({{true, FilterType::Peak, 60, 6, 4}, {true, FilterType::HighShelf, 5000, 3, 0.7}}, -9);
    std::vector<float> x(96000); for (size_t i = 0; i < x.size(); ++i) x[i] = float(0.3 * std::sin(2 * kPi * 60 * i / 48000.0));
    auto whole = std::make_unique<Engine>(); whole->setParams(p); whole->configure(48000, 1);
    const auto expected = render(*whole, x, 1);
    auto split = std::make_unique<Engine>(); split->setParams(p); split->configure(48000, 1);
    auto joined = render(*split, std::vector<float>(x.begin(), x.begin() + 40321), 1);
    const auto second = render(*split, std::vector<float>(x.begin() + 40321, x.end()), 1);
    joined.insert(joined.end(), second.begin(), second.end());
    CHECK(joined == expected, "two joined tracks differ from one continuous track");
    split->reset();
    CHECK(render(*split, x, 1) == expected, "after a seek, old audio leaks into the new position");
}

static void ditherRemovesDistortion() {
    // A tone of about one 16-bit step. Plain rounding makes strong harmonics; dither shouldn't.
    auto e = std::make_unique<Engine>(); e->setParams(withBands({}, -20)); e->configure(48000, 1);
    std::vector<int16_t> x(480000); for (size_t i = 0; i < x.size(); ++i) x[i] = int16_t(std::lround(8 * std::sin(2 * kPi * 500 * i / 48000.0)));
    const auto y = render(*e, x, 1); std::vector<float> f(y.begin(), y.end());
    const double third = 20 * std::log10(magnitudeAt(f, 1500, 48000) / magnitudeAt(f, 500, 48000));
    std::printf("  third harmonic of a one-step tone: %.1f dB\n", third);
    CHECK(third < -25, "%.1f", third);
}

static void survivesBadInput() {
    for (int rate : {8000, 11025, 22050, 32000, 192000, 384000}) {
        std::mt19937 r(rate); Params p = randomParams(r, -12, 12); p.autoPreamp = true;
        auto e = std::make_unique<Engine>(); e->setParams(p); e->configure(rate, 6);
        std::vector<float> x(size_t(rate / 4) * 6, 0.1f); x[600] = NAN; x[606] = INFINITY;
        const auto y = render(*e, x, 6);
        for (float v : y) if (!(std::abs(v) <= 1)) { CHECK(false, "bad output at %d", rate); break; }
        CHECK(std::abs(y[y.size() - 1]) > 0, "silent after bad input at %d", rate);
    }
    Params wild = withBands({{true, FilterType::Peak, NAN, INFINITY, -5}}); wild.preampDb = NAN;
    auto e = std::make_unique<Engine>(); e->setParams(wild); e->configure(48000, 2);
    for (float v : render(*e, std::vector<float>(9600, 0.5f), 2)) if (!(std::abs(v) <= 1)) { CHECK(false, "wild"); break; }
}

static void audioThreadNeverAllocates() {
    auto e = std::make_unique<Engine>(); e->configure(48000, 2); e->spectrum().setActive(true);
    std::vector<int16_t> x = noise16(9600, 2), y(9600 + 2048); std::mt19937 r(1);
    std::vector<Params> ps; for (int i = 0; i < 20; ++i) ps.push_back(randomParams(r));
    g_allocs = 0; g_forbidAlloc = true;
    for (int i = 0; i < 200; ++i) { e->setParams(ps[i % 20]); e->process(x.data(), y.data(), 4800); }
    e->drain(y.data()); e->reset();
    g_forbidAlloc = false;
    CHECK(g_allocs == 0, "%d allocations", g_allocs.load());
}

static void parametersCrossThreadsIntact() {
    struct Tagged { std::array<int, 200> v{}; };
    auto buffer = std::make_unique<TripleBuffer<Tagged>>(); std::atomic<bool> stop{false}; long torn = 0, seen = 0; int last = 0; bool backwards = false;
    std::thread reader([&] { while (!stop) { if (!buffer->read()) continue; const auto& t = buffer->current(); ++seen;
        for (int v : t.v) if (v != t.v[0]) { ++torn; break; }
        if (t.v[0] < last) backwards = true; last = t.v[0]; } });
    for (int i = 1; i <= 2000000; ++i) { Tagged t; t.v.fill(i); buffer->write(t); }
    std::this_thread::sleep_for(std::chrono::milliseconds(20)); stop = true; reader.join();
    std::printf("  %ld updates read, last %d\n", seen, last);
    CHECK(torn == 0, "%ld torn", torn); CHECK(!backwards, "went backwards"); CHECK(last == 2000000, "newest value lost");
}

static void spectrumFindsTones() {
    auto e = std::make_unique<Engine>(); e->configure(48000, 2); e->spectrum().setActive(true);
    std::vector<float> x(48000); for (int i = 0; i < 24000; ++i) x[i * 2] = x[i * 2 + 1] = float(0.5 * std::sin(2 * kPi * 1000 * i / 48000.0));
    std::vector<float> y(x.size()); e->process(x.data(), y.data(), 24000);
    float db[96]; e->spectrum().analyse(48000, 20, 20000, 0, db, 96);
    int top = 0; for (int i = 0; i < 96; ++i) if (db[i] > db[top]) top = i;
    const double f = 20 * std::pow(1000.0, (top + 0.5) / 96); CHECK(f > 930 && f < 1075, "%.0f Hz", f); CHECK(std::abs(db[top] + 6) < 1.5, "%.1f dB", db[top]);
    CHECK(db[20] < -60, "%.1f", db[20]);
    // The tone stops, but half a second of it hasn't been heard yet: a delayed view still shows it.
    std::fill(x.begin(), x.end(), 0.f); e->process(x.data(), y.data(), 24000);
    e->spectrum().analyse(48000, 20, 20000, 0, db, 96); CHECK(db[top] < -60, "%.1f", db[top]);
    e->spectrum().analyse(48000, 20, 20000, 24000, db, 96); CHECK(std::abs(db[top] + 6) < 1.5, "%.1f", db[top]);
}

static void speed() {
    auto e = std::make_unique<Engine>(); std::mt19937 r(1); e->setParams(randomParams(r)); e->configure(96000, 2);
    const auto x = noise16(96000 * 2, 3); std::vector<int16_t> y(x.size() + 4096);
    const auto start = std::chrono::steady_clock::now(); for (int i = 0; i < 20; ++i) e->process(x.data(), y.data(), 96000);
    const double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - start).count();
    std::printf("  All bands, 96 kHz stereo: %.0fx real time on this PC\n", 20 / s); CHECK(20 / s > 20, "too slow");
}

int main(int argc, char** argv) {
    struct { const char* name; void (*run)(); } tests[] = {
        {"response: every filter type", responseEachType}, {"response: ten bands", responseTenBands},
        {"response: 16-bit path", response16Bit}, {"graph curve", curveMatchesTheory}, {"flat is bit-exact", flatIsBitExact},
        {"limiter", limiterHoldsTheCeiling}, {"auto preamp", autoPreampPreventsOvers}, {"level matching", levelMatching}, {"loud", loudIsLouder},
        {"no clicks", noClicks}, {"gapless and seek", gaplessAndSeek}, {"dither", ditherRemovesDistortion},
        {"bad input", survivesBadInput}, {"no allocation", audioThreadNeverAllocates}, {"threads", parametersCrossThreadsIntact},
        {"spectrum", spectrumFindsTones}, {"speed", speed}};
    // "dsp_tests 1 3" runs the second of three groups, so groups can run side by side.
    const int part = argc > 2 ? std::atoi(argv[1]) : 0, parts = argc > 2 ? std::atoi(argv[2]) : 1;
    int i = 0;
    for (auto& t : tests) if (i++ % parts == part) {
        const int before = g_failures; const auto start = std::chrono::steady_clock::now();
        std::printf("%s\n", t.name); t.run();
        std::printf("  %s (%.1f s)\n", g_failures == before ? "ok" : "FAILED", std::chrono::duration<double>(std::chrono::steady_clock::now() - start).count());
    }
    std::printf("%d checks, %d failures\n", g_checks, g_failures);
    return g_failures != 0;
}
