"""Deslizar para cerrar hojas de Ondia. Touch real de Chromium, puente Android simulado."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / 'app/src/main/assets'
SONGS = json.loads((ASSETS / 'demo/tracks.json').read_text())
SONGS.extend(dict(SONGS[1], id=f'c{i}', title=f'En la carretera {i}') for i in range(32))
SKINS = 'classic surco prisma cinta pulso cyber brisa pixel linde'.split()
HEAD = '#sheet .sheethead h2'
SHOTS = os.getenv('SHOTS_DIR')


def run(browser, size=(390, 844), reduced=False, full=False):
    page = browser.new_page(viewport=dict(width=size[0], height=size[1]), is_mobile=True,
                            has_touch=True, reduced_motion='reduce' if reduced else 'no-preference')
    page.set_default_timeout(2200)
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.goto((ASSETS / 'index.html').as_uri())
    js, find = page.evaluate, page.locator
    js('window.calls=[]; window.Ondia={send:s=>calls.push(JSON.parse(s))}')
    cdp = page.context.new_cdp_session(page)

    def send(name, data):
        js('([name,data])=>window.receive(name,data)', [name, data])

    def finger(event, x=0, y=0):
        coords = [] if event in ('End', 'Cancel') else [dict(x=x, y=y)]
        cdp.send('Input.dispatchTouchEvent', dict(type='touch' + event, touchPoints=coords))

    def center(selector):
        box = find(selector).first.bounding_box()
        assert box, selector
        return box['x'] + box['width'] / 2, box['y'] + box['height'] / 2

    def pull(selector=HEAD, distance=140, dx=0, steps=6, held=None, cancel=False):
        x, y = center(selector)
        finger('Start', x, y)
        for i in range(1, steps + 1):
            finger('Move', x + i * dx / steps, y + i * distance / steps)
        if held:
            held(x, y)
        finger('Cancel' if cancel else 'End')

    def check(opened=False, box='#sheet'):
        # La operación se completa al terminar el rebote o la salida.
        find(".gSheetDrag").wait_for(state="detached")
        assert find(box).is_visible() == opened, (box, opened, js('sheet'), errors)
        assert find(box).evaluate('b=>!b.style.transform && !b.parentNode.style.backgroundColor')
        assert not errors, errors

    def following(x, y):
        find(".gSheetDrag").wait_for(state="attached")
        travel = center(HEAD)[1] - y
        assert abs(travel - (0 if reduced else 140)) < 3, (travel, reduced)
        if SHOTS:
            page.screenshot(path=Path(SHOTS) / f'{skin}-{size[0]}.png')

    send('tracks', SONGS)
    send('boot', dict(options=dict(skinId='classic', swipe=True), voices=[]))
    send('queue', dict(index=1, ids=[s['id'] for s in SONGS], repeat=1, shuffle=False))
    send('state', dict(index=1, id=SONGS[1]['id'], duration=SONGS[1]['duration'],
                       playing=True, position=14200))
    page.wait_for_timeout(170)

    for i, skin in enumerate(SKINS if full else ['linde']):
        send('options', dict(skinId=skin, theme='dark' if i % 2 else 'light', swipe=True))
        find('.radio [data-a=timer]').tap()
        assert js('document.documentElement.dataset.skin') == skin
        count = js('calls.length')
        pull(held=following)
        check()
        assert js('calls.length') == count
    print('OK', size, 'movimiento reducido' if reduced else 'animación', flush=True)
    if not full:
        page.close()
        return

    # Un tirón corto y lento, un retroceso, un arrastre lateral y un gesto
    # cancelado por Android dejan el temporizador exactamente como estaba.
    js('timer()')
    pull(distance=38, held=lambda x, y: page.wait_for_timeout(140))
    check(True)
    pull(held=lambda x, y: finger('Move', x, y + 4))
    check(True)
    pull(distance=21, dx=99)
    check(True)
    pull(cancel=True)
    check(True)
    x, y = center(HEAD)
    finger('Start', x, y)
    finger('Move', x, y + 88)
    cdp.send('Input.dispatchTouchEvent', dict(type='touchStart', touchPoints=[
        dict(x=x, y=y + 88, id=0), dict(x=x + 45, y=y + 140, id=1)]))
    finger('End')
    check(True)
    pull(distance=49, steps=2)
    check()
    js('timer()')
    pull('#sheet [data-a=sleep][data-i="15"]')
    check()
    assert js('calls.length') == count
    js('timer()')
    find('#sheet [data-a=sleep][data-i="15"]').tap()
    check()
    assert js("calls.at(-1)") == dict(action='timer', minutes=15)
    js('timer()')
    x, y = center(HEAD)
    page.mouse.move(x, y)
    page.mouse.down()
    page.mouse.move(x + 4, y + 145, steps=7)
    page.mouse.up()
    check()
    print('OK cancelación, velocidad, dirección, pulsación, dos dedos y ratón', flush=True)

    # En la cola la portada reordena. La lista se desplaza libremente; la
    # cabecera permite salir aunque la posición no sea el principio.
    js('showQueue()')
    pull('#sheet [data-a=jump][data-i="0"] .cover', distance=127)
    assert js("calls.at(-1).action") == 'move'
    check(True)
    pull('#sheet [data-a=jump][data-i="5"] b', distance=-248)
    assert find("#sheet").evaluate("e=>e.scrollTop") > 60
    js("document.querySelector('#sheet').scrollTop=78")
    pull('#sheet [data-a=jump][data-i="4"] b')
    check(True)
    page.wait_for_timeout(280)
    js("document.querySelector('#sheet').scrollTop=380")
    page.wait_for_timeout(90)
    pull()
    check()
    print('OK desplazamiento y reordenación de la cola', flush=True)

    # Un control con valor, un texto seleccionado o un scroll anidado no
    # deben iniciar el cierre, aunque se encuentren en el extremo superior.
    js("""modal('controls','Controles',`
        <input type=range id=vol style="width:250px">
        <textarea id=note>Acerca de la sesión</textarea>
        <select id=source><option>Teléfono</option></select>
        <p id=copy style="user-select:text">Texto seleccionable</p>
        <div id=sub style="height:106px;overflow:auto"><p style="height:320px">Lista</p></div>
        <div style="height:500px"></div>`)""")
    for selector in ('#vol', '#note', '#source', '#sub'):
        pull(selector)
        check(True)
    pull('#vol', distance=5, dx=78)
    assert int(find('#vol').input_value()) > 60
    js("document.activeElement.blur(); getSelection().selectAllChildren(document.querySelector('#copy'))")
    assert js('!getSelection().isCollapsed')
    pull('#copy')
    check(True)
    js('getSelection().removeAllRanges()')
    pull()
    check()
    print('OK controles, selección y lista secundaria', flush=True)

    # Sustitución durante el arrastre y durante la salida, incluso si se
    # reutiliza el mismo nodo y el mismo identificador de menú.
    js('timer()')
    pull(held=lambda x, y: js('showQueue()'))
    check(True)
    assert js("sheet==='queue'")
    pull()
    js('showQueue()')
    page.wait_for_timeout(255)
    check(True)
    pull()
    js("changePage('settings'); timer()")
    page.wait_for_timeout(255)
    check(True)
    assert js("sheet==='timer'")
    pull()
    check()
    print('OK sustitución de hoja y navegación', flush=True)

    js("changePage('radio')")
    find('#routeButton').tap()
    assert js("calls.at(-1).action==='castScan'")
    # Actualizar receptores no sustituye la hoja ni interrumpe el gesto.
    pull(held=lambda x, y: send('cast', dict(status='scanning', devices=[
        dict(id='c1', name='Salón')])))
    check()
    assert js("calls.filter(c=>c.action==='castStopScan').length===1")
    assert not js("document.querySelector('#shell').inert")
    js('connectionPanel()')
    send('storage', dict(streams=98765, total=98765, streamCount=1))
    find('.clearStreams').tap()
    assert js("sheet==='clearStreams'")
    pull()
    check()
    assert not js("calls.some(c=>c.action==='clearStreams')")
    js('LyricView.open()')
    send('lyrics', dict(id=SONGS[1]['id'], text='[00:01.00]La luna en el retrovisor'))
    find('[data-ly=options]').tap()
    pull('#ly-heading')
    check(False, '.ly-pop')
    assert find('#lyricView').is_visible()
    assert not js("document.querySelector('.ly-frame').inert")
    print('OK Cast, confirmación de borrado y opciones de letra', flush=True)
    page.close()


if __name__ == '__main__':
    if SHOTS:
        Path(SHOTS).mkdir(exist_ok=True, parents=True)
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=os.getenv('CHROMIUM_BIN'), args=['--no-sandbox'])
        try:
            run(browser, full=True)
            run(browser, (320, 568), reduced=True)
            run(browser, (740, 360))
        finally:
            browser.close()
