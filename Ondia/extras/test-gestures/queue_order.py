"""Reordenación accesible en la WebView. Ejecutar con CHROMIUM_BIN y Playwright."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright
from gestures import ASSETS, songs, shots


def run(browser, skin, reduced=False, absent=False):
    page = browser.new_page(viewport=dict(width=390, height=800), has_touch=True, is_mobile=True,
                            reduced_motion='reduce' if reduced else 'no-preference')
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.set_default_timeout(3000)
    if absent:
        page.route('**/queue-motion.js', lambda route: route.abort())
    page.goto((ASSETS / 'index.html').as_uri())
    page.evaluate("()=>{window.calls=[];window.Ondia={send(s){calls.push(JSON.parse(s))}}}")
    assert page.evaluate('!!window.QueueMotion') != absent

    def send(name, data):
        page.evaluate('([n,d])=>window.receive(n,d)', [name, data])

    def queue(ids, playing):
        return dict(ids=ids, index=playing, shuffle=False, repeat=1)

    def state(ids, playing):
        return dict(id=ids[playing], index=playing, playing=True, duration=60000, position=5000)

    def open_queue(ids, playing):
        send('queue', queue(ids, playing))
        send('state', state(ids, playing))
        page.evaluate('()=>{qstart=Math.max(0,state.index-1);qlimit=45;showQueue()}')

    def arrow(i, to):
        return page.locator(f'#sheet [data-a=move][data-i="{i}"][data-to="{to}"]')

    def activate(i, to, ident):
        b = arrow(i, to)
        b.focus()
        page.keyboard.press('Enter')
        assert page.evaluate('window.calls.at(-1)') == dict(action='move', index=i, to=to, id=ident)

    send('tracks', songs)
    send('boot', dict(options=dict(skinId=skin, theme='light', swipe=True), voices=[]))
    ids = ['d1', 'd2', 'd1', 'd3']
    open_queue(ids, 1)
    assert 'La luz del patio' in arrow(2, 1).get_attribute('aria-label')
    page.evaluate("window.live=document.getElementById('queueStatus')")
    activate(2, 1, 'd1')
    # Dos pulsaciones antes de la confirmación no deben mover otra canción.
    page.keyboard.press('Enter')
    assert page.evaluate("calls.filter(c=>c.action==='move').length") == 1
    assert page.evaluate('live.textContent') == ''
    ids = ['d1', 'd1', 'd2', 'd3']
    result = page.evaluate("""([q,s])=>{
        receive('queue',q);
        const row=document.activeElement, panel=document.querySelector('#sheet');
        const moving=panel.querySelectorAll('.lineup .track');
        const animation=[...moving].some(n=>n.getAnimations().length>0);
        receive('state',s);
        return [row===document.activeElement, row.dataset.i, row.dataset.to, live.isConnected,
                live.textContent,panel.querySelector('[aria-current=true]').dataset.i,animation];
    }""", [queue(ids, 2), state(ids, 2)])
    assert result[:6] == [True, '1', '0', True, 'La luz del patio, posición 2 de 4', '2'], result
    assert result[6] == (not reduced and not absent), result
    if shots and not reduced and not absent:
        page.wait_for_timeout(200)
        page.screenshot(path=Path(shots) / f'{skin}-queue.png')
    activate(1, 0, 'd1')
    send('queue', queue(ids, 2))
    assert page.evaluate('document.activeElement.dataset.a') == 'jump'
    assert page.evaluate('document.activeElement.dataset.i') == '0'
    assert page.evaluate('live.textContent') == 'La luz del patio, posición 1 de 4'
    # Una cola distinta nunca confirma una edición antigua.
    activate(0, 1, 'd1')
    send('queue', queue(['d3', 'd2', 'd1', 'd1'], 1))
    assert page.evaluate('live.textContent') == 'La luz del patio, posición 1 de 4'
    assert page.evaluate("document.querySelector('#sheet .lineup').getAnimations({subtree:true}).length") == 0
    page.evaluate('hide()')
    # El desplazamiento no salta al principio y las dos fronteras de página son cruzables.
    ids = ['d1', 'd2', 'd3'] * 25
    open_queue(ids, 5)
    activate(4, 3, 'd2')
    ids[3], ids[4] = ids[4], ids[3]
    send('queue', queue(ids, 5))
    assert page.evaluate('document.activeElement.dataset.i') == '3'
    activate(48, 49, 'd1')
    ids[48], ids[49] = ids[49], ids[48]
    send('queue', queue(ids, 5))
    assert page.evaluate('document.activeElement.dataset.i') == '49'
    assert page.evaluate("""()=>{const p=document.querySelector('#sheet'), b=document.activeElement.getBoundingClientRect();
        return p.scrollTop>0 && b.bottom<=p.getBoundingClientRect().bottom+1 && b.top>=p.querySelector('.sheethead').getBoundingClientRect().bottom}""")
    activate(49, 50, 'd1')
    page.evaluate('hide()')
    ids[49], ids[50] = ids[50], ids[49]
    send('queue', queue(ids, 5))
    assert page.locator('#overlay').is_hidden()
    if skin == 'classic':
        # La portada ya se desplaza bajo el dedo. Al recibir la cola nueva
        # solo cambia la posición accesible, sin volver a animar las filas.
        open_queue(['d1', 'd2', 'd3'], 1)
        handle = page.locator('#sheet .lineup [data-i="0"] .cover').bounding_box()
        x, y = handle['x']+16, handle['y']+18
        page.mouse.move(x, y)
        page.mouse.down()
        page.mouse.move(x, y+129, steps=4)
        page.mouse.up()
        assert page.evaluate('calls.at(-1)') == dict(action='move', index=0, to=2, id='d1')
        send('queue', queue(['d2', 'd3', 'd1'], 0))
        assert page.locator('#queueStatus').text_content() == 'La luz del patio, posición 3 de 3'
        assert page.evaluate("document.querySelector('#sheet .lineup').getAnimations({subtree:true}).length") == 0
    assert not errors, errors
    page.close()
    print('OK · cola', skin, 'reducción', reduced, 'sin biblioteca', absent)


if __name__ == '__main__':
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'), args=['--no-sandbox'])
        try:
            for skin in ('classic', 'surco', 'cinta', 'brisa', 'prisma', 'linde', 'pulso',
                         'cyber', 'pixel', 'winamp', 'ipod'):
                run(browser, skin)
            run(browser, 'classic', reduced=True)
            run(browser, 'surco', absent=True)
        finally:
            browser.close()
