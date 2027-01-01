"""Categorías y búsqueda de Android. Usa el filtro de la WebView del APK o del árbol local."""
import os
from playwright.sync_api import sync_playwright
from gestures import songs
from web_assets import ORIGIN, resources

SKINS = "classic surco pulso prisma cinta cyber brisa pixel linde winamp ipod".split()


def check(browser, serve, theme):
    page = browser.new_page(viewport={"width": 393, "height": 873},
                            has_touch=True, is_mobile=True, reduced_motion="reduce")
    errors = []
    page.on("pageerror", lambda exc: errors.append(str(exc)))
    page.route("**/*", serve)
    page.goto(ORIGIN + "index.html")
    js, find = page.evaluate, page.locator
    js("""([theme, tracks])=>{
      window.Ondia={send(){}};
      receive('tracks',tracks);
      receive('boot',{options:{theme,skinId:'classic',enabled:true,beatMix:true},voices:[]});
      receive('queue',{ids:tracks.map(t=>t.id),index:0,shuffle:false,repeat:1});
      receive('state',{playing:true,index:0,id:'d1',duration:60000,position:5900});
      return document.fonts.ready;
    }""", [theme, songs[:3]])
    find('#nav [data-page=settings]').tap()
    assert find('.prefCategory[aria-expanded=false]').count() == 5
    assert find('#prefGroups .prefRow:visible').count() == 0
    find('#set-audio').tap()
    assert find('#prefs-audio .prefRow:visible').count() > 0
    find('#set-library').press('Enter')
    assert find('#prefs-library').is_visible()
    js("receive('options', {...settings})")
    assert js("document.activeElement.id") == 'set-library'
    assert find('.prefCategory[aria-expanded=true]').count() == 2

    find('#prefFind').fill('volumen')
    assert find('.prefUnit:visible').count() == 2
    for category in ('audio', 'station'):
        assert find(f'#set-{category} .prefCount').text_content() == '1 ajuste'
    assert find('#set-station').get_attribute('aria-expanded') == 'false'
    find('#prefFind').fill('xyzxyz')
    assert find('#prefNone').is_visible()
    find('[data-a=resetFind]').tap()
    assert find('.prefCategory[aria-expanded=true]').count() == 2
    find('#set-audio').press('Space')
    assert find('#prefs-audio').is_hidden()
    find('#nav [data-page=mic]').tap()
    find('#nav [data-page=settings]').tap()
    assert find('.prefCategory[aria-expanded=true]').count() == 0

    for width, height in [(393, 873), (320, 568), (800, 1280), (280, 650)]:
        page.set_viewport_size(dict(width=width, height=height))
        for skin in SKINS:
            failures = js("""async ([skinId,theme])=>{
              receive('options',{skinId,theme});
              await document.fonts.ready;
              const main=document.querySelector('#main'), failures=[];
              const headers=[...main.querySelectorAll('.prefCategory')];
              if(headers.length!==5)failures.push('categorías');
              const inspect=(button,list,open)=>{
                if(Boolean(list.getClientRects().length)!==open || list.hidden===open ||
                   button.getAttribute('aria-expanded')!==String(open))failures.push(button.id);
                if(main.scrollWidth>main.clientWidth+2)failures.push('desborde');
              };
              for(const button of headers){
                const list=document.getElementById(button.getAttribute('aria-controls'));
                const box=button.getBoundingClientRect();
                if(box.height<44||box.right>innerWidth+2||button.scrollWidth>button.clientWidth+2)
                  failures.push('cabecera '+button.id);
                inspect(button,list,false);
                button.click();
                inspect(button,list,true);
                button.click();
                inspect(button,list,false);
              }
              return failures;
            }""", [skin, theme])
            assert not failures, (theme, skin, width, failures)
    assert not errors, errors
    page.close()


if __name__ == "__main__":
    serve = resources(os.environ.get("ONDIA_APK"))
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.environ.get("CHROMIUM_BIN"), args=["--no-sandbox"])
        for theme in ("light", "dark"):
            check(browser, serve, theme)
            print("Ajustes OK ·", theme, "· teclado, toque, búsqueda, 11 diseños y 4 tamaños")
        browser.close()
