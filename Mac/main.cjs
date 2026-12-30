'use strict';
const {app, BrowserWindow, Menu, Tray, nativeImage, ipcMain, protocol, dialog, shell, safeStorage, screen, session} = require('electron');
const {join, extname, basename, resolve, sep} = require('node:path');
const fs=require('node:fs'), {promisify}=require('node:util');
const exec=promisify(require('node:child_process').execFile);
const ui=join(__dirname,'ui');
const src=require('./sources.cjs'),speech=require('./speech.cjs');
const {createWriter,preferredLanguage}=require('./writer.cjs');
const writerDesk=createWriter();
const {sessions}=require('./accounts.cjs');
const {links,createAI,AIError,LoginError}=require('./ai.cjs');
let accounts,ai;
function clearPrepared(){
 speech.clearCache();
 writerDesk.cancel();
 for(const job of renders.values())job.abort();
 drafts.clear();
}
async function accountAction(p){
 const id=p.id;
 if(p.action==='link'&&Object.hasOwn(links,id))return shell.openExternal(links[id]);
 if(p.action==='cancel'){accounts.cancel();return}
 if(!['chatgpt','google','gemini','openai','grok'].includes(id))throw Error('Servicio desconocido.');
 let warning='';
 try{
  switch(p.action){
   case 'login':{
    await accounts.start(id,{another:!!p.another,client:String(p.client||'').trim(),clientSecret:String(p.clientSecret||'').trim(),project:String(p.project||'').trim()});
    clearPrepared();ai.changed(id);break;
   }
   case 'logout':{
    clearPrepared();
    if(!await accounts.logout(id,!!p.forget))warning='Sesión local cerrada. Revisa el acceso en ChatGPT, no se pudo revocar el permiso a distancia.';
    ai.changed(id);break;
   }
   case 'check':await ai.check(id,ai.keys(keys));break;
   case 'cap':ai.setCap(id,p.cap);break;
   case 'model':ai.setModel(p.model);clearPrepared();break;
   case 'resume':ai.resume(id);break;
   case 'stats':break;
   default:throw Error();
  }
 }catch(e){
  if(e instanceof AIError||e instanceof LoginError)throw e;
  throw Error('No se pudo completar la operación. Revisa la conexión y los permisos.');
 }
 return {config:summary().config,warning};
}
const studioVoice=require('./voice-studio.cjs');
const backup=require('./backup.cjs'),backupFiles=require('./backup-files.cjs');
let listening;
function historyService(){
  if(!listening)throw Error('No se pudo abrir la base de escuchas. Se conserva el historial en disco. Revisa los permisos y el espacio disponible.');
  return listening;
}
app.setName('Ondia');
if (!app.isPackaged && process.env.ONDIA_TEST_DIR) app.setPath('userData',process.env.ONDIA_TEST_DIR);
const home=app.getPath('userData');
fs.mkdirSync(home,{recursive:true,mode:0o700});
protocol.registerSchemesAsPrivileged([{scheme:'ondia',privileges:{standard:true,secure:true,stream:true,supportFetchAPI:true,corsEnabled:true}}]);
const demos=JSON.parse(fs.readFileSync(join(ui,'demo/tracks.json'))).map(t=>({...t,art:true}));
const prefs={preload:join(__dirname,'preload.cjs'),contextIsolation:true,nodeIntegration:false,sandbox:true,webSecurity:true,backgroundThrottling:false,spellcheck:false};
let win,pop,tray,ls,models,closing=false,loaded=false,stateTimer,libraryBusy,position={},playState={},fileBatch=[],waitingFiles=[];
const renders=new Map(),drafts=new Map(),credits=new Set(require('./ui/dj.js').sources);
function read(file,fallback={}){
  try{return JSON.parse(fs.readFileSync(join(home,file),'utf8'))}catch{return fallback}
}
function save(file,value){
  const final=join(home,file),temp=final+'.writing';
  fs.writeFileSync(temp,JSON.stringify(value),{mode:0o600});fs.renameSync(temp,final);
}
const primary=process.platform!=='darwin'||app.requestSingleInstanceLock();
if(primary)backupFiles.recover(home);
let backupBusy=false,reloading=false,savingKeys=0;
let catalog=read('music.json',{tracks:[],links:{},locations:[]}),state=read('radio.json'),vault=read('keys.json'),keys={},unavailable=new Set();
let map=new Map();
const emit=(name,data)=>{if(win&&!win.isDestroyed())win.webContents.send('event',name,data)};
const cast=require('./cast.cjs').createCast({emit,media:(id,req)=>{
  if(typeof id!=='string'||!map.has(id)||!/^[\w-]{1,256}$/.test(id))return new Response(null,{status:404});
  return resource({...req,url:'ondia://desk/audio/'+id});
}});
const studio=require('./studio.cjs')({home,dialog,emit,getWindow:()=>win});
function active(){return catalog.tracks.length?catalog.tracks:demos}
function refresh(){
  writerDesk.cancel();
  map=new Map([...demos,...catalog.tracks].map(t=>[t.id,t]));
  ls.setLibrary([...demos,...catalog.tracks]);
}
function getConfig(t){return keys[t?.src]||null}
function lyricsLanguage(){
  return preferredLanguage([...app.getPreferredSystemLanguages(),app.getLocale(),Intl.DateTimeFormat().resolvedOptions().locale]);
}
function summary(){
  const {subsonic:s,remote:r}=keys;
  return {tracks:active().map(src.publicTrack),config:{
   lyricsLanguage:lyricsLanguage(),
   subsonic:{url:s?.url||'',port:s?.port||'',mode:s?.mode||'key',user:s?.user||'',connected:!!s},
   remote:{url:r?.url||'',connected:!!r,ai:!!r?.ai},
   studio:studioVoice.summary(keys.studio),
   roots:catalog.locations.map(p=>basename(p)),openai:!!keys.openai,magnific:!!keys.magnific,eleven:!!keys.eleven,gemini:!!keys.gemini,grok:!!keys.grok,chatgpt:!!accounts?.summary('chatgpt').connected,google:!!accounts?.summary('google').connected,ai:ai?.summary(),locked:[...unavailable]}};
}
async function encrypt(v){
  if(!(await safeStorage.isAsyncEncryptionAvailable())) throw Error('Desbloquea el llavero del Mac para guardar esta clave.');
  return (await safeStorage.encryptStringAsync(JSON.stringify(v))).toString('base64');
}
async function loadKeys(){
  for(const [k,value] of Object.entries({...vault,...catalog.links})){
    if(value)try{
      const data=await safeStorage.decryptStringAsync(Buffer.from(value,'base64'));
      keys[k]=JSON.parse(data.result);
    }catch{unavailable.add(k)}
  }
}
function persist(){
  clearTimeout(stateTimer);
  try{save('radio.json',{...state,...position})}catch{emit('note','No se han podido guardar los ajustes. Comprueba el espacio del Mac.')}
}
async function wifi(){
  if(process.platform!=='darwin')return false;
  try{
    const opt={timeout:4500,encoding:'utf8'};
    const [{stdout:a},{stdout:b}]=await Promise.all([exec('/usr/sbin/networksetup',['-listallhardwareports'],opt),exec('/sbin/route',['-n','get','default'],opt)]);
    const device=a.match(/(?:Wi-Fi|AirPort)[^\n]*\n[^\n]*?\b(en\d+)\b/i)?.[1];
    return !!device&&b.split(/\s+/).includes(device);
  }catch{return false}
}
const formats=['mp3','m4a','aac','flac','wav','ogg','oga','opus','aif','aiff','alac','mp2','m4b','mp4','caf','wave','webm','mka','wma','amr'];
async function choose(folder){
 const result=await dialog.showOpenDialog(win,{title:folder?'Añadir carpetas de música':'Añadir canciones',buttonLabel:'Añadir a Ondia',properties:[folder?'openDirectory':'openFile','multiSelections'],filters:folder?[]:[{name:'Audio',extensions:formats}]});
 return result.canceled?[]:result.filePaths;
}
async function scan(kind,args={},fromOS){
 if(libraryBusy)throw Error('Ya hay una lectura del catálogo en marcha.');
 const controller=libraryBusy=new AbortController(), {signal}=controller;
 const progress=n=>emit('reading',{kind,n});
 try{
   let locations=catalog.locations, additions=[],connection,keep;
   if(kind==='local'){
     const paths=fromOS||(args.rescan?locations:await choose(args.folder));
     if(!paths.length)return false;
     progress(0);
     additions=await src.scanLocal(paths,progress,signal);
     if(!additions.length)throw Error('No he encontrado pistas compatibles en esa selección.');
     locations=[...new Set([...locations,...paths])];
     keep=args.rescan?catalog.tracks.filter(t=>t.src!=='local'):catalog.tracks;
   }else{
     if(!['subsonic','remote'].includes(kind))throw Error('Fuente desconocida.');
     const config=args.rescan?keys[kind]:args.config;
     if(!config)throw Error('Configura primero tu servidor.');
     progress(0);
     const r=await (kind==='remote'?src.scanRemote:src.scanSub)(config,progress,signal);
     if(!r.tracks.length && !(kind==='remote' && r.config.ai))throw Error('El servidor no ha devuelto canciones. Comprueba la indexación en Music.');
     additions=r.tracks;connection=r.config;keep=catalog.tracks.filter(t=>t.src!==kind);
   }
   const next={...catalog,locations,tracks:[...new Map([...keep,...additions].map(t=>[t.id,t])).values()],links:{...catalog.links}};
   const aliases=kind==='local'?backup.relink(next):[];
   if(connection)next.links[kind]=await encrypt(connection);
   signal.throwIfAborted();save('music.json',next);catalog=next;
   if(connection){
     if(JSON.stringify(keys[kind])!==JSON.stringify(connection))src.clearStreaming(kind);
     keys[kind]=connection;unavailable.delete(kind)
   }
   if(aliases.length)try{ls.relink(aliases)}catch{emit('note','No se han guardado todos los ajustes de sincronización de letras.')}
   refresh();emit('library',{...summary(),kind,aliases,number:additions.length,first:additions[0]?.id});return true;
 }catch(e){if(signal.aborted)return false;throw e}
 finally{libraryBusy=null;emit('reading',null);flushFiles()}
}
function remove(kind,id){
 if(libraryBusy)throw Error('Espera a que termine la lectura.');
 if(!['local','remote','subsonic'].includes(kind))throw Error('Fuente desconocida.');
 const next={...catalog,links:{...catalog.links},tracks:catalog.tracks.filter(t=>t.src!==kind||kind==='local'&&id&&t.id!==id)};
 if(kind==='local'&&!id){next.locations=[];next.pending=[]}
 if(kind!=='local')delete next.links[kind];
 save('music.json',next);catalog=next;
 if(kind!=='local')src.clearStreaming(kind);
 delete keys[kind];unavailable.delete(kind);refresh();emit('library',{...summary(),kind:'removed'});
}
function flushFiles(){
 if(!loaded||libraryBusy||backupBusy||!waitingFiles.length)return;
 const list=waitingFiles.splice(0);scan('local',{},list).catch(e=>emit('note',safeError(e)));
}
function receive(paths){
 waitingFiles.push(...paths);clearTimeout(fileBatch);fileBatch=setTimeout(flushFiles,350);showMain()
}
app.on('open-file',(e,file)=>{e.preventDefault();receive([file])});
const mime={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.css':'text/css; charset=utf-8','.ttf':'font/ttf','.svg':'image/svg+xml','.png':'image/png','.webp':'image/webp','.mp3':'audio/mpeg','.wav':'audio/wav'};
async function resource(req){
 try{
   const url=new URL(req.url);
   if(url.host!=='desk'||!['GET','HEAD'].includes(req.method))return new Response(null,{status:403});
   const key=decodeURIComponent(url.pathname.slice(1));
   const parts=key.match(/^(art|audio)\/([\w-]+)$/);
   if(parts){
     const t=map.get(parts[2]);if(!t)return new Response(null,{status:404});
     if(t.src==='demo'){
       const path=join(ui,'demo',t.id.slice(1)+'.mp3'),id='l'+require('node:crypto').createHash('sha256').update(path).digest('hex').slice(0,32);
       return await src.media({id,src:'local',path},null,req);
     }
     if(parts[1]==='art')return await src.art(t,getConfig(t))||new Response(null,{status:404});
     return await src.media(t,getConfig(t),req,url.searchParams.get('pcm')==='1');
   }
   const path=resolve(ui,key),type=mime[extname(key)];
   if(!type || !path.startsWith(ui+sep))return new Response(null,{status:404});
   const bytes=await fs.promises.readFile(path);
   return new Response(bytes,{headers:{'Content-Type':type,'Content-Length':String(bytes.length),'X-Content-Type-Options':'nosniff'}});
 }catch{return new Response(null,{status:502})}
}
function cleanVoice(req){
 const {options,script,track,prev,next,intent,length,kind,fact,research,recent,moment,preview}=req;
 const get=t=>t?.id&&map.has(t.id)?src.publicTrack(map.get(t.id)):null;
 return {options,script:String(script||'').slice(0,2000),intent,kind,length,fact,research,moment,recent,preview,track:get(track),prev:get(prev),next:get(next)};
}
async function voiceKeys(options) {
 const set=ai.keys(keys);
 if(options.engine==='studio'&&options.studioMode!=='server')set.studio=studio.direct();
 return set;
}
let savingStudio=false;
async function saveStudio(p){
 if(savingStudio)throw Error('Ya se está comprobando la conexión con el estudio.');
 savingStudio=true;
 try{
   // Cada alta utiliza exclusivamente las credenciales de este formulario.
   // Se conserva la conexión anterior si falla la comprobación o el llavero.
   let c=null,list=[];
   if(p.remove!==true){
     c=studioVoice.connection(p);
     const probe=await speech.probeStudio({studio:c});
     Object.assign(c,{ondia:probe.ondia,voiceStudio:probe.voiceStudio,phone:probe.phone});
     list=probe.voices;
   }
   const sealed=c&&await encrypt(c);
   const data={...vault};
   if(sealed)data.studio=sealed;else delete data.studio;
   save('keys.json',data);vault=data;keys.studio=c;unavailable.delete('studio');
   return {config:summary().config,voices:list};
 }finally{savingStudio=false}
}
async function renderSpeech(payload){
 const {id}=payload;
 if(renders.has(id)||renders.size>=5)throw Error('La cabina está ocupada.');
 const ac=new AbortController();renders.set(id,ac);
 try{
  const req={...cleanVoice(payload),keys:await voiceKeys(payload.options),signal:ac.signal,dir:app.getPath('temp'),drafts,draftKey:id};
  ac.signal.throwIfAborted();
  const {engine,voice,rate}=req.options;
  const mode=ai.mode(speech.writerFor(req.options)||engine,req.options.scriptVariety);
  req.options={...req.options,scriptVariety:mode};
  let result;
  if(['piper','kokoro'].includes(engine)){
    const writer=speech.writerFor(req.options);
    let extra={}; if(writer && req.keys[writer]&&!req.preview)try{extra=await speech.writeWithSource(req);req.script=extra.script}catch{ac.signal.throwIfAborted();extra.warning='Se ha utilizado el guion local.'}
    result={...await models.render({engine,voice,rate,script:req.script,signal:req.signal}),...extra};
  }else result=await speech.render(req);
  ac.signal.throwIfAborted();
  result.scriptVariety=mode;
  if(result?.sourceUrl?.startsWith('https://'))credits.add(result.sourceUrl);
  return result;
 }catch(e){drafts.delete(id);throw e}
 finally{renders.delete(id)}
}
const miniCommands=['toggle','next','back','like','shuffle','reveal','seek','stop'];
let snapshot={},lastTitle='';
function desk(action,v){
 if(action==='reveal'){showMain();pop?.hide();return}
 emit('control',{action,v})
}
function openLyrics(){
 return require('./lyrics.cjs').createLyrics({dir:join(home,'lyrics'),emit,isWifi:wifi,origin:(t,s)=>src.lyrics(t,getConfig(t),s)});
}
async function transferBackup(exporting,password){
 if(backupBusy||libraryBusy||savingStudio||savingKeys)throw Error('Espera a que termine la operación en curso.');
 if(typeof password!=='string'||password.length<8||password.length>1024)throw Error('Usa una contraseña de entre 8 y 1024 caracteres.');
 const filters=[{name:'Copia cifrada de Ondia',extensions:['ondia']}];
 backupBusy=true;
 try{
   if(exporting){
     if(unavailable.size)throw Error('Hay claves bloqueadas. Desbloquea el llavero y vuelve a abrir Ondia para incluir todas las claves.');
     const out=await dialog.showSaveDialog(win,{title:'Exportar copia',buttonLabel:'Guardar copia',
       defaultPath:'Ondia-'+new Date().toISOString().slice(0,10)+'.ondia',filters});
     if(out.canceled||!out.filePath)return false;
     const [width,height]=win.getSize();
     const data=backup.capture({catalog,keys,listening:historyService().store.all(),state:{...state,...position},lyrics:await ls.preferences(),windowSize:{width,height}});
     await backupFiles.writeFile(out.filePath,data,password);
     return true;
   }
   const input=await dialog.showOpenDialog(win,{title:'Importar copia',buttonLabel:'Abrir copia',properties:['openFile'],filters});
   if(input.canceled||!input.filePaths.length)return false;
   const data=await backupFiles.readFile(input.filePaths[0],password);
   let local=catalog,plan=backup.prepare(data,{catalog:local,state,keys});
   if(plan.pending.length){
     const choice=await dialog.showMessageBox(win,{type:'question',message:'Hay música local sin vincular',
       detail:plan.pending.length+' canciones de la copia no se han encontrado en este Mac. Puedes elegir ahora sus carpetas para recuperar los favoritos y las listas. Los archivos permanecerán donde están.',
       buttons:['Cancelar','Elegir carpetas…','Continuar sin vincular'],defaultId:1,cancelId:0});
     if(choice.response===0)return false;
     if(choice.response===1){
       const paths=await choose(true);
       if(!paths.length)return false;
       const songs=await src.scanLocal(paths,n=>emit('reading',{kind:'local',n}),new AbortController().signal)
         .finally(()=>emit('reading',null));
       local={...catalog,locations:[...new Set([...catalog.locations,...paths])],
         tracks:[...new Map([...catalog.tracks,...songs].map(t=>[t.id,t])).values()]};
       plan=backup.prepare(data,{catalog:local,state,keys});
     }
   }
   const approval=await dialog.showMessageBox(win,{type:'warning',message:'¿Restaurar esta copia de Ondia?',
     detail:backup.describe(plan),buttons:['Cancelar','Restaurar copia'],defaultId:0,cancelId:0});
   if(approval.response!==1)return false;
   const applied=await backup.seal(plan,{catalog:local,vault,encrypt});
   if(closing)return false;
   persist();
   if(plan.listening.length)historyService().store.merge(plan.listening,{beforeCommit:()=>backupFiles.commit(home,applied)});
   else backupFiles.commit(home,applied);
   // No admitir los últimos eventos de guardado de la página anterior.
   reloading=true;loaded=false;
   state=applied.state;catalog=applied.catalog;vault=applied.vault;position={};playState={};
   for(const [name,value] of Object.entries(plan.added)){keys[name]=value;unavailable.delete(name)}
   for(const c of renders.values())c.abort();
   clearPrepared();cast.close();pop?.hide();snapshot={};lastTitle='';
   for(const source of ['subsonic','remote'])if(plan.added[source])src.clearStreaming(source);
   ls.close();ls=openLyrics();refresh();setTray(state.options.tray!==false);
   if(applied.window&&!win.isFullScreen()&&!win.isMaximized()){
     const {width,height}=screen.getDisplayMatching(win.getBounds()).workAreaSize;
     win.setSize(Math.min(width,applied.window.width),Math.min(height,applied.window.height));
   }
   win.reload();
   return true;
 }finally{backupBusy=false;flushFiles()}
}
async function control(action,p){
 const restored=reloading;
 if(reloading){
   if(action==='boot')reloading=false;
   else return;
 }
 if(backupBusy&&['scan','remove','studioSave','key','lyricMode','lyricPrefs'].includes(action))
   throw Error('Espera a que termine la copia.');

 if(action.startsWith('history'))return historyService().handle(action,p);
 if(action.startsWith('lab'))return studio.handle(action,p);
 if(action.startsWith('lyric'))return ls.handle(action,p);
 if(action.startsWith('model'))return models.handle(action,p);
 switch(action){
  case 'writer':
   if(p.kind==='translateLyrics'&&p.language!==lyricsLanguage())throw Error('Ha cambiado el idioma del Mac. Vuelve a abrir Ondia para usarlo.');
   return writerDesk.run(p,{keys:ai.keys(keys),state,tracks:active(),lyrics:ls});
  case 'writerCancel':if(typeof p.request==='string')writerDesk.cancel(p.request);return;
  case 'backupExport':case 'backupImport':return transferBackup(action==='backupExport',p.password);
  case 'castSearch':return cast.search();
  case 'castStart':return cast.start(p,snapshot);
  case 'castAudio':return cast.audio(p);
  case 'castTrack':return cast.track(p);
  case 'castControl':return cast.control(p);
  case 'castStop':return cast.stop(p.session);
  case 'boot':return {...summary(),state,restored,version:app.getVersion(),models:models.state(),platform:process.platform};
  case 'validateSoul':return speech.validateSoul(p.value,keys);
  case 'ready':loaded=true;flushFiles();break;
  case 'shareStory':{
    if(typeof p.png!=='string'||p.png.length>6000000||!p.png.startsWith('iVBORw0KGgo'))throw Error('Imagen no válida.');
    const folder=await fs.promises.mkdtemp(join(app.getPath('temp'),'ondia-story-'));
    const path=join(folder,'Ondia-Wrapped.png');
    await fs.promises.writeFile(path,Buffer.from(p.png,'base64'),{mode:0o600});
    const {ShareMenu}=require('electron');
    new ShareMenu({filePaths:[path]}).popup({window:win});
    setTimeout(()=>fs.promises.rm(folder,{recursive:true,force:true}).catch(()=>{}),3600000).unref();
    break;
  }
  case 'stationSearch':{
    const query=String(p.query||'').trim().slice(0,120);
    const filter=query?'name='+encodeURIComponent(query):'countrycode=ES';
    const valid=raw=>{try{const u=new URL(raw);return raw.length<2048&&u.protocol==='https:'&&!u.username&&!u.password}catch{return false}};
    for(const host of ['all','de1','fi1']){
      try{
        const result=await fetch('https://'+host+'.api.radio-browser.info/json/stations/search?'+filter+'&hidebroken=true&order=clickcount&reverse=true&limit=80',
           {headers:{'User-Agent':'Ondia/2.5.2 macOS',Accept:'application/json'},signal:AbortSignal.timeout(6000)});
        if(!result.ok)continue;
        const stations=await result.json();
        if(!Array.isArray(stations))continue;
        return stations.slice(0,80).map(x=>({url:valid(x.url_resolved)?x.url_resolved:x.url,name:String(x.name||'').trim().slice(0,140),info:[x.countrycode,x.codec].filter(Boolean).join(' · ')})).filter(s=>s.name&&valid(s.url));
      }catch{}
    }
    throw Error('No se pudo consultar el directorio.');
  }
  case 'save':state=p;position={};clearTimeout(stateTimer);stateTimer=setTimeout(persist,450);break;
  case 'clock':position={position:p.ms};if(Date.now()-(playState.saved||0)>8000){persist();playState.saved=Date.now()}break;
  case 'scan':return scan(p.kind,p);
  case 'abortScan':libraryBusy?.abort();break;
  case 'remove':return remove(p.kind,p.id);
  case 'priority':return ls.priority(p.id);
  case 'precache':return src.precache(p,map,getConfig,status=>emit('streamCache',status));
  case 'studioSave':return saveStudio(p);
  case 'voices':return speech.voices(p.engine,await voiceKeys(p),AbortSignal.timeout(20000));
  case 'render':return renderSpeech(p);
  case 'abortVoice':renders.get(p.id)?.abort();drafts.delete(p.id);break;
  case 'account':return accountAction(p);
  case 'key':{
    const {name}=p;if(!['openai','magnific','eleven','gemini','grok'].includes(name))throw Error('Servicio desconocido.');
    let value=p.value.trim();if(value&&!/^[!-~]{1,2048}$/.test(value))throw Error('Comprueba la clave.');
    savingKeys++;
    try{
      const sealed=value?await encrypt(value):'';
      const data={...vault};if(value)data[name]=sealed;else delete data[name];
      save('keys.json',data);vault=data;keys[name]=value;unavailable.delete(name);clearPrepared();
      if(['openai','gemini','grok'].includes(name))ai.changed(name);
      return summary().config
    }finally{savingKeys--}
  }
  case 'music':return shell.openExternal(src.musicPage(p));
  case 'credit':if(credits.has(p.url)||/^https:\/\/(www\.)?(loc\.gov|grammy\.com|rockhall\.com|bbc\.com|britannica\.com)\//.test(p.url))return shell.openExternal(p.url);break;
  case 'mini':return togglePop();
  case 'trayVisible':setTray(!!p.visible);break;
  case 'snapshot':
    snapshot=p;cast.update(snapshot);
    if(pop?.isVisible())pop.webContents.send('event','snapshot',p);
    if(lastTitle!==p.title){lastTitle=p.title;tray?.setToolTip('Ondia · '+p.title+' · '+p.artist);win.setTitle('Ondia — '+p.title)}
    break;
  default:throw Error('Acción no disponible.');
 }
}
function safeError(e){
 const s=String(e?.message||'');
 if(!s||s.length>350||/https?:|\/Users\/|[?&](apiKey|p|u|s|t)=|sk-|Bearer |Authorization|^\w+Error/.test(s))return 'No se pudo completar la operación. Revisa el acceso y vuelve a intentarlo.';
 return s;
}
ipcMain.handle('call',async(e,a,p={})=>{
 try{
  if(e.sender===pop?.webContents){
    if(a==='current')return {data:snapshot};
    if(a==='control'&&miniCommands.includes(p.action)){desk(p.action,p.v);return {data:true}}
    throw Error('Acción no disponible.');
  }
  if(e.sender!==win?.webContents||!e.senderFrame.url.startsWith('ondia://desk/'))throw Error('Acceso denegado.');
  return {data:await control(a,p)}
 }catch(e){return {error:safeError(e)}}
});
ipcMain.on('history-final',(e,rows)=>{
 let ok=false;
 try{
  if(e.sender===win?.webContents&&e.senderFrame?.url.startsWith('ondia://desk/')){
   historyService().store.merge(rows,{live:true});
   ok=true;
  }
 }catch{}
 e.returnValue=ok;
});
ipcMain.on('drop',(e,f)=>{if(e.sender===win?.webContents&&Array.isArray(f)&&f.length)receive(f)});
function showMain(){if(win&&!win.isDestroyed()){if(win.isMinimized())win.restore();win.show();win.focus()}}
function setTray(show){
 if(!show){tray?.destroy();tray=null;pop?.hide();return}
 if(tray)return;
 try{
  const image=nativeImage.createFromPath(join(ui,'WaveTemplate.png')).resize({width:20,height:20});
  image.setTemplateImage(true);tray=new Tray(image);tray.setToolTip('Ondia');
  tray.on('click',togglePop);tray.on('right-click',()=>tray.popUpContextMenu(Menu.buildFromTemplate([{label:'Abrir Ondia',click:showMain},{label:'Reproducir o pausar',click:()=>desk('toggle')},{label:'Siguiente',click:()=>desk('next')},{type:'separator'},{label:'Salir de Ondia',click:()=>app.quit()}])));
 }catch{tray=null}
}
function togglePop(){
 if(pop?.isVisible()){pop.hide();return}
 if(!pop||pop.isDestroyed()){
   pop=new BrowserWindow({width:382,height:192,minWidth:382,minHeight:192,show:false,frame:false,resizable:false,alwaysOnTop:true,skipTaskbar:true,transparent:true,hasShadow:true,webPreferences:prefs});
   pop.loadURL('ondia://desk/mini.html');
   pop.on('blur',()=>pop?.hide());pop.on('closed',()=>pop=null);
 }
 const b=tray?.getBounds(),w=win.getBounds(),r=b&&b.width?b:{x:w.x+w.width-191,y:w.y+35,width:0,height:0};
 const space=screen.getDisplayNearestPoint({x:r.x,y:r.y}).workArea;
 const x=Math.max(space.x+6,Math.min(space.x+space.width-388,Math.round(r.x+r.width/2-191)));
 const y=r.y>space.y+space.height-200?r.y-198:Math.max(space.y+3,r.y+r.height+5);
 pop.setBounds({x,y:Math.round(y),width:382,height:192});pop.show();pop.webContents.send('event','snapshot',snapshot);
}
function menu(){
 const ctl=(label,accelerator,action)=>({label,accelerator,click:()=>{if(['library','dj','settings','search','radio'].includes(action))showMain();desk(action)}});
 const file=(label,accelerator,folder)=>({label,accelerator,click:()=>{showMain();scan('local',{folder}).catch(e=>emit('note',safeError(e)))}});
 Menu.setApplicationMenu(Menu.buildFromTemplate([
  {label:'Ondia',submenu:[{label:'Acerca de Ondia',role:'about'},ctl('Ajustes…','CmdOrCtrl+,','settings'),{type:'separator'},{role:'hide',label:'Ocultar Ondia'},{role:'hideOthers',label:'Ocultar las demás'},{role:'unhide',label:'Mostrar todas'},{type:'separator'},{label:'Salir de Ondia',role:'quit'}]},
  {label:'Archivo',submenu:[file('Añadir canciones…','CmdOrCtrl+O',false),file('Añadir carpeta…','CmdOrCtrl+Shift+O',true),{type:'separator'},{label:'Cerrar ventana',role:'close'}]},
  {label:'Edición',submenu:['undo','redo','cut','copy','paste','selectAll'].map((role,i)=>({role,label:['Deshacer','Rehacer','Cortar','Copiar','Pegar','Seleccionar todo'][i]}))},
  {label:'Reproducción',submenu:[ctl('Reproducir o pausar','CmdOrCtrl+Enter','toggle'),ctl('Anterior','CmdOrCtrl+Left','back'),ctl('Siguiente','CmdOrCtrl+Right','next'),ctl('Mezclar','CmdOrCtrl+S','shuffle'),ctl('Favorita','CmdOrCtrl+L','like'),ctl('Habla ahora','CmdOrCtrl+Shift+D','speak')]},
  {label:'Ver',submenu:[ctl('Buscar','CmdOrCtrl+F','search'),ctl('En el aire','CmdOrCtrl+1','radio'),ctl('Biblioteca','CmdOrCtrl+2','library'),ctl('Mi DJ','CmdOrCtrl+3','dj'),{label:'Minirreproductor',accelerator:'CmdOrCtrl+Shift+M',click:togglePop},{type:'separator'},{role:'togglefullscreen',label:'Pantalla completa'}]},
  {label:'Ventana',submenu:[{role:'minimize',label:'Minimizar'},{role:'zoom',label:'Ampliar'},{role:'front',label:'Traer al frente'}]}
 ]));
}
if(!primary){app.quit()}
else{
 app.on('second-instance',showMain);
 app.on('before-quit',()=>writerDesk.cancel());
 app.on('activate',showMain);
 app.on('before-quit',()=>listening?.sync.stop());
 app.on('will-quit',()=>{try{listening?.store.close()}catch{}});
 app.on('window-all-closed',()=>{if(process.platform!=='darwin')app.quit()});
 app.on('before-quit',()=>{closing=true;cast.close();persist();libraryBusy?.abort();for(const c of renders.values())c.abort();ls?.close();models?.close();studio.close();src.close?.()});
 app.on('web-contents-created',(_,wc)=>{wc.setWindowOpenHandler(()=>({action:'deny'}));wc.on('will-navigate',e=>e.preventDefault());wc.on('will-attach-webview',e=>e.preventDefault())});
 app.whenReady().then(async()=>{
  session.defaultSession.setPermissionRequestHandler((wc,p,cb)=>cb(false));
  protocol.handle('ondia',resource);
  await loadKeys();
  accounts=sessions({read,save,seal:encrypt,unseal:async v=>JSON.parse((await safeStorage.decryptStringAsync(Buffer.from(v,'base64'))).result),
   open:url=>shell.openExternal(url)});
  await accounts.load();
  ai=createAI({read,save,accounts});
  app.on('before-quit',()=>accounts.cancel());
  if(state.options?.soul){
   try{state.options.soul=speech.validateSoul(state.options.soul,keys)}
   catch{delete state.options.soul}
  }
  models=require('./models.cjs').createModels({dir:join(home,'voluntary-models'),emit});
  ls=openLyrics();
  refresh();
  try{
    listening=await require('./history-actions.cjs').createHistory({home,window:()=>win,tracks:()=>[...map.values()],
      encrypt,decrypt:async secret=>JSON.parse((await safeStorage.decryptStringAsync(Buffer.from(secret,'base64'))).result),
      notify:message=>emit('note',message)});
  }catch{ /* La radio sigue funcionando y Estadísticas muestra el error. */ }
  const bounds=read('window.json',{width:1300,height:850});
  win=new BrowserWindow({title:'Ondia',width:bounds.width,height:bounds.height,minWidth:920,minHeight:654,show:false,titleBarStyle:'hiddenInset',trafficLightPosition:{x:19,y:21},backgroundColor:'#141416',webPreferences:prefs});
  win.webContents.on('render-process-gone',cast.close);
  win.webContents.on('render-process-gone',()=>writerDesk.cancel());
  win.webContents.on('destroyed',cast.close);
  win.webContents.on('did-start-navigation',(_e,details,inPlace,main)=>{
    if((details?.isMainFrame??main)&&!(details?.isSameDocument??inPlace))cast.close();
  });
  win.on('close',e=>{if(!closing&&process.platform==='darwin'){e.preventDefault();win.hide()}});
  win.on('resize',()=>{if(!win.isFullScreen()&&!win.isMaximized())try{const [width,height]=win.getSize();save('window.json',{width,height})}catch{}});
  win.on('enter-full-screen',()=>emit('fullscreen',true));win.on('leave-full-screen',()=>emit('fullscreen',false));
  win.once('ready-to-show',showMain);
  menu();setTray(state.options?.tray!==false);
  await win.loadURL('ondia://desk/index.html');
 }).catch(e=>{dialog.showErrorBox('No se pudo iniciar Ondia',safeError(e));app.quit()});
}

