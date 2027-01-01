"""Copias cifradas con un puente Android simulado. Requiere Playwright."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
SKINS = "classic surco pulso prisma cinta cyber brisa pixel linde winamp".split()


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

    js("changePage('settings')")
    card = find('#prefGroups [data-a=backup]')
    sheet = find('#sheet[data-dialog=backup]')
    category = find('#set-library')
    assert find('.prefCategory[aria-expanded=false]').count() == 5
    assert find('#prefGroups .prefRow:visible').count() == 0
    for term, action in [('contraseña', 'backupExport'), ('restaurar', 'backupImport')]:
        find('#prefFind').fill(term)
        if term == 'contraseña':
            assert card.is_hidden() and category.is_visible()
            assert category.locator('.prefCount').text_content() == '1 ajuste'
            category.tap()
        assert category.get_attribute('aria-expanded') == 'true'
        card.tap()
        assert sheet.is_visible() and '.ondia' in sheet.inner_text()
        assert sheet.get_attribute('aria-label') == "Copia de seguridad"
        assert not sheet.locator('input, textarea').count()
        js("calls.length=0")
        sheet.locator('[data-a=' + action + ']').tap()
        assert not sheet.is_visible()
        assert js("calls.filter(c=>c.action.startsWith('backup'))") == [dict(action=action)]

    find('#prefFind').fill('')
    card.tap()
    for w, h in [(280, 670), (320, 568), (560, 320), (844, 390), (740, 740), (1120, 850)]:
        page.set_viewport_size(dict(width=w, height=h))
        page.wait_for_function("w => innerWidth===w", arg=w)
        for theme in ['light', 'dark']:
            for skin in SKINS:
                js("opts => receive('options', opts)", dict(skinId=skin, theme=theme))
                assert sheet.is_visible()
                assert sheet.locator('[data-a^=backup]').count() == 2
                bad = js("""() => [...document.querySelectorAll('#sheet,#sheet p,#sheet [data-a^=backup]')]
                     .filter(el=>el.clientWidth && (el.scrollWidth>el.clientWidth+2 ||
                        (el.tagName==='BUTTON' && (el.clientHeight<43||el.scrollHeight>el.clientHeight+2))))
                     .map(el=>[el.id||el.textContent,el.clientWidth,el.scrollWidth,el.clientHeight])""")
                assert not bad, (w, theme, skin, bad)
    js("calls.length=0")
    sheet.locator('[data-a=close]').tap()
    assert not sheet.is_visible()
    assert not js("calls.some(c=>c.action.startsWith('backup'))")
    js("receive('trips',{active:'viaje',items:[]}); changePage('settings')")
    assert card.is_hidden()
    category.tap()
    card.tap()
    assert sheet.locator('[data-a=backupExport]').is_enabled()
    assert sheet.locator('[data-a=backupImport]').is_disabled()
    assert 'Sal de la sesión' in sheet.inner_text()
    assert not errors, errors
    page.close()
    print("OK Copias · búsqueda, acciones nativas, 10 diseños en 6 tamaños y 2 temas")


if __name__ == "__main__":
    with sync_playwright() as driver:
        browser = driver.chromium.launch(executable_path=os.getenv("CHROMIUM_BIN"), args=['--no-sandbox'])
        try:
            check(browser)
        finally:
            browser.close()
