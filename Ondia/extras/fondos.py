#!/usr/bin/env python3
"""Fondos instrumentales de Ondia 1.1.

Ejecutar «python3 extras/fondos.py» desde la raíz de Ondia. Requiere el
módulo contiguo musica.py, numpy, scipy y FFmpeg con libmp3lame.
El argumento opcional groove, night o rock genera solo ese fondo.

La música empieza en el primer compás y no contiene voces. El mezclador
del móvil decide dónde cerrar el fondo una vez acaba la locución.
"""
from pathlib import Path
import argparse
import functools
import json
import subprocess
import numpy as np
from scipy import signal
from musica import SR, TAU, Sesion, curva, filtrar, nota, sala, tiempo

DEST = Path(__file__).resolve().parents[1] / 'app/src/main/assets/booth'
DATOS = {
    # Nombre, compases de 4 tiempos, kit, tiempo de sala y semilla.
    'groove': ('Sombra corta', 12, 1, 0.88, 7611),
    'night': ('Luces al fondo', 8, 1, 2.45, 535),
    'rock': ('La vía de servicio', 14, 3, 1.03, 984),
}
LARGO = 28
OBJETIVO = -16.0


@functools.lru_cache(maxsize=188)
def cuerda(midi, ms, lado, modo):
    """Cuerda pulsada. Dos tomas de guitarra, clavinet o bajo eléctrico."""
    bajo = modo in ('redondo', 'pua')
    pua = modo == 'pua'
    apagado = modo in ('sordina', 'clav')
    d = ms / 1000
    cola = .085 if bajo else (.058 if apagado else .165)
    t = tiempo(d + cola)
    f = 440 * 2 ** ((midi - 69) / 12) * (1 + lado * .0019)
    ataque = .006 if modo == 'redondo' else .0026
    pos = {'redondo': .25, 'pua': .145, 'sordina': .165,
           'clav': .3, 'abierto': .186}[modo] + lado * .023
    brillo = .8 if bajo else 1.07
    t2 = t + (.00031 * (1 - np.exp(-t * 35)))
    fase = TAU * f * t2
    y = np.zeros_like(t)
    for k in range(1, min(22, int(7460 / f))):
        amp = np.sin(np.pi * k * pos) * np.sin(.744 * k * np.pi) / k**brillo
        env = 1.1 + (4.8 if apagado else 0) + k ** 1.23 * (.56 if pua else .77)
        inarm = np.sqrt(1 + .000098 * k**2)
        y += amp * np.sin(k * fase * inarm) * np.exp(-t * env)
    if bajo:
        y += .40 * np.sin(fase) * np.exp(-t * .67)
        y = .88 * np.tanh(1.32 * y)
    elif modo == 'clav':
        y = filtrar(y, [420, 3850], 'bandpass')
        y = np.tanh(y * 2.62)
    else:
        rng = np.random.default_rng(midi * 10 + lado)
        y += .049 * filtrar(rng.normal(size=len(t)), [600, 5100], 'bandpass') * np.exp(-t * 84)
    return (y * curva(t, d, ataque, cola)).astype('f')


class Cama(Sesion):
    def __init__(self, nombre):
        _, self.compases, self.p, self.rt, semilla = DATOS[nombre]
        self.r = np.random.default_rng(semilla)
        self.nombre = nombre
        self.n = SR * LARGO
        self.b = LARGO / (self.compases * 4)
        self.pulso = 0
        self.ritmo, self.musica, self.reverb, self.eco = [
            np.zeros((self.n, 2), dtype='f') for _ in range(4)]
        self.ganancia = np.ones(self.n, dtype='f')

    def bajo(self, b, midi, dur, amp):
        modo = 'pua' if self.nombre == 'rock' else 'redondo'
        y = cuerda(midi, round(dur * self.b * 1000), 0, modo)
        self.poner(self.musica, y, b, amp, sala=.017, ms=self.r.uniform(2, 8))

    def guitarra(self, b, bajo, dur, amp, apagada):
        """Dos interpretaciones de acordes de quinta con amplificador suave."""
        for lado in (-1, 1):
            ms = round(1000 * self.b * dur + self.r.uniform(-7, 7))
            modo = 'sordina' if apagada else 'abierto'
            guitarra = np.zeros(round((ms / 1000 + .23) * SR))
            for i, intervalo in enumerate((0, 7, 12)):
                y = cuerda(bajo + intervalo, ms, lado, modo)
                j = round((.0055 + .002 * lado) * i * SR)
                guitarra[j:j+len(y)] += y * (1 - .16*i)
            pre = filtrar(guitarra, 128, 'highpass')
            saturada = np.tanh(2.6 * pre + .13 * pre**2)
            cabina = filtrar(saturada, [103, 3740], 'bandpass', 3)
            cabina -= .31 * filtrar(cabina, [1350, 2900], 'bandpass', 1)
            self.poner(self.musica, cabina, b, amp * self.r.uniform(.95, 1.05),
                       .76 * lado, .105, ms=lado * 6 + self.r.uniform(1, 6))

    def mezcla_final(self):
        delay = round(SR * self.b * .75)
        for k in range(1, 5):
            n = k * delay
            self.musica[n:] += .51**(k-1) * self.eco[:-n, ::-1 if k % 2 else 1]
        reflejos = filtrar(self.reverb, [215, 5350], 'bandpass')
        for k in range(2):
            ir = sala(self.r, self.rt)
            self.musica[:, k] += signal.oaconvolve(reflejos[:, k], ir)[:self.n]
        y = self.ritmo + self.musica * (.52 + .48 * self.ganancia[:, None])
        # Reserva el centro para la voz y conserva el grave en mono.
        dif = y[:, 0] - y[:, 1]
        extra = .18 * filtrar(dif, 260, 'highpass') - .5 * filtrar(dif, 137)
        y[:, 0] += extra
        y[:, 1] -= extra
        y = filtrar(y, 33, 'highpass')
        y = filtrar(y, 10600)
        y -= .27 * filtrar(y, [970, 3640], 'bandpass', 1)
        techo = .72 if self.nombre == 'night' else 1.1
        y = techo * np.tanh(y / techo)
        y[:425] *= np.sin(np.linspace(0, np.pi / 2, 425))[:, None] ** 2
        n = round(.59 * SR)
        y[-n:] *= np.cos(np.linspace(0, np.pi / 2, n))[:, None] ** 2
        return y.astype('<f4').tobytes()


def groove(a):
    em9 = 40, (55, 59, 62, 66)
    a13 = 33, (55, 59, 61, 66)
    dm9 = 38, (54, 57, 61, 64)
    bm7 = 35, (54, 57, 62, 66)
    gm9 = 31, (54, 57, 59, 62)
    fs7 = 30, (52, 58, 61, 68)
    seq = [em9, a13, dm9, bm7, em9, a13, dm9, gm9, em9, fs7, bm7, a13]
    for c, (r, notas) in enumerate(seq):
        a.pulso = 4 * c
        prox = seq[(c + 1) % len(seq)][0]
        for j in range(8):
            b = .5 * j + .025 * (j % 2)
            a.perc('charles', b, (.104 if j % 2 else .072)*a.r.uniform(.86, 1.16),
                   -.38, .08, ms=a.r.uniform(-5, 6))
        for b in (0, 1.555, 2.77 if c % 2 else 2.285):
            a.perc('bombo', b, .63 if b == 0 else .50, sala=.024)
        for b in (1, 3):
            a.perc('caja', b, .228, .045, .12, ms=12)
            a.perc('aro', b, .113, -.21, .075, ms=15)
        a.perc('conga', 3.55 if c % 2 else 1.8, .119, .44, .145, ms=4)
        if c % 4 == 3:
            a.perc('caja', 3.81, .082, .11, .13)
        for b, m, d, v in [(0, r, .77, .70), (1.285, r + 12, .17, .41),
                            (1.55, r + 7, .33, .53), (2.275, r, .71, .64),
                            (3.53, prox - (2 if c % 2 else 1), .35, .50)]:
            if b == 1.285 and c % 2:
                continue
            a.bajo(b, m, d, v)
        a.acorde('ep', .02 if c % 2 else 0, notas, 1.23, .153, .52, .18)
        a.acorde('ep', 2.51 if c % 3 else 2.265, notas, .69, .112, .52, .17)
        for b in ((.54, 1.78, 3.29) if c % 2 else (.79, 1.54, 3.54)):
            for j, m in enumerate(notas[-3:]):
                y = cuerda(m + (12 if j == 0 else 0), 84, 0, 'clav')
                a.poner(a.musica, y, b, .083, .52, .14, .079, j*3)
        if c % 4 == 2:
            a.melodia('cuerda', [(1.533, 69, .22), (1.78, 66, .32)], .11, -.45, .22, .21)


def night(a):
    seq = [(33, (52, 55, 59, 60)), (29, (52, 55, 57, 60)),
           (38, (53, 57, 60, 64)), (31, (52, 57, 59, 62)),
           (33, (52, 55, 59, 60)), (36, (52, 55, 59, 62)),
           (29, (52, 55, 57, 60)), (31, (50, 55, 59, 64))]
    for c, (r, notas) in enumerate(seq):
        a.pulso = 4 * c
        a.perc('bombo', 0, .42, sala=.018)
        a.perc('bombo', 2.58 if c % 2 else 1.81, .39, sala=.015)
        for b in (1, 3):
            a.perc('aro', b, .098, .18, .24, ms=13)
            a.perc('caja', b, .12, -.18, .33, ms=18)
        for j in range(8):
            if j == 5 and c % 2:
                continue
            a.perc('arena', .5 * j + .04 * (j % 2), (.075 if j % 2 else .048),
                   -.4 if j % 2 else .39, .19, ms=a.r.uniform(0, 15))
        a.bajo(.015, r, 2.13, .57)
        a.bajo(2.55, r + (7 if c % 2 else 12), .66, .365)
        if c % 2 == 0:
            a.bajo(3.55, r, .29, .45)
        a.acorde('pad', 0, notas, 3.81, .119, .73, .24)
        a.acorde('ep', .006, notas, 2.25, .156, .51, .33, ms=7)
        for j, b in enumerate((1.56, 2.78, 3.55)):
            if (j + c) % 4 == 1:
                continue
            a.voz('ep', b, notas[(j + c) % 4] + 12, .63, .087 if j == 0 else .064,
                  -.55 if j % 2 else .42, .42, .272, ms=15)


def rock(a):
    seq = [40, 40, 43, 38, 40, 40, 36, 38, 40, 43, 45, 38, 36, 38]
    for c, g in enumerate(seq):
        a.pulso = c * 4
        r = g - 12
        for b in ((0, 1.5, 2, 2.75) if c % 2 == 0 else (0, .75, 2.50)):
            a.perc('bombo', b, .68 if b in (0, 2) else .52, sala=.024)
        for b in (1, 3):
            a.perc('caja', b, .305, -.08, .168, ms=9)
            a.perc('palmas', b, .046, .25, .20, ms=16)
        for j in range(8):
            abierta = j == 7 and c in (3, 7, 11)
            a.perc('abierto' if abierta else 'charles', j / 2,
                   .093 if j % 2 else .137, -.39, .086, ms=a.r.uniform(-5, 5))
        if c in (3, 7, 11):
            a.perc('timbal', 3.5, .15, .41, .12)
            a.perc('tom', 3.77, .17, .5, .12)
        for j in (0, 1, 1.5, 2, 2.5, 3, 3.5):
            if j == 2.5 and c % 2:
                continue
            m = r + (7 if j == 3.5 and c % 2 else 0)
            a.bajo(j, m, .81 if j == 0 else .346, .59 if j % 1 == 0 else .45)
        a.guitarra(0, g, .83 if c % 2 == 0 else 1.23, .172, False)
        if c % 2 == 0:
            a.guitarra(1.5, g, .285, .145, True)
            a.guitarra(2.0, g, .28, .126, True)
            a.guitarra(2.75, g, .97, .148, False)
        else:
            a.guitarra(1.5, g, .81, .157, False)
            a.guitarra(2.5, g, .33, .122, True)
            a.guitarra(3.5, g, .25, .114, True)
        if c in (2, 3, 6, 7, 9, 10, 11):
            a.voz('cuerda', 1.01, g + 19, .98, .115, -.42, .22, .275)
            a.voz('cuerda', 2.51, g + 24, .93, .092, .49, .21, .239)


def nivel(entrada, contenido=None):
    cmd = ['ffmpeg', '-nostdin', '-hide_banner', *entrada, '-af',
           'loudnorm=I=-16:LRA=8:TP=-1.5:print_format=json', '-f', 'null', '-']
    msg = subprocess.run(cmd, input=contenido, check=True, capture_output=True).stderr.decode()
    return json.loads(msg[msg.rindex('{'):msg.rindex('}') + 1])


def guardar(a):
    data = a.mezcla_final()
    archivo = DEST / (a.nombre + '.mp3')
    entrada = ['-f', 'f32le', '-ar', str(SR), '-ac', '2', '-i', 'pipe:0']
    medida = nivel(entrada, data)
    # Compensar la atenuación de libmp3lame. Medir luego el MP3 decodificado.
    db = min(OBJETIVO + .44 - float(medida['input_i']), -1.65 - float(medida['input_tp']))
    subprocess.run(['ffmpeg', '-nostdin', '-loglevel', 'error', '-y', *entrada,
                    '-af', f'volume={db}dB', '-c:a', 'libmp3lame', '-b:a', '128k',
                    '-metadata', 'title=' + DATOS[a.nombre][0],
                    '-metadata', 'artist=Ondia', '-metadata', 'album=Fondos de cabina',
                    '-id3v2_version', '3', str(archivo)], input=data, check=True)
    med = nivel(['-i', str(archivo)])
    print(f"{archivo.name} · {60/a.b:.2f} BPM · {med['input_i']} LUFS · "
          f"{med['input_tp']} dBTP · LRA {med['input_lra']} LU", flush=True)


if __name__ == '__main__':
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('nombres', nargs='*')
    nombres = ap.parse_args().nombres or list(DATOS)
    DEST.mkdir(parents=True, exist_ok=True)
    for nombre in nombres:
        if nombre not in DATOS:
            ap.error('Elige groove, night o rock.')
        cama = Cama(nombre)
        {'groove': groove, 'night': night, 'rock': rock}[nombre](cama)
        guardar(cama)
        del cama
        nota.cache_clear()
        cuerda.cache_clear()
