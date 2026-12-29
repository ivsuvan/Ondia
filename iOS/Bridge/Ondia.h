#ifndef ONDIA_IOS_H
#define ONDIA_IOS_H
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// La memoria pertenece al llamador durante cada llamada. Sin estado global.
// Los tiempos del análisis y de la mezcla se expresan en segundos.
typedef struct {
    double bpm, phase, confidence, halfPhase, gainDB, peak;
} OndiaAnalysis;
typedef struct {
    double start, end, ratio, pattern, pivot;
} OndiaMix;

typedef struct { double first, last; } OndiaVocal;
// Máximo 30 s de audio mono. Las marcas negativas indican falta de evidencia.
OndiaVocal ondia_ios_vocals(const float *pcm, size_t count, size_t sampleRate,
                           const unsigned char *model, size_t bytes);

unsigned int ondia_ios_abi(void);
// 5 a 31 segundos, entre 8 y 384 kHz. Un BPM nulo indica pulso incierto.
OndiaAnalysis ondia_ios_analyze(const float *mono, size_t count, size_t sampleRate, double start);
double ondia_ios_consensus(const OndiaAnalysis *windows, size_t count);
double ondia_ios_gain(const double *powers, size_t count, double peak);

// end = 0 cuando no hay espacio. El límite es un porcentaje, p. ej., 8.
OndiaMix ondia_ios_plan(double outDuration, double inDuration, double position, double rate,
                        double seconds, double limit, double outBPM, double outPhase,
                        double inBPM, double inPhase, bool wide);
double ondia_ios_progress(OndiaMix plan, double position);
double ondia_ios_compensate(OndiaMix plan, double at, double inside, double limit, double inBPM);
double ondia_ios_dj_window(double intro, double duration, double rate);
double ondia_ios_remaining(double onset, double position, double rate);

// Vinilo: posiciones absolutas en milisegundos. Inicializar la velocidad y la
// amplitud a cero. La aguja y la salida son exclusivas del hilo de renderizado.
// Los tres búferes deben estar alineados y no se pueden solapar.
typedef struct { double cursorMS, speed, amplitude; } OndiaNeedle;
// Entrada mono Float32 normalizada de hasta 30 s, 8–192 kHz. Sin clip, usar
// (NULL, 0, 0) para avanzar en silencio. Salida mono Float32 a 48 kHz,
// 1–16384 muestras por llamada. Nivel entre 0 y 1. No retiene ningún puntero.
bool ondia_ios_scratch(OndiaNeedle *state, const float *mono, size_t count,
                       size_t sampleRate, double clipStartMS, double targetMS,
                       double level, float *out, size_t frames);

// Buzón entre la interfaz y el render. Usar ambos accesos sobre memoria
// de 64 bits alineada y viva hasta que termine el último callback.
static inline uint64_t ondia_atomic_load(const uint64_t *p) {
    return __atomic_load_n(p, __ATOMIC_SEQ_CST);
}
static inline void ondia_atomic_store(uint64_t *p, uint64_t value) {
    __atomic_store_n(p, value, __ATOMIC_SEQ_CST);
}

#ifdef __cplusplus
}
#endif
#endif
