"""Prueba visual reproducible de las superficies de Ondia. Usa Chromium y Playwright."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
SKINS = ["classic", "surco", "pulso", "prisma", "cinta", "cyber", "brisa", "pixel", "linde", "winamp"]


def run(browser):
    page = browser.new_page(viewport={"width": 390, "height": 820}, is_mobile=True,
                            has_touch=True, reduced_motion="reduce")
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto((ASSETS / "index.html").as_uri())
    page.evaluate("""tracks => {
        window.Ondia = {send(){}};
        receive('tracks',tracks);
        receive('boot',{options:{enabled:true},voices:[],shelves:{}});
        receive('queue',{index:0,ids:['d1','d2','d3'],shuffle:true,blocks:{},repeat:1});
        receive('state',{playing:true,index:0,id:'d1',bpm:84,nextBpm:122,
            mixStatus:'Preparado',duration:60000,position:22370});
    }""", json.loads((ASSETS / "demo/tracks.json").read_text()))
    page.evaluate("document.fonts.ready")
    for width, height in [(390, 820), (320, 568), (844, 390), (560, 320), (740, 740), (842, 1195), (1280, 800)]:
        page.set_viewport_size(dict(width=width, height=height))
        page.wait_for_function("(w) => document.documentElement.clientWidth===w", arg=width)
        page.evaluate("new Promise(r => requestAnimationFrame(()=> requestAnimationFrame(r)))")
        signatures = {}
        for theme in ["light", "dark"]:
            for skin in SKINS:
                result = page.evaluate("""([skinId,theme]) => {
                    receive('options',{theme,skinId,beatMix:true,accent:'auto'});
                    const values={}, overflow=[];
                    const measure=(id,sel) => {
                        const panel=document.querySelector(sel), css=getComputedStyle(panel);
                        values[id]=[css.background,css.boxShadow,css.borderRadius,css.color].join('|');
                        for (const el of document.querySelectorAll('#main,#sheet,#mini,#nav,#lyricView')) {
                            if (el.clientWidth>0 && el.scrollWidth>el.clientWidth+2)
                                overflow.push([id,el.id,el.scrollWidth-el.clientWidth]);
                        }
                    };
                    changePage('library');
                    measure('library','.track.current .cover');
                    measure('mini','#mini');
                    measure('nav','#nav button.active');
                    document.querySelector('.tripEntry').click();
                    measure('trips','.tripBuilder');
                    changePage('mic');
                    measure('dj','.djTabs button[aria-pressed=true]');
                    changePage('settings');
                    measure('settings','.prefList');
                    changePage('source');
                    measure('source','.page .block');
                    showQueue();measure('queue','#sheet');hide();
                    changePage('radio');
                    LyricView.open();measure('lyrics','#lyricView');LyricView.back();
                    return {values, overflow};
                }""", [skin,theme])
                assert not result["overflow"], (width,theme,skin,result["overflow"])
                for name,value in result["values"].items():
                    signatures.setdefault((theme,name),set()).add(value)
        for (theme,screen), values in signatures.items():
            assert len(values) >= 4, (width,theme,screen,len(values))
        print("OK", width, height, "· 10 diseños, 2 temas, 9 superficies")
    assert not errors, errors
    page.close()


if __name__ == '__main__':
    with sync_playwright() as driver:
        browser = driver.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'))
        run(browser)
        browser.close()
