#!/usr/bin/env python3
"""Tres maquetas originales para Ondia. Solo osciladores y ruido, sin muestras externas."""
import argparse
import functools
import json
from pathlib import Path
import subprocess
import numpy as np
from scipy import signal

SR = 44100
TAU = np.pi * 2
DESTINO = Path(__file__).resolve().parents[1] / 'app/src/main/assets/demo'
DATOS = {
    1: ('La luz del patio', 'Sira Nilo', 'Domingo de miel', 'Neo soul', 84, 21),
    2: ('Kilómetro azul', 'Doble Prisma', 'Noche orbital', 'Synthwave', 108, 25),
    3: ('Sal en el aire', 'Cala Ámbar', 'Islas de papel', 'Balearic house', 122, 29),
}


def tiempo(s):
    return np.arange(round(s * SR), dtype=np.float64) / SR


def filtrar(x, hz, tipo='lowpass', orden=2):
    return signal.sosfilt(signal.butter(orden, hz, btype=tipo, fs=SR, output='sos'), x, axis=0)


def curva(t, dur, ataque, cola):
    return (1 - np.exp(-t / ataque)) * np.exp(-np.maximum(t - dur, 0) * 6 / cola)


@functools.lru_cache(maxsize=130)
def nota(nombre, midi, ms):
    """Genera una nota mono. La caché evita recalcular los patrones repetidos."""
    hz = 440 * 2 ** ((midi - 69) / 12)
    d = ms / 1000
    cola = dict(ep=.5, bajo=.08, bajo2=.055, bajo3=.07, aire=.28, cuerda=.38,
                pad=.6, sol=.48, arp=.21, neon=.2, palma=.32)[nombre]
    t = tiempo(d + cola)
    x = TAU * hz * t
    s, e = np.sin, np.exp
    if nombre == 'ep':
        # Tine, barra de resonancia y martillo de un piano eléctrico.
        m = (.115 + .56 * e(-t * 12)) * s(2.003 * x)
        y = (.83 * s(x + m) + .17 * s(2.007 * x) * e(-t * 3)
             + .11 * s(5.015 * x) * e(-t * 10) + .07 * s(.997 * x))
        y *= (.84 + .16 * np.cos(TAU * 3.45 * t)) * e(-t * .89)
        ataque = .003
    elif nombre == 'bajo':
        x += .024 * TAU * hz * .05 * (1 - e(-t * 20))
        y = s(x + .5 * e(-t * 8) * s(x)) + .27 * s(2 * x) + .11 * s(3 * x)
        y = .96 * np.tanh(1.25 * y) * e(-t * .75)
        ataque = .004
    elif nombre in ('bajo2', 'bajo3'):
        x += .12 * (1 - e(-t * 70))
        y = s(x) + .35 * s(2 * x + .24) + .11 * s(3 * x)
        if nombre == 'bajo2':
            y += sum(.86 * s(k * x) / k * e(-k * 1.4 * t) for k in range(3, 11))
            y += .19 * s(x * 1.008)
        else:
            y += .34 * e(-t * 12) * s(2.004 * x + e(-t * 5) * s(x))
        y = .95 * np.tanh(1.2 * y) * e(-t * .62)
        ataque = .003
    elif nombre == 'aire':
        x += .0027 * hz * e(-t * 23) + .09 * (1 - e(-t * 3)) * s(TAU * 5.3 * t)
        y = .84 * s(x + .12 * s(2 * x)) + .1 * s(2 * x) + .08 * s(3 * x) + .06 * s(.9967 * x)
        y += .042 * filtrar(np.random.default_rng(midi).normal(size=t.size), [600, 4000], 'bandpass')
        y *= e(-.6 * t) * (1 + .038 * s(TAU * 5.25 * t))
        ataque = .017
    elif nombre == 'cuerda':
        y = sum(s(k * x + .02 * k) * np.sin(.98 * k) * e(-t * (4 + 1.5 * k)) / k
                for k in range(1, 13))
        y += .06 * e(-t * 83) * filtrar(np.random.default_rng(midi).normal(size=t.size), 7500)
        ataque = .002
    elif nombre == 'pad':
        y = sum((s(x * .9963 * k) + s(x * 1.0048 * k) + .7 * s(x * k))
                / (2.9 * k ** 1.32) for k in range(1, 9))
        y *= .77 + .07 * s(TAU * .75 * t + midi)
        ataque = .082
    elif nombre == 'neon':
        x += .0013 * hz * e(-t * 33) + .08 * s(TAU * 5.1 * t) * (1 - e(-t * 4))
        y = sum((s(x * .9965 * k) + s(x * 1.005 * k) + 1.65 * s(x * k)) / (3.4 * k ** 1.24)
                for k in range(1, min(12, int(9100 / hz))))
        y = .9 * np.tanh(1.15 * y) * e(-.45 * t)
        ataque = .009
    elif nombre == 'arp':
        y = sum(s(k * x) * e(-t * (5.5 + 2.7 * k)) / (k ** .98) for k in range(1, 10))
        y += .27 * s(x * 1.007) * e(-t * 7)
        ataque = .002
    elif nombre == 'sol':
        y = (s(x + .34 * e(-t * 16) * s(2 * x)) * e(-t * 4.9)
             + .21 * s(4.012 * x) * e(-t * 16) + .078 * s(9.87 * x) * e(-t * 35)
             + .22 * s(2.002 * x) * e(-t * 7.8))
        ataque = .002
    elif nombre == 'palma':
        y = (.63 * s(x + .67 * e(-t * 8) * s(x)) + .3 * s(.994 * x)
             + .13 * s(3 * x) + .09 * s(4 * x) * e(-t * 8)) * e(-t * 3.8)
        ataque = .003
    return (y * curva(t, d, ataque, cola)).astype('f')


@functools.lru_cache(maxsize=60)
def golpe(nombre, pista, variante):
    r = np.random.default_rng(128 * pista + variante)
    s, e = np.sin, np.exp
    t = tiempo({'bombo': .66, 'caja': .42, 'plato': 2.9, 'subida': 1.7,
                'abierto': .5, 'palmas': .36}.get(nombre, .25))
    n = r.normal(size=t.size)
    if nombre == 'bombo':
        f = [0, 52, 55, 49][pista]
        x = TAU * (f * t + 2.04 * (1 - e(-t * 48)) + .21 * (1 - e(-t * 290)))
        y = np.tanh(1.48 * s(x) * e(-t * [0, 13, 9, 10][pista]))
        y += .16 * filtrar(n, 4800) * e(-t * 280)
    elif nombre == 'caja':
        x = TAU * (174 * t + .7 * (1 - e(-t * 106)))
        y = .72 * s(x) * e(-t * 31) + .34 * s(1.69 * x) * e(-t * 42)
        y += .48 * filtrar(n, [830, 8500], 'bandpass') * e(-t * (16 if pista == 2 else 24))
        if pista == 2:
            y += .24 * filtrar(n, [440, 4700], 'bandpass') * np.clip((.22 - t) * 25, 0, 1)
    elif nombre in ('charles', 'abierto', 'plato', 'arena'):
        d = {'charles': 73, 'abierto': 15, 'plato': 2.55, 'arena': 42}[nombre]
        y = .66 * filtrar(n, [5500, 15300], 'bandpass', 3)
        y += sum(.056 * s(TAU * f * t) for f in (6319, 8327, 9191, 10829, 11971))
        if nombre == 'arena':
            y *= np.minimum(t * 70, 1)
        y *= e(-t * d)
    elif nombre == 'palmas':
        y = filtrar(n, [920, 6600], 'bandpass', 3)
        y *= sum(np.where(t > j, e(-160 * (t - j)), 0) for j in (0, .009, .021)) + .58 * e(-t * 19)
    elif nombre in ('conga', 'quinto', 'tom', 'timbal'):
        f = dict(conga=195, quinto=292, tom=110, timbal=147)[nombre]
        x = TAU * (f * t + .44 * (1 - e(-t * 85)))
        y = (.94 * s(x) + .28 * s(x * 1.56) + .2 * filtrar(n, 6100) * e(-t * 60)) * e(-t * 23)
    elif nombre == 'aro':
        y = (.72 * s(TAU * 510 * t) + .51 * s(TAU * 1539 * t)
             + .49 * s(TAU * 2655 * t) + .32 * filtrar(n, 9000)) * e(-t * 99)
    elif nombre == 'subida':
        y = filtrar(n, [1200, 10800], 'bandpass') * (t / 1.7) ** 2.4
    else:
        raise ValueError(nombre)
    return (y * np.minimum(1, t * 1700) * np.minimum(1, (t[-1] - t) * 400)).astype('f')


def sala(rng, rt60):
    t = tiempo(rt60)
    ir = rng.normal(size=t.size) * np.exp(-6.91 * t / rt60)
    ir[:int(.021 * SR)] = 0
    for i, a in enumerate((.27, -.19, .13, -.08)):
        ir[int((.026 + .019 * i + .007 * rng.random()) * SR)] += a * np.linalg.norm(ir)
    return (ir / np.linalg.norm(ir)).astype('f')


class Sesion:
    def __init__(self, pista):
        self.p = pista
        self.r = np.random.default_rng(11 * pista)
        self.b = 60 / DATOS[pista][4]
        self.n = round(SR * self.b * 4 * DATOS[pista][5])
        self.ritmo, self.musica, self.reverb, self.eco = [
            np.zeros((self.n, 2), dtype='f') for _ in range(4)]
        self.ganancia = np.ones(self.n, dtype='f')
        self.pulso = 0

    def poner(self, bus, a, beat, nivel, pan=0, sala=0, eco=0, ms=0):
        pos = round(((self.pulso + beat) * self.b + .009 + ms / 1000) * SR)
        if pos < 0:
            a = a[-pos:]
            pos = 0
        n = min(len(a), self.n - pos)
        if n <= 0:
            return
        angulo = (1 + pan) * np.pi * .25
        env = a[:n] * nivel
        ix = slice(pos, pos + n)
        for lado, v in enumerate([np.cos(angulo), np.sin(angulo)]):
            bus[ix, lado] += v * env
            if sala:
                self.reverb[ix, lado] += (v * .7 + .25) * env * sala
            if eco:
                self.eco[ix, lado] += v * env * eco

    def voz(self, inst, beat, midi, dur, amp, pan=0, sala=.14, eco=0, ms=0):
        y = nota(inst, midi, round(dur * self.b * 1000))
        self.poner(self.musica, y, beat, amp, pan, sala, eco, ms)

    def acorde(self, inst, beat, notas, dur, amp, ancho=.42, sala=.19, ms=0):
        for i, midi in enumerate(notas):
            j = (i * 3) % len(notas) if len(notas) % 3 else i
            pan = ancho * (2 * j / max(1, len(notas) - 1) - 1)
            self.voz(inst, beat, midi, dur, amp * self.r.uniform(.91, 1.05), pan, sala,
                     ms=ms + (i * self.r.uniform(2, 8) if self.p == 1 else 0))

    def melodia(self, inst, notas, amp, pan=.06, sala=.19, eco=.17):
        for beat, midi, dur in notas:
            self.voz(inst, beat, midi, dur, amp * self.r.uniform(.88, 1.02), pan,
                     sala, eco, ms=self.r.uniform(0, 11) if self.p == 1 else 0)

    def perc(self, nombre, beat, amp, pan=0, sala=.08, ms=0):
        y = golpe(nombre, self.p, self.r.integers(5))
        self.poner(self.ritmo, y, beat, amp, pan, sala, 0, ms)
        if nombre == 'bombo':
            pos = round((self.pulso + beat) * self.b * SR)
            t = tiempo(.32)
            env = 1 - [0, .16, .39, .51][self.p] * np.exp(-t * 13)
            seg = self.ganancia[pos:pos + len(t)]
            np.minimum(seg, env[:len(seg)], out=seg)

    def subida(self, beat=4):
        self.perc('subida', beat - 1.7 / self.b, .15, .12, .29)

    def mezcla(self):
        delay = round(SR * self.b * .75)
        for j in range(1, 5):
            n = delay * j
            y = self.eco[:-n, ::-1 if j % 2 else 1]
            self.musica[n:] += (.49 ** (j-1)) * y
        ret = filtrar(self.reverb, [210, 6800], 'bandpass').astype('f')
        for k in range(2):
            ir = sala(self.r, [0, 1.55, 2.08, 1.45][self.p])
            self.musica[:, k] += signal.oaconvolve(ret[:, k], ir)[:self.n]
        y = self.ritmo + self.musica * self.ganancia[:, None]
        if self.p == 1:
            y += .005 * filtrar(self.r.normal(size=y.shape), [210, 3900], 'bandpass')
            y = filtrar(y, 13000)
            # Estantería suave para dar presencia a las escobillas y los armónicos.
            y += 1.02 * filtrar(y, 1150, 'highpass', 1)
        # Amplitud estéreo en medios y agudos. Conserva el grave centrado.
        costado = .22 * filtrar(y[:, 0] - y[:, 1], 170, 'highpass', 1)
        y[:, 0] += costado
        y[:, 1] -= costado
        y = filtrar(y, 29, 'highpass')
        y = 1.62 * np.tanh(y / 1.62)
        y[:220] *= np.linspace(0, 1, 220)[:, None]
        fin = int(1.13 * SR)
        y[-fin:] *= np.linspace(1, 0, fin)[:, None]
        return y.astype('<f4').tobytes()


def patio(a):
    # La armonía recorre dos cadencias, con un puente en el relativo menor.
    dm = (38, [54, 57, 61, 64])
    cs = (37, [53, 59, 62, 69])
    fs = (42, [57, 61, 64, 68])
    em = (40, [55, 59, 62, 66])
    a13 = (33, [55, 59, 61, 66])
    bm = (35, [54, 57, 61, 62])
    am = (33, [52, 56, 59, 61])
    gm = (31, [54, 57, 59, 62])
    d13 = (38, [54, 60, 64, 71])
    acordes = [dm, cs, fs, em] * 2 + [bm, am, gm, em] + [dm, cs, fs, d13] + [gm, fs, em, a13, dm]
    motivos = {
        1: [(2.56, 69, .26), (3, 71, .35), (3.56, 73, .32)],
        2: [(0, 76, .64), (1, 73, .47), (1.56, 69, .84), (3, 68, .21)],
        3: [(.56, 67, .33), (1, 71, .74), (2.56, 69, .39)],
        4: [(.54, 69, .38), (1, 73, .8), (2.27, 74, .21), (2.54, 76, .68), (3.57, 73, .34)],
        5: [(0, 71, .79), (1.56, 69, .6), (2.56, 65, .25), (3, 68, .8)],
        6: [(0, 69, 1.22), (1.56, 68, .3), (2, 64, .46), (2.56, 61, .75)],
        7: [(.56, 62, .28), (1, 66, .34), (1.56, 67, .77), (2.56, 66, .82)],
        8: [(0, 74, .37), (.56, 73, .2), (1, 69, 1.4), (3.56, 66, .2)],
        9: [(0, 64, .49), (.56, 68, .33), (1, 71, .63), (2.29, 73, .25), (2.56, 76, .84)],
        10: [(.55, 74, .51), (1.55, 71, .37), (2, 69, .33), (2.55, 66, .87)],
        11: [(0, 67, .85), (1.54, 71, .33), (2, 73, .85)],
        12: [(.55, 69, .4), (1, 73, .93), (2.3, 74, .17), (2.56, 76, .69), (3.56, 78, .35)],
        13: [(0, 77, 1.21), (1.56, 77, .2), (2, 74, .47), (2.57, 73, .22), (3, 71, .79)],
        14: [(0, 69, 1.17), (1.56, 68, .3), (2, 64, .54), (2.82, 61, .35)],
        15: [(.56, 66, .28), (1, 69, .35), (1.56, 72, .6), (2.57, 71, .42), (3, 69, .33)],
        16: [(0, 71, .74), (1, 69, .21), (1.56, 66, .7), (2.56, 62, .79)],
        17: [(.56, 64, .5), (1.55, 68, .26), (2, 69, 1.11)],
        18: [(0, 71, .55), (1, 69, .4), (1.55, 67, .7), (2.56, 66, .65)],
        19: [(0, 64, .4), (.57, 61, .8), (2.57, 64, .4), (3, 66, .55)],
        20: [(0, 62, 1.95)]
    }
    for i, (root, chord) in enumerate(acordes):
        a.pulso = 4*i
        intro = i < 4
        finales = i >= 19
        if i in (0, 4, 8, 12, 16, 20):
            a.perc('plato', 0, .095, -.41, .18)
        if not intro and not finales:
            a.acorde('pad', .04, chord, 3.65 if i not in (7,11) else 1.7, .07, .78, .24)
        if i == 20:
            a.acorde('ep', 0, chord + [69], 2.35, .29)
            a.voz('bajo', 0, root, 1.96, .64, sala=.04)
            a.perc('bombo', 0, .8)
        else:
            a.acorde('ep', 0, chord, 1.17 if i%2 else 1.43, .28, ms=10)
            if i in (3, 7, 11):
                a.acorde('ep', 2, a13[1], 1.34, .27)
                a.voz('bajo', 2, 33, 1.19, .56, sala=.03)
            elif i == 19:
                a.acorde('ep', 2.55, chord, .64, .21)
            else:
                a.acorde('ep', 1.56 if i%2 else 1.81, chord, .41, .18, ms=12)
                a.acorde('ep', 2.56 if i%2 else 3.01, chord[1:] + [chord[0]+12], .6, .2)
            a.voz('bajo', 0, root, 1.25, .6, sala=.03)
            if i not in (3, 7, 11, 19):
                a.voz('bajo', 1.57, root + 12, .34, .44, sala=.03)
                a.voz('bajo', 2.28, root, .72, .52, sala=.03)
            if i not in (0, 19):
                prox = acordes[i+1][0]
                a.voz('bajo', 3.55, prox + (1 if prox < root else -1), .31, .43, sala=.03)
            if i != 19:
                for j, b in enumerate((.54, 1.82, 2.52, 3.29) if i%2 else (.54, 2.54, 3.53)):
                    if i in (3,7,11) and b > 2:
                        continue
                    a.voz('cuerda', b, chord[(j+1)%4]+12, .35, .26 if intro else .16, -.42, .22, .18)
            if i > 0:
                for j in range(8 if i != 19 else 4):
                    a.perc('abierto' if i%4 == 2 and j == 7 else 'charles',
                           j*.5 + .042*(j%2), .11 if j%2 else .16, .35, ms=a.r.uniform(-7,7))
            if i >= 2:
                for b in ([0, 1.57, 2.29] if i%2==0 else [0, 2, 2.78]) if i != 19 else [0]:
                    a.perc('bombo', b, .85 if b == 0 else .7)
                for b in ([1, 3] if i != 19 else [1]):
                    a.perc('aro', b, .4, -.16, .25, ms=14)
                    if i >= 4:
                        a.perc('caja', b, .49, .03, .17, ms=19)
                if i%4 == 3 and i != 19:
                    a.perc('caja', 3.57, .2, -.06, .16, ms=9)
                    a.perc('caja', 3.81, .25, .14, .16)
                if 8 <= i < 19:
                    for b in (.27,.8,1.3,1.79,2.29,2.8,3.3,3.79):
                        a.perc('arena', b, a.r.uniform(.04,.087), -.54, .06)
        if i in motivos:
            a.melodia('ep' if intro or 8<=i<=11 else 'aire', motivos[i],
                      .32 if intro or 8<=i<=11 else .246, .09, .25, .17)


def carretera(a):
    # Pedal de corcheas, arpegio estéreo y un tema de ocho compases.
    la = (33, [57, 60, 64, 71])
    fa = (29, [53, 57, 60, 64])
    do = (36, [55, 59, 62, 64])
    sol = (31, [55, 59, 62, 67])
    re = (38, [53, 57, 60, 64])
    mi = (40, [55, 59, 62, 64])
    acordes = [la, fa, do, sol] * 3 + [re, mi, fa, sol] + [la, fa, do, sol] * 2 + [la]
    frase = [
        [(0, 76, .66), (.75, 72, .62), (1.5, 71, .36), (2, 69, 1.24), (3.5, 72, .34)],
        [(0, 69, .62), (.75, 67, .64), (1.5, 69, .39), (2, 72, 1.21)],
        [(.5, 67, .33), (1, 71, .38), (1.5, 72, .34), (2, 76, 1.23), (3.5, 74, .36)],
        [(0, 71, 1.26), (1.5, 67, .91), (3, 71, .35), (3.5, 74, .33)],
        [(0, 76, .66), (.75, 72, .62), (1.5, 71, .36), (2, 69, .67), (2.75, 72, .34), (3.5, 76, .33)],
        [(0, 77, 1.22), (1.5, 76, .38), (2, 72, .92), (3, 69, .75)],
        [(0, 67, 1.28), (1.5, 71, .35), (2, 72, .64), (2.75, 76, .71)],
        [(0, 74, 1.28), (1.5, 71, .38), (2, 67, 1.12)]
    ]
    puente = [
        [(0, 69, .53), (.75, 72, .43), (1.5, 74, 1.49)],
        [(0, 71, .53), (.75, 74, .43), (1.5, 76, 1.49)],
        [(0, 72, .53), (.75, 76, .43), (1.5, 77, 1.49), (3.25, 76, .35)],
        [(0, 74, .64), (.75, 71, .53), (1.5, 67, .68), (3, 71, .35), (3.5, 74, .34)]
    ]
    for i, (root, chord) in enumerate(acordes):
        a.pulso = 4*i
        intro, br, final = i < 4, 12 <= i < 16, i == 24
        a.acorde('pad', 0, chord, 3.64 if not final else 2.43, .22, .82, .29)
        if i in (0, 4, 8, 12, 16, 20, 24):
            a.perc('plato', 0, .165, -.41, .24)
        if i in (3, 15):
            a.subida()
        if final:
            a.voz('bajo2', 0, root, 1.8, .61, sala=.03)
            a.perc('bombo', 0, .98)
            a.voz('neon', 0, 69, 1.84, .34, sala=.34, eco=.27)
            break
        if not br and i >= 2:
            for j in range(8):
                altura = 12 if (j in (3,7) or (i%2 and j == 1)) else 0
                a.voz('bajo2', j*.5, root + altura, .37, .44 if altura else .54, sala=.027)
        else:
            a.voz('bajo2', 0, root, 3.5, .52, sala=.034)
        patron = [0, 1, 2, 3, 2, 1, 3, 2]
        if i%2:
            patron = [0, 2, 1, 3, 0, 2, 3, 1]
        for j in range(16):
            if (i < 2 or br) and j%2:
                continue
            if (i%4 == 3 and j >= 12) or i in (6, 18):
                continue
            pitch = chord[patron[j%8]] + (12 if j in (3, 11) and i != 0 else 0)
            a.voz('arp', j/4, pitch, .21, (.255 if intro or br else .133) * (1 if j%2==0 else .7),
                  -.49 if (j//2)%2 else .48, .19, .23)
        if not intro and not br:
            m = (i - 4) % 8 if i < 12 else (i-16)%8
            a.melodia('neon', frase[m], .36, .035, .26, .25)
            if i >= 16:
                a.melodia('neon', [(beat, pitch-12, d) for beat,pitch,d in frase[m]], .15, -.24, .24, .17)
                for b in (.5, 2.5):
                    a.acorde('arp', b, chord, .26, .106, .74, .18)
        if br:
            a.melodia('ep', puente[i-12], .41, .08, .24, .26)
        if i in (0, 1):
            if i == 1:
                a.perc('timbal', 3, .46, -.24, .18)
                a.perc('tom', 3.5, .54, .2, .22)
            continue
        kicks = [0, 2.5] if br else [0, 1, 2, 3]
        if i in (3, 11, 15, 23):
            kicks = [0, 1, 2] if not br else [0, 1.75]
        for b in kicks:
            a.perc('bombo', b, .94, sala=.037)
        for b in ([2] if br else [1, 3]):
            if b == 3 and i%4 == 3:
                continue
            a.perc('caja', b, .61, -.11, .26, ms=4)
            a.perc('palmas', b, .26, .22, .24, ms=13)
        for j in range(8):
            if br and j%2 == 0:
                continue
            a.perc('abierto' if j%2 and not br else 'charles', j*.5, .16 if j%2 else .1, .41, .13)
        if i%4 == 3:
            for j, k in enumerate(('caja', 'timbal', 'tom', 'caja')):
                a.perc(k, 3+j*.25, [.56,.38,.54,.42][j], -.47 + .28*j, .24)


def sal(a):
    # Claves, bajo a contratiempo y melodía de láminas a dos voces.
    gm = (31, [53, 58, 62, 69])
    eb = (39, [55, 58, 62, 65])
    bb = (34, [53, 57, 62, 65])
    dm = (38, [53, 57, 60, 65])
    cm = (36, [55, 58, 62, 63])
    fa = (29, [55, 57, 60, 65])
    acordes = [gm, eb, bb, dm] * 3 + [cm, dm, eb, fa] + [gm, eb, bb, dm] * 3 + [gm]
    motivo = [
        [(0, 79, .37), (.75, 74, .41), (1.5, 70, .31), (2, 72, .31), (2.75, 74, .45), (3.5, 70, .35)],
        [(.5, 67, .39), (1.25, 70, .44), (2, 74, .44), (2.5, 75, .24), (3, 74, .46)],
        [(0, 77, .44), (.75, 74, .44), (1.5, 70, .32), (2, 69, .34), (2.75, 70, .55), (3.5, 74, .32)],
        [(.5, 72, .46), (1.25, 69, .41), (2, 65, .49), (3, 69, .27), (3.5, 74, .44)],
        [(0, 79, .41), (.75, 74, .31), (1.5, 70, .32), (2, 72, .45), (2.75, 74, .39), (3.5, 77, .33)],
        [(0, 79, .67), (1.25, 77, .35), (2, 75, .31), (2.5, 74, .25), (3, 70, .51)],
        [(0, 74, .44), (.75, 70, .45), (1.5, 69, .28), (2.25, 70, .39), (3, 65, .48)],
        [(.5, 69, .39), (1.25, 72, .45), (2, 74, .57), (3.5, 77, .37)]
    ]
    for i, (root, chord) in enumerate(acordes):
        a.pulso = 4*i
        intro, br, fin = i < 4, 12 <= i < 16, i >= 24
        if i in (0, 4, 12, 16, 24, 28):
            a.perc('plato', 0, .125, -.61, .22)
        if i in (3, 15):
            a.subida()
        if i == 28:
            a.voz('bajo3', 0, root, 1.88, .61, sala=.03)
            a.acorde('palma', 0, chord, 1.7, .27, .7, .36)
            a.voz('sol', 0, 79, .95, .53, sala=.31, eco=.38)
            a.perc('bombo', 0, .86)
            break
        if br or intro or i >= 20:
            a.acorde('pad', 0, chord, 3.64, .19 if br else .11, .79, .22)
        for b in ((0, .75, 1.5, 2.75, 3.5) if i%2 == 0 else (.5, 1.25, 2, 3.5)):
            if (br and b in (.5, .75, 3.5)) or (i==27 and b>=2):
                continue
            a.acorde('palma', b, chord[:3], .29 if not br else .66, .21 if not intro else .25, .6, .22)
        if i >= 2 and not br:
            for b, pitch, d in ((.5, root, .44),(1.5,root, .36),(2.5,root,.39),(3.25,root+12,.21),(3.53,root,.31)):
                if i%4 == 3 and b > 3:
                    continue
                a.voz('bajo3', b, int(pitch), d, .62 if b != 3.25 else .38, sala=.023)
        else:
            a.voz('bajo3', 0, root, 2.27, .52, sala=.05)
        if not br and not fin and not intro:
            m = i - 4 if i < 12 else i - 16
            a.melodia('sol', motivo[m], .5, .11, .19, .25)
            if i >= 16:
                a.melodia('cuerda', [(b, p-12, d) for b,p,d in motivo[m]], .32, -.34, .27, .16)
        elif br:
            a.melodia('aire', [(0, chord[1]+12, .8), (.82, chord[2]+12, .52),
                               (1.52, chord[3]+12, 1.32)], .24, .05, .29, .29)
        elif i%2 or fin:
            a.melodia('sol', motivo[i%4][::2], .39, .21, .22, .33)
        if not br and i != 0:
            for b in range(3 if i%4==3 else 4):
                a.perc('bombo', b, .97, sala=.024)
        if (2<=i<=11 or 14<=i<27):
            for b in (1,3):
                a.perc('palmas', b, .52, .12, .22, ms=5)
                a.perc('caja', b, .36, -.16, .14)
        for j in range(16):
            if br and j%2==0:
                continue
            if i in (3, 11, 15, 27) and j>=12:
                continue
            a.perc('arena', j*.25 + (j%2) * .029, (.135 if j%4==2 else .072)*a.r.uniform(.8,1.19),
                   -.48, .071, ms=a.r.uniform(-6, 6))
            if j%4==2 and i>=2 and not br:
                a.perc('abierto', j*.25, .118, .45, .088)
        if not br or i >= 14:
            for b in ((0,.75,1.5) if i%2==0 else (1,1.5)):
                a.perc('aro', b, .26, -.28, .18, ms=9)
            for b in ((.51, 2.28, 2.75, 3.54) if i%2==0 else (.26, 1.78, 2.53, 3.01)):
                a.perc('conga' if b in (2.75,3.01,.26) else 'quinto', b, a.r.uniform(.2,.34), .38, .16)
        if i%4==3:
            for j, b in enumerate((3,3.25,3.51,3.78)):
                a.perc(('conga','quinto','aro','quinto')[j], b, .37, .39-j*.24, .23)


def guardar(a):
    title, artist, album, genre, bpm, _ = DATOS[a.p]
    archivo = DESTINO / f'{a.p}.mp3'
    archivo.parent.mkdir(parents=True, exist_ok=True)
    data = a.mezcla()
    cmd = ['ffmpeg', '-hide_banner', '-y', '-f', 'f32le', '-ar', str(SR),
           '-ac', '2', '-i', 'pipe:0']
    med = subprocess.run(cmd + ['-af', 'loudnorm=I=-15:TP=-1.8:LRA=11:print_format=json',
                                '-f', 'null', '-'], input=data, capture_output=True, check=True)
    txt = med.stderr.decode('utf-8')
    niveles = json.loads(txt[txt.rindex('{'):txt.rindex('}') + 1])
    ganancia = min(-15 - float(niveles['input_i']), -1.4 - float(niveles['input_tp']))
    opciones = ['-loglevel', 'error', '-af', f'volume={ganancia}dB',
                '-c:a', 'libmp3lame', '-b:a', '128k', '-id3v2_version', '3']
    for k, v in [('title', title), ('artist', artist), ('album', album), ('genre', genre),
                 ('track', '1'), ('comment', f'Ondia • {bpm} BPM • Instrumental')]:
        opciones += ['-metadata', f'{k}={v}']
    subprocess.run(cmd + opciones + [str(archivo)], input=data, check=True)
    print(f'{archivo.name} · {title} ({artist}) · {a.n / SR:.3f}s · {ganancia:+.2f} dB · '
          f'{float(niveles["input_i"]) + ganancia:.1f} LUFS antes de codificar', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pistas', type=int, nargs='*', help="Pistas a regenerar, 1, 2 o 3. Por defecto todas.")
    for p in parser.parse_args().pistas or list(DATOS):
        if p not in DATOS:
            parser.error('Los números de pista válidos son 1, 2 y 3.')
        sesion = Sesion(p)
        {1: patio, 2: carretera, 3: sal}[p](sesion)
        guardar(sesion)
        del sesion
        nota.cache_clear()
