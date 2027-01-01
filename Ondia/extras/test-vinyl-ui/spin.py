"""Integración táctil sobre la interfaz real y un puente de prueba. Chromium + Playwright."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import os, math, json

assets=Path(__file__).resolve().parents[2]/'app/src/main/assets'
tracks=json.loads((assets/'demo/tracks.json').read_bytes())
with sync_playwright() as tool:
    browser=tool.chromium.launch(executable_path=os.getenv('CHROMIUM_BIN') or None, args=['--no-sandbox','--disable-gpu'])
    p=browser.new_page(viewport=dict(width=390,height=830),is_mobile=True,has_touch=True)
    errors=[]
    p.on('pageerror',lambda e:errors.append(str(e)))
    p.goto((assets/'index.html').as_uri())
    p.evaluate('''tracks=>{
      window.calls=[];window.Ondia={send:x=>calls.push(JSON.parse(x))};
      receive('tracks',tracks);receive('boot',{options:{skinId:'surco',swipe:true,beatMix:true},voices:[]});
      receive('queue',{index:0,ids:['d1','d3','d2'],shuffle:true,blocks:{},repeat:1});
      window.playing={playing:true,index:0,id:'d1',duration:60000,position:26200};
      receive('state',playing)
    }''',tracks)
    cdp=p.context.new_cdp_session(p)
    def calls():return p.evaluate("calls.filter(c=>c.action==='vinyl')")
    def touch(event,angle=0):
        # La vuelta completa debe caber en la parte visible del disco.
        r=box['width']*.30
        coords=[] if event in ['End','Cancel'] else [dict(x=box['x']+box['width']/2+math.cos(angle)*r,y=box['y']+box['height']/2+math.sin(angle)*r)]
        cdp.send('Input.dispatchTouchEvent',dict(type='touch'+event,touchPoints=coords))
    def angle():
        return p.evaluate("""()=>parseFloat(getComputedStyle(document.querySelector('.radio>.hero .heroArt.demo')).rotate)""")
    for rpm,expected in [('33',1800),('45',1333)]:
        p.evaluate("""rpm=>{calls.length=0;receive('options',{skinId:'surco',platterSpeed:rpm,swipe:true,beatMix:true})}""",rpm)
        p.wait_for_timeout(125)
        box=p.locator('.groove').bounding_box()
        assert box['x'] < 0 and box['x']+box['width'] < 390,box
        for selector in ('.spindle','.heroArt'):
            item=p.locator('.radio>.hero '+selector).bounding_box()
            for axis,dim in (('x','width'),('y','height')):
                assert abs(item[axis]+item[dim]/2-box[axis]-box[dim]/2)<1,(box,item)
        touch('Start')
        p.wait_for_timeout(260)
        assert calls()[-1]['phase']=='hold',calls()
        original=angle()
        p.wait_for_timeout(100)
        assert abs(original-angle())<2,(original,angle())
        for k in range(1,25):
            touch('Move',k*math.pi/12)
            if k==6:
                p.wait_for_timeout(45)
                assert abs((angle()-original)%360-90)<1.5,(original,angle())
        p.wait_for_timeout(100)
        assert abs(calls()[-1]['delta']-expected)<3,calls()[-1]
        if os.getenv('SHOTS_DIR'):p.screenshot(path=Path(os.environ['SHOTS_DIR'])/('disc-'+rpm+'.png'))
        for k in range(23,17,-1):touch('Move',k*math.pi/12)
        p.wait_for_timeout(50)
        assert any(x['rate']<0 for x in calls())
        for k in range(19,26):touch('Move',k*math.pi/12)
        p.wait_for_timeout(15)
        touch('End')
        p.wait_for_timeout(45)
        assert calls()[-1]['phase']=='release' and calls()[-1]['rate']>1,calls()[-1]
        assert not p.locator('.vinylTouch,.gCover,.gSliding,.gPull').count()
        assert not p.evaluate("calls.some(c=>['next','prev','seek','skipTime'].includes(c.action))")
        print(rpm,'rpm, freno, ángulo, vuelta, retroceso y salida con impulso',calls()[-1])
        touch('Start')
        for k in range(1,5):touch('Move',-k*math.pi/15)
        p.wait_for_timeout(30)
        touch('Cancel')
        p.wait_for_timeout(85)
        assert calls()[-1]['phase']=='cancel',calls()[-2:]
    for flag in ['holding','live','mixing','loading']:
        p.evaluate("flag=>{calls.length=0;receive('state',{...playing,[flag]:true})}",flag)
        touch('Start');p.wait_for_timeout(195);touch('End')
        assert not calls()
    assert not errors,errors
    print('Cancelación, voz y mezcla correctas.')
    browser.close()
