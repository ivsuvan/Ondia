'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const DJ=require('../ui/dj.js');
const source=fs.readFileSync(require.resolve('../ui/analyze.js'),'utf8');
const pcm=(amplitude,seconds=.4)=>new Float32Array(Math.round(seconds*16000)).fill(amplitude);

// La IA tiene sus propios ensayos. Este doble comprueba la longitud, frecuencia
// y mezcla de canales que recibe, además de los fallos de carga del detector.
function worker(detect=()=>-1,name=''){
  let result;
  const self={name,postMessage(v){result=v}};
  const importScripts=file=>{
    if(file==='dj.js')self.module.exports=DJ;
    else if(file==='beats.js')self.module.exports=require('../ui/beats.js');
    else if(file==='vocal.js')self.VocalCue={detect};
    else throw Error('Carga inesperada');
  };
  vm.runInNewContext(source,{self,importScripts,Math,Number,Float32Array});
  return data=>{result=undefined;self.onmessage({data});return result};
}
test('Ganancia por canal, topes, silencio y picos aunque estén en la intro',()=>{
  const analyze=worker();
  assert.equal(analyze([[pcm(.1),pcm(-.1)]]).gainDb,2);
  assert.equal(analyze([[pcm(.2)]]).gainDb,-4);
  assert.equal(analyze([[pcm(.01)]]).gainDb,9);
  assert.equal(analyze([[pcm(.99)]]).gainDb,-12);
  assert.equal(analyze([[pcm(0)]]).gainDb,0);
  assert.equal(analyze([[pcm(.0001)]]).gainDb,0);
  assert.equal(analyze([[pcm(.1,.2)]]).gainDb,2);
  const intro=pcm(.005);intro[0]=.8;
  assert.equal(analyze([[intro],[pcm(.01)],[pcm(.01)]]).gainDb,.9);
  intro[0]=1;
  assert.equal(analyze([[intro],[pcm(.01)],[pcm(.01)]]).gainDb,0);
});
test('Las dos ventanas útiles del cuerpo mandan. La puerta relativa elimina pausas',()=>{
  const analyze=worker();
  assert.equal(analyze([[pcm(.7)],[pcm(.1)],[pcm(.1)]]).gainDb,2);
  assert.equal(analyze([[pcm(.7)],[pcm(.1)],[pcm(0)]]).gainDb,-12);
  assert.equal(analyze([[pcm(.01)],[pcm(.2)]]).gainDb,-4);
  const audio=pcm(.0001,2);
  audio.fill(.1,6400,12800);
  assert.equal(analyze([[audio]]).gainDb,2);
});
test('El detector recibe solo el inicio mono y no impide nivelar ni medir el pulso si falla',()=>{
  let input;
  const intro=[pcm(.1,30),pcm(.3,30)],later=[pcm(.05,9)];
  const result=worker(x=>{input=x;return 4975})([intro,later]);
  assert.equal(result.introMs,4975);
  assert.equal(input.length,480000);
  assert.ok(Math.abs(input[0]-.2)<1e-5);
  assert.ok(!('data' in result));
  assert.equal(worker(()=>0)([intro]).introMs,0);
  assert.equal(worker(()=>36000)([intro]).introMs,-1);
  const partial=worker(()=>{throw Error('Sin detector')})([intro,later]);
  assert.equal(partial.introMs,-1);
  assert.equal(partial.retryCue,true);
  assert.equal(partial.gainDb,result.gainDb);
  assert.equal(partial.pulse,result.pulse);
});
function mock({library=[],analysis={},fetchImpl,decode,detect}={}){
  const events=[],calls=[];
  let saves=0;
  const player={analysis,library,tracks:new Map(library.map(t=>[t.id,t])),save(){saves++}};
  const window={player,dispatchEvent:event=>events.push(event.type),requestIdleCallback:f=>queueMicrotask(f)};
  class Worker{
    constructor(file,options){this.run=worker(detect,options?.name)}
    postMessage(data,transfer){
      const windows=structuredClone(data,{transfer});
      queueMicrotask(()=>this.onmessage({data:this.run(windows)}))
    }
    terminate(){}
  }
  class OfflineAudioContext{
    constructor(n,len,rate){assert.equal(rate,16000)}
    async decodeAudioData(bytes){
      if(decode)return decode(bytes);
      const data=pcm(.1,7);
      return {duration:7,numberOfChannels:1,sampleRate:16000,length:data.length,getChannelData:()=>data};
    }
  }
  const fetch=async(url,opt)=>{
    calls.push(url);
    if(fetchImpl)return fetchImpl(url,opt);
    return new Response(new Uint8Array(8),{status:206,headers:{'Content-Range':'bytes 0-7/8','Content-Length':'8','Content-Type':'audio/flac'}});
  };
  vm.runInNewContext(source,{document:{},window,Event,Worker,OfflineAudioContext,fetch,AbortController,AbortSignal,setTimeout,performance});
  const api=window.Analyze;
  api.restore(player);
  return {api,player,events,calls,saves:()=>saves};
}
const song=(id='a',stamp='v1')=>({id,stamp,src:'local',duration:7000});
test('Índice local persistente, prioridad de la cola, reanálisis e invalidación al sustituir un archivo',async()=>{
  const library=[song(),song('b'),song('c'),{...song('server'),src:'subsonic'}];
  const s=mock({library,analysis:{a:{pulse:'vieja'},obsoleto:{gainDb:8}},detect:()=>5200});
  assert.equal(s.player.analysis.a,undefined);
  assert.equal(s.player.analysis.obsoleto,undefined);
  s.player.queue=['c','b'];s.player.index=0;
  await s.api.run();
  assert.deepEqual(s.calls,['audio/c','audio/b','audio/a']);
  assert.ok(s.saves()>0);
  assert.equal(s.api.summary().leveled,3);
  assert.equal(s.api.summary().intros,3);
  assert.equal(s.api.running,false);
  assert.equal(s.player.analysis.c.gainDb,2);
  assert.equal(library[1].introMs,5200);
  assert.equal(library[3].gainDb,undefined);
  assert.ok(JSON.stringify(s.player.analysis).length<1200);
  await s.api.run();
  assert.equal(s.calls.length,3);
  const next=mock({library:[song(),song('b','v2'),song('c')],analysis:JSON.parse(JSON.stringify(s.player.analysis))});
  assert.equal(next.player.library[0].introMs,5200);
  assert.equal(next.player.library[1].gainDb,undefined);
  assert.equal(next.player.library[2].gainDb,2);
  await next.api.run();
  assert.deepEqual(next.calls,['audio/b']);
  await next.api.run(true);
  assert.equal(next.calls.length,4);
});
test('Cancelar y cambiar de biblioteca durante el análisis descarta cualquier respuesta tardía',async()=>{
  let resolved;
  const start=new Promise(r=>resolved=r);
  let interrupted=false;
  const s=mock({library:[song()],fetchImpl:(url,{signal})=>new Promise((resolve,reject)=>{
    signal.addEventListener('abort',()=>{interrupted=true;reject(signal.reason)});
    resolved();
  })});
  const task=s.api.run();
  await start;
  s.api.cancel();await task;
  assert.equal(interrupted,true);
  assert.equal(s.api.running,false);
  assert.equal(s.api.summary().paused,true);
  assert.equal(s.saves(),0);
  const t=mock({library:[song()],detect:()=>{t.player.tracks.set('a',song('a','nuevo'));return 5100}});
  await t.api.run();
  assert.equal(t.player.analysis.a,undefined);
});
test('La lectura rechaza respuestas sin rango que superen el tamaño solicitado',async()=>{
  let decoded=false;
  const s=mock({library:[song()],fetchImpl:()=>new Response(new Uint8Array(2),{headers:{'Content-Length':'90000000'}}),decode(){decoded=true}});
  await s.api.run();
  assert.equal(decoded,false);
  assert.equal(s.api.summary().leveled,0);
});


test('El detector de biblioteca ignora el pulso obsoleto sin descargar audio ni tocar etiquetas, ganancia o voz',async()=>{
 const library=[song(),{...song('b'),bpm:92}];
 const previous={version:2,stamp:'v1|7000',bpm:162,gainDb:-3.7,introMs:14000};
 const s=mock({library,analysis:{a:{...previous},b:{...previous}}});
 assert.equal(library[0].measuredBpm,0);
 assert.equal(library[1].bpm,92);
 assert.equal(library[0].gainDb,-3.7);
 assert.equal(library[0].introMs,14000);
 await s.api.run();
 assert.deepEqual(s.calls,[]);
 const clip=new Float32Array(16000*9);
 for(let k=0;k*60/162<9;k++)for(let i=0;i<800;i++){
   const at=Math.round((k*60/162+.18)*16000)+i;
   if(at<clip.length)clip[at]=(k%2?.5:1)*Math.exp(-i/130)*Math.sin(i*.07);
 }
 assert.equal(Math.round(worker()([[clip]]).bpm),81);
});

test('Silencio de salida sin cancelar canales opuestos, confundir pausas o cortar reverberaciones',()=>{
 const scan=worker(null,'ondia-outro');
 const song=pcm(.1,10);song.fill(0,16000*6);
 assert.equal(scan([song]),4);
 assert.equal(scan([song,pcm(.1,10)]),0);
 assert.equal(scan([song,pcm(.002,10)]),0);
 assert.equal(scan([pcm(-.2,10),pcm(.2,10)]),0);
 song.fill(.2,16000*9,16000*9.8);
 assert.equal(scan([song]),0);
 assert.equal(scan([pcm(.0001,12)]),12);
});
test('Una salida por versión y fuente sin habilitar el escaneo de biblioteca',async()=>{
 const track=song();
 const {api,calls}=mock({decode(){
  const data=pcm(.2,7);data.fill(0,5*16000);
  return {duration:7,numberOfChannels:1,sampleRate:16000,length:data.length,getChannelData:()=>data}
 },fetchImpl:()=>new Response(new Uint8Array(8),{status:206,headers:{'Content-Range':'bytes 0-7/8','Content-Length':'8','Content-Type':'audio/mpeg'}})});
 const read=()=>api.tailSilence(track,AbortSignal.timeout(1000));
 assert.equal(await read(),2);
 const initial=calls.length;assert.equal(await read(),2);assert.equal(calls.length,initial);
 track.stamp='nueva';assert.equal(await read(),2);assert.equal(calls.length,2*initial);
 track.src='subsonic';assert.equal(await read(),2);assert.equal(calls.length,3*initial);
 assert.ok(calls.every(path=>path==='audio/a?beats=1'));assert.equal(api.running,false)
});
