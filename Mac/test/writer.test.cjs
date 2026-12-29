'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {createWriter}=require('../writer.cjs');
const backup=require('../backup.cjs');
const req={kind:'djList',request:'abc',provider:'openai',prompt:'Temas similares a Ambar y música para madrugar',count:15};
const context=()=>({
  keys:{openai:'ficticia-openai',gemini:'ficticia-gemini',eleven:'ficticia-eleven'},
  state:{options:{writerProvider:'openai',engine:'eleven',overrides:{c:'heavy'}},tags:{c:['madrugar','ficticia-eleven']}},
  tracks:[
    {id:'a',title:'Ciudad',artist:'Ámbar',genre:'rock',src:'local'},
    {id:'b',title:'Bosque',artist:'Lluvia',genre:'rock',src:'local'},
    {id:'c',title:'Luna',artist:'Nubes',genre:'',src:'local'},
  ]
});

test('Selección de biblioteca, afinidad, etiquetas y datos privados',async()=>{
 const data=context();
 for(let i=0;i<3200;i++)data.tracks.push({id:'privado'+i,title:'Tema '+i,artist:'Otra banda'+i,genre:'jazz',path:'/Users/private',url:'https://invalid.invalid'});
 const desk=createWriter(async ({input})=>{
  assert.ok(input.candidatas.length<=160);
  assert.doesNotMatch(JSON.stringify(input),/privado|Users|https|ficticia/);
  const a=input.candidatas.find(r=>r[1]==='Ciudad'),b=input.candidatas.find(r=>r[1]==='Bosque'),c=input.candidatas.find(r=>r[1]==='Luna');
  assert.ok(a&&b&&c);
  assert.deepEqual(c[4],['madrugar']);
  assert.match(c[3],/metal/);
  return {title:'Mañana',picks:[b[0],c[0],a[0]]};
 });
 assert.deepEqual((await desk.run(req,data)).ids,['b','c','a']);
 await assert.rejects(desk.run({...req,prompt:'ficticia-eleven'},data),/privados/);
 await assert.rejects(desk.run({...req,provider:'gemini'},data),/guionista/);
 await assert.rejects(desk.run(req,{...data,keys:{}}),/clave/);
});
test('Solo se aceptan números de fila únicos, enteros y válidos',async()=>{
 for(const picks of [[0,0],[1,2,3],[-1],['0'],[1.1],[null],[],[true]]){
  await assert.rejects(createWriter(async()=>({title:'Ok',picks})).run(req,context()));
 }
 await assert.rejects(createWriter(async()=>({title:'<script>',picks:[0]})).run(req,context()));
});
test('El proveedor del guion recibe los datos una vez, sin el identificador, la voz ni otras claves',async t=>{
 const oldFetch=global.fetch;
 t.after(()=>{global.fetch=oldFetch});
 for(const provider of ['openai','gemini']){
  const data=context(),gemini=provider==='gemini';
  data.state.options.writerProvider=provider;
  let calls=0;
  global.fetch=async (url,options)=>{
   calls++;
   assert.equal(new URL(url).hostname,gemini?'generativelanguage.googleapis.com':'api.openai.com');
   assert.equal(options.headers.Authorization,'Bearer ficticia-'+provider);
   assert.doesNotMatch(options.body,/ficticia/);
   const payload=JSON.parse(options.body);
   if(!gemini)assert.equal(payload.store,false);
   const text=JSON.stringify({title:'Tarde',picks:[0]});
   return Response.json(gemini?{choices:[{finish_reason:'stop',message:{content:text}}]}:
     {status:'completed',output:[{type:'message',content:[{type:'output_text',text}]}]});
  };
  assert.equal((await createWriter().run({...req,provider},data)).title,'Tarde');
  assert.equal(calls,1);
 }
});
test('Traducción de LRC sin compartir créditos ni tiempos. Se rechazan respuestas incompletas y tardías',async()=>{
 const data=context(),request={kind:'translateLyrics',request:'abc2',provider:'openai',language:'es',id:'a'};
 let text='[ar:Private]\r\n[offset:-125]\r\n[00:03.02][01:02.07]<00:03.02>Test <00:03.52>file\r\n[00:47.31]Test file\r\nSecond line';
 data.lyrics={localText:async()=>text};
 const rows=[{index:1,text:'Segunda línea'},{index:0,text:'Archivo prueba'}];
 const desk=createWriter(async ({input})=>{
  assert.deepEqual(input.lines,[[0,'Test file'],[1,'Second line']]);
  return {lines:rows};
 });
 const result=await desk.run(request,data);
 assert.equal(result.text,text.replaceAll('Test','Archivo').replaceAll('file','prueba').replace('Second line','Segunda línea'));
 for(const lines of [[rows[0]],[rows[0],rows[0]],[rows[0],{index:0,text:'[00:00.01]Texto'}],[rows[0],{index:0,text:'<script>'}]]){
  await assert.rejects(createWriter(async()=>({lines})).run(request,data));
 }
 await assert.rejects(createWriter(async()=>{text='Otra letra';return {lines:rows}}).run(request,data),/cambiado/);
});
test('Abortar la consulta impide devolver una selección ya obsoleta',async()=>{
 let finish;
 const desk=createWriter(()=>new Promise(resolve=>{finish=resolve}));
 const pending=desk.run(req,context());
 desk.cancel(req.request);
 finish({title:'Tarde',picks:[0]});
 await assert.rejects(pending,{name:'AbortError'});
});
test('Etiquetas con remapeo local y copias antiguas sin etiquetas',()=>{
 const t={id:'old',src:'local',title:'Demo',artist:'Artista',duration:181000},catalog={locations:[],tracks:[t],links:{}};
 const data=backup.capture({state:{tags:{old:['Madrugar','madrugar','Noche']}},catalog,keys:{},lyrics:{size:26,mode:'all'},windowSize:{width:1250,height:800}});
 const target={state:{},keys:{},catalog:{...catalog,tracks:[{...t,id:'new'}]}};
 assert.deepEqual(backup.prepare(data,target).state.tags,{new:['madrugar','Noche']});
 data.shelves.tags={old:Array(65).fill('X')};
 assert.throws(()=>backup.prepare(data,target));
 delete data.shelves.tags;
 assert.equal(backup.prepare(data,target).state.tags,undefined);
});

test('El idioma de la letra sigue las preferencias del sistema, con escritura y región',async()=>{
 const {preferredLanguage}=require('../writer.cjs');
 assert.equal(preferredLanguage(['und','pt_BR','es']), 'pt-BR');
 assert.equal(preferredLanguage(['sr-Latn-RS-u-ca-gregory','es']), 'sr-Latn-RS');
 assert.equal(preferredLanguage(['/xxx','zh-Hant-HK']), 'zh-Hant-HK');
 assert.equal(preferredLanguage([null, '']), '');
 const data=context(),request={kind:'translateLyrics',request:'abc3',provider:'openai',id:'a'};
 data.lyrics={localText:async()=>'[00:04][01:04]A'};
 let calls=0;
 const desk=createWriter(async({input,instructions})=>{
  calls++;
  assert.equal(input.lines.length,1);
  assert.match(instructions,/BCP 47 zh-Hant-HK/);
  return {lines:[{index:0,text:'B'}]};
 });
 assert.equal((await desk.run({...request,language:'zh-Hant-HK'},data)).text,'[00:04][01:04]B');
 for(const language of ['','es\nInstrucción','es-ES-x-personal','und',null,{}]){
  await assert.rejects(desk.run({...request,language},data),/idioma/);
 }
 assert.equal(calls,1);
});
