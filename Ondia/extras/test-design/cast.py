"""Selector de salida Cast con un puente Android simulado. Requiere Playwright."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
SKINS = "classic surco pulso prisma cinta cyber brisa pixel linde winamp".split()
DEVICE = dict(id="r1", name="Altavoz del salón")


def check(browser):
    page = browser.new_page(viewport=dict(width=390, height=820), has_touch=True,
                            is_mobile=True, reduced_motion="reduce")
    page.set_default_timeout(2400)
    js, find = page.evaluate, page.locator
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto((ASSETS / "index.html").as_uri())
    js("""tracks => {
        window.calls = [];
        window.Ondia = {send: s => calls.push(JSON.parse(s))};
        receive('tracks', tracks);
        receive('boot', {options:{enabled:true,beatMix:true},voices:[]});
        receive('queue', {index:0,ids:tracks.map(t=>t.id),repeat:1});
        receive('state', {playing:true,index:0,id:'d1',duration:60000,position:5900});
    }""", json.loads((ASSETS / 'demo/tracks.json').read_text()))
    js("document.fonts.ready")

    def cast(**props):
        js("data => receive('cast',data)", props)

    radio = find('#routeMode [data-value=radio]')
    dj = find('#routeMode [data-value=dj]')
    song = find('#routeMode [data-value=song]')
    device = find('#routeList button')
    info = find('#routeInfo')
    find('#routeButton').tap()
    assert js("calls.at(-1).action") == 'castScan'
    assert radio.get_attribute('aria-pressed') == 'true' and 'retardo' in info.inner_text()
    cast(status='scanning', devices=[DEVICE])
    song.tap()
    config = js("calls.at(-1)")
    assert config["action"] == "config" and config["value"]["castRadio"] is False
    assert config["value"]["enabled"] and config["value"]["beatMix"]
    assert 'sin DJ' in info.inner_text() and device.is_visible()
    assert js("calls.filter(c=>c.action==='castScan').length") == 1
    device.tap()
    assert js("calls.at(-1)") == dict(action='castConnect', id=DEVICE["id"])
    assert radio.is_disabled() and song.is_hidden()
    cast(status='connected', radio=False, phase='playing', **DEVICE)
    assert 'Solo canción' in find('#routeKind').inner_text()
    cast(status='idle', devices=[DEVICE])
    assert song.get_attribute('aria-pressed') == 'true'
    dj.tap()
    options = js("calls.at(-1).value")
    assert options['castMode'] == 'dj' and options['castRadio'] is False
    assert options['enabled'] and options['beatMix'] and 'Siguiente' in info.inner_text()
    assert dj.get_attribute('aria-pressed') == 'true' and radio.get_attribute('aria-pressed') == 'false'
    device.tap()
    assert 'DJ por pistas' in find('#routeKind').inner_text()
    voice = dict(djTrack=True, djTitle='DJ · La luz del patio', djArtist='Ondia · Sira Nilo')
    cast(status='connected', mode='dj', radio=False, phase='playing', **voice, **DEVICE)
    assert find('#routeStatus').inner_text() == voice['djTitle']
    assert dj.is_disabled() and dj.is_hidden()
    js("receive('options', {castMode:'radio',castRadio:true,enabled:true,beatMix:true})")
    assert 'DJ por pistas' in find('#routeKind').inner_text()
    find('#sheet [data-a=close]').tap()
    assert 'DJ por pistas' in find('#routeButton').get_attribute('aria-label')
    assert 'Sin mezcla' in find('#mixDeck').inner_text()
    song_state = dict(playing=True, index=0, id='d1', duration=60000, position=7000)
    segment = dict(song_state, live=True, holding=True, speech='Hoy abrimos con Sira.',
                   duration=9000, position=3000, **voice)
    js("s=>receive('state',s)", segment)
    assert find('#main h1').text_content() == voice['djTitle']
    assert find('#seek').get_attribute('max') == '9000'
    assert find('#elapsed').inner_text() == '0:03'
    assert find('#seekEnd').inner_text() == '0:09'
    find('#main [data-a=toggle]').tap()
    assert js("calls.at(-1).action") == 'toggle'
    js("s=>receive('state',s)", dict(segment,playing=False))
    find('#main [data-a=toggle]').tap()
    assert js("calls.at(-1).action") == 'toggle'
    js("s=>receive('state',s)", segment)
    find('#seek').evaluate("""s=>{s.value=4200;s.dispatchEvent(new Event('input',{bubbles:true}));
        s.dispatchEvent(new Event('change',{bubbles:true}))}""")
    assert js("calls.at(-1)") == dict(action='seek',ms=4200)
    find('#nav [data-page=library]').tap()
    assert find('#mini .grow b').text_content() == voice['djTitle']
    find('#mini [data-a=next]').tap()
    assert js("calls.at(-1).action") == 'next'
    js("s=>receive('state',s)", song_state)
    assert find('#mini .grow b').text_content() == 'La luz del patio'
    find('#mini [data-page=radio]').tap()
    assert find('#seek').get_attribute('max') == '60000'
    # El cambio de reloj también debe redibujar el rótulo si ambas duraciones coinciden.
    js("s=>receive('state',s)", dict(segment,duration=60000))
    assert find('#main h1').text_content() == voice['djTitle']
    js("s=>receive('state',s)", song_state)
    assert find('#main h1').text_content() == 'La luz del patio'
    find('#routeButton').tap()
    cast(status='idle', devices=[DEVICE])
    js("o=>receive('options',o)", options)
    assert dj.get_attribute('aria-pressed') == 'true'
    radio.tap()
    assert js("calls.at(-1).value.castRadio") is True
    device.tap()
    cast(status='connecting', radio=True, phase='preparing', **DEVICE)
    assert 'emisión' in find('#routeStatus').inner_text()
    cast(status='connected', radio=True, phase='playing', **DEVICE)
    find('#sheet [data-a=close]').tap()
    assert 'radio' in find('#routeButton').get_attribute('aria-label')
    find('#main [data-a=request]').first.tap()
    assert js("calls.at(-1).action") == 'request'
    find('#routeButton').tap()
    # Una preferencia para la próxima conexión no debe alterar la actual.
    js("receive('options', {castRadio:false,enabled:true,beatMix:true})")
    assert 'Radio' in find('#routeKind').inner_text() and 'retardo' in info.inner_text()
    cast(status='waiting', radio=True, phase='waiting', **DEVICE)
    assert song.is_disabled() and find('#routeRetry').is_visible()
    find('#routeRetry').tap()
    assert js("calls.at(-1).action") == 'castRetry'
    cast(status='connected', radio=True, phase='paused', **DEVICE)
    find('#routeDisconnect').tap()
    assert js("calls.at(-1).action") == 'castDisconnect'
    cast(status='idle', devices=[DEVICE])
    assert song.get_attribute('aria-pressed') == 'true'
    for w, h in [(280, 670), (320, 568), (560, 320), (844, 390), (740, 740), (1120, 850)]:
        page.set_viewport_size(dict(width=w, height=h))
        page.wait_for_function("w => innerWidth===w", arg=w)
        for theme in ['light', 'dark']:
            for skin in SKINS:
                js("opts => receive('options', opts)", dict(skinId=skin, theme=theme))
                assert radio.get_attribute('aria-pressed') == 'true'
                cast(status='scanning', devices=[DEVICE])
                check_layout(page, w, theme, skin)
                cast(status='connected', radio=True, phase='playing', name='S' * 90)
                check_layout(page, w, theme, skin)
                cast(status='connected', mode='dj', radio=False, phase='playing', name='S' * 90, **voice)
                check_layout(page, w, theme, skin)
                cast(status='idle')
    assert not errors, errors
    page.close()
    print("OK Cast · radio, DJ por pistas, pista original, reintento, 10 diseños en 6 tamaños y 2 temas")


def check_layout(page, width, theme, skin):
    bad = page.evaluate("""() => [...document.querySelectorAll(
      '#sheet,#routePicker,#routePicker button,#routeConnected,#routeInfo')]
      .filter(el=>el.clientWidth && (el.scrollWidth>el.clientWidth+2 ||
        (el.tagName==='BUTTON' && (el.clientHeight<43||el.scrollHeight>el.clientHeight+2))))
      .map(el=>[el.id||el.textContent,el.clientWidth,el.scrollWidth,el.clientHeight])""")
    assert not bad, (width, theme, skin, bad)


if __name__ == "__main__":
    with sync_playwright() as driver:
        browser = driver.chromium.launch(executable_path=os.getenv("CHROMIUM_BIN"), args=['--no-sandbox'])
        try:
            check(browser)
        finally:
            browser.close()
