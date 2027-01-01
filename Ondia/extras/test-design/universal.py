"""DJ universal en Android con sesiones simuladas. Requiere Playwright."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
SKINS = "classic surco pulso prisma cinta cyber brisa pixel linde winamp".split()
DEVICE = dict(id='session"<&>', name="Reproductor A", title="Noche de verano",
              artist="Mar García", available=True, remote=False, playing=True)
PLAYING = dict(active=True, access=True, name=DEVICE["name"], title=DEVICE["title"],
               artist=DEVICE["artist"], phase="listening", playing=True, canToggle=True,
               canNext=True, canPrev=False, canRequest=True, canSkip=False)


def check(browser):
    page = browser.new_page(viewport=dict(width=390, height=820), has_touch=True,
                            is_mobile=True, reduced_motion="reduce")
    page.set_default_timeout(3000)
    js, find = page.evaluate, page.locator
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto((ASSETS / "index.html").as_uri())
    js("""tracks => {
        window.calls = [];
        window.Ondia = {send: s => calls.push(JSON.parse(s))};
        receive('tracks', tracks);
        receive('boot', {options:{enabled:false,mode:'fixed',interval:4,engine:'kokoro',voice:'alex'},voices:[]});
        receive('queue', {index:0,ids:tracks.map(t=>t.id),repeat:1});
        receive('state', {playing:false,index:0,id:'d1',duration:60000,position:5900});
    }""", json.loads((ASSETS / 'demo/tracks.json').read_text()))
    js("document.fonts.ready")

    def emit(**payload):
        js("data => receive('universal',data)", payload)

    def op(name):
        return find(f'#universalSession [data-value={name}]')

    def last(name, **args):
        assert js("calls.at(-1)") == dict(action="universal", op=name, **args)

    entry = find('#main [data-a=universal]')
    find('#nav [data-page=mic]').tap()
    assert find('.powerDJ').get_attribute('aria-checked') == 'false'
    assert not js("calls.some(c=>c.action==='universal')")
    entry.tap()
    last("refresh")
    emit(access=False, devices=[DEVICE])
    assert op('start').count() == 0
    assert "notificaciones" in find('#universalSession').inner_text()
    assert "pausa al cambiar" in find('#universalSession').inner_text()
    cue = find('#universalCues [role=switch]')
    assert cue.get_attribute('aria-checked') == 'true'
    hint = find('#universalCueHint').inner_text()
    for word in ('LRCLIB', 'título', 'artista', 'red de Letras', 'No graba audio'):
        assert word in hint
    assert "Cada 4 temas" in find('#universalShared').inner_text()
    assert "Álex" in find('#universalShared').inner_text()
    op('permission').tap()
    last('permission')
    emit(access=True, devices=[])
    assert op('start').count() == 0
    op('refresh').tap()
    last('refresh')
    choices = [dict(DEVICE, remote=True), dict(DEVICE, available=False),
               DEVICE, dict(DEVICE, id="second", name="Reproductor B", playing=False)]
    emit(access=True, active=False, devices=choices)
    assert op('start').count() == 4
    assert op('start').nth(0).is_disabled() and op('start').nth(1).is_disabled()
    last('refresh')
    # Solo se toca la preferencia del DJ universal, no la red de Letras o el DJ local.
    original = js("({...settings})")
    cue.tap()
    assert cue.get_attribute('aria-checked') == 'false'
    assert js("calls.at(-1)") == dict(action='config', value=dict(original, universalCuesOnline=False))
    js("receive('options',calls.at(-1).value)")
    assert cue.get_attribute('aria-checked') == 'false'
    op('start').nth(2).tap()
    last('start', id=DEVICE["id"])
    emit(**PLAYING, devices=choices)
    assert op('start').count() == 0
    assert "despedida del tema actual" in find('#universalNext').inner_text()
    assert find('#universalTiming').count() == 0
    assert cue.get_attribute('aria-checked') == 'false'
    cue.tap()
    assert js("calls.at(-1)") == dict(action='config', value=original)
    assert cue.get_attribute('aria-checked') == 'true'
    emit(**dict(PLAYING, phase='ready', timing='A las 3:21 <b>Prueba</b>'))
    assert find('#universalTiming span').inner_text() == 'A las 3:21 <b>Prueba</b>'
    assert not find('#universalTiming b').count()
    emit(**dict(PLAYING, phase='mixing', timing='La voz continúa hasta la entrada del cantante',
                canSkip=True, canToggle=False, canRequest=False, voiceText='Ya se acaba la noche.'))
    assert 'DJ sobre la música' in find('#universalTrack').inner_text()
    assert op('skipVoice').is_enabled() and op('toggle').is_disabled()
    emit(**PLAYING)
    assert op('previous').is_disabled()
    for name in ('next', 'toggle', 'request'):
        op(name).tap()
        last(name)
    emit(**dict(PLAYING, phase='speaking', canSkip=True, canToggle=False,
                canRequest=False, playing=False, voiceText='<b>Hola</b>',
                nextTitle='Primavera', nextArtist='Invitada'))
    assert "Primavera · Invitada" in find('#universalNext').inner_text()
    assert op('toggle').is_disabled()
    assert find('#universalSession blockquote').inner_text() == '<b>Hola</b>'
    assert op('request').count() == 0
    op('skipVoice').tap()
    last('skipVoice')
    emit(**dict(PLAYING, playing=False, canPrev=True, phase='paused', canRequest=False))
    assert op('request').is_disabled()
    assert op('toggle').get_attribute('aria-label') == "Reproducir"
    op('previous').tap()
    last('previous')
    js("goBack()")
    last('close')
    assert "Reproductor A" in entry.inner_text()
    assert find('.cueDesk').is_hidden()
    assert not js("calls.some(c=>c.op==='stop'||c.action==='lyricSync')")
    assert js("calls.filter(c=>c.action==='config').length") == 2
    for section in ('show', 'voice', 'script'):
        entry.tap()
        last('refresh')
        emit(**PLAYING)
        find(f'#universalShared [data-value={section}]').tap()
        last('close')
        assert find('.boothPage').get_attribute('data-panel') == section
    find('#nav [data-page=settings]').tap()
    find('#prefFind').fill('dj universal')
    category = find('#set-station')
    assert entry.is_hidden() and category.is_visible()
    find('#prefFind').press('Enter')
    assert category.evaluate('b => b === document.activeElement')
    category.press('Space')
    assert find('#prefGroups .prefRow:visible').count() == 1
    entry.tap()
    last('refresh')
    emit(**PLAYING)
    op('stop').tap()
    last('stop')
    emit(access=True, active=False, devices=choices)
    op('start').nth(3).tap()
    last('start', id="second")
    emit(**dict(PLAYING, name="Reproductor B"))
    emit(access=False, active=False, message='Acceso retirado')
    assert op('permission').is_visible() and op('stop').count() == 0
    assert "Acceso retirado" in find('#sheet').inner_text()
    assert "Reproductor B" not in entry.inner_text()
    # Arrastrar el encabezado cierra la hoja igual que en los otros menús.
    head = find('.sheethead').bounding_box()
    page.mouse.move(head['x'] + 70, head['y'] + 22)
    page.mouse.down()
    page.mouse.move(head['x'] + 75, head['y'] + 164, steps=6)
    page.mouse.up()
    last('close')
    assert find('#overlay').is_hidden()
    find('#nav [data-page=mic]').tap()
    find('.djTabs [data-value=show]').tap()
    assert find('.cueDesk').is_visible()
    entry.tap()
    for w, h in [(280, 670), (320, 568), (560, 320), (844, 390), (740, 740), (1120, 850)]:
        page.set_viewport_size(dict(width=w, height=h))
        page.wait_for_function("w => innerWidth===w", arg=w)
        for theme in ['light', 'dark']:
            for skin in SKINS:
                js("opts => receive('options', opts)", dict(skinId=skin, theme=theme))
                for data in [dict(access=False), dict(access=True, devices=choices),
                             dict(PLAYING, phase='mixing', title='X' * 90, nextTitle='Y' * 90,
                                  timing='Z' * 95, canRequest=False, canSkip=True)]:
                    emit(**data)
                    bad = js("""() => [...document.querySelectorAll(
                      '#main [data-a=universal],#sheet,#universalPanel,#universalPanel button,#universalTrack,#universalTiming,#universalCues')]
                      .filter(el=>el.clientWidth && (el.scrollWidth>el.clientWidth+2 ||
                        (el.tagName==='BUTTON' && (el.offsetHeight<44||el.scrollHeight>el.clientHeight+2))))
                      .map(el=>[el.id||el.textContent,el.clientWidth,el.scrollWidth,el.clientHeight])""")
                    assert not bad, (w, theme, skin, bad)
                # El contraste del botón central debe sobrevivir a cada skin.
                contrast = op("toggle").evaluate("""button => {
                    const luminance = rgb => rgb.match(/[0-9.]+/g).slice(0,3).reduce((y,n,i) => {
                        const v=n/255;
                        return y+[.2126,.7152,.0722][i]*(v<=.04045?v/12.92:((v+.055)/1.055)**2.4);
                    },0);
                    const fg=luminance(getComputedStyle(button.querySelector("svg")).color);
                    const style=getComputedStyle(button);
                    const colors=style.backgroundImage.match(/rgb[(][^)]+[)]/g)||[style.backgroundColor];
                    return Math.min(...colors.map(luminance).map(bg=>(Math.max(fg,bg)+.05)/(Math.min(fg,bg)+.05)));
                }""")
                assert contrast >= 3, (skin, theme, contrast)
    assert not errors, errors
    assert js("calls.filter(c=>c.op==='start').length") == 2
    page.close()
    print("OK DJ universal · permiso, dos sesiones, mezcla, marcas vocales, controles, cierre por gesto, 10 diseños en 6 tamaños y 2 temas")


if __name__ == "__main__":
    with sync_playwright() as driver:
        browser = driver.chromium.launch(executable_path=os.getenv("CHROMIUM_BIN"), args=['--no-sandbox'])
        try:
            check(browser)
        finally:
            browser.close()
