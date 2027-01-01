"""Pruebas táctiles de la WebView con el puente nativo simulado.
Ejecutar con python3 extras/test-gestures/gestures.py tras instalar playwright y chromium.
Se pueden indicar CHROMIUM_BIN y un directorio para capturas con SHOTS_DIR.
"""
import json, os
from pathlib import Path
from playwright.sync_api import expect, sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / 'app/src/main/assets'
songs = json.loads((ASSETS/'demo/tracks.json').read_text())
songs += [dict(id=f'z{idx}',title='El último baile de la estación de los veranos largos',
               artist='Mar y sol', src='local', art=False, duration=222000, album='Reloj')
          for idx in range(21)]
shots = os.environ.get('SHOTS_DIR')
if shots:
    Path(shots).mkdir(exist_ok=True, parents=True)


def run(browser, skin, size, theme, reduced=False):
    page = browser.new_page(viewport=dict(width=size[0],height=size[1]), has_touch=True, is_mobile=True,
                            reduced_motion='reduce' if reduced else 'no-preference')
    errors = []
    page.set_default_timeout(2500)
    page.on('pageerror', lambda e:errors.append(str(e)))
    page.goto((ASSETS/'index.html').as_uri())
    page.evaluate("() => {window.calls=[];window.Ondia={send(s){calls.push(JSON.parse(s))}}}")
    def send(event, data):
        page.evaluate("([name,data])=>window.receive(name,data)",[event,data])
    def calls():
        return page.evaluate('window.calls')
    def geometry(selector):
        b=page.locator(selector).first.bounding_box()
        return b['x']+b['width']/2,b['y']+b['height']/2
    def visible(selector):
        return page.locator(selector).first.is_visible()
    def snap(name):
        if shots:page.screenshot(path=Path(shots)/f'{skin}_{size[0]}_{theme}_{name}.png')
    def check():
        bad=page.evaluate("""()=>['#main','#mini','#nav','#sheet'].filter(s=>{
            const e=document.querySelector(s);
            return e&&e.clientWidth>0&&e.scrollWidth>e.clientWidth+1;
        })""")
        assert not bad,(skin,size,theme,bad)
        assert not errors,errors
    options = dict(skinId=skin,theme=theme,swipe=True,jumpSeconds=10,beatMix=True)
    send('tracks',songs)
    send('boot',dict(options=options,voices=[]))
    queue=dict(index=1,ids=[s['id'] for s in songs],repeat=1,shuffle=True)
    send('queue',queue)
    def state(i):
        return dict(index=i,id=songs[i]['id'],duration=songs[i]['duration'],position=14200,
                    playing=True,bpm=108,nextBpm=122,sessionMood='Subida de energía')
    send('state',state(1))
    page.wait_for_timeout(140)
    cdp=page.context.new_cdp_session(page)
    def finger(t,x=0,y=0):
        coords=[] if t in ('End','Cancel') else [dict(x=x,y=y)]
        cdp.send('Input.dispatchTouchEvent',dict(type='touch'+t,touchPoints=coords))
    def swipe(sel,dx,dy,hook=None,cancel=False,pause=0):
        x,y=geometry(sel)
        finger('Start',x,y)
        for j in range(1,7):finger('Move',x+j*dx/6,y+j*dy/6)
        if hook:hook()
        if pause:page.wait_for_timeout(pause)
        finger('Cancel' if cancel else 'End')
        page.wait_for_timeout(80)
    snap('start');check()
    def preview(title,artist):
        assert visible('.gCover')
        label=page.locator('.gSong').text_content()
        assert title in label and artist in label,label
        assert not calls(),calls()
        snap('peek')
    dx=-min(128,size[0]*.32)
    swipe('.hero',dx,3,lambda:preview(songs[2]['title'],songs[2]['artist']),cancel=True)
    assert not calls()
    page.wait_for_timeout(220)
    check()
    swipe('.hero',17,2,pause=120)
    assert not calls()
    swipe('.hero',-dx,2,lambda:preview(songs[0]['title'],songs[0]['artist']))
    assert calls()==[dict(action='jump',index=0,id='d1')],calls()
    send('state',state(0))
    swipe('.hero',dx,7)
    assert calls()[-1]==dict(action='jump',index=1,id='d2'),calls()
    send('state',state(1))
    # Minimizar devuelve la pantalla anterior, nunca envía órdenes al motor.
    count=len(calls())
    mini='#mini .miniContent>.row'
    def ready():
        # Deja terminar la secuencia táctil de Chromium antes del próximo toque.
        if reduced:page.wait_for_timeout(220)
        page.locator("html[data-deck-touch]").wait_for(state="detached")
        assert not visible('.gPull,.gLift,.gFlight')
    def pulling():
        assert page.evaluate("document.documentElement.dataset.deckTouch")== 'fold'
        assert visible('.hero') and not visible('#mini')
        assert visible('.gPull')!=reduced
        snap('pull')
    swipe('.hero',5,97,pulling,cancel=True)
    ready()
    assert visible('.hero') and not visible('#mini')
    swipe('.hero',3,19,pause=120)
    ready()
    assert visible('.hero')
    swipe('.hero',5,97)
    ready();snap('fold');check()
    assert visible(mini) and not visible('.radio')
    assert page.locator('#nav button.active').get_attribute('data-page')=='library'
    assert songs[1]['title'] in page.locator(mini).text_content()
    assert visible('#mini [data-a=toggle]') and visible('#miniprogress')
    y=page.locator('#main').evaluate('n=>n.scrollTop=390')
    swipe(mini,3,-76,cancel=True)
    ready()
    assert visible(mini)
    swipe(mini,3,-76)
    ready()
    assert visible('.hero') and not visible('#mini')
    page.locator('.gFold').tap()
    ready()
    assert visible(mini) and not visible('.hero')
    assert page.locator('#main').evaluate('n=>n.scrollTop')==y
    page.locator(mini).tap()
    ready()
    assert visible('.hero') and not visible('#mini')
    assert len(calls())==count
    # En Surco el doble toque de favorito corresponde al eje de la etiqueta.
    # Calcular las coordenadas una vez para enviar los dos toques seguidos.
    x,y=geometry('.spindle' if skin=='surco' else '.hero')
    for _ in range(2):page.touchscreen.tap(x,y)
    assert calls()[-1]['action']=='shelves' and calls()[-1]['value']['fav']==['d2'],calls()
    x,y=geometry('.hero')
    edge=x+page.locator('.hero').bounding_box()['width']*.32
    for _ in range(2):page.touchscreen.tap(edge,y)
    assert calls()[-1]==dict(action='skipTime',seconds=10)
    page.locator('header [data-a=queue]').tap()
    drag_from='#sheet [data-a=jump][data-i="0"] .cover'
    swipe(drag_from,1,127,lambda:snap('drag'))
    assert calls()[-1]==dict(action='move',index=0,to=2,id='d1'),calls()
    assert visible('#sheet')
    swipe('#sheet .sheethead h2',3,137)
    page.locator('#sheet').wait_for(state='hidden',timeout=600)
    assert not visible('#sheet')
    page.wait_for_timeout(340)
    page.locator('#nav [data-page=library]').tap()
    snap('library'); check()
    swipe('.miniContent>.row',-96,3)
    assert calls()[-1]==dict(action='jump',index=2,id='d3'),calls()
    assert visible('#mini')
    send('state',state(2))
    swipe('.miniContent>.row',3,-73)
    assert visible('.hero')
    send('options',{**options,'swipe':False})
    count=len(calls())
    swipe('.hero',dx,2)
    assert len(calls())==count
    send('options',options)
    swipe('.hero',dx,2,lambda:send('queue',dict(queue,ids=list(reversed(queue['ids'])))))
    assert len(calls())==count
    page.wait_for_timeout(300)
    if skin=='classic' and size==(390,844):
        # El rodillo cede la portada al dedo y se reanuda en la nueva vista.
        send('queue',queue)
        send('mixFrame',dict(mixing=True,mixFrom='d3',mixTo='z0',mixIndex=3,mixProgress=.54))
        page.locator('.hero>.wheelPort').wait_for()
        def mixing_drag():
            assert not visible('.wheelPort')
            assert visible('.gPull')
        swipe('.hero',4,97,mixing_drag)
        ready()
        page.locator('#mini .wheelThumb').wait_for()
        page.locator(mini).tap()
        ready()
        page.locator('.hero>.wheelPort').wait_for()
        send('mixFrame',dict(mixing=False))
        assert not visible('.wheelPort')
        # Origen diferente con búsqueda, cancelación al reconstruir la vista.
        page.locator('#nav [data-page=settings]').tap()
        page.locator('#prefFind').fill('volumen')
        page.locator(mini).tap()
        ready()
        swipe('.hero',4,95)
        ready()
        assert page.locator('#prefFind').input_value()=='volumen'
        page.locator(mini).tap()
        ready()
        swipe('.hero',4,95,lambda:send('state',state(3)))
        ready()
        assert visible('.hero') and not visible('#mini')
        assert not page.locator('#shell').evaluate('n=>n.hasAttribute("data-return")')
        # Cambio de sentido, reflujo de un título largo y cancelación.
        send('queue',queue)
        send('state',state(1))
        x,y=geometry('.hero')
        finger('Start',x,y)
        finger('Move',x-116,y)
        expect(page.locator('.gSong')).to_contain_text('Sal en el aire',timeout=800)
        finger('Move',x+121,y)
        # Chromium puede entregar el cambio de sentido en el siguiente cuadro.
        expect(page.locator('.gSong')).to_contain_text('La luz del patio',timeout=800)
        page.evaluate('fitTitle()')
        assert 'La luz del patio' in page.locator('.gSong').text_content()
        assert page.locator('.gSong h1').evaluate('n=>getComputedStyle(n).opacity')=='1'
        finger('Cancel')
        page.wait_for_timeout(200)
        assert len(calls())==count
        # Al arrastrar el progreso se ve el instante y se conserva el envío nativo.
        page.evaluate('''()=>{
          const seek=document.getElementById("seek");
          seek.value=21200;seek.dispatchEvent(new Event('input',{bubbles:true}))
        }''')
        assert page.locator('.gSeekTime').text_content()=='0:21'
        page.evaluate('''()=>document.getElementById("seek").dispatchEvent(new Event('change',{bubbles:true}))''')
        assert calls()[-1]==dict(action='seek',ms=21200)
        # En un viaje la misma canción puede ocupar varios índices.
        # La cola permanece protegida y solo se admite saltar de pista.
        send('queue',dict(index=1,ids=['d1','d2','d1'],repeat=0,shuffle=False))
        send('state',state(1))
        send('trips',dict(items=[dict(id='tour',name='Sesión')],active='tour'))
        swipe('.hero',dx,2)
        assert calls()[-1]==dict(action='jump',index=2,id='d1')
        send('state',dict(state(0),index=2))
        page.locator('.gFold').focus()
        page.keyboard.press('Enter')
        ready()
        assert visible(mini) and not visible('.hero')
        assert songs[0]['title'] in page.locator(mini).text_content()
        page.locator(mini).tap()
        ready()
        page.locator('header [data-a=queue]').tap()
        assert not page.locator('#sheet').evaluate("n=>n.classList.contains('gQueue')")
        assert not visible('#sheet [data-a=move]')
    check();page.close()
    print('OK',skin,size,theme,reduced)


if __name__=='__main__':
    with sync_playwright() as p:
        browser=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'),args=['--no-sandbox'])
        try:
            for style in ('classic','surco','prisma','cinta','cyber','brisa','pixel','linde','pulso'):
                run(browser,style,(390,844),'dark')
            run(browser,'classic',(320,568),'light')
            run(browser,'classic',(360,740),'dark',True)
            run(browser,'classic',(844,390),'light')
        finally:
            browser.close()
