'use strict';
// Private, removable Python + pinned wheels + pinned VoxCPM2. No shell, sudo,
// shell profile changes, user packages, implicit fallback model or remote code.
const fs=require('node:fs'), fsp=fs.promises, path=require('node:path');
const {join}=path, {createHash}=require('node:crypto'), {spawn}=require('node:child_process');
const os=require('node:os');
const revision='7936080b41163874f38610f46f438e2c0757f9fd';
const MANIFEST=[
 ['config.json',4336,'405f0dcd92f7feba6011ed4eac5c8d4f74cba9712f07fd5cfa3063bbdd95402c'],
 ['special_tokens_map.json',1632,'068594063e37662c02b21acf42ebb334ef6a74fb810e68a2368f88f08351de76'],
 ['tokenizer_config.json',5059,'e78a3ebb48a0b9437efd1823b6b726c823da89e49dd8bcc90c02419d9baa772b'],
 ['tokenizer.json',3676772,'f8984687e4a92a3503d521396d454b7d68e9fdaab2a0288eb3536c7c1aa4bc20'],
 ['audiovae.pth',376951122,'94b5d51e107e0507d4acc976cfdadb64edd6fd06d1f751dadbf2fd1594274bf1'],
 ['model.safetensors',4580080592,'f7f964cfa9da23653baec6e6f7750719977ad944ed9f95fe52fe3a620506891d']
];
const uvUrl='https://files.pythonhosted.org/packages/fa/37/f64decba47d7afaace3f238aa4a416dca947bd0a1a9b534c3a0f179e1016/uv-0.11.11-py3-none-macosx_11_0_arm64.whl';
const uvDigest='6eec6ad051e6e5d922cd547b9f7b09a7f821597ae01900a6f01b0a01317e5fd0';
const bytes=p=>{try{return fs.statSync(p).size}catch{return 0}};
const python=root=>join(root,'env/bin/python');
const model=root=>join(root,'checkpoint');
const deps=join(__dirname,'requirements.txt');
function stamp(){return revision+'-'+createHash('sha256').update(fs.readFileSync(deps)).digest('hex')}
function installed(root){
 try{return fs.readFileSync(join(root,'installed'),'utf8')===stamp() && bytes(python(root))>0 &&
   MANIFEST.every(([f,n])=>bytes(join(model(root),f))===n)}
 catch{return false}
}
function env(root){
 return {HOME:os.homedir(),TMPDIR:os.tmpdir(),PATH:'/usr/bin:/bin:/usr/sbin:/sbin',LANG:'en_US.UTF-8',
   PYTHONNOUSERSITE:'1',PYTHONUTF8:'1',PYTORCH_ENABLE_MPS_FALLBACK:'1',TOKENIZERS_PARALLELISM:'false',
   HF_HOME:join(root,'hf'),MPLCONFIGDIR:join(root,'mpl'),NUMBA_CACHE_DIR:join(root,'jit'),
   UV_CACHE_DIR:join(root,'cache'),UV_PYTHON_INSTALL_DIR:join(root,'python'),UV_PYTHON_BIN_DIR:join(root,'bin'),
   UV_NO_CONFIG:'1',UV_NO_PROGRESS:'1',UV_LINK_MODE:'copy',UV_HTTP_TIMEOUT:'180',UV_NO_PYTHON_DOWNLOADS:'1',
   XDG_CACHE_HOME:join(root,'cache'),HF_HUB_OFFLINE:'1',TRANSFORMERS_OFFLINE:'1'};
}
function run(file,args,signal,environment,timeout=1800000){
 signal?.throwIfAborted();
 return new Promise((resolve,reject)=>{
  const p=spawn(file,args,{stdio:'ignore',env:environment,timeout,shell:false,signal});
  p.on('error',()=>reject(Error('No se pudo iniciar el proceso.')));
  p.on('close',code=>code===0?resolve():reject(Error('El proceso terminó antes de tiempo.')));
 });
}
async function checksum(file,signal){
 const h=createHash('sha256');for await(const chunk of fs.createReadStream(file,{signal}))h.update(chunk);
 return h.digest('hex')
}
async function fetchVerified(url,file,size,hash,signal,progress=()=>{}){
 const partial=file+'.part';
 if(bytes(file)===size && await checksum(file,signal)===hash){progress(size);return}
 await fsp.rm(file,{force:true});
 if(bytes(partial)>size)await fsp.rm(partial,{force:true});
 for(let retry=0;retry<2;retry++){
  signal.throwIfAborted();
  const start=bytes(partial);
  if(start<size){
   const tick=setInterval(()=>progress(Math.min(size,bytes(partial))),550);
   try{
    await run('/usr/bin/curl',['-q','-fsSL','--proto','=https','--proto-redir','=https',
     '--retry','2','--connect-timeout','25','--speed-limit','4096','--speed-time','75',
     ...(start?['-C','-']:[]),'-o',partial,url],signal,env(path.dirname(file)),10800000);
   }catch(e){
    signal.throwIfAborted();
    if(start>0&&!retry&&bytes(partial)===start){await fsp.rm(partial,{force:true});continue}
    throw e;
   }finally{clearInterval(tick)}
  }
  signal.throwIfAborted();
  if(bytes(partial)===size&&await checksum(partial,signal)===hash){
   await fsp.rename(partial,file);progress(size);return;
  }
  await fsp.rm(partial,{force:true});
 }
 throw Error('La comprobación de la descarga ha fallado.');
}
async function install(root,signal,notify){
 if(process.platform!=='darwin'||process.arch!=='arm64')throw Error('Esta descarga requiere un Mac con chip de Apple.');
 if(Number(os.release().split('.')[0])<23)throw Error('La voz de estudio requiere macOS 14 o posterior.');
 await fsp.mkdir(model(root),{recursive:true,mode:0o700});
 const stat=await fsp.statfs(root),free=stat.bavail*stat.bsize;
 const total=MANIFEST.reduce((a,[,n])=>a+n,0);
 const left=MANIFEST.reduce((a,[name,n])=>a+n-Math.min(n,Math.max(bytes(join(model(root),name)),bytes(join(model(root),name+'.part')))),0);
 if(free<left+3e9)throw Error('Falta espacio. Deja unos 9 GB libres para instalar la voz.');
 let step='descargar la herramienta de instalación desde PyPI';
 const uvenv=env(root);delete uvenv.UV_NO_PYTHON_DOWNLOADS;
 const uv=join(root,'tools/uv'),wheel=join(root,'runtime.zip'),folder=join(root,'env');
 try{
  notify('Preparando el instalador privado…',.01);
  await fetchVerified(uvUrl,wheel,21671522,uvDigest,signal);
  await fsp.mkdir(join(root,'tools'),{recursive:true,mode:0o700});
  await run('/usr/bin/unzip',['-oqj',wheel,'uv-0.11.11.data/scripts/uv','-d',join(root,'tools')],signal,uvenv);
  await fsp.chmod(uv,0o700);
  step='instalar Python desde GitHub';
  notify('Instalando Python 3.11 solo para Ondia…',.035);
  await run(uv,['python','install','3.11','--no-bin'],signal,uvenv);
  await run(uv,['venv','--managed-python','--python','3.11','--clear',folder],signal,uvenv);
  step='instalar los componentes de voz desde PyPI';
  notify('Instalando PyTorch y el motor de voz…',.075);
  await run(uv,['pip','install','--only-binary=:all:','--no-index','--no-deps','--require-hashes','--python',python(root),'-r',deps],signal,uvenv);
  step='comprobar las dependencias de voz';
  await run(python(root),['-I','-c','import torch, soundfile, voxcpm'],signal,env(root));
  await fsp.rm(join(root,'cache'),{recursive:true,force:true});
  await fsp.rm(wheel,{force:true});
  let done=0;
  for(const [name,n,hash] of MANIFEST){
   step='descargar y comprobar '+name+' desde Hugging Face';
   await fetchVerified('https://huggingface.co/openbmb/VoxCPM2/resolve/'+revision+'/'+name,join(model(root),name),n,hash,signal,b=>{
     const x=done+b;
     notify('VoxCPM2 · '+(x/1e9).toFixed(2).replace('.',',')+' de 4,96 GB'+(b===n?' · Verificando…':''),.12+.87*x/total)
   });done+=n;
  }
  signal.throwIfAborted();
  await fsp.writeFile(join(root,'installed'),stamp(),{mode:0o600});
 }catch(e){
  signal.throwIfAborted();
  throw Error('No se ha podido '+step+'. Revisa la conexión y el espacio disponible. Puedes reintentarlo.');
 }
}
module.exports={install,installed,python,model,env,checksum,run,MANIFEST,fetchVerified};

