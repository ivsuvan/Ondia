"""Transiciones de Ondia en Chromium. Emula los eventos del servicio de Android."""
import json
import os
from pathlib import Path

from playwright.sync_api import sync_playwright


ASSETS = Path(__file__).resolve().parents[2] / 'app/src/main/assets'
SKINS = ['classic', 'surco', 'pulso', 'prisma', 'cinta', 'cyber', 'brisa', 'pixel', 'linde']
SONGS = json.loads((ASSETS / 'demo/tracks.json').read_text())


def run(browser):
    errors = []
    page = browser.new_page(viewport=dict(width=390, height=820), is_mobile=True, has_touch=True)
    page.set_default_timeout(3500)
    page.on('pageerror', lambda exc: errors.append(str(exc)))
    page.goto((ASSETS / 'index.html').as_uri())
    page.evaluate('''tracks=>{
       window.calls=[];window.Ondia={send:x=>calls.push(JSON.parse(x))};
       receive('tracks',tracks);receive('boot',{options:{enabled:true,beatMix:true},voices:[]});
       receive('queue',{index:0,ids:['d1','d2','d3'],shuffle:false,repeat:1});
    }''', SONGS)

    def send(event, data):
        page.evaluate('([k,data])=>receive(k,data)', [event, data])

    def track(i):
        send('state', dict(playing=True, index=i, id=SONGS[i]['id'], bpm=84, nextBpm=108,
                           duration=60000, position=53500))

    def mix(progress):
        send('mixFrame', dict(mixing=True, mixFrom='d1', mixTo='d2', mixIndex=1, mixRunning=False,
                              mixProgress=progress, mixPivot=.42))

    def styles():
        return page.evaluate('''()=>[...document.querySelectorAll('.wheelArt .wheelFace,.wheelThumb .wheelFace')]
              .map(e=>[e.style.transform,e.style.clipPath,e.style.maskImage,e.style.filter,e.style.opacity].join('/')).join('|')''')

    track(0)
    for mini in (False, True):
        signatures = set()
        if mini:
            page.evaluate("changePage('library')")
        for skin in SKINS:
            send('options', dict(skinId=skin, theme='dark', accent='auto', beatMix=True))
            mix(.42)
            target = '.wheelThumb' if mini else '.wheelArt'
            page.locator(target).wait_for()
            assert page.locator('.wheelLabel .wheelOut').text_content().startswith(SONGS[0]['title'])
            assert page.locator('.wheelLabel .wheelIn').text_content().startswith(SONGS[1]['title'])
            assert page.locator('.wheelPort[aria-hidden=true]').count() == 2
            capture = styles()
            signatures.add(capture)
            page.wait_for_timeout(75)
            assert styles() == capture, ('La mezcla está pausada', skin)
            if skin == 'classic':
                directions = page.locator(target+' .wheelFace').evaluate_all('''faces=>faces.map(el=>{
                     const css=getComputedStyle(el);
                     return [new DOMMatrix(css.transform).m41, parseFloat(css.opacity), css.filter];
                })''')
                assert directions[0][0] < 0 < directions[1][0], directions
                assert all(0 < o < 1 and f.startswith('blur(') for _, o, f in directions)
            elif skin == 'surco' and not mini:
                # Incluso en mitad de la mezcla las dos etiquetas giran sobre el husillo.
                centers = page.locator('.radio>.hero .spindle,.wheelArt .heroArt').evaluate_all(
                    '''els=>els.map(e=>{
                        const r=e.getBoundingClientRect();
                        return [r.x+r.width/2,r.y+r.height/2];
                    })''')
                assert len(centers) == 3 and all(max(v)-min(v)<1 for v in zip(*centers)), centers
            elif skin in {'cyber', 'brisa', 'pixel', 'linde'}:
                probe = page.locator(target).evaluate('''p=>{
                    const incoming=p.querySelector('.wheelIn').style;
                    return {effect:p.dataset.effect,clip:incoming.clipPath,drift:incoming.maskPosition,
                        duplicates:p.querySelectorAll('.skinDecor').length,bg:getComputedStyle(p).backgroundColor,
                        tip:p.style.getPropertyValue('--lcd-step')||p.style.getPropertyValue('--red-cut')};
                }''')
                assert probe['effect'] == skin and not probe['duplicates'], probe
                if not mini:
                    assert probe['bg'] == 'rgba(0, 0, 0, 0)', probe
                if skin == 'linde':
                    assert probe['clip'].startswith('circle('), probe
                elif skin == 'brisa':
                    assert probe['drift'], probe
                else:
                    assert probe['clip'].startswith('polygon(') and 'polygon(' in probe['tip'], probe
            if not mini and os.getenv('SHOTS_DIR'):
                page.screenshot(path=Path(os.environ['SHOTS_DIR']) / f'mix-android-{skin}.png')
            send('mixFrame', dict(mixing=False))
            assert page.locator('.mixWheel').count() == 0
        assert len(signatures) == len(SKINS), signatures

    mix(.95)
    page.locator('.wheelThumb').wait_for()
    track(1)
    page.wait_for_timeout(100)
    assert not page.locator('.mixWheel').count(), 'No debe repetirse el cruce que ya terminó'
    track(2)
    page.locator('.wheelThumb').wait_for()
    page.evaluate("changePage('radio')")
    track(0)
    page.locator('.wheelArt').wait_for()
    assert page.locator('.wheelLabel .wheelIn').text_content().startswith(SONGS[0]['title'])
    page.wait_for_function("()=>!document.querySelector('.mixWheel')")
    page.emulate_media(reduced_motion='reduce')
    mix(.23)
    page.locator('.wheelArt').wait_for()
    assert not page.locator('.wheelPort[data-effect]').count()
    assert page.locator('.wheelArt .wheelIn').evaluate("el=>el.style.opacity==='0'&&el.style.transform===''")
    mix(.78)
    page.wait_for_function("()=>document.querySelector('.wheelArt .wheelIn')?.style.opacity==='1'")
    track(1)
    track(0)
    assert not page.locator('.mixWheel').count()
    page.emulate_media(reduced_motion='no-preference')
    page.evaluate("document.documentElement.dataset.deckTouch='x'")
    track(2)
    page.evaluate("delete document.documentElement.dataset.deckTouch;dispatchEvent(new Event('deck-touch'))")
    page.wait_for_timeout(100)
    assert not page.locator('.mixWheel').count(), 'La previsualización del gesto ya enseñó la canción'
    assert not errors, errors
    print('Android · nueve transiciones, pausa, relevo, mini, saltos, gestos y movimiento reducido.')
    page.close()


if __name__ == '__main__':
    with sync_playwright() as driver:
        chromium = driver.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'))
        run(chromium)
        chromium.close()
