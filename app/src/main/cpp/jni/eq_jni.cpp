// The bridge between NativeEq.kt and the engine. Each function's name spells out the Kotlin
// class and method it belongs to. Nothing here allocates on the audio path.
#include <jni.h>
#include <cstdint>

#include <algorithm>
#include <vector>

#include "engine.h"

using namespace eq;

namespace {

constexpr int kHeader = 5, kPerBand = 5, kParamCount = kHeader + kMaxBands * kPerBand;

Engine* engine(jlong handle) { return reinterpret_cast<Engine*>(static_cast<intptr_t>(handle)); }

Params readParams(JNIEnv* env, jdoubleArray array) {
    Params p;
    if (env->GetArrayLength(array) != kParamCount) return p;
    jdouble v[kParamCount];
    env->GetDoubleArrayRegion(array, 0, kParamCount, v);
    p.enabled = v[0] != 0;
    p.autoPreamp = v[1] != 0;
    p.levelMatch = v[2] != 0;
    p.preampDb = v[3];
    p.loud = v[4] != 0;
    for (int i = 0; i < kMaxBands; ++i) {
        const jdouble* b = v + kHeader + i * kPerBand;
        p.bands[i] = {b[0] != 0, static_cast<FilterType>(std::clamp(static_cast<int>(b[1]), 0, 4)), b[2], b[3], b[4]};
    }
    return p;
}

int16_t* samples(JNIEnv* env, jobject buffer, jint byteOffset) {
    auto* base = static_cast<char*>(env->GetDirectBufferAddress(buffer));
    return base ? reinterpret_cast<int16_t*>(base + byteOffset) : nullptr;
}

}  // namespace

#define EQ_JNI(type, name) \
    extern "C" JNIEXPORT type JNICALL Java_com_wondle_player_eq_NativeEq_##name

EQ_JNI(jlong, create)(JNIEnv*, jobject) { return static_cast<jlong>(reinterpret_cast<intptr_t>(new Engine())); }

EQ_JNI(void, setParams)(JNIEnv* env, jobject, jlong h, jdoubleArray params) {
    engine(h)->setParams(readParams(env, params));
}

EQ_JNI(void, configure)(JNIEnv*, jobject, jlong h, jint rate, jint channels) {
    engine(h)->configure(rate, channels);
}

EQ_JNI(void, reset)(JNIEnv*, jobject, jlong h) { engine(h)->reset(); }

EQ_JNI(jint, process)(JNIEnv* env, jobject, jlong h, jobject in, jint inOffset, jobject out, jint frames) {
    const int16_t* src = samples(env, in, inOffset);
    int16_t* dst = samples(env, out, 0);
    return src && dst ? engine(h)->process(src, dst, frames) : -1;
}

EQ_JNI(jint, drain)(JNIEnv* env, jobject, jlong h, jobject out) {
    int16_t* dst = samples(env, out, 0);
    return dst ? engine(h)->drain(dst) : -1;
}

EQ_JNI(jint, pendingFrames)(JNIEnv*, jobject, jlong h) { return engine(h)->pendingFrames(); }
EQ_JNI(jint, sampleRate)(JNIEnv*, jobject, jlong h) { return engine(h)->sampleRate(); }

EQ_JNI(jlong, framesProcessed)(JNIEnv*, jobject, jlong h) {
    return static_cast<jlong>(engine(h)->framesProcessed());
}

EQ_JNI(void, setSpectrumActive)(JNIEnv*, jobject, jlong h, jboolean active) {
    engine(h)->spectrum().setActive(active);
}

EQ_JNI(void, spectrum)(JNIEnv* env, jobject, jlong h, jint delayFrames, jfloatArray out) {
    float columns[512];
    const int n = std::min<int>(env->GetArrayLength(out), 512);
    engine(h)->spectrum().analyse(engine(h)->sampleRate(), 20, 20000, delayFrames, columns, n);
    env->SetFloatArrayRegion(out, 0, n, columns);
}

// Same coefficients as the audio path, so the graph can't disagree with the sound.
EQ_JNI(void, curve)(JNIEnv* env, jobject, jdoubleArray params, jdouble rate, jfloatArray freqs, jfloatArray out) {
    const Params p = readParams(env, params);
    const int n = std::min(env->GetArrayLength(freqs), env->GetArrayLength(out));
    std::vector<float> f(n), db(n);
    env->GetFloatArrayRegion(freqs, 0, n, f.data());
    for (int i = 0; i < n; ++i) db[i] = static_cast<float>(responseDb(p, std::min<double>(f[i], rate * 0.4999), rate));
    env->SetFloatArrayRegion(out, 0, n, db.data());
}

EQ_JNI(jdouble, appliedPreamp)(JNIEnv* env, jobject, jdoubleArray params, jdouble rate) {
    return derive(readParams(env, params), rate).preampDb;
}
