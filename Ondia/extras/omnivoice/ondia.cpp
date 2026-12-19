// JNI de Ondia para la ABI pública de omnivoice.cpp. Cada síntesis usa su propio
// contexto y libera todos sus pesos antes de devolver el resultado al reproductor.
#include <jni.h>
#include "omnivoice.h"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

struct Rendering {
    JNIEnv* env;
    jclass owner;
    jmethodID stop;
    float pace;
};
static thread_local Rendering* rendering = nullptr;
bool ondia_cancelled() {
    auto r=rendering;
    if (!r || r->env->ExceptionCheck()) return true;
    const bool stop=r->env->CallStaticBooleanMethod(r->owner,r->stop);
    return r->env->ExceptionCheck() || stop;
}
int ondia_duration(int tokens,bool adjust) {
    return std::max(1, int(std::round(tokens / (adjust? rendering->pace : 1.f))));
}
static std::string read_utf8(JNIEnv* e, jbyteArray arr) {
    if (!arr || e->ExceptionCheck()) return {};
    int n = e->GetArrayLength(arr);
    if (n<1 || n>4096) return {};
    std::string result(n, '\0');
    e->GetByteArrayRegion(arr,0,n,reinterpret_cast<jbyte*>(result.data()));
    if (result.find('\0')!=std::string::npos) return {};
    return result;
}
struct Pcm {
    ov_audio audio{};
    ~Pcm(){ ov_audio_free(&audio); }
};
extern "C" JNIEXPORT jfloatArray JNICALL
Java_es_ivsu_ondia_OmniRuntime_speech(JNIEnv* env,jclass cls,jbyteArray model,jbyteArray codec,
    jbyteArray words,jbyteArray attrs,jfloatArray samples,jbyteArray transcript,jint seed,jfloat pace) {
    Rendering job{env,cls,env->GetStaticMethodID(cls,"cancelled","()Z"),pace};
    if (!job.stop || !std::isfinite(pace) || pace<0.8f || pace>1.2f) return nullptr;
    rendering=&job;
    struct Reset { ~Reset(){ rendering=nullptr; } } reset;
    try {
        auto m=read_utf8(env,model), c=read_utf8(env,codec), t=read_utf8(env,words);
        auto a=read_utf8(env,attrs), r=read_utf8(env,transcript);
        if (m.empty() || c.empty() || t.empty() || ondia_cancelled()) return nullptr;
        ov_log_set([](ov_log_level,const char*,void*){},nullptr);
        ov_init_params init{};
        ov_init_default_params(&init);
        init.model_path=m.c_str();
        init.codec_path=c.c_str();
        std::unique_ptr<ov_context,decltype(&ov_free)> ctx(ov_init(&init),ov_free);
        if (!ctx || ondia_cancelled()) return nullptr;
        ov_tts_params p{};
        ov_tts_default_params(&p);
        p.text=t.c_str();
        p.lang="es";
        p.instruct=a.c_str();
        p.chunk_duration_sec=8.f;
        p.chunk_threshold_sec=11.f;
        p.mg_num_step=16;
        p.mg_seed=uint32_t(seed);
        p.cancel=[](void*){return ondia_cancelled();};
        std::vector<float> voice;
        if(samples) {
            const int n=env->GetArrayLength(samples);
            if(n<24000*3 || n>24000*10 || r.empty()) return nullptr;
            voice.resize(n);
            env->GetFloatArrayRegion(samples,0,n,voice.data());
            if(ondia_cancelled()) return nullptr;
            p.ref_audio_24k=voice.data();
            p.ref_n_samples=n;
            p.ref_text=r.c_str();
        }
        Pcm result;
        ov_audio& o=result.audio;
        const auto status=ov_synthesize(ctx.get(),&p,&o);
        if (status!=OV_STATUS_OK || ondia_cancelled() || o.sample_rate!=24000 || o.channels!=1 ||
            !o.samples || o.n_samples<4800 || o.n_samples>24000*65) return nullptr;
        auto out=env->NewFloatArray(o.n_samples);
        if(out)env->SetFloatArrayRegion(out,0,o.n_samples,o.samples);
        return out;
    } catch(...) {return nullptr;}
}
