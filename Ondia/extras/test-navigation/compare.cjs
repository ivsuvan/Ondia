// Compara identificadores expuestos en el código de las dos interfaces.
// Es una alarma para revisar eliminaciones. El recorrido de uso real de
// navigation.cjs comprueba que los controles seleccionados son operables.
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const [before,after=path.resolve(__dirname,'../../app/src/main/assets')]=process.argv.slice(2);
if(!before)throw Error('Indica la carpeta assets de la versión anterior como primer argumento.');
const groups={
  'Eventos y acciones':/\bcase\s+['"]([a-zA-Z0-9_]+)['"]/g,
  'Mensajes al servicio':/\b(?:send|tell)\(\s*['"]([a-zA-Z0-9_]+)['"]/g,
  'Controles':/(?:\b(?:button|flat|rowbtn|cardRow|action|control)\(\s*|data-(?:a|ly|sync)=)['"]([a-zA-Z0-9_]+)['"]/g,
  'Opciones leídas':/\bsettings\.(\w+)/g
};
const read=(dir,name)=>fs.readFileSync(path.join(dir,name),'utf8');
for(const script of ['app.js','lyrics.js']){
 const old=read(before,script),current=read(after,script);
 for(const [name,re] of Object.entries(groups)){
   const names=code=>new Set(Array.from(code.matchAll(re),m=>m[1]));
   const prev=names(old),now=names(current);
   assert.ok(prev.size>0,'Revisar el patrón '+name);
   assert.deepEqual([...prev].filter(k=>!now.has(k)),[],script+' · '+name+' ausentes');
   console.log('OK',script,name,prev.size,'conservados y',now.size-prev.size,'nuevos');
 }
}

