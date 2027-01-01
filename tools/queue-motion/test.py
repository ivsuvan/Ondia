#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Ensayos del movimiento compartido, sin credenciales, red ni audio."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]
JS = ROOT / 'Mac/ui/queue-motion.js'
assert JS.read_bytes() == (ROOT / 'Ondia/app/src/main/assets/queue-motion.js').read_bytes()

def check(browser):
    page = browser.new_page(reduced_motion="no-preference")
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.set_content("""<style>main{width:320px;height:340px;overflow:auto}div{height:48px}</style>
    <main><div>A</div><div>B</div><div>A</div><div>D</div><div>E</div></main>""")
    page.add_script_tag(path=str(JS))
    page.evaluate("""() => {
        const view = document.querySelector('main');
        const row = i => view.children[i];
        window.test = {
            view, row,
            move(from, to) {
                const state = QueueMotion.capture(view, from, to, row);
                const order = Array.from(view.children, el => el.cloneNode(true));
                order.splice(to, 0, order.splice(from, 1)[0]);
                view.replaceChildren(...order);
                return QueueMotion.play(state, view, row);
            },
            clean() {
                return !view.getAnimations({subtree:true}).length &&
                    Array.from(view.children).every(el => !el.style.translate);
            }
        };
    }""")
    # Medir en la misma tarea, sin que influya la velocidad de la máquina.
    result = page.evaluate("""() => {
        const moved = test.move(2, 0);
        const animations = test.view.getAnimations({subtree:true});
        const timing = animations.map(a => a.effect.getTiming().duration);
        const offsets = Array.from(test.view.children, el =>
          Math.round(el.getBoundingClientRect().top - el.offsetTop));
        return { moved, timing, offsets, order:test.view.textContent };
    }""")
    assert result == dict(moved=True, timing=[150]*3, offsets=[96, -48, -48, 0, 0], order='AABDE'), result
    page.wait_for_function('test.clean()')
    assert page.evaluate("""() => {
        const a = test.move(0, 1);
        QueueMotion.stop();
        return a && test.clean() && test.view.textContent === 'AABDE';
    }""")
    assert page.evaluate("""() => {
        const v = test.view, r = test.row;
        let calls = 0;
        const miss = QueueMotion.capture(v, 0, 25000, () => { calls++; });
        const before = QueueMotion.capture(v, 0, 1, r);
        QueueMotion.stop();
        return !calls && !miss && !QueueMotion.play(before, v, r) && test.clean();
    }""")
    assert page.evaluate("""() => {
        const v = test.view, r = test.row;
        v.style.height = '110px';
        const hidden = QueueMotion.capture(v, 1, 4, r);
        const before = QueueMotion.capture(v, 0, 1, r);
        v.scrollTop = 90;
        const skipped = !QueueMotion.play(before, v, r);
        v.style.height = '340px';
        return !hidden && !!before && skipped && test.clean();
    }""")
    assert page.evaluate("""() => {
        const a = test.move(0, 2);
        // Fijar una posición intermedia y verificar la continuidad al interrumpir.
        for (const animation of document.getAnimations()) {
          animation.pause();
          animation.currentTime = 50;
        }
        const mid = test.row(2).getBoundingClientRect().top;
        const b = test.move(2, 1);
        const start = test.row(1).getBoundingClientRect().top;
        return a && b && Math.abs(mid-start) < 0.6;
    }""")
    page.emulate_media(reduced_motion='reduce')
    page.wait_for_function('test.clean()')
    assert page.evaluate("!test.move(0, 2) && test.clean()")
    page.emulate_media(reduced_motion='no-preference')
    assert page.evaluate("""() => {
        const proto = Element.prototype;
        const animate = proto.animate;
        proto.animate = undefined;
        try { return !test.move(1, 0) && test.clean(); }
        finally { proto.animate = animate; }
    }""")
    assert not errors, errors
    page.close()

if __name__ == '__main__':
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.getenv('CHROMIUM_BIN'), args=['--no-sandbox'])
        check(browser)
        browser.close()
        print('Cola OK · posiciones, duplicados, interrupción, reducción de movimiento, scroll y compatibilidad')
