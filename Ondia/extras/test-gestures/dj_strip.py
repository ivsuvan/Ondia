"""Prueba con JDK y Playwright. ONDIA_APK permite comprobar el paquete final."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright
from gestures import songs, shots
from web_assets import ORIGIN, resources


def run(browser, skin, serve):
    page = browser.new_page(viewport=dict(width=390, height=800), has_touch=True, is_mobile=True)
    page.set_default_timeout(2500)
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.route('**/*', serve)
    page.goto(ORIGIN + 'index.html')
    assert page.evaluate('!!window.QueueMotion')
    page.evaluate("()=>{window.calls=[];window.Ondia={send(s){calls.push(JSON.parse(s))}}}")

    def send(name, data):
        page.evaluate('([n,d])=>window.receive(n,d)', [name, data])

    def state(**extra):
        send('state', dict(id='d2', index=1, duration=55556, position=14820, playing=True, **extra))

    def capture(name):
        if shots:
            page.screenshot(path=Path(shots) / f'{skin}-{page.viewport_size["width"]}-{name}.png')

    send('tracks', songs)
    options = dict(skinId=skin, theme='light', enabled=True)
    send('boot', dict(options=options, voices=[]))
    send('queue', dict(index=1, ids=['d1', 'd2', 'd3'], shuffle=False, repeat=1))
    state()
    page.evaluate('document.fonts.ready')
    strip = page.locator('#main .djstrip')
    mic = page.locator('#nav [data-page=mic]')
    assert mic.count() == 1 and not strip.count()
    if skin == 'winamp':
        dj = page.locator('#main [data-amp=dj]')
        dj.click()
        assert page.evaluate('calls.at(-1).action') == 'request'
        state(live=True)
        dj.click()
        assert page.evaluate('calls.at(-1).action') == 'silence'
        capture('voz')
    else:
        for width, height in ((390, 800), (393, 873), (320, 568), (780, 360), (800, 1280)):
            page.set_viewport_size(dict(width=width, height=height))
            page.wait_for_timeout(130)
            state(studio='planning')
            assert not strip.count()
            assert page.locator('#main>.radio.djIdle').count() == 1
            if width < height:
                # La rueda del iPod va por debajo, las demás skins terminan aquí.
                rows = page.locator('#main>.radio').evaluate("e => getComputedStyle(e).gridTemplateRows.split(' ')")
                assert rows[-2 if skin == 'ipod' else -1] == '0px', (skin, width, rows)
                if skin == 'surco' and width == 393:
                    assert page.locator('.groove').bounding_box()['x'] < 0
                if skin == 'prisma' and height >= 800:
                    def check_bottom(has_next):
                        selector = '.nextScene' if has_next else '.quickDock'
                        assert page.locator('.nextScene').is_visible() == has_next
                        gap = page.locator(selector).evaluate("""el =>
                          document.querySelector('#nav').getBoundingClientRect().top -
                          el.getBoundingClientRect().bottom""")
                        assert -1 <= gap <= 12, (width, selector, gap)
                    check_bottom(True)
                    for ids, repeat in [(['d1','d2','d3'], 2), (['d1','d2'], 0)]:
                        send('queue', dict(index=1, ids=ids, shuffle=False, repeat=repeat))
                        check_bottom(False)
                    send('queue', dict(index=1, ids=['d1','d2','d3'], shuffle=False, repeat=1))
                    state(stopAfter=1)
                    check_bottom(False)
                    state(studio='planning')
                    check_bottom(True)
            # Tras actualizar la cola, cambiar solo la voz conserva la portada.
            page.evaluate("window.original=document.querySelector('#main>.radio>.hero')")
            state(studio='ready')
            assert not strip.count() and page.evaluate('original.isConnected')
            capture('musica')
            state(studio='manual')
            assert strip.is_visible() and 'Preparando' in strip.text_content(), (skin, width)
            state(holding=True, speech='Intervención anterior')
            assert 'anterior' not in strip.text_content()
            state(live=True, overlap=True, speech='Sigue sonando Ondia')
            assert strip.locator('[data-a=detail]').is_visible()
            assert 'intro' in strip.text_content() and 'Sigue sonando Ondia' in strip.text_content()
            if width == 390:
                capture('voz')
                strip.locator('[data-a=detail]').click()
                assert 'Sigue sonando Ondia' in page.locator('#sheet').text_content()
                page.evaluate('hide()')
            stop = strip.locator('.voice[data-a=silence]')
            stop.focus()
            page.keyboard.press('Enter')
            assert page.evaluate('calls.at(-1).action') == 'silence'
            state(speech='Sigue sonando Ondia')
            assert not strip.count() and page.evaluate('original.isConnected')
            assert page.evaluate('document.activeElement.dataset.a') == 'toggle'
            state(preview=True)
            assert strip.is_visible()
            state()
        # Durante la búsqueda se respeta la posición bajo el dedo. Al soltar
        # o cancelar se recoge el estado actualizado del micro.
        seek = page.locator('#seek')
        seek.dispatch_event('input')
        state(live=True, speech='En el aire')
        assert not strip.count()
        seek.dispatch_event('change')
        assert strip.is_visible()
        seek.dispatch_event('input')
        state()
        seek.dispatch_event('pointercancel')
        assert not strip.count() and page.evaluate('original.isConnected')
        mic.click()
        page.locator('#cueActions [data-a=request]').click()
        assert page.evaluate('calls.at(-1).action') == 'request'
        send('trips', dict(items=[dict(id='tour', name='Sesión')], active='tour'))
        assert strip.is_visible() and 'Sesión sin conexión' in strip.text_content()
        state(live=True, speech='Una sesión de viaje')
        assert strip.locator('[data-a=silence]').is_visible()
        state()
        assert strip.locator('.voice[data-a=trips]').is_visible()
    assert not errors, (skin, errors)
    page.close()
    print('OK · DJ', skin)


if __name__ == '__main__':
    serve = resources(os.environ.get('ONDIA_APK'))
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'), args=['--no-sandbox'])
        try:
            for skin in ('classic', 'surco', 'cinta', 'brisa', 'prisma', 'linde', 'pulso',
                         'cyber', 'pixel', 'ipod', 'winamp'):
                run(browser, skin, serve)
        finally:
            browser.close()
