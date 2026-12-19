"""WebView simulada. Ejecutar con Python 3, Playwright y Chromium."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / 'app/src/main/assets'
LONG = 'El último baile de la estación de los veranos largos — En directo (versión extendida)'
SONGS = [dict(id=f'z{i}', title='Sol' if i == 1 else LONG, artist='Mar', src='local',
              art=False, duration=234000, album='Reloj') for i in range(90)]


def check(page, selector):
    page.wait_for_function("""s => document.querySelector(s)?.querySelector('.songRun')
        ?.getAnimations().length === 1""", arg=selector)
    result = page.locator(selector).first.evaluate("""el=>{
        const span=el.querySelector('.songRun'), anim=span.getAnimations()[0];
        const {duration,delay}=anim.effect.getTiming();
        anim.pause();
        anim.currentTime=delay+600;
        const start=span.getBoundingClientRect().left-el.getBoundingClientRect().left;
        anim.currentTime=delay+duration-600;
        const end=span.getBoundingClientRect().right-el.getBoundingClientRect().right;
        anim.play();
        return [el.textContent,start,end];
    }""")
    assert result[0] == LONG and max(map(abs, result[1:])) < 2, (selector, result)


def run(browser):
    page = browser.new_page(viewport=dict(width=393, height=830), is_mobile=True, has_touch=True)
    page.set_default_timeout(2800)
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.goto((ASSETS/'index.html').as_uri())
    page.evaluate('window.Ondia={send(){}}')

    def send(name, data):
        page.evaluate('([name,data])=>window.receive(name,data)', [name, data])

    send('tracks', SONGS)
    send('boot', dict(options={}, voices=[]))
    send('queue', dict(index=0, ids=[s['id'] for s in SONGS], repeat=1, shuffle=False))
    send('state', dict(index=0, id='z0', duration=234000, position=14000, playing=True))
    for skin in ('classic', 'surco', 'pulso', 'cinta','cyber','brisa','pixel','linde', 'prisma'):
        send('options', dict(skinId=skin, theme='dark'))
        page.wait_for_selector(f'html[data-skin="{skin}"]')
        check(page, '.radio h1')
        assert not page.locator('.radio .artist .songRun').count()
    page.evaluate("document.documentElement.setAttribute('data-deck-touch','')")
    page.wait_for_function("()=>!document.querySelector('.radio h1 .songRun').getAnimations().length")
    page.evaluate("document.documentElement.removeAttribute('data-deck-touch')")
    check(page, '.radio h1')
    page.evaluate("""() => MixWheel.accept({mixing:true, mixIndex:2, mixFrom:'z0',
                      mixTo:'z2', mixProgress:.5, mixRunning:false})""")
    page.wait_for_selector('.radio .wheelLabel .wheelIn')
    page.wait_for_function("()=>!document.querySelector('.radio h1 .songRun').getAnimations().length")
    assert not page.locator('.wheelFace .songRun').count()
    page.evaluate("MixWheel.accept(null)")
    check(page, '.radio h1')
    page.locator('header [data-a=queue]').tap()
    check(page, '#sheet .track b')
    assert not page.locator('#sheet [data-i="1"] .songRun').count()
    page.keyboard.press('Escape')
    if page.locator('#sheet').is_visible():
        page.locator('#sheet .sheethead button').first.tap()
    page.locator('#nav [data-page=library]').tap()
    check(page, '#mini b')
    check(page, '#results .track b')
    assert 0 < page.locator('#results .songViewport').count() < 20
    page.locator('#results .track').last.scroll_into_view_if_needed()
    check(page, '#results .track:last-of-type b')
    page.wait_for_function("()=>!document.querySelector('#results .track b').classList.contains('songViewport')")
    page.locator('#search').fill('estación')
    check(page, '#results .track b')
    page.emulate_media(reduced_motion='reduce')
    page.wait_for_function("()=>!document.querySelector('#mini .songRun').getAnimations().length")
    assert page.locator('#results .track b').first.evaluate("""el=>{
        el.scrollLeft=el.scrollWidth;
        return el.scrollLeft>0;
    }""")
    assert not errors, errors
    page.close()


with sync_playwright() as engine:
    chromium = engine.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'))
    run(chromium)
    chromium.close()
    print('Android · títulos y extremos, nueve diseños, reducción de movimiento, cola, búsqueda y mini')
