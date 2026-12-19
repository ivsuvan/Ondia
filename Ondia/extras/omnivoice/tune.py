"""Ajustes del runtime para locuciones en Android. Ejecutar en el directorio de compilación."""
from pathlib import Path
src = Path("source/src")
mask = src/"maskgit-tts.h"
pipeline = src/"pipeline-tts.cpp"
if "ondia_cancelled" not in mask.read_text():
    a = mask.read_text()
    old = "for (int step = 0; step < cfg.num_step; step++) {"
    assert a.count(old) == 1
    mask.write_text(a.replace(old,old + """
        extern bool ondia_cancelled();
        if (ondia_cancelled()) {
            pipeline_tts_llm_batched_ctx_free(pt, &batched_ctx);
            return {};
        }
"""))
if "ondia_duration" not in pipeline.read_text():
    a = pipeline.read_text()
    # La estimación global y la primera frase reflejan la velocidad solicitada.
    # Si el modelo reutiliza la primera frase como referencia, ya tiene ese ritmo.
    one = "int T_total = (T_override > 0) ? T_override : duration_estimate_tokens(text, ref_text, ext_ref_T);"
    part = "int Ti = duration_estimate_tokens(ct, this_ref_text, this_T);"
    assert a.count(one) == 2 and a.count(part) == 1
    a = a.replace(one,one+"""
    extern int ondia_duration(int, bool);
    T_total = ondia_duration(T_total, true);
    if (T_total > frame_rate * 65) return {};
""",1)
    a = a.replace(part,part+"""
            Ti = ondia_duration(Ti, first_no_ref || ext_ref_tokens != NULL);
            if (Ti > frame_rate * 19) return {};
""")
    pipeline.write_text(a)

