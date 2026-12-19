'use strict';
const fs=require('node:fs'),fsp=fs.promises,{join}=require('node:path');
const os=require('node:os');
const {randomBytes}=require('node:crypto');
const files=require('./studio/install.cjs');
const {VoiceWorker,audioInfo}=require('./studio/engine.cjs');
const {importedSlices,tooLong,LIMIT,RATE}=require('./studio/slice.cjs');
const {addresses,openServer,speechRequest}=require('./studio/server.cjs');
const {VoiceQueue}=require('./studio/queue.cjs');

const presenters=[
 ['luna','Luna · Cercana','adult woman, warm and clear, smiling conversational tone',112],
 ['bruno','Bruno · Nocturno','mature man, deep soft voice, intimate relaxed late-night radio',307],
 ['vera','Vera · Eléctrica','young adult woman, bright lively pop-rock host, quick and playful',583],
 ['leo','Leo · Cómplice','adult man, medium pitch, lightly raspy, friendly dry humour',719]
].map(([id,name,tone,seed])=>({id,name,description:'Peninsular Spanish from Spain, '+tone,seed}));
const referenceText='Llevo toda la mañana tarareando este estribillo. A ver cuánto te dura a ti.';
const random=()=>randomBytes(8).toString('hex');
const clean=(s,max)=>String(s||'').replace(/[\p{C}\s]+/gu,' ').replace(/[()（）]/g,'').trim().slice(0,max);
const ownId=s=>typeof s==='string'&&/^v_[0-9a-f]{16}$/.test(s);
const ownName=s=>clean(s,38);
// Limit temporary, decoded mono PCM. A compressed file's byte count tells
// us nothing useful about how long its recording is.
const normalizedMax=2*RATE*LIMIT+1024*1024;
async function convert(src,dest){
 const abort=new AbortController();
 const guard=setInterval(()=>{
  fsp.stat(dest).then(info=>{if(info.size>normalizedMax)abort.abort()}).catch(()=>{});
 },100);
 try{
  await files.run('/usr/bin/afconvert',['-f','WAVE','-d','LEI16@16000','-c','1',src,dest],abort.signal,undefined,45000);
 }catch{throw Error(abort.signal.aborted?tooLong:'No se pudo convertir el audio. Prueba con un WAV o M4A sin protección.')}
 finally{clearInterval(guard)}
}
async function loadClip(file,source){
 const meta=await fsp.stat(file);
 if(!meta.isFile())throw Error('Elige un archivo de audio.');
 if(meta.size>normalizedMax)throw Error(tooLong);
 if(source)return importedSlices(await fsp.readFile(file),source);
 const buf=await fsp.readFile(file),info=audioInfo(buf);
 if(info.rate!==RATE||info.duration<.5||info.duration>26)
  throw Error('La muestra generada no tiene la duración esperada. Vuelve a probar.');
 return buf;
}
module.exports=function createStudio({home,dialog,emit=()=>{},getWindow,adapters={}}){
 const base=join(home,'Estudio'),dir=join(base,'vox2'),profiles=join(base,'voces');
 const isReady=()=> (adapters.installed||files.installed)(dir);
 const transcode=adapters.convert||convert;
 const profilePath=id=>join(profiles,id+'.wav');
 const index=join(profiles,'catalogo.json');
 fs.mkdirSync(profiles,{recursive:true,mode:0o700});
 let custom=[],preview=null,imported=null,edit=0;
 function discard(){
  edit++;preview=null;imported=null;
  authoring?.abort(Error('La referencia de voz ha cambiado.'));
 }
 function selectClip(choices,index){
  discard();
  imported={choices,index};
  return {...choices[index],number:index+1,count:choices.length};
 }
 try{
  const catalog=JSON.parse(fs.readFileSync(index,'utf8'));
  custom=catalog.filter(x=>ownId(x.id)&&ownName(x.name)&&fs.existsSync(profilePath(x.id)))
   .map(x=>({id:x.id,name:ownName(x.name),designed:x.designed===true}));
 }catch{}
 function persist(rows){
  fs.writeFileSync(index+'.new',JSON.stringify(rows),{mode:0o600});fs.renameSync(index+'.new',index);custom=rows;
 }
 const list=()=>[...presenters,...custom].map(({id,name})=>({id,name,language:'es-ES'}));
 let local,remote,opening,sharing=false,installing,progress=0,message='',speech='',closed=false;
 const queue=new VoiceQueue(),instance=random();
 let generation=0,authoring=null;
 const state=()=>({installed:isReady(),partial:fs.existsSync(dir),busy:!!installing,progress,message,speech,
   foreground:!!queue.active?.interactive,
   canInstall:process.platform==='darwin'&&process.arch==='arm64'&&Number(os.release().split('.')[0])>=23,
   ram:Math.round(os.totalmem()/1073741824),addresses:addresses(),sharing:remote?.url||'',
   profiles:custom.map(x=>({...x})),hasClip:!!imported});
 const update=()=>{if(!closed)emit('labProgress',state())};
 const worker=adapters.worker||new VoiceWorker(dir,s=>{speech=s;update()});
 function ready(){
  if(closed||!isReady())throw Error('Instala VoxCPM2 en Mi DJ para usar esta voz.');
 }
 async function asReference(input,created){
  const temp=await fsp.mkdtemp(join(base,'clip-'));
  try{
   let src=input;
   if(Buffer.isBuffer(src)){src=join(temp,'entrada.wav');await fsp.writeFile(src,input,{mode:0o600})}
   const file=join(temp,'salida.wav');
   await transcode(src,file);
   return await loadClip(file,created?null:src);
  }finally{await fsp.rm(temp,{recursive:true,force:true}).catch(()=>{})}
 }
 async function anchor(description,seed,signal){
  const wav=await worker.generate({text:referenceText,description,seed,speed:1,instructions:'',reference:null},signal);
  signal.throwIfAborted();
  return asReference(wav,true);
 }
 async function render(args,signal,interactive=false){
  ready();
  const row=[...presenters,...custom].find(x=>x.id===(args.voice==='default'?'luna':args.voice));
  if(!row)throw Error('Elige una voz del catálogo.');
  return queue.submit(async turn=>{
   ready();
   const ref=row.id==='luna'?join(__dirname,'studio','luna-ref.wav'):profilePath(row.id);
   if(row.description&&!fs.existsSync(ref)){
    const clip=await anchor(row.description,row.seed,turn);
    turn.throwIfAborted();
    await fsp.writeFile(ref+'.new',clip,{mode:0o600});await fsp.rename(ref+'.new',ref);
   }
   turn.throwIfAborted();
   if(!fs.existsSync(ref))throw Error('La muestra del perfil ya no está disponible.');
   return worker.generate({text:args.text,reference:ref,instructions:args.instructions||'Conversational radio, Spanish from Spain',
     speed:args.speed,description:'',seed:randomBytes(4).readUInt32LE()&0x7fffffff},turn);
  },signal,interactive);
 }
 // The local player can pass cancellation and priority straight to the
 // model. No port, key or untrusted renderer data is needed for this link.
 function direct(){
  ready();
  return {ondia:true,session:instance+'-'+generation,list,
   synthesize:(body,signal,interactive)=>{
    const args=speechRequest(body);
    if(!args)throw Error('Comprueba la voz y el texto de la prueba.');
    return render(args,signal,interactive);
   }};
 }
 async function connect(){
  ready();
  if(!local){
   if(!opening){
    const epoch=generation;
    opening=openServer({host:'127.0.0.1',port:adapters.port??3976,voices:list,render}).then(s=>{
     if(closed||epoch!==generation){s.close();throw Error('El servicio de voz se ha detenido.')}
     return local=s;
    }).finally(()=>{opening=null});
   }
   await opening;
  }
  return {url:local.url,token:local.token,ondia:true};
 }
 function stop(){
  generation++;local?.close();local=null;remote?.close();remote=null;
  queue.stop();worker.quit();discard();
 }
 function close(){
  closed=true;installing?.abort();stop();
 }
 async function confirm(title,detail,verb){
  if(!dialog)return false;
  const answer=await dialog.showMessageBox(getWindow(),{type:'question',message:title,detail,buttons:['Cancelar',verb],defaultId:0,cancelId:0});
  return answer.response===1;
 }
 async function install(){
  if(installing||isReady())return state();
  if(!await confirm('Instalar VoxCPM2 en este Mac','Se descargarán Python, el motor y los pesos de OpenBMB desde PyPI, GitHub y Hugging Face. Reserva 9 GB. La generación se hace aquí. Puedes detener la instalación y retomarla más tarde.','Instalar'))return state();
  if(installing||isReady()||closed)return state();
  const ac=installing=new AbortController();
  progress=0;message='Preparando la instalación…';update();
  files.install(dir,ac.signal,(m,f)=>{message=m;progress=f;update()}).then(()=>{
   message='VoxCPM2 está listo. La primera locución puede tardar un poco más.';progress=1;
  }).catch(e=>{message=ac.signal.aborted?'Instalación detenida. Puedes continuar la descarga.':e.message;progress=0})
  .finally(()=>{installing=null;update()});
  return state();
 }
 async function createPreview(p){
  ready();
  if(authoring)throw Error('Ya se está preparando una prueba.');
  const clip=p.fromClip&&imported?imported.choices[imported.index].data:null;
  const revision=edit;
  if(p.fromClip&&!clip)throw Error('Elige una muestra de tu voz.');
  const description=clean(p.description,320);
  if(!clip&&description.length<5)throw Error('Describe el timbre que buscas.');
  const task=authoring=new AbortController();preview=null;
  try{
   return await queue.submit(async signal=>{
    const seed=randomBytes(4).readUInt32LE()&0x7fffffff;
    const ref=clip||await anchor(description,seed,signal);
    signal.throwIfAborted();
    const tmp=await fsp.mkdtemp(join(base,'prueba-'));
    try{
     const reference=join(tmp,'voz.wav');
     await fsp.writeFile(reference,ref,{mode:0o600});
     const wav=await worker.generate({text:'Hay un detalle en esta canción que siempre se me escapa. Hoy voy a estar pendiente.',
       instructions:clean(p.instructions,200)||'Warm conversational delivery, Spanish from Spain',reference,speed:1,seed:seed+1,description:''},signal);
     signal.throwIfAborted();
     if(revision!==edit)throw Error('La referencia de voz ha cambiado.');
     preview={nonce:random(),ref,designed:!clip};
     return {nonce:preview.nonce,data:wav};
    }finally{await fsp.rm(tmp,{recursive:true,force:true}).catch(()=>{})}
   },task.signal,true);
  }finally{if(authoring===task)authoring=null}
 }
 async function handle(action,p={}){
  switch(action){
   case 'labState':return state();
   case 'labInstall':return install();
   case 'labCancel':installing?.abort();return state();
   case 'labRemove':{
    if(installing||authoring)throw Error('Espera a que termine el proceso en curso.');
    if(await confirm('¿Retirar el motor de voz?','Se eliminarán VoxCPM2, sus descargas y su entorno privado. Tus perfiles se conservan. Se cerrará la conexión del móvil.','Retirar')){
     if(installing||authoring)throw Error('Espera a que termine el proceso en curso.');
     stop();message='Retirando el motor…';progress=0;
     const trash=join(base,'retirar-'+random());if(fs.existsSync(dir))fs.renameSync(dir,trash);
     await fsp.rm(trash,{recursive:true,force:true});message='Motor retirado.';update();
    }
    return state()
   }
   case 'labChoose':{
    ready();
    if(!p.consent)throw Error('Confirma que es tu voz o que tienes permiso para utilizarla.');
    const revision=edit;
    const {canceled,filePaths}=await dialog.showOpenDialog(getWindow(),{title:'Elige una grabación de hasta 2 minutos',
     properties:['openFile'],filters:[{name:'Audio',extensions:['wav','aif','aiff','m4a','mp3','caf','flac','aac']}]});
    if(canceled||!filePaths?.length||revision!==edit)return null;
    const file=filePaths[0],s=await fsp.stat(file);
    if(!s.isFile())throw Error('Elige un archivo de audio.');
    const choices=await asReference(file,false);
    if(revision!==edit)return null;
    return selectClip(choices,0);
   }
   case 'labAnother':{
    ready();
    if(!p.consent||!imported)throw Error('Elige primero un audio con permiso.');
    return selectClip(imported.choices,(imported.index+1)%imported.choices.length);
   }
   case 'labPreview':return createPreview(p);
   case 'labStopPreview':authoring?.abort(Error('Prueba cancelada.'));return true;
   case 'labDiscard':discard();return true;
   case 'labSave':{
    if(!preview||p.nonce!==preview.nonce)throw Error('Prueba la voz antes de guardarla.');
    const name=ownName(p.name);
    if(!name||[...presenters,...custom].some(x=>x.name.toLowerCase()===name.toLowerCase()))throw Error('Elige otro nombre para el perfil.');
    if(custom.length>=50)throw Error('Ya tienes 50 perfiles. Elimina uno para continuar.');
    const row={id:'v_'+random(),name,designed:preview.designed},file=profilePath(row.id);
    fs.writeFileSync(file,preview.ref,{flag:'wx',mode:0o600});
    try{persist([...custom,row])}catch(e){fs.unlinkSync(file);throw e}
    discard();update();return row;
   }
   case 'labExport':{
    const row=custom.find(v=>v.id===p.id);
    if(!row)throw Error('Selecciona uno de tus perfiles.');
    const ref=profilePath(row.id);
    const {canceled,filePath}=await dialog.showSaveDialog(getWindow(),{
      title:'Exportar la referencia de voz para uso personal',buttonLabel:'Guardar WAV',
      defaultPath:row.name.replace(/[\\/:]/g,'-')+'.wav',filters:[{name:'Audio WAV',extensions:['wav']}]});
    if(canceled||!filePath)return null;
    const clip=await loadClip(ref);
    await fsp.writeFile(filePath,clip,{mode:0o600});
    return {duration:audioInfo(clip).duration,text:row.designed?referenceText:''};
   }
   case 'labDelete':{
    const row=custom.find(v=>v.id===p.id);if(!row)return false;
    if(!await confirm('¿Eliminar «'+row.name+'»?','Se borrará la referencia guardada para este perfil de voz. El archivo original seguirá intacto.','Eliminar'))return false;
    persist(custom.filter(x=>x.id!==row.id));await fsp.rm(profilePath(row.id),{force:true});update();return true;
   }
   case 'labShare':{
    if(!p.host){remote?.close();remote=null;update();return state()}
    ready();if(remote||sharing||!addresses().includes(p.host))throw Error('Comprueba la red privada de este Mac.');
    sharing=true;
    const epoch=generation;
    try{
     if(!await confirm('¿Compartir las voces con tu móvil?','Los dispositivos con la clave podrán generar voz con todos los perfiles. Usa solo una wifi de confianza o una VPN. La conexión HTTP de red local viaja sin cifrar. La clave caduca al dejar de compartir.','Compartir'))return null;
     const server=await openServer({host:p.host,voices:list,render});
     if(epoch!==generation||closed){server.close();return null}
     remote=server;update();return state();
    }finally{sharing=false}
   }
   case 'labPairCode':return remote?.token||'';
   case 'labRelease':stop();update();return state();
   default:throw Error('Acción de voz desconocida.');
  }
 }
 return {handle,state,connect,direct,close};
};

