'use strict';
// Mismos paquetes de voz y huellas SHA-256 que Ondia 1.7 para Android.
// Ninguna selección que proceda de la interfaz se usa como ruta o URL.
const fs=require('node:fs');
const {promises: fsp}=fs;
const {join,resolve}=require('node:path');
const {createHash}=require('node:crypto');
const {pipeline}=require('node:stream/promises');
const {spawn,fork}=require('node:child_process');

const common={
  'espeak-ng-data/phondata':550424,
  'espeak-ng-data/phonindex':39074,
  'espeak-ng-data/phontab':55796,
  'espeak-ng-data/es_dict':49252,
  'espeak-ng-data/lang/roa/es':63
};
const packs={
  kokoro:{
    name:'Kokoro 82M', base:'kokoro-multi-lang-v1_0', bytes:349886476, free:800,
    digest:'60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4',
    files:{...common,'model.onnx':325560556,'voices.bin':28200960,'tokens.txt':687},
    extract:['model.onnx','voices.bin','tokens.txt','espeak-ng-data','LICENSE','README.md'],
    voices:[['alex','Álex',29],['dora','Dora',28],['santa','Santa',53]]
  },
  piper:{
    name:'Piper', base:'vits-piper-es_ES-sharvard-medium-int8', bytes:23477120, free:70,
    digest:'bf5507cbdedea650365bd6175b3164a8ecca5847533ddf97afcba9d76ea599d1',
    files:{...common,'es_ES-sharvard-medium.onnx':21992219,'tokens.txt':921},
    extract:['es_ES-sharvard-medium.onnx','es_ES-sharvard-medium.onnx.json','tokens.txt','espeak-ng-data','MODEL_CARD'],
    voices:[['1','Voz femenina',1],['0','Voz masculina',0]]
  }
};
const redirects=new Set(['github.com','release-assets.githubusercontent.com','objects.githubusercontent.com','github-releases.githubusercontent.com']);
const engineNames=Object.keys(packs);
const cancelled=()=>new DOMException('Locución cancelada.','AbortError');
const invalid=()=>new Error('El archivo no coincide con el paquete de voces de Ondia.');
function requireEngine(name){
  if(!engineNames.includes(name))throw Error('Elige Kokoro o Piper.');
  return packs[name];
}
function ready(path,pack){
  try{
    if(!fs.lstatSync(path).isDirectory() || !fs.lstatSync(join(path,'ok-'+pack.digest)).isFile())return false;
    return Object.entries(pack.files).every(([file,bytes])=>{
      const s=fs.lstatSync(join(path,file));return s.isFile() && s.size===bytes;
    });
  }catch{return false;}
}
function downloadURL(pack){return 'https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/'+pack.base+'.tar.bz2';}
async function request(pack,signal) {
  let url=new URL(downloadURL(pack));
  for(let n=0;n<5;n++){
    signal.throwIfAborted();
    if(url.protocol!=='https:' || !redirects.has(url.hostname) || url.username || url.password || url.port)throw Error('El destino de la descarga no es válido.');
    const res=await fetch(url,{signal,redirect:'manual',credentials:'omit',
      headers:{'Accept-Encoding':'identity','User-Agent':'Ondia/1.0 macOS'}});
    if(res.status===200 && res.body){
      const size=res.headers.get('content-length');
      if(size && Number(size)!==pack.bytes){await res.body.cancel();throw invalid();}
      return res.body;
    }
    await res.body?.cancel();
    if(![301,302,303,307,308].includes(res.status)||!res.headers.get('location'))
      throw Error('GitHub no ha entregado el modelo (HTTP '+res.status+'). Puedes importar el paquete original.');
    url=new URL(res.headers.get('location'),url);
  }
  throw Error('Demasiadas redirecciones al descargar la voz.');
}
// Se descomprime el TAR original únicamente después de verificar longitud y SHA-256.
// Las rutas relativas están fijadas en el programa, igual que el hash del paquete.
async function extract(file,out,pack,signal){
  signal.throwIfAborted();
  const args=['-xjf',file,'-C',out,'--strip-components','1',...pack.extract.map(name=>pack.base+'/'+name)];
  await new Promise((ok,fail)=>{
    const task=spawn('/usr/bin/tar',args,{stdio:'ignore',env:{PATH:'/usr/bin:/bin',LC_ALL:'C',COPYFILE_DISABLE:'1'}});
    const stop=()=>task.kill();
    signal.addEventListener('abort',stop,{once:true});
    task.on('error',()=>fail(Error('No se pudo iniciar el descompresor de macOS.')));
    task.once('close',code=>{
      signal.removeEventListener('abort',stop);
      if(signal.aborted)fail(cancelled());
      else if(code!==0)fail(Error('No se pudo extraer el modelo de voz. Comprueba el espacio disponible.'));
      else ok();
    });
  });
}
function installError(e){
  if(e.code==='ENOSPC')return 'No queda espacio para instalar el modelo.';
  if(e.code || e instanceof TypeError || e.name==='TimeoutError')return 'No se pudo instalar la voz. Comprueba la red y el espacio disponible o importa el paquete original.';
  return e.message;
}

function createModels({dir,emit=()=>{}}){
  const root=join(resolve(dir),'voces-locales');
  const target=engine=>join(root,engine);
  const old=engine=>join(root,engine+'.anterior');
  const work=engine=>join(root,engine+'.parcial');
  function storage(){
    fs.mkdirSync(root,{recursive:true,mode:0o700});
    if(!fs.lstatSync(root).isDirectory())throw Error('La carpeta de voces no está disponible.');
  }
  let closed=false;
  const states={};
  // El inicio nunca falla por un paquete de voces incompleto.
  for(const name of engineNames){
    const pack=packs[name];
    let installed=false;
    try{
      storage();
      if(!fs.existsSync(target(name)) && ready(old(name),pack))fs.renameSync(old(name),target(name));
      installed=ready(target(name),pack);
    }catch{}
    states[name]={
      installed,busy:false,percent:installed?100:0,error:'',phase:'',bytes:pack.bytes,
      name:pack.name,freeMB:pack.free,url:downloadURL(pack),
      voices:pack.voices.map(([id,n])=>({id,name:n,lang:name==='kokoro'?'es':'es-ES'}))
    };
  }
  const state=()=>structuredClone(states);
  function update(engine,patch){
    Object.assign(states[engine],patch);
    if(!closed)emit('models',state());
  }
  let job=null;
  async function install(engine,importPath,controller) {
    const pack=packs[engine];
    const signal=controller.signal;
    const tmp=work(engine),archive=join(tmp,'paquete.tar.bz2'),stage=join(tmp,'datos');
    let owns=false,timer;
    try{
      storage();
      await fsp.rm(tmp,{recursive:true,force:true});
      await fsp.mkdir(tmp,{mode:0o700});owns=true;
      const stats=await fsp.statfs(root);
      if(stats.bavail*stats.bsize<pack.free*1e6)throw Error('Deja al menos '+pack.free+' MB libres para instalar '+pack.name+'.');
      const hash=createHash('sha256');
      let n=0,last=0;
      const timeout=new AbortController();
      const refresh=()=>{
        clearTimeout(timer);
        timer=setTimeout(()=>timeout.abort(),60000);
        timer.unref();
      };
      const composite=AbortSignal.any([signal,timeout.signal]);
      refresh();
      let input;
      if(importPath){
        const stat=await fsp.stat(importPath);
        if(!stat.isFile() || stat.size!==pack.bytes)throw invalid();
        input=fs.createReadStream(importPath);
      }else input=await request(pack,composite);
      await pipeline(input,async function*(source){
        for await(const buf of source){
          composite.throwIfAborted();
          n+=buf.length;
          if(n>pack.bytes)throw invalid();
          refresh();hash.update(buf);
          const pct=Math.floor(n*85/pack.bytes);
          if(pct>last){last=pct;update(engine,{percent:pct});}
          yield buf;
        }
      },fs.createWriteStream(archive,{flags:'wx',mode:0o600}),{signal:composite});
      clearTimeout(timer);
      if(n!==pack.bytes || hash.digest('hex')!==pack.digest)throw invalid();
      signal.throwIfAborted();
      update(engine,{phase:'extract',percent:87});
      await fsp.mkdir(stage,{mode:0o700});
      await extract(archive,stage,pack,signal);
      update(engine,{phase:'verify',percent:98});
      await fsp.writeFile(join(stage,'ok-'+pack.digest),'',{flag:'wx',mode:0o600});
      if(!ready(stage,pack))throw invalid();
      await fsp.rm(old(engine),{recursive:true,force:true});
      signal.throwIfAborted();
      // Sustitución atómica en el mismo volumen. Si falla, se repone la copia anterior.
      if(fs.existsSync(target(engine)))fs.renameSync(target(engine),old(engine));
      try{fs.renameSync(stage,target(engine));}catch(e){
        if(fs.existsSync(old(engine)))fs.renameSync(old(engine),target(engine));
        throw e;
      }
      await fsp.rm(old(engine),{recursive:true,force:true}).catch(()=>{});
      return '';
    }catch(e){return signal.aborted?'':installError(e);}
    finally{
      clearTimeout(timer);
      if(owns)await fsp.rm(tmp,{recursive:true,force:true}).catch(()=>{});
    }
  }

  // Serializar trabajos, mantener un solo modelo residente y cancelar en curso
  // matando únicamente el proceso de inferencia, sin tocar el reproductor.
  let child=null,active=null,id=0,idle;
  const queue=[];
  function unload(){
    clearTimeout(idle);
    const c=child;child=null;
    try{c?.process.kill();}catch{}
  }
  function finish(item,error,result){
    if(item.done)return;
    item.done=true;
    clearTimeout(item.timer);
    item.signal?.removeEventListener('abort',item.abort);
    if(active===item)active=null;
    if(error)item.reject(error);else item.resolve(result);
    queueMicrotask(run);
  }
  function stop(item){
    if(active===item)unload();
    const i=queue.indexOf(item);
    if(i>=0)queue.splice(i,1);
    finish(item,cancelled());
  }
  function launch(engine){
    const file=join(__dirname,'model-runtime','synthesize.cjs');
    const electron=process.versions.electron && process.type==='browser';
    const proc=electron
      ? require('electron').utilityProcess.fork(file,[],{serviceName:'Ondia · Voz local',stdio:'ignore'})
      : fork(file,[],{stdio:['ignore','ignore','ignore','ipc'],serialization:'advanced',execArgv:[]});
    child={engine,process:proc};
    const fail=()=>{
      if(child?.process!==proc)return;
      unload();
      if(active)finish(active,Error('No se pudo iniciar el motor de voz local.'));
    };
    proc.once('exit',fail);
    proc.on('error',fail);
    proc.on('message',result=>{
      if(child?.process!==proc || !active || result?.id!==active.id)return;
      if(result.failed || !(result.data instanceof Uint8Array) || result.data.length<44){
        unload();finish(active,Error('El modelo no pudo leer esta intervención.'));
        return;
      }
      finish(active,null,{data:Buffer.from(result.data),mime:'audio/wav',script:active.script});
    });
  }
  function run(){
    if(closed || active)return;
    clearTimeout(idle);
    if(!queue.length){
      if(child){idle=setTimeout(unload,8*60*1000);idle.unref();}
      return;
    }
    const item=active=queue.shift();
    try{
      if(child && child.engine!==item.engine)unload();
      if(!child)launch(item.engine);
      const message={id:item.id,engine:item.engine,root:target(item.engine),sid:item.sid,rate:item.rate,script:item.script};
      item.timer=setTimeout(()=>{
        if(item===active){unload();finish(item,Error('El motor de voz ha tardado demasiado.'));}
      },120000);
      if(child.process.postMessage)child.process.postMessage(message);
      else child.process.send(message);
    }catch{
      unload();finish(item,Error('No se pudo iniciar el motor de voz local.'));
    }
  }
  async function render({engine,voice,rate=1,script,signal}){
    const pack=requireEngine(engine);
    if(closed || signal?.aborted)throw cancelled();
    if(!states[engine].installed || states[engine].phase==='remove')throw Error('Instala '+pack.name+' para escuchar esta voz.');
    if(queue.length>=12)throw Error('Hay demasiadas locuciones pendientes.');
    const sid=(pack.voices.find(([name])=>name===String(voice))||pack.voices[0])[2];
    script=String(script??'').normalize('NFC').replace(/[\p{Cc}\s]+/gu,' ').replace(/\.{3,}/g,'…').trim();
    if(!script || script.length>1500 || !/[\p{L}\p{N}]/u.test(script))throw Error('Revisa la extensión del guion.');
    return new Promise((resolve,reject)=>{
      const item={id:++id,engine,sid,rate:Number(rate)||1,script,signal,resolve,reject};
      item.abort=()=>stop(item);
      signal?.addEventListener('abort',item.abort,{once:true});
      queue.push(item);run();
    });
  }
  async function handle(action,payload={}){
    if(action==='modelState')return state();
    if(closed)throw cancelled();
    const engine=payload.engine;
    const pack=requireEngine(engine);
    if(action==='modelCancel'){
      if(job?.engine===engine)job.controller.abort();
      return state();
    }
    if(job)throw Error('Espera a que termine el otro paquete.');
    if(action==='modelRemove'){
      job={engine,controller:new AbortController()};
      update(engine,{busy:true,phase:'remove',error:''});
      for(const item of [...queue])if(item.engine===engine)stop(item);
      if(active?.engine===engine)stop(active);
      if(child?.engine===engine)unload();
      let error='';
      try{
        storage();
        for(const path of [work(engine),old(engine),target(engine)])await fsp.rm(path,{recursive:true,force:true});
      }catch{error='No se pudo eliminar el paquete de voz.';}
      job=null;
      const installed=ready(target(engine),pack);
      update(engine,{installed,percent:installed?100:0,error,busy:false,phase:''});
      return state();
    }
    if(action!=='modelInstall' && action!=='modelImport')throw Error('Acción de voz desconocida.');
    let importPath;
    if(action==='modelImport'){
      const {dialog}=require('electron');
      const picked=await dialog.showOpenDialog({title:'Importar '+pack.name,buttonLabel:'Importar',
        properties:['openFile'],filters:[{name:pack.base+'.tar.bz2',extensions:['bz2']}]});
      if(picked.canceled || !picked.filePaths[0])return state();
      if(job || closed)throw Error('Hay otra operación en curso.');
      importPath=picked.filePaths[0];
    }
    const controller=new AbortController();
    job={engine,controller};
    update(engine,{error:'',busy:true,percent:0,phase:importPath?'import':'download'});
    install(engine,importPath,controller).then(error=>{
      job=null;
      const installed=ready(target(engine),pack);
      update(engine,{error,busy:false,percent:installed?100:0,phase:'',installed});
    });
    return state();
  }
  function close(){
    closed=true;job?.controller.abort();
    for(const item of [...queue])stop(item);
    if(active)stop(active);
    unload();
  }
  return {state,handle,render,close};
}

module.exports={createModels};
