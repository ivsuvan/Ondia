'use strict';
const fs=require('node:fs');
const {join,extname,dirname}=require('node:path');
const {randomUUID}=require('node:crypto');
const codec=require('./backup-codec.cjs');

const names={state:'radio.json',catalog:'music.json',vault:'keys.json',window:'window.json',
  lyrics:join('lyrics','lyrics-v1','settings.json')};
function validName(path){
  if(typeof path!=='string'||extname(path).toLowerCase()!=='.ondia')throw Error('Elige un archivo con la extensión .ondia.');
}
async function readFile(path,password){
  validName(path);
  let file,bytes;
  try{
    file=await fs.promises.open(path,fs.constants.O_RDONLY|fs.constants.O_NOFOLLOW|fs.constants.O_NONBLOCK);
    const stat=await file.stat();
    if(!stat.isFile()||stat.size>codec.MAX_BYTES)throw Error();
    bytes=Buffer.alloc(stat.size);
    for(let n=0;n<bytes.length;){
      const {bytesRead}=await file.read(bytes,n,bytes.length-n,n);
      if(!bytesRead)throw Error();
      n+=bytesRead;
    }
  }catch{throw Error('Elige un archivo de copia de Ondia de hasta 32 MB.')}
  finally{await file?.close()}
  const plain=await codec.decrypt(bytes,password);
  try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(plain))}
  catch{throw Error('El contenido de la copia no se puede leer.')}
  finally{plain.fill(0)}
}
async function writeFile(path,data,password,check){
  validName(path);
  const bytes=Buffer.from(JSON.stringify(data),'utf8');
  let encrypted;
  try{encrypted=await codec.encrypt(bytes,password)}
  finally{bytes.fill(0)}
  const temp=join(dirname(path),'.ondia-'+randomUUID());
  try{
    await fs.promises.writeFile(temp,encrypted,{flag:'wx',mode:0o600,flush:true});
    if(check)await check(encrypted.length);
    await fs.promises.rename(temp,path);
  }catch{
    await fs.promises.rm(temp,{force:true}).catch(()=>{});
    throw Error('No se pudo guardar la copia. Revisa el espacio libre y los permisos de la carpeta.');
  }
}

// Transacción local. Antes de reemplazar un archivo se conserva el anterior
// en el mismo volumen. Las claves de ambas versiones ya están en el llavero.
// Si el proceso termina antes de confirmar se recupera en el siguiente arranque.
const journal=home=>join(home,'.restaurando-ondia');
function recover(home){
  const dir=journal(home);
  if(!fs.existsSync(dir))return;
  for(const [key,name] of Object.entries(names)){
    const dest=join(home,name),old=join(dir,key+'.old');
    if(fs.existsSync(old))fs.renameSync(old,dest);
    else if(fs.existsSync(join(dir,key+'.missing')))fs.rmSync(dest,{force:true});
  }
  fs.rmSync(dir,{recursive:true,force:true});
}
function commit(home,data){
  recover(home);
  const dir=journal(home),done=join(home,'.restauracion-finalizada');
  fs.rmSync(done,{recursive:true,force:true});
  fs.mkdirSync(dir,{mode:0o700});
  try{
    const files=Object.entries(names).filter(([key])=>data[key]!==undefined);
    for(const [key,name] of files){
      const dest=join(home,name);
      fs.mkdirSync(dirname(dest),{recursive:true,mode:0o700});
      fs.writeFileSync(join(dir,key),JSON.stringify(data[key]),{flag:'wx',mode:0o600,flush:true});
      if(!fs.existsSync(dest))fs.writeFileSync(join(dir,key+'.missing'),'');
      else{
        if(!fs.lstatSync(dest).isFile())throw Error();
        fs.linkSync(dest,join(dir,key+'.old'));
      }
    }
    for(const [key,name] of files)fs.renameSync(join(dir,key),join(home,name));
    fs.renameSync(dir,done);
  }catch{
    try{recover(home)}catch{throw Error('No se pudo completar la recuperación. Cierra Ondia y vuelve a abrirla.')}
    throw Error('No se pudo restaurar la copia. Se han conservado los datos anteriores.');
  }
  try{fs.rmSync(done,{recursive:true,force:true})}catch{}
}
module.exports={readFile,writeFile,commit,recover};
