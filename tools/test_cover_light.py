# SPDX-License-Identifier: GPL-3.0-only
"""Regresión de portadas desde el APK (o fuentes) y Mac. Playwright, Chromium y JDK."""
import json
import os
from pathlib import Path
import sys
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'Ondia/extras/test-gestures'))
from web_assets import ORIGIN, resources

COLORS = {'red': '#e71010', 'late': '#10e710', 'blue': '#1010e7', 'missing': None}


def artwork(route, color):
    if not color:
        return route.fulfill(status=404, body='')
    svg = ('<svg xmlns="http://www.w3.org/2000/svg" width="180" height="180">'
           f'<rect width="180" height="180" fill="{color}"/></svg>')
    route.fulfill(content_type='image/svg+xml', body=svg)


def run(browser, mac):
    ui = ROOT / ('Mac/ui' if mac else 'Ondia/app/src/main/assets')
    android = None if mac else resources(os.environ.get('ONDIA_APK'))
    pending, errors = [], []
    hold = True

    def serve(route):
        path = urlsplit(route.request.url).path.lstrip('/')
        if not route.request.url.startswith(ORIGIN):
            return route.abort()
        if path.startswith('art/'):
            if hold and path == 'art/late':
                pending.append(route)
                return
            return artwork(route, COLORS.get(path[4:]))
        if android:
            return android(route)
        f = (ui / path).resolve()
        if ui in f.parents and f.is_file():
            return route.fulfill(path=f)
        route.fulfill(status=404, body='')

    demo = json.loads((ui / 'demo/tracks.json').read_text())
    tracks = [dict(demo[i % len(demo)], id=k, title=k, src='local', art=True)
              for i, k in enumerate(COLORS)]
    options = dict(enabled=False, autoAnalyse=False, talkIntro=False,
                   levelMusic=False, theme='dark', skinId='classic')
    viewport = dict(width=1250, height=800) if mac else dict(width=393, height=873)
    page = browser.new_page(viewport=viewport, is_mobile=not mac, has_touch=not mac,
                            reduced_motion='reduce')
    page.set_default_timeout(12000)
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.route('**/*', serve)
    if mac:
        boot = dict(tracks=tracks, platform='darwin', config=dict(locked=[]), models={},
                    state=dict(queue=list(COLORS), index=1, options=options))
        page.add_init_script("window.api={on(){},flushHistory(){},async call(n){"
                             "if(n==='boot')return " + json.dumps(boot) + ";return null}}")
    page.goto(ORIGIN + 'index.html', wait_until='domcontentloaded')
    if not mac:
        page.evaluate("""([tracks,options])=>{
          window.Ondia={send(){}};
          receive('tracks',tracks);
          receive('boot',{options,voices:[]});
          receive('queue',{ids:tracks.map(t=>t.id),index:1,repeat:0});
          receive('state',{id:'late',index:1,playing:false,duration:55300,position:17200})
        }""", [tracks, options])
    front = '#stage>.hero>.mainart>.art' if mac else '.radio>.hero:not(.gCover)>.heroArt'
    page.locator(front + '[data-sleeve="late"]').wait_for()
    page.wait_for_function("""()=>[...document.querySelectorAll('.stackPlace img')]
        .filter(img=>img.naturalWidth>0).length===2""")
    assert pending and not page.locator('.albumLight').count()
    for side, key, angle in [('prev', 'red', -6), ('next', 'blue', 6)]:
        sleeve = page.locator('.stackPlace .' + side + 'Sleeve')
        assert sleeve.get_attribute('data-sleeve') == key
        assert sleeve.evaluate('el=>getComputedStyle(el).rotate') == f'{angle}deg'
        rect, mid = sleeve.bounding_box(), page.locator(front).bounding_box()
        if side == 'prev':
            assert rect['x'] < mid['x']
        else:
            assert rect['x'] + rect['width'] > mid['x'] + mid['width']

    def select(index):
        page.evaluate("""([mac,index,id])=>{
           if(mac){player.index=index;draw()}
           else receive('state',{id,index,playing:false,duration:55300,position:1000})
        }""", [mac, index, list(COLORS)[index]])
        page.locator(front + '[data-sleeve="' + list(COLORS)[index] + '"]').wait_for()

    def check_color(channel):
        page.wait_for_function("""channel=>{
          const c=document.querySelector('.albumLight');
          if(!c||document.querySelectorAll('.albumLight').length!==1)return false;
          const style=getComputedStyle(c);
          const rgb=c.getContext('2d').getImageData(36,36,1,1).data;
          return c.width===72 && c.height===72 && rgb[channel]>200 && rgb[(channel+1)%3]<50 &&
              style.animationName==='none' && style.pointerEvents==='none' && +style.opacity>0;
        }""", arg=channel)

    select(2)
    check_color(2)
    hold = False
    for route in pending:
        artwork(route, COLORS['late'])
    page.wait_for_function("""()=>document.querySelector('.prevSleeve img')?.naturalWidth>0""")
    check_color(2)
    page.emulate_media(contrast='more')
    page.locator('.albumLight').wait_for(state='detached')
    page.emulate_media(contrast='no-preference')
    check_color(2)
    if mac:
        page.evaluate("applied('skinId','surco')")
        page.locator('#stage .groove').wait_for()
        assert not page.locator('.albumLight').count()
        page.evaluate("applied('skinId','classic')")
        check_color(2)
    select(0)
    check_color(0)
    select(3)
    page.locator('.albumLight').wait_for(state='detached')
    assert not errors, errors
    page.close()
    print('Mac' if mac else 'Android', 'OK · fundas, cambio rápido, portada ausente y accesibilidad')


if __name__ == '__main__':
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_BIN'),
                                     args=['--mute-audio', '--disable-gpu'])
        for platform in (False, True):
            run(browser, platform)
        browser.close()
