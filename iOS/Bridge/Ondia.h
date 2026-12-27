#ifndef ONDIA_IOS_H
#define ONDIA_IOS_H
#include <stdbool.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

// Tiempos en segundos. La memoria de todas las entradas pertenece al
// llamador y solo se lee durante la llamada. No hay estado compartido.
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

#ifdef __cplusplus
}
#endif
#endif
