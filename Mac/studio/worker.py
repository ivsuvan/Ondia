"""VoxCPM2 local para Ondia. Un único modelo residente y un turno por línea JSON."""
import base64
import hashlib
import io
import json
import math
import os
from pathlib import Path
import re
import sys
import time
import wave

# Reserva la salida del proceso para el protocolo incluso si una dependencia
# escribe directamente en el descriptor de stdout.
if __name__ == "__main__":
    replies = os.fdopen(os.dup(1), "wb")
    os.dup2(2, 1)
    os.environ.update(HF_HUB_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1",
                      TRANSFORMERS_OFFLINE="1", TOKENIZERS_PARALLELISM="false",
                      PYTORCH_ENABLE_MPS_FALLBACK="1", VOXCPM_MPS_DTYPE="float32")

import numpy as np

RATE = 48000
MAX_WAV = 6_850_000
BIG = "La locución es demasiado larga. Prueba con un texto más breve."
BAD = "El estudio no pudo interpretar la petición."
FILE = "Usa una referencia en WAV mono a 16 kHz, de hasta 30 segundos."
QUIET = "La voz generada no se oye bien. Prueba otra descripción o muestra."


class StudioError(Exception):
    """Mensajes fijos aptos para mostrarse en pantalla."""


class Cancelled(Exception):
    """Un turno de la cola ha dejado de ser necesario."""


class CancelPipe:
    """Canal no bloqueante separado del stdin de trabajo, con un id por línea."""

    def __init__(self, fd):
        os.set_blocking(fd, False)
        self.fd = fd
        self.tail = b""

    def __call__(self, label):
        try:
            data = os.read(self.fd, 4096)
        except BlockingIOError:
            return False
        if not data:
            raise Cancelled()
        lines = (self.tail + data).split(b"\n")
        self.tail = lines.pop()[-128:]
        return str(label).encode("utf8") in lines


class Progress:
    """El hook se ejecuta una vez por cada paso de audio de VoxCPM2."""

    def __init__(self, label, notify=None, cancelled=None):
        self.label, self.notify, self.cancelled = label, notify, cancelled
        self.part = self.parts = self.step = 0
        self.last = 0

    def check(self):
        if self.cancelled and self.cancelled(self.label):
            raise Cancelled()

    def report(self, phase):
        self.check()
        self.last = time.monotonic()
        if self.notify:
            self.notify(dict(id=self.label, phase=phase, part=self.part, parts=self.parts, step=self.step))

    def advance(self, module, inputs):
        self.step += 1
        if time.monotonic() - self.last >= 1:
            self.report("step")
        else:
            self.check()


def load(directory):
    import torch
    from voxcpm import VoxCPM

    if not directory.is_dir():
        raise StudioError("Falta el modelo de voz. Instala VoxCPM2.")
    for name in ("config.json", "model.safetensors", "audiovae.pth", "tokenizer.json"):
        if not (directory / name).is_file():
            raise StudioError("Faltan archivos del modelo. Repite la instalación.")
    if json.loads((directory / "config.json").read_text())["architecture"] != "voxcpm2":
        raise StudioError("Este modelo no es VoxCPM2.")
    device = "mps" if torch.backends.mps.is_available() else "cpu"
    torch.set_num_threads(min(4, os.cpu_count() or 1))
    # En CPU construir el modelo en la precisión de sus pesos evita un pico de
    # unos 9 GB al arrancar. La biblioteca vuelve a poner el códec en float32.
    # En Metal, VoxCPM2 necesita float32 durante todo el bucle de difusión.
    initial = torch.get_default_dtype()
    try:
        if device == "cpu":
            torch.set_default_dtype(torch.bfloat16)
        model = VoxCPM.from_pretrained(str(directory), device=device,
                                       local_files_only=True, load_denoiser=False,
                                       optimize=False)
    finally:
        torch.set_default_dtype(initial)
    if model.tts_model.sample_rate != RATE:
        raise StudioError("Frecuencia de muestreo inesperada en VoxCPM2.")
    return model, device


def clean(value, limit):
    if value is None:
        return ""
    if not isinstance(value, str) or len(value) > limit:
        raise StudioError(BAD)
    # Los paréntesis en posición inicial están reservados a las instrucciones.
    return " ".join(re.sub(r"[()（）\x00-\x1f]", " ", value).split())


def reference_file(value):
    if not value:
        return None, None
    if not isinstance(value, str) or not Path(value).is_absolute():
        raise StudioError(FILE)
    # afconvert puede generar la cabecera extensible de WAV. Python 3.11
    # necesita libsndfile para leer también esa variante de PCM.
    import soundfile as sf
    try:
        with sf.SoundFile(value) as src:
            if (src.format not in ("WAV", "WAVEX") or src.subtype != "PCM_16"
                    or src.channels != 1 or src.samplerate != 16000
                    or not 8000 <= src.frames <= 480000):
                raise StudioError(FILE)
            pcm = src.read(dtype="int16")
            if len(pcm) != src.frames or np.max(np.abs(pcm.astype(float))) < 80:
                raise StudioError("La muestra tiene demasiado silencio.")
    except (OSError, sf.SoundFileError, ValueError):
        raise StudioError(FILE) from None
    return value, hashlib.sha256(pcm.tobytes()).digest()


def split_text(text, limit=230):
    """Conservar frases completas si es posible, incluidas las interrogativas."""
    while len(text) > limit:
        positions = [m.end() for m in re.finditer(r'[.!?…]["»”]?(?=\s)', text[:limit+1])]
        cut = positions[-1] if positions and positions[-1] >= 50 else 0
        if not cut:
            cut = max(text.rfind(mark, 50, limit) for mark in (", ", "; ", ": ")) + 1
        if not cut:
            cut = text.rfind(" ", 1, limit+1)
        if cut <= 0:
            raise StudioError(BAD)
        yield text[:cut]
        text = text[cut:].lstrip()
    if text:
        yield text


def edges(raw):
    """Suavizar los bordes conservando sibilantes y respiraciones de salida."""
    x = np.asarray(raw, dtype=np.float32)
    if x.ndim != 1 or len(x) < RATE // 6 or not np.isfinite(x).all():
        raise StudioError(QUIET)
    hop = RATE // 50
    blocks = np.pad(x, (0, -len(x) % hop)).reshape(-1, hop)
    power = (blocks**2).mean(axis=-1)
    active = np.flatnonzero(power > max(1e-8, power.max() * .00016))
    if len(active) < 4:
        raise StudioError(QUIET)
    left = max(0, int(active[0])-3)*hop
    right = (int(active[-1])+7)*hop
    x = x[left:right].copy()
    fade = np.linspace(0, 1, RATE // 200, dtype=np.float32)
    x[:len(fade)] *= fade
    x[-len(fade):] *= fade[::-1]
    return x


def change_speed(x, speed):
    """WSOLA para voz. Ajusta la duración sin desplazar el tono."""
    if abs(speed - 1) < .001:
        return x
    hop = RATE // 50
    radius = hop // 2
    length = round(len(x) / speed)
    wave_in = np.pad(x, (0, 3 * hop))
    output = np.zeros(length + 2 * hop, dtype=np.float32)
    output[:2*hop] = wave_in[:2*hop]
    fade = np.linspace(0, 1, hop, dtype=np.float32)
    for pos in range(hop, length, hop):
        predict = round(pos * speed)
        lo = max(0, predict - radius)
        hi = predict + radius
        previous = output[pos:pos+hop]
        # Correlación normalizada para alinear los ciclos consecutivos.
        search = wave_in[lo:hi+hop]
        corr = np.correlate(search, previous)
        total = np.concatenate(([0.], np.cumsum(search**2, dtype=np.float64)))
        energy = total[hop:] - total[:-hop]
        start = lo + int(np.argmax(corr / np.sqrt(1e-10 + energy)))
        previous *= 1 - fade
        previous += fade * wave_in[start:start+hop]
        output[pos+hop:pos+2*hop] = wave_in[start+hop:start+2*hop]
    return output[:length]


def encode(pieces, speed):
    x = np.concatenate(pieces)
    if (len(x) / speed) * 2 + 44 > MAX_WAV:
        raise StudioError(BIG)
    x = change_speed(x, speed)
    # Reserva margen de pico para la mezcla del DJ incluso en una voz débil.
    peak = float(np.max(np.abs(x)))
    if not math.isfinite(peak) or peak < 0.0003:
        raise StudioError(QUIET)
    rms = math.sqrt(float(np.mean(x*x)))
    gain = min(.86 / peak, .112 / rms, 12.)
    pcm = np.rint(x * gain * 32767).astype("<i2")
    buf = io.BytesIO()
    with wave.open(buf, "wb") as target:
        target.setparams((1, 2, RATE, 0, "NONE", ""))
        target.writeframes(pcm.tobytes())
    return buf.getvalue()


def size_attention(network, text, limit, has_reference):
    """Dimensiona las dos cachés estáticas de MiniCPM para el siguiente tramo."""
    # VoxCPM2 2.0.3 calcula la atención en cada paso sobre toda la reserva
    # (8192 posiciones). Cada muestra de referencia aporta como máximo 188
    # posiciones de audio (30 s / 160 ms) y sus dos delimitadores.
    required = len(network.text_tokenizer(text)) + limit + 8 + (190 if has_reference else 0)
    if required > network.config.max_length:
        raise StudioError(BIG)
    size = min(network.config.max_length, max(512, 1 << (required - 1).bit_length()))
    for decoder in (network.base_lm, network.residual_lm):
        if decoder.kv_cache.max_length != size:
            decoder.setup_cache(1, size, network.device, decoder.kv_cache.kv_cache.dtype)


def prompt(model, ref, digest):
    # VoxCPM2 2.0.3 permite reutilizar las características de referencia en
    # CPU. No se mezclan con la caché de la locución ni con texto generado.
    net = model.tts_model
    if not ref or not (callable(getattr(net, "build_prompt_cache", None)) and
                       callable(getattr(net, "generate_with_prompt_cache", None))):
        model._ondia_reference = None
        return None
    old = getattr(model, "_ondia_reference", None)
    if old and old[0] == digest:
        return old[1]
    model._ondia_reference = None
    cache = net.build_prompt_cache(reference_wav_path=ref)
    # Los recortes de prueba solo viven durante esa petición. Como máximo
    # mantenemos una referencia de un perfil ya guardado hasta liberar el modelo.
    path = Path(ref)
    if path.parent.name == "voces" or path.name == "luna-ref.wav":
        model._ondia_reference = (digest, cache)
    return cache


def generate(model, text, ref, cache, limit, progress):
    net = model.tts_model
    attach = getattr(getattr(net, "feat_decoder", None), "register_forward_pre_hook", None)
    hook = attach(progress.advance) if callable(attach) else None
    kwargs = dict(cfg_value=2.0, inference_timesteps=8, max_len=limit,
                  retry_badcase=True, retry_badcase_max_times=2)
    try:
        if cache is None:
            return model.generate(text=text, reference_wav_path=ref,
                                  normalize=False, denoise=False, **kwargs)
        wav, _, _ = net.generate_with_prompt_cache(target_text=text, prompt_cache=cache, **kwargs)
        return wav.squeeze(0).cpu().numpy()
    finally:
        if hook is not None:
            hook.remove()


def render(model, payload, set_seed, progress=None):
    progress = progress or Progress(None)
    text = clean(payload.get("text"), 1100)
    if not any(c.isalnum() for c in text):
        raise StudioError("Escribe un texto para la locución.")
    ref, digest = reference_file(payload.get("reference"))
    description = "" if ref else clean(payload.get("description"), 600)
    instructions = clean(payload.get("instructions"), 350)
    direction = ", ".join(filter(None, (description, instructions)))
    prefix = f"({direction})" if direction else ""
    speed = payload.get("speed", 1)
    seed = payload.get("seed")
    if type(speed) not in (int, float) or not .8 <= speed <= 1.25:
        raise StudioError(BAD)
    if seed is not None:
        if type(seed) is not int:
            raise StudioError(BAD)
        set_seed(seed & 0xFFFFFFFF)
    parts = list(split_text(text))
    progress.parts = len(parts)
    pieces = []
    for i, part in enumerate(parts, 1):
        progress.part, progress.step = i, 0
        # Un paso del modelo equivale a 160 ms de audio. Un techo por tramo
        # protege la cola del DJ en caso de repeticiones patológicas.
        limit = min(220, max(42, len(part) + 10))
        # Reducir la reserva de 8192 posiciones antes de ejecutar el códec
        # de la referencia también ahorra memoria en la primera locución.
        size_attention(model.tts_model, prefix + part, limit, bool(ref))
        if i == 1:
            if ref:
                progress.report("reference")
            cache = prompt(model, ref, digest)
        progress.report("synthesis")
        raw = generate(model, prefix + part, ref, cache, limit, progress)
        progress.check()
        if pieces:
            pieces.append(np.zeros(RATE // 10, dtype=np.float32))
        pieces.append(edges(raw))
        if (sum(map(len, pieces)) / speed) * 2 + 44 > MAX_WAV:
            raise StudioError(BIG)
    progress.report("encode")
    return encode(pieces, speed)


def reply(model, line, set_seed, notify=None, cancelled=None):
    label = None
    try:
        if len(line) > 32768:
            raise StudioError(BAD)
        obj = json.loads(line)
        if not isinstance(obj, dict):
            raise StudioError(BAD)
        identifier = obj.get("id")
        if type(identifier) is int or (isinstance(identifier, str) and len(identifier) <= 128):
            label = identifier
        else:
            raise StudioError(BAD)
        progress = Progress(label, notify, cancelled)
        progress.check()
        wav = render(model, obj, set_seed, progress)
        progress.check()
        return {"id": label, "wav": base64.b64encode(wav).decode("ascii")}
    except Cancelled:
        return {"id": label, "cancelled": True}
    except StudioError as exc:
        return {"id": label, "error": str(exc)}
    except Exception as exc:
        if isinstance(exc, MemoryError) or (isinstance(exc, RuntimeError) and
                                             "out of memory" in str(exc).lower()):
            return {"id": label, "restart": True,
                    "error": "No queda memoria para VoxCPM2. Libera memoria y vuelve a probar."}
        return {"id": label, "error": "VoxCPM2 no pudo crear la locución. Prueba con una frase corta."}


def send(obj):
    replies.write(json.dumps(obj, separators=(",", ":"), allow_nan=False).encode("ascii") + b"\n")
    replies.flush()


def main():
    try:
        model, device = load(Path(sys.argv[1]).resolve())
        import torch
    except Exception as exc:
        send({"error": str(exc) if isinstance(exc, StudioError) else
              "No pude cargar VoxCPM2. Comprueba la instalación y la memoria disponible."})
        return 1
    control = None
    if len(sys.argv) > 2 and sys.argv[2] == "3":
        try:
            control = CancelPipe(3)
        except OSError:
            pass
    send({"ready": True, "device": device, "canCancel": bool(control)})
    for line in sys.stdin.buffer:
        send(reply(model, line, torch.manual_seed, send if control else None, control))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
