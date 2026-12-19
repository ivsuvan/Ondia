// Desde la raíz de Ondia, con Playwright y Electron instalados:
// node extras/test-navigation/navigation.cjs
// Véase README.md para ejecutar el recorrido sobre el APK o la versión 1.16.
const assert=require('node:assert/strict');
const fs=require('node:fs');
const os=require('node:os');
const path=require('node:path');
const {_electron}=require('playwright');
const html=path.resolve(__dirname,process.env.TEST_PATH||'../../app/src/main/assets/index.html');
const host=path.resolve(__dirname,'../test-trips-ui/host.cjs');
const legacy=process.env.ONDIA_116==='1';
const shots=process.env.SHOTS_DIR;
if(shots)fs.mkdirSync(shots,{recursive:true});

// Claves conservadas al enviar una preferencia modificada al servicio.
const previousOptions=('levelMusic speed eq fadeIn jumpSeconds swipe resumePosition soul studioModel '+
 'studioVoice studioName studioWriter studioDirect djGain talkIntro elevenVoice elevenName elevenModel '+
 'elevenWriter magModel magVoice magStability magSpeed magWriter theme accent artShape dialect voiceModel '+
 'expression voicePace autoEnergy chip length persona neuralSpeed grouping enabled research bias tanda mode '+
 'interval min max engine voice style station listener bed').split(' ');
const songs=[
 {id:'m1',src:'local',artist:'Niña del Río',title:'El último baile de la estación de los veranos largos',album:'Noche de junio',genre:'Rock'},
 {id:'m2',src:'local',artist:'Parejas',title:'Relojes de sal',album:'Noche de junio',genre:'Rock'},
 {id:'m3',src:'subsonic',artist:'El coro de los faros',title:'Trenes',album:'Jardines',genre:'Pop'},
 {id:'m4',src:'remote',artist:'Frecuencia doble',title:'El cierre',album:'Repetir',genre:'Pop'},
 {id:'d1',src:'demo',artist:'Ondia',title:'De muestra',album:'Ondia'}
].map(t=>({...t,art:false,duration:199000}));
const state={id:'m1',index:0,position:13000,playing:true,duration:199000,introMs:19000,bpm:120,nextBpm:116};
const opts={enabled:true,voice:'voz-es',mode:'smart',engine:'android',station:'La hora larga',accent:'coral'};
const creds={eleven:true,magnific:true,openai:true,gemini:true};
const subsonic={host:'ejemplo.invalid',port:443,connected:true,count:1,running:false};
const byAction=a=>'[data-a="'+a+'"]';
const byKey=k=>'[data-key="'+k+'"]';
const byVal=v=>'[data-value="'+v+'"]';
const byLy=k=>'[data-ly="'+k+'"]';

async function run(theme,width,height){
 const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-navegacion-'));
 let app,phase='inicio';
 try{
  app=await _electron.launch({executablePath:process.env.ELECTRON_BIN||require('electron'),
    env:{...process.env,ANDROID_VIEW_FILE:html},
    args:['--disable-gpu','--disable-background-networking','--ozone-platform=headless',
      '--password-store=basic','--user-data-dir='+home,host],timeout:15000});
  const win=await app.firstWindow({timeout:15000}), errors=[];
  win.on('pageerror',e=>errors.push(e.message));
  win.setDefaultTimeout(4000);
  await win.setViewportSize({width,height});
  await win.waitForFunction(()=>typeof window.receive==='function');
  await win.evaluate(()=>{
    window.calls=[];
    window.Ondia={send:x=>window.calls.push(JSON.parse(x))};
  });
  const send=(event,data)=>win.evaluate(([e,d])=>window.receive(e,d),[event,data]);
  const last=a=>win.evaluate(a=>window.calls.filter(x=>x.action===a).at(-1),a);
  const config=async()=>(await last('config')).value;
  const get=sel=>win.locator(sel);
  const tap=sel=>get(sel).filter({visible:true}).first().click();
  const tab=id=>tap('#nav [data-page="'+id+'"]');
  const section=async id=>{if(!legacy)await tap('#main '+byAction('djPart')+byVal(id))};
  const action=(a,qualifier='')=>tap('#main '+byAction(a)+qualifier);
  const sheet=(a,qualifier='')=>tap('#sheet '+byAction(a)+qualifier);
  const close=()=>sheet('close');
  const see=async (root,selectors)=>{
    const missing=await win.evaluate(([root,selectors])=>selectors.filter(s=>
      !Array.from(document.querySelectorAll(root+' '+s)).some(el=>el.getClientRects().length>0)),[root,selectors]);
    assert.deepEqual(missing,[],phase+' · faltan controles en '+root);
  };
  const actions=(root,ids)=>see(root,ids.split(' ').map(byAction));
  const keys=(root,ids)=>see(root,ids.split(' ').map(byKey));
  const check=async name=>{
    phase=name;
    const overflow=await win.evaluate(()=>['html','body','#shell','#main','#nav','#mini','#sheet','#lyricView','.ly-pop','#tripBar'].flatMap(sel=>{
      const e=document.querySelector(sel);
      return e&&e.clientWidth>0&&e.scrollWidth>e.clientWidth+1?[[sel,e.clientWidth,e.scrollWidth]]:[];
    }));
    assert.deepEqual(errors,[],name);
    // La antigua cuadrícula horizontal recortaba los títulos largos.
    // Se documenta al reproducir la referencia y se exige la corrección actual.
    if(legacy&&width>height&&overflow.length)console.warn('1.16',name,overflow);
    else assert.deepEqual(overflow,[],name+' · desbordamiento horizontal');
    if(!legacy&&name.startsWith('radio')){
      const clipped=await win.evaluate(()=>{
        const bounds=document.querySelector('#main').getBoundingClientRect();
        return Array.from(document.querySelectorAll('#main .radio button')).filter(b=>{
          // Los botones de la cabecera añaden margen táctil al icono.
          const icon=b.closest('header')&&b.querySelector('svg');
          const box=(icon||b).getBoundingClientRect();
          return box.height&&(box.bottom>bounds.bottom+1||box.top<bounds.top-1);
        }).map(b=>b.dataset.a);
      });
      assert.deepEqual(clipped,[],name+' · controles fuera de la vista');
    }
    if(shots)await win.screenshot({path:path.resolve(shots,theme+'-'+width+'-'+name+'.png')});
  };
  await send('tracks',songs);
  await send('boot',{options:{...opts,theme},subsonic,chip:{supported:true,unified:true,mode:'live',foreground:true},
    voices:[{id:'voz-es',label:'Voz A'},{id:'segunda',label:'Voz B'}],omni:{supported:true},credentials:creds,
    shelves:{fav:['m3'],lists:[]},energy:{total:2,leveled:1},lyricSync:{mode:'all',total:4,ready:3,timed:2}});
  await send('queue',{ids:['m1','m2','m3','m4'],index:0,repeat:1,shuffle:false});
  await send('state',state);
  await send('trips',{items:[],free:41234120123,job:null,active:'',message:''});
  await win.evaluate(()=>document.fonts.ready.then(()=>true));
  await check('radio');
  if(!legacy){
    const layout=await win.evaluate(()=>Array.from(document.styleSheets).some(s=>s.href?.endsWith('/layout.css')&&!s.disabled));
    assert.ok(layout,'Faltan los estilos de navegación');
    const dimensions=await get('#nav').evaluate(el=>{
      const css=getComputedStyle(el);
      return [css.gridTemplateColumns.split(' ').length,css.gridTemplateRows.split(' ').length];
    });
    const side=width>=560&&width>=1.19*height||width>=640&&width>=.83*height;
    assert.deepEqual(dimensions,side?[1,4]:[4,1]);
  }
  assert.deepEqual(await get('#nav [data-page]').evaluateAll(xs=>xs.map(e=>e.dataset.page)),
     legacy?['radio','library','mic','source','settings']:['radio','library','mic','settings']);
  await actions('#main','queue timer fav menu toggle prev next shuffle repeat lyrics request');
  await see('#main',['#seek']);
  if(!legacy){
    await actions('#main','beatPanel playSettings');
    await action('beatPanel');
    for(const [id,values] of [['mixSeconds',['4','8','12','16']],['mixLimit',['4','8','12']]]){
      assert.equal(await get('#cfg-'+id).inputValue(),'8');
      assert.deepEqual(await get('#cfg-'+id+' option').evaluateAll(o=>o.map(x=>x.value)),values);
    }
    await close();
  }
  if(!legacy){
    const ids=['m1','m2','m3','m4','d1'];
    await send('queue',{ids,index:0,repeat:1,shuffle:true,sessionMood:'Apertura'});
    await send('state',{...state,sessionMood:'Apertura'});
    await action('queue');await check('cola-dj');
    assert.equal(await get('.arcSteps button').count(),5);
    await get('.arcSteps button').nth(3).click();
    assert.deepEqual(await last('jump'),{action:'jump',index:3,id:'m4'});
    await send('queue',{ids:ids.slice(0,4),index:0,repeat:1,shuffle:false});
    await send('state',state);
  }
  await action('queue');await check('cola');
  await actions('#sheet','jump move remove');
  await sheet('move','[data-i="1"][data-to="0"]');
  assert.deepEqual(await last('move'),{action:'move',index:1,to:0});
  await close();
  await action('timer');await actions('#sheet','sleep stopAfter');
  await sheet('sleep','[data-i="45"]');
  assert.equal((await last('timer')).minutes,45);
  await action('lyrics');
  assert.equal((await last('lyrics')).id,'m1');
  await send('lyrics',{id:'m1',offset:0,text:'[00:02.00]Dos\n[00:11.00]Once\n[00:16.00]Dieciséis'});
  await check('letra');
  assert.equal(await get('#lyricView [aria-current=true]').textContent(),'Once');
  await send('tick',16500);
  assert.equal(await get('#lyricView [aria-current=true]').textContent(),'Dieciséis');
  await tap(byLy('cue')+'[data-index="1"]');assert.equal((await last('seek')).ms,11000);
  await tap(byLy('timing'));await tap(byLy('sooner'));
  assert.equal((await last('lyricsPrefs')).offset,500);
  await tap(byLy('dismiss'));await tap(byLy('options'));
  await see('.ly-pop',['timing','size','import','online'].map(byLy));
  await tap(byLy('dismiss'));await tap(byLy('close'));
  assert.equal((await last('lyricsOpen')).value,false);
  await send('state',{...state,live:true,speech:'La voz está en el aire.'});
  await action('silence');assert.ok(await last('silence'));
  await send('state',state);

  await tab('library');await check('biblioteca');
  if(!legacy){
    assert.equal(await get('#search').getAttribute('placeholder'),'Canción, artista o álbum');
    assert.match(await get('#search').getAttribute('aria-label'),/estilos/);
    const fits=await get('#search').evaluate(e=>{
      const css=getComputedStyle(e),ctx=document.createElement('canvas').getContext('2d');
      ctx.font=css.font;
      return ctx.measureText(e.placeholder).width<=e.clientWidth-parseFloat(css.paddingLeft)-parseFloat(css.paddingRight);
    });
    assert.ok(fits,'La pista de búsqueda queda cortada');
  }
  await actions('#main','trips menu subset mix');
  await see('#main',['own','fav','lists','albums','artists','subsonic','local','remote','demo'].map(v=>byAction('filter')+byVal(v)));
  await get('#search').fill('nina del rio');
  assert.equal(await get('#results [data-a=select]').count(),1);
  await get('#search').fill('');
  await action('subset');await see('#sheet',['#blocksize','#grouping','#opening',byAction('startBlocks')]);
  await get('#grouping').selectOption('style');assert.equal((await last('families')).mode,'style');
  await close();
  const m1menu=()=>action('menu','[data-id="m1"]');
  await m1menu();await check('cancion');
  await actions('#sheet','fav lyrics soon end addList editStyle forget');
  await sheet('editStyle');await get('#styleName').fill('Hard rock');await sheet('saveGenre');
  assert.deepEqual(await last('styles'),{action:'styles',id:'m1',value:'Hard rock'});
  await m1menu();await sheet('addList');await sheet('createWith');
  await get('#listname').fill('Ruta de prueba');await sheet('saveList');
  assert.deepEqual((await last('shelves')).value.lists,[{name:'Ruta de prueba',ids:['m1']}]);
  await action('filter',byVal('lists'));await action('list');await check('lista');
  await actions('#main','lists deleteList select menu');
  await m1menu();await sheet('unlist');
  assert.deepEqual((await last('shelves')).value.lists[0].ids,[]);
  await action('filter',byVal('albums'));await action('group',byVal('Noche de junio'));
  assert.equal(await get('#results [data-a=select]').count(),2);
  await action('allgroups');await action('filter',byVal('own'));
  if(legacy){await action('import');await tap('#sheet [data-page=source]')}
  else await action('sources');
  await check('fuentes');
  await actions('#main','device folder files pair subSetup subRefresh subUnlink demo guide');
  await action('folder');assert.deepEqual(await last('pick'),{action:'pick',tree:true});
  await action('files');assert.deepEqual(await last('pick'),{action:'pick',tree:false});
  await get('#url').fill('https://servidor.invalid');
  await send('subsonic',{...subsonic,running:true});
  await actions('#main','subCancel');
  assert.equal(await get('#url').inputValue(),'https://servidor.invalid');
  await send('subsonic',subsonic);await action('subSetup');assert.ok(await last('subSetup'));
  if(!legacy){
    await action('sourceBack');
    await actions('#main','trips menu subset mix');
    await tap('#mini [data-page=radio]');
    await actions('#main','lyrics queue');
  }

  await tab('mic');await check('dj');
  await actions('#main','enable openBlocks');
  await keys('#main','djGain talkIntro mode');
  await action('choice',byKey('mode')+byVal('fixed'));await keys('#main','interval');
  await action('choice',byKey('mode')+byVal('random'));await keys('#main','min max');
  await section('script');await check('guion');
  await keys('#main','persona length bias');
  await action('soul');await get('#soulText').fill('Usa un tono cercano y deja espacio a la música.');
  await sheet('soulSave');
  const sent=await config();
  assert.ok(sent.soul.includes('cercano'));
  assert.equal(sent.station,opts.station);
  assert.deepEqual(previousOptions.filter(k=>!(k in sent)),[],'Se han perdido opciones de 1.16');
  await section('voice');await check('voz');
  await see('#main',['android','piper','kokoro','omni','studio','openai','magnific','eleven'].map(v=>byKey('engine')+byVal(v)));
  const provider=id=>action('choice',byKey('engine')+byVal(id));
  for(const [id,controls] of Object.entries({kokoro:'downloadHD importHD sampleHD',piper:'download importPack',
      studio:'studioSetup',omni:'omniSetup laraSample',openai:'useSaved keys',magnific:'useSaved keys'})){
    await provider(id);await check('motor-'+id);await actions('#sheet',controls);await close();
  }
  await get('#cfg-voice').selectOption('segunda');assert.equal((await config()).voice,'segunda');
  await provider('eleven');
  const requestId=(await last('elevenCatalog')).requestId;
  await send('elevenCatalog',{requestId,voices:[{id:'Pq123DRYaKQaayeoVhqN',name:'Alicia',language:'es'}]});
  await sheet('elevenPick');await get('#cfg-elevenWriter').selectOption('openai');
  await sheet('elevenApply');
  const confirmed=await config();
  assert.equal(confirmed.engine,'eleven');assert.equal(confirmed.elevenWriter,'openai');
  assert.equal(confirmed.elevenName,'Alicia');assert.equal(confirmed.soul,sent.soul);
  assert.equal(await last('preview'),undefined);
  assert.equal(await last('request'),undefined);
  await check('eleven');

  await tab('settings');await check('ajustes');
  await actions('#main','look playSettings trips chipSettings timer packSettings studio keys analysis stationEdit about');
  if(!legacy){
    const search=term=>get('#prefFind').fill(term);
    for(const [term,match] of [['eleven','keys'],['soul.md','toDJ'],['BPM','beatPanel'],
        ['Subsonic','sources'],['LETRAS','lyricSync'],['caratula','look'],['PÍLDORA','chipSettings']]){
      await search(term);await actions('#main',match);
      assert.equal(await get('#prefNone').isVisible(),false);
    }
    await search('inexistente8xyz');
    assert.equal(await get('#prefNone').isVisible(),true);
    await win.evaluate(()=>window.goBack());
    assert.equal(await get('#prefFind').inputValue(),'');
    await search('eleven');
    await send('energy',{total:2,leveled:2});
    assert.equal(await get('#prefFind').inputValue(),'eleven');
    assert.equal(await get('#prefFind').evaluate(e=>e===document.activeElement),true);
    await get('#prefFind').fill('');
    await action('connection');await check('conexion');
    assert.equal(await get('#cfg-streamCache').inputValue(),'4');
    for(const size of [3,0,4]){
      await get('#cfg-streamCache').selectOption(String(size));
      assert.equal((await config()).streamCache,size);
    }
    await send('state',{...state,streamReady:3,streamTarget:4});
    assert.match(await get('#cacheProgress').textContent(),/3 de 4/);
    await close();
    await action('beatPanel');await check('mezcla');
    for(const item of ['wideMix','djShuffle']){
      const sel='#sheet [role=switch]'+byKey(item);
      assert.equal(await get(sel).getAttribute('aria-checked'),'true');
      await tap(sel);assert.equal((await config())[item],false);
      await tap(sel);assert.equal((await config())[item],true);
    }
    const on=byAction('switch')+byKey('beatMix');
    assert.equal(await get('#sheet '+on).getAttribute('aria-checked'),'false');
    await tap('#sheet '+on);
    await get('#cfg-mixSeconds').selectOption('12');await get('#cfg-mixLimit').selectOption('4');
    const applied=await config();
    assert.equal(applied.beatMix,true);assert.equal(applied.mixSeconds,12);assert.equal(applied.mixLimit,4);
    assert.equal(applied.elevenName,confirmed.elevenName);assert.equal(applied.soul,sent.soul);
    await send('options',applied);
    await send('state',{...state,bpm:121,nextBpm:118,mixing:true,mixStatus:'Mezclando al ritmo'});
    await check('mezcla-en-curso');
    assert.match(await get('#beatReading').textContent(),/121.*118.*Mezclando al ritmo/s);
    assert.equal(await get('#cfg-mixSeconds').inputValue(),'12');
    await close();
    await tab('radio');await check('radio-mezcla');
    assert.match(await get('#mixDeck').textContent(),/121 BPM/);
    await send('state',{...state,bpm:118,nextBpm:0,mixing:false});
    assert.match(await get('#mixDeck').textContent(),/118 BPM/);
    await tab('settings');await search('subsonic');
    await action('sources');await actions('#main','subSetup pair device');
    await win.evaluate(()=>window.goBack());
    assert.equal(await get('#prefFind').inputValue(),'subsonic');
    await search('');
  }
  await action('playSettings');await check('reproduccion');
  await keys('#sheet','levelMusic speed eq fadeIn jumpSeconds swipe resumePosition');
  await see('#sheet',['#loop',byAction('defaultSound')]);
  await get('#cfg-eq').selectOption('warm');assert.equal((await config()).eq,'warm');
  await close();
  await action('keys');await check('claves');
  await see('#sheet',Object.keys(creds).map(v=>byAction('editSecret')+byVal(v)));
  await close();
  await action('look');await check('apariencia');await keys('#sheet','theme accent artShape');
  if(!legacy){
    for(const id of ['pulso','cinta','cyber','brisa','pixel','linde','surco','prisma','classic']){
     await sheet('customize',byKey('skinId')+byVal(id));
     assert.equal((await last('appearance')).skinId,id);
     assert.equal(await get('html').getAttribute('data-skin'),id);
    }
  }
  await sheet('customize',byKey('accent')+byVal('aqua'));assert.equal((await last('appearance')).accent,'aqua');
  await close();
  await action('packSettings');await actions('#sheet','omniPanel hdPanel litePanel');await close();
  await action('analysis');await check('analisis');await keys('#sheet','autoEnergy');
  await actions('#sheet','analyze openBlocks');await close();
  await action('studio');await actions('#sheet','studioSetup');await close();
  await action('stationEdit');await keys('#sheet','station listener bed');await close();
  await tap('#main [data-sync=open]');await check('descargas');
  await see('#sheet',['wifi','off','all','retry'].map(v=>'[data-sync="'+v+'"]'));
  await tap('[data-sync=wifi]');assert.equal((await last('lyricSync')).mode,'wifi');await close();
  if(!legacy){
    for(const [part,entry] of [['script','soul'],['voice','elevenEdit'],['show','openBlocks']]){
      await action('toDJ',byVal(part));
      await actions('#main',entry);
      await tab('settings');
    }
    await action('playSettings');await sheet('defaultSound');
    const restored=await config();
    assert.equal(restored.beatMix,false);assert.equal(restored.mixLimit,8);assert.equal(restored.mixSeconds,8);
    assert.equal(restored.soul,sent.soul);assert.equal(restored.elevenName,confirmed.elevenName);
    await close();
    // Durante una sesión preparada solo deben ofrecerse funciones compatibles.
    const saved={id:'j1',name:'Ruta con canciones y locuciones',hours:1,tracks:13,expected:3,clips:3};
    await send('tracks',songs.map(s=>({...s,src:'trip'})));
    await send('options',{...restored,beatMix:true});
    await send('trips',{items:[saved],active:saved.id,job:null});
    await check('radio-sesion');
    assert.ok(await get('#main [data-a=shuffle]').isDisabled());
    await action('beatPanel');await keys('#sheet','beatMix mixSeconds mixLimit');await close();
    await tab('settings');
    assert.equal(await get('#main [data-a=keys],#main [data-a=toDJ]').count(),0);
    await action('sources');await check('archivos-sesion');
    await actions('#main','sourceBack tripStop');
    assert.equal(await get('#main [data-a=subSetup]').count(),0);
    await action('sourceBack');await actions('#main','beatPanel playSettings');
    await tap('#tripBar [data-a=tripStop]');assert.ok(await last('tripStop'));
  }
  assert.deepEqual(errors,[]);
  console.log('OK navegación',legacy?'1.16':'actual',theme,width,height,previousOptions.length,'ajustes conservados');
 }catch(e){console.error(theme,width,height,phase);throw e}
 finally{if(app)await app.close();fs.rmSync(home,{recursive:true,force:true})}
}
(async()=>{
 await run('light',320,680);
 await run('dark',390,836);
 await run('dark',720,360);
})().catch(e=>{console.error(e);process.exitCode=1});

