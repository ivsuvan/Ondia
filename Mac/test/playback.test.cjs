'use strict';
const fs = require('node:fs');
const vm = require('node:vm');
const test = require('node:test');
const assert = require('node:assert/strict');
const DJ = require('../ui/dj.js');
const source = fs.readFileSync(require.resolve('../ui/player.js'), 'utf8');
const flush = () => new Promise(resolve => setImmediate(resolve));

function station({n=4,repeat=1,options={},saved={},webAudio=false,beatEdge,tailSilence,measureTempo,tempoVersion=2}={}) {
  const elements=[], calls=[], renders=[], timeouts=new Map(), active=new Set();
  class Audio {
    constructor() {
      this.paused=true;this.listeners={};this.currentTime=0;this.duration=100;
      this.error=null;this.readyState=1;this.src='';this.plays=0;this.loads=0;
      elements.push(this);
    }
    pause(){this.paused=true}
    play(){this.paused=false;this.plays++;this.emit('playing');return Promise.resolve()}
    load(){this.pause();this.currentTime=0;this.error=null;this.loads++}
    removeAttribute(k){this[k]=''}
    addEventListener(ev,fn){this.listeners[ev]=fn}
    emit(ev){
      this.listeners[ev]?.();this['on'+ev]?.()
    }
    end(){this.pause();this.emit('ended')}
    async setSinkId(v){this.sinkId=v}
  }
  const api={call:(method,payload)=>{
    calls.push({method,payload});
    if(method==='render')return new Promise((resolve,reject)=>{
      renders.push({...payload,reject,ok:(script=payload.script)=>resolve({script,data:Uint8Array.of(1,2,3)})});
    });
    return Promise.resolve();
  }};
  let seq=0,context;
  const events=new Map();
  const window={api,addEventListener:(type,fn)=>events.set(type,fn)};
  if(beatEdge||measureTempo){window.Beats=require('../ui/beats.js');window.Analyze={beatEdge,measureTempo,tempoVersion}}
  if(tailSilence)window.Analyze={...window.Analyze,tailSilence};
  class Param {
    constructor(){this.value=1;this.events=[]}
    cancelScheduledValues(time){this.events.push(['cancel',time])}
    setValueAtTime(v,time){this.value=v;this.events.push(['set',v,time])}
    linearRampToValueAtTime(v,time){this.value=v;this.events.push(['ramp',v,time])}
  }
  const audioNode=(props={})=>({...props,connect(to){this.to=to;return to},disconnect(){delete this.to}});
  class Mixer {
    constructor(){this.currentTime=1;this.inputs=new Map();this.destination={};this.sampleRate=44100;context=this}
    createGain(){return audioNode({gain:new Param()})}
    createBiquadFilter(){return audioNode({frequency:{},gain:new Param(),Q:{}})}
    createChannelSplitter(){return this.split={out:[],connect(target,n){this.out[n]=target}}}
    createChannelMerger(){return this.join=audioNode()}
    createAnalyser(){return audioNode({frequencyBinCount:1024,getByteFrequencyData(a){a.fill(0);a[5]=128;a[65]=255}})}
    createWaveShaper(){return this.shaper=audioNode()}
    createDynamicsCompressor(){return this.limiter=audioNode({threshold:{},knee:{},ratio:{},attack:{},release:{}})}
    createMediaElementSource(elem){const n=audioNode();this.inputs.set(elem,n);return n}
    async setSinkId(id){this.sinkId=id}
    async resume(){}
  }
  vm.runInNewContext(source,{
    window,DJ,Audio,AudioContext:webAudio?Mixer:undefined,navigator:{},Blob,performance,AbortController,AbortSignal,setInterval:()=>{},
    setTimeout(fn,ms){timeouts.set(++seq,{fn,ms});return seq},
    clearTimeout(id){timeouts.delete(id)},
    URL:{createObjectURL(){const url='blob:'+(++seq);active.add(url);return url},revokeObjectURL(url){active.delete(url)}}
  });
  const p=window.player;
  const tracks=Array.from({length:n},(_,i)=>({id:'m'+i,artist:'Grupo '+i,title:'Tema '+i,
    genre:i<2?'Metal':'Flamenco',duration:100000,src:'local'}));
  p.setup(tracks,{repeat,options:{interval:1,mode:'fixed',fade:0,...options},...saved});
  return {p,elements,calls,renders,active,get context(){return context},
    dispatch:type=>events.get(type)?.(),
    aborts:()=>calls.filter(x=>x.method==='abortVoice').map(x=>x.payload.id),
    last:method=>calls.findLast(x=>x.method===method)?.payload,
    music:()=>elements.filter(x=>x.src.startsWith('audio/')&&!x.paused),
    deck:id=>elements.find(x=>x.src==='audio/'+id),
    mic:()=>elements.find(x=>x.src.startsWith('blob:')),
    expire:ms=>{for(const [id,t] of timeouts)if(t.ms===ms){timeouts.delete(id);t.fn()}}
  };
}
const blocks=[{start:0,count:2,label:'Metal'},{start:2,count:2,label:'Flamenco'}];
const begin=s=>s.p.start([...s.p.queue],0,false,blocks);

test('Winamp conserva la canción y el ecualizador anterior al entrar y salir',async()=>{
  const s=station({webAudio:true,options:{enabled:false,eq:[1,2,-3,4,0]}});
  const {p}=s;
  await p.play();await flush();
  const music=s.deck('m0'),ctx=s.context,level=ctx.inputs.get(music).to,regular=level.to;
  music.currentTime=7;
  assert.equal(regular.frequency.value,80);
  const bands=[1,-1,2,-2,3,-3,4,-4,5,-5];
  p.update({skinId:'winamp',ampOn:true,ampBands:bands,ampBalance:75,ampPre:-6});
  const pre=level.to;
  assert.equal(pre.gain.value,10**(-6/20));
  assert.equal(ctx.split.out[0].gain.value,.25);
  assert.equal(ctx.split.out[1].gain.value,1);
  let node=pre.to;
  for(const [i,hz] of [60,170,310,600,1000,3000,6000,12000,14000,16000].entries()){
    assert.equal(node.frequency.value,hz);
    assert.equal(node.gain.value,bands[i]);node=node.to
  }
  assert.equal(node,ctx.split);
  assert.equal(p.ampLevels().length,19);
  assert.equal(Math.max(...p.ampLevels()),1);
  assert.ok(p.ampLevels().includes(128/255));
  p.update({ampOn:false,ampBalance:-100});
  assert.equal(pre.to.gain.value,0);assert.equal(pre.gain.value,1);
  assert.equal(ctx.split.out[1].gain.value,0);
  p.update({skinId:'classic'});
  assert.equal(p.ampLevels(),null);assert.equal(level.to,regular);
  assert.equal(regular.gain.value,1);assert.equal(regular.to.to.gain.value,-3);
  assert.deepEqual(p.options.ampBands,bands);assert.equal(p.ms,7000);
  assert.equal(music.plays,1);
});

async function mixFixture(options={},incoming=116,repeat=1){
  const probes=[];
  const s=station({webAudio:true,repeat,saved:{analysis:{m0:{gainDb:-6},m1:{gainDb:7}}},
    options:{enabled:false,beatMix:true,mixSeconds:8,mixLimit:8,...options},
    beatEdge(t,tail,signal){probes.push({id:t.id,tail,signal});return {bpm:tail?120:incoming,phase:0,confidence:.9}}});
  await s.p.play();s.expire(340);await flush();
  for(const a of s.elements)a.readyState=4;
  const begin=async()=>{
    const first=s.deck('m0');first.currentTime=100-8*s.p.options.speed;
    s.p.progress();await flush();
  };
  return Object.assign(s,{probes,begin});
}
test('Dos platos, ganancia por canción, potencia constante y relevo sin reiniciar',async()=>{
  const s=await mixFixture({speed:1.25}),p=s.p;
  assert.deepEqual(s.probes.map(({id,tail})=>[id,tail]),[['m0',true],['m1',false]]);
  assert.deepEqual([p.bpm,p.nextBpm],[120,116]);
  const a=s.deck('m0'),b=s.deck('m1');
  await s.begin();
  assert.equal(p.mixing,true);assert.equal(s.music().length,2);
  assert.equal(a.playbackRate,1.25);
  assert.equal(b.playbackRate,1.25*(120/116));assert.equal(b.preservesPitch,true);
  const ga=s.context.inputs.get(a).to,gb=s.context.inputs.get(b).to;
  assert.equal(ga.gain.value,10**(-6/20));assert.equal(gb.gain.value,10**(7/20));
  const ramps=n=>n.to.gain.events.filter(e=>e[0]==='ramp');
  const ra=ramps(ga),rb=ramps(gb);assert.equal(ra.length,48);assert.equal(rb.length,48);
  for(let i=0;i<ra.length;i++){
    assert.ok(Math.abs(ra[i][1]**2+rb[i][1]**2-1)<1e-8);
    assert.equal(ra[i][2],rb[i][2]);
  }
  a.currentTime=95;b.currentTime=5*120/116;p.pause();
  assert.ok(a.paused&&b.paused);await p.play();await flush();
  assert.ok(!a.paused&&!b.paused);assert.equal(b.plays,2);
  a.currentTime=100;b.currentTime=10*120/116;const at=b.currentTime;
  a.end();await flush();
  assert.deepEqual([p.index,p.track.id,p.mixing,s.music().length],[1,'m1',false,1]);
  assert.equal(b.currentTime,at);assert.equal(b.plays,2);assert.equal(b.playbackRate,1.25*(120/116));
  b.currentTime+=4;p.progress();assert.ok(b.playbackRate>1.25&&b.playbackRate<1.25*120/116);
  b.currentTime+=5;p.progress();assert.equal(b.playbackRate,1.25);
  assert.equal(s.last('snapshot').id,'m1');
  await p.saveNow();assert.equal(s.last('save').options.beatMix,true);
});
test('Sin pulso o por encima del límite conserva ambas velocidades, y sin búfer espera',async()=>{
  for(const incoming of [0,76,108]){
    const s=await mixFixture({mixLimit:4,wideMix:false},incoming);
    await s.begin();assert.equal(s.music().length,2);assert.equal(s.deck('m1').playbackRate,1);
    assert.equal(s.p.mixStatus,'Fundido suave');
  }
  const s=await mixFixture();
  s.deck('m1').readyState=2;await s.begin();
  assert.equal(s.music().length,1);s.deck('m0').end();
  assert.equal(s.p.index,1);assert.equal(s.deck('m1').currentTime,0);
});
test('Cancelación de cruces y de análisis al cambiar el transporte o la cola',async()=>{
  for(const action of ['seek','next','jump','off','stop','repeat','move','error','wait','timer']){
    const s=await mixFixture(),p=s.p,a=s.deck('m0'),b=s.deck('m1');
    await s.begin();a.currentTime=94;b.currentTime=2;
    if(action==='seek')p.seek(10000);
    if(action==='next')p.next();
    if(action==='jump')p.jump(2);
    if(action==='off')p.update({beatMix:false});
    if(action==='stop')p.setTimer(0,'track');
    if(action==='repeat')p.repeatMode();
    if(action==='move')p.move(1,2);
    if(action==='error'){b.error={code:2};b.emit('error')}
    if(action==='wait'){b.readyState=1;b.emit('waiting')}
    if(action==='timer'){p.timer=Date.now()-1;p.progress();assert.equal(s.music().length,0);continue}
    assert.equal(s.music().length,1,action);
    assert.equal(p.mixing,false,action);
    if(action==='jump')assert.equal(p.index,2);
    else if(action==='next'){assert.equal(p.index,1);assert.equal(p.ms,2000)}
    else {assert.equal(p.index,0);assert.equal(b.currentTime,0)}
    if(action==='stop'){a.end();assert.equal(s.music().length,0)}
  }
});
test('Una intervención programada tiene prioridad, la mezcla desactivada nunca analiza',async()=>{
  const s=await mixFixture({enabled:true,mode:'fixed',interval:1});
  assert.equal(s.probes.length,0);s.renders[0].ok();await flush();
  await s.begin();assert.equal(s.music().length,1);
  s.deck('m0').end();await flush();assert.ok(s.p.voice);
  const off=await mixFixture({beatMix:false});assert.equal(off.probes.length,0);
  await off.begin();assert.equal(off.music().length,1);
  const repeat=await mixFixture({},116,2);assert.equal(repeat.probes.length,0);
});

test('Precarga una pista y dos locuciones. La reserva no controla el transporte y se aprovecha al avanzar',async()=>{
  const s=station(),p=s.p;
  await p.play();
  assert.deepEqual(s.renders.map(r=>r.index),[1,2]);
  const reserve=s.deck('m1'),loads=reserve.loads;
  reserve.end();
  assert.equal(p.index,0);assert.equal(s.renders.length,2);
  s.renders[0].ok('Antes de la primera nota');await flush();
  s.music()[0].end();await flush();
  assert.equal(p.index,1);assert.equal(p.voice.script,'Antes de la primera nota');
  assert.equal(s.music().length,0);assert.equal(s.deck('m2').paused,true);
  assert.equal(p.history.length,1);assert.equal(reserve.loads,loads);
  p.toggle();assert.equal(p.isPlaying,false);assert.equal(s.mic().paused,true);
  p.toggle();assert.equal(p.isPlaying,true);s.mic().end();await flush();
  assert.equal(s.active.size,0);assert.equal(s.music()[0],reserve);
  assert.equal(p.voice,null);assert.equal(s.renders.length,3);
  assert.equal(s.renders[2].index,3);
});

test('Cambiar la personalidad sustituye las locuciones preparadas sin detener la música',async()=>{
  const s=station({options:{style:'fun',listener:'Ana'}}),p=s.p;
  await p.play();
  const song=s.music()[0], [ready,pending]=s.renders;
  const soul='Al grano y sin bromas.';
  ready.ok('Guion anterior.');await flush();
  song.currentTime=41;
  p.update({soul});
  assert.ok(s.aborts().includes(pending.id));
  assert.equal(song,s.music()[0]);assert.equal(song.currentTime,41);
  assert.equal(s.renders.length,4);
  for(const plan of s.renders.slice(2)){
    assert.equal(plan.options.soul,soul);
    assert.equal(plan.length,'short');
    assert.notEqual(plan.kind,'joke');
  }
  pending.ok('Guion cancelado.');
  s.renders[2].ok('Guion nuevo.');await flush();
  song.end();await flush();
  assert.equal(p.voice.script,'Guion nuevo.');
  assert.equal(p.history.length,1);
  await p.saveNow();
  const reopened=station({saved:s.last('save')});
  assert.equal(reopened.p.options.soul,soul);
  reopened.p.update({soul:''});
  await reopened.p.saveNow();
  const {options}=reopened.last('save');
  assert.equal(options.soul,'');assert.equal(options.style,'fun');assert.equal(options.listener,'Ana');
});

test('Salto rápido y voz tardía o cancelada nunca interrumpen la canción ni cambian el historial',async()=>{
  const s=station(),p=s.p;
  await p.play();const [one,two]=s.renders;
  p.next();assert.equal(s.music()[0].src,'audio/m1');
  assert.ok(s.aborts().includes(one.id));
  one.ok();await flush();
  assert.equal(p.history.length,0);assert.equal(p.voice,null);
  two.ok();await flush();p.next();await flush();
  assert.equal(p.voice.index,2);const late=s.mic().onended;
  p.next();late();await flush();
  assert.equal(p.voice,null);assert.equal(s.music().length,1);
  assert.equal(s.music()[0].src,'audio/m3');assert.equal(p.history.length,1);
  assert.equal(s.active.size,0);
});

test('El intervalo fijo cuenta canciones aunque la cola sea más corta. Se guarda la cadencia',async()=>{
  const s=station({n:3,options:{interval:5}}),p=s.p;
  await p.play();assert.equal(s.renders.length,1);
  assert.equal(s.renders[0].index,2);assert.equal(s.renders[0].slot,5);
  s.renders[0].ok();await flush();
  for(let i=1;i<=4;i++){p.next();assert.equal(p.voice,null)}
  await p.saveNow();const saved=s.last('save');assert.equal(saved.cursor,4);
  const reopened=station({n:3,saved});
  await reopened.p.play();assert.equal(reopened.renders[0].slot,5);
  p.next();await flush();assert.equal(p.voice.index,2);
});

test('La primera tanda entra antes de cantar, y se preparan las siguientes, incluida la vuelta al inicio',async()=>{
  const s=station();begin(s);
  assert.equal(s.p.isPlaying,true);assert.equal(s.music().length,0);
  assert.deepEqual(s.renders.map(r=>r.index),[0,2,0]);
  assert.equal(s.renders[2].prev.id,'m3');
  for(const r of s.renders)r.ok();
  await flush();assert.equal(s.p.voice.index,0);
  s.mic().end();s.p.next();assert.equal(s.p.voice,null);
  s.p.next();await flush();assert.equal(s.p.voice.index,2);
  s.mic().end();s.p.next();s.p.next();await flush();
  assert.equal(s.p.voice.index,0);assert.equal(s.p.history.length,3);
});

test('La apertura no bloquea la radio si la red tarda. Una pausa o salto invalida la espera',async()=>{
  for(const action of ['timeout','pause','next','silence','disable']){
    const s=station();begin(s);
    if(action==='timeout')s.expire(2500);
    else if(action==='disable')s.p.update({enabled:false});
    else s.p[action]();
    s.renders[0].ok();s.expire(2500);await flush();
    assert.ok(s.aborts().includes(s.renders[0].id),action);
    assert.equal(s.p.voice,null);assert.equal(s.p.history.length,0);
    if(action==='pause')assert.equal(s.music().length,0);
    else assert.equal(s.music()[0].src,action==='next'?'audio/m1':'audio/m0');
  }
});

test('El modo de repetición de pista, el final de lista y los temporizadores respetan su límite',async()=>{
  const s=station({repeat:0,n:2});await s.p.play();
  assert.deepEqual(s.renders.map(r=>r.index),[1]);
  s.p.next();s.music()[0].end();
  assert.equal(s.p.index,1);assert.equal(s.p.isPlaying,false);
  const t=station({repeat:2});await t.p.play();
  assert.equal(t.renders.length,0);t.music()[0].end();assert.equal(t.p.index,0);
  t.p.setTimer(0,'track');t.music()[0].end();
  assert.equal(t.p.index,1);assert.equal(t.p.isPlaying,false);
  const v=station();begin(v);v.p.silence();v.p.setTimer(0,'block');
  assert.equal(v.aborts().length,3);v.music()[0].end();
  assert.equal(v.p.isPlaying,true);v.music()[0].end();
  assert.equal(v.p.index,2);assert.equal(v.p.isPlaying,false);
});

test('La muestra suena incluso en pausa y se controla desde el sistema sin arrancar la canción',async()=>{
  const s=station({options:{volume:.25,micLevel:.8}});
  const job=s.p.speak(true);s.renders[0].ok();await job;
  assert.equal(s.p.current,false);assert.equal(s.p.isPlaying,true);
  assert.equal(s.last('snapshot').playing,true);
  assert.equal(s.p.options.djGain,-2); // 80 % migrado al dB entero más próximo.
  assert.ok(Math.abs(s.mic().volume-.2)<.002);
  s.p.toggle();assert.equal(s.last('snapshot').playing,false);
  s.p.toggle();s.mic().end();await flush();
  assert.equal(s.p.current,false);assert.equal(s.p.history.length,0);
  assert.equal(s.last('snapshot').playing,false);assert.equal(s.music().length,0);
  const late=s.p.speak();s.p.next();s.renders[1].ok();await late;
  assert.equal(s.p.voice,null);assert.equal(s.p.index,1);
});

test('Reordena o elimina temas sin reproducir presentaciones antiguas, y detecta duplicados al restaurar',async()=>{
  const s=station(),p=s.p;
  await p.play();
  p.move(2,1);assert.equal(p.queue[1],'m2');
  p.remove(1);assert.equal(p.queue[1],'m1');
  p.add('m0',true);assert.equal(p.queue[1],'m0');
  for(const r of s.renders.slice(0,6))r.ok('Obsoleta');
  await flush();p.next();assert.equal(p.voice,null);assert.equal(p.index,1);
  p.reload(p.library);assert.equal(p.index,1);
  await p.saveNow();const restored=station({saved:s.last('save')});
  assert.equal(restored.p.index,1);assert.equal(restored.p.track.id,'m0');
});

test('Automático y aleatorio preparan voces estables, también al cambiar de modo',async()=>{
  const s=station({options:{mode:'auto',interval:0}}),p=s.p;
  await p.play();assert.equal(s.renders[0].index,1);
  const n=s.renders.length;
  p.update({mode:'random',min:3,max:3,interval:0});
  assert.equal(s.aborts().length,n);
  assert.deepEqual(s.renders.slice(n).map(r=>r.slot),[3,6]);
  p.pause();await p.play();assert.equal(s.renders.length,n+2);
  p.update({enabled:false});assert.equal(s.aborts().length,n+2);
  assert.equal(s.deck('m1').paused,true);
});

test('Una voz en línea fallida se sustituye con voz del sistema y la decodificación admite PCM',async()=>{
  const s=station({options:{engine:'openai',writer:true}});
  await s.p.play();s.renders[0].reject(new Error('Sin conexión'));await flush();
  assert.equal(s.renders[2].options.engine,'system');
  assert.equal(s.renders[2].options.writer,false);s.renders[2].ok();await flush();
  s.p.next();const audio=s.deck('m1');audio.error={code:4};audio.emit('error');
  assert.equal(audio.src,'audio/m1?pcm=1');assert.equal(s.music().length,0);
  s.mic().end();await flush();assert.equal(s.music()[0],audio);
});


test('Saltar una intervención descarta guiños preparados y deja entrar el siguiente tema sin esperar',async()=>{
  const s=station({options:{length:'long'},saved:{history:Array.from({length:35},(_,i)=>({script:'Anterior '+i}))}});
  assert.equal(s.p.history.length,32);
  await s.p.play();s.renders[0].ok('Un remate incompleto');s.renders[1].ok('Un guiño ya obsoleto');
  await flush();s.p.next();await flush();
  const n=s.renders.length;s.p.next();
  assert.equal(s.music()[0].src,'audio/m2');assert.equal(s.p.voice,null);
  assert.equal(s.p.history.length,32);assert.equal(s.p.history.at(-1).interrupted,true);
  assert.equal(s.renders[n].length,'short');assert(!s.renders[n].recent.includes('Un remate incompleto'));
  s.renders[n].ok();await flush();s.p.next();await flush();s.mic().end();
  assert.equal(s.p.history.length,32);assert(!s.p.history.at(-1).interrupted);
});

test('Salir de tandas conserva el audio y el orden, y recupera una frecuencia de hasta doce temas',async()=>{
  for(const options of [{mode:'fixed',interval:12},{mode:'random',interval:0,min:12,max:12}]){
    const s=station({options});begin(s);
    assert.equal(s.p.options.autoAnalyse,true);assert.equal(s.p.options.bias,'auto');assert.equal(s.p.options.blockMode,'mix');
    s.p.next();s.p.setTimer(0,'block');
    const order=[...s.p.queue],audio=s.music()[0];audio.currentTime=41;
    s.p.leaveBlocks();
    assert.equal(s.p.blocks.length,0);assert.equal(s.p.stopAfter,'');
    assert.deepEqual([...s.p.queue],order);assert.equal(s.p.index,1);
    assert.equal(s.music()[0],audio);assert.equal(s.p.ms,41000);
    const voice=s.renders.at(-1);assert.equal(voice.slot,12);voice.ok();
    await flush();for(let i=1;i<12;i++){s.p.next();assert.equal(s.p.voice,null)}
    s.p.next();await flush();assert.equal(s.p.voice.slot,12);
  }
});

const dbFactor=db=>10**(db/20);
async function automatic({onset,lyric,duration=4,webAudio=false,options={}}={}){
  const s=station({webAudio,options});
  s.p.analysis.m1={introMs:onset};
  s.p.lyricIntro.m1=lyric;
  await s.p.play();s.renders[0].ok('Entramos en antena');await flush();s.p.next();
  s.mic().duration=duration;await flush();
  return s;
}

test('El mezclador amplifica la voz sin alterar la música ni regenerar el audio y limita la suma antes del maestro',async()=>{
  const s=station({webAudio:true,options:{volume:.44,micLevel:1}});
  const job=s.p.speak(true);s.renders[0].ok();await job;
  const ctx=s.context,mic=ctx.inputs.get(s.mic()).to,master=ctx.shaper.to;
  assert.equal(mic.gain.value,dbFactor(6));
  assert.equal(master.gain.value,.44);assert.equal(master.to,ctx.destination);
  assert.equal(mic.to.to,ctx.limiter);assert.equal(ctx.limiter.to.to,ctx.shaper);
  assert.equal(s.mic().volume,1);
  s.p.update({djGain:12});assert.equal(mic.gain.value,dbFactor(12));
  assert.equal(s.renders.length,1);assert.equal(master.gain.value,.44);
  s.p.update({djGain:-12});assert.equal(mic.gain.value,dbFactor(-12));
  s.p.update({volume:0});assert.equal(master.gain.value,0);
  const c=ctx.shaper.curve;
  assert.equal(c[0],-c[c.length-1]);assert.equal(c[32768],0);
  assert.ok(c[0]>-1&&c[c.length-1]<1);assert.equal(c[32768+2048],.5);
  assert.ok(c.every((sample,i)=>!i||c[i-1]<=sample));
  await s.p.output('Auriculares');assert.equal(ctx.sinkId,'Auriculares');
  s.mic().end();await flush();
  await s.p.saveNow();assert.equal(s.last('save').options.djGain,-12);
  assert.ok(!('micLevel' in s.last('save').options));
});

test('El silencio heredado sobrevive a la migración hasta ajustar la voz',async()=>{
  const s=station({webAudio:true,options:{micLevel:0}});
  const job=s.p.speak();s.renders[0].ok();await job;
  const mic=s.context.inputs.get(s.mic()).to;
  assert.equal(mic.gain.value,0);assert.equal(s.p.options.djMuted,true);
  s.p.update({djGain:0});assert.equal(mic.gain.value,1);assert.equal(s.p.options.djMuted,false);
});

test('Nivel por pista, con cambios en caliente, sin afectar a la voz, al maestro ni a las canciones sin medida',async()=>{
  const s=station({webAudio:true,saved:{analysis:{m0:{gainDb:-7},m1:{gainDb:8}}}});
  await s.p.play();
  const ctx=s.context,level=ctx.inputs.get(s.deck('m0')).to;
  assert.equal(level.gain.value,dbFactor(-7));
  assert.equal(ctx.inputs.get(s.deck('m1')).to,level);
  assert.equal(ctx.shaper.to.gain.value,.8);
  s.p.update({levelMusic:false});assert.equal(level.gain.value,1);
  assert.deepEqual(level.gain.events.at(-1),['ramp',1,1.75]);
  s.p.update({levelMusic:true});assert.equal(level.gain.value,dbFactor(-7));
  assert.equal(s.renders.length,2);
  s.p.next();assert.equal(level.gain.value,dbFactor(8));
  s.p.next();assert.equal(level.gain.value,1);
  s.p.analysis.m2={gainDb:99};s.dispatch('analysis');assert.equal(level.gain.value,dbFactor(9));
  s.p.analysis.m2={gainDb:-56};s.dispatch('analysis');assert.equal(level.gain.value,dbFactor(-12));
  s.p.analysis.m2={gainDb:-3.5};s.dispatch('analysis');assert.equal(level.gain.value,dbFactor(-3.5));
  assert.equal(s.music().length,1);assert.equal(s.p.voice,null);
});

test('La voz automática corta cabe completa sobre la intro y recupera la canción sin reiniciarla',async()=>{
  const s=await automatic({onset:12500,duration:3.7,webAudio:true});
  const song=s.deck('m1'),mic=s.mic(),ctx=s.context;
  assert.equal(s.p.voice.overlap,true);assert.equal(song.paused,false);
  assert.equal(s.elements[3].paused,true);
  let duck=ctx.inputs.get(song).to;
  while(duck.to!==ctx.limiter)duck=duck.to;
  assert.equal(duck.gain.value,dbFactor(-14));assert.equal(mic.paused,false);
  song.currentTime=2;mic.currentTime=2;s.p.pause();
  assert.ok(mic.paused&&song.paused);await s.p.play();await flush();
  assert.ok(!mic.paused&&!song.paused);
  song.currentTime=3.7;ctx.currentTime=5;const plays=song.plays;mic.end();await flush();
  assert.equal(s.p.ms,3700);assert.equal(s.p.voice,null);assert.equal(song.plays,plays);
  assert.deepEqual(duck.gain.events.slice(-2),[['set',dbFactor(-14),5],['ramp',1,5.45]]);
  assert.ok(!Object.keys(s.p.history.at(-1)).includes('overlap'));
});

test('En las voces largas solo entra la cola. Se respeta el dato más temprano, el margen y la velocidad',async()=>{
  for(const [onset,lyric] of [[13000,8000],[8000,13000],[-1,8000],[8000,undefined]]){
    const s=await automatic({onset,lyric,duration:8,options:{speed:1.25}});
    const bed=s.elements[3],song=s.deck('m1'),mic=s.mic();
    assert.equal(s.p.voice.overlap,false);assert.equal(song.paused,true);assert.equal(bed.paused,false);
    mic.currentTime=2.7;s.p.progress();assert.equal(song.paused,true);
    mic.currentTime=2.81;s.p.progress();assert.equal(song.paused,false);
    assert.equal(s.p.voice.overlap,true);assert.equal(song.volume,.8*dbFactor(-14));
    s.expire(220);assert.equal(bed.paused,true);assert.equal(bed.src,'');
    assert.equal(song.playbackRate,1.25);assert.equal(song.plays,1);
    mic.end();assert.equal(song.volume,.8);assert.equal(song.plays,1);
  }
});

test('Sin margen, con entrada inmediata, con información incierta o con la función desactivada, la música espera',async()=>{
  for(const params of [{},{onset:-1},{onset:0,lyric:10000},{onset:15000,lyric:0},{onset:3499},{onset:20000,options:{talkIntro:false}}]){
    const s=await automatic({...params,duration:1.5});
    assert.equal(s.p.voice.overlap,false);assert.equal(s.music().length,0);
    s.mic().end();assert.equal(s.music().length,1);
  }
  for(const preview of [true,false]){
    const s=station();s.p.lyricIntro.m0=15000;
    await s.p.play();const request=s.p.speak(preview);
    s.renders.at(-1).ok();await request;s.mic().duration=2;s.p.progress();
    assert.equal(s.p.voice.overlap,false);assert.equal(s.music().length,0);
    s.mic().end();assert.equal(s.music().length,1);
  }
});

test('Una marca tardía permite abrir la intro y una revisión anticipada protege al cantante',async()=>{
  const s=await automatic({duration:5,webAudio:true});
  assert.equal(s.p.voice.overlap,false);
  s.p.lyricIntro.m1=9800;s.dispatch('lyricIntro');assert.equal(s.p.voice.overlap,true);
  const song=s.deck('m1'),mic=s.mic(),guard=s.context.inputs.get(mic).to.to;
  assert.equal(s.p.introMs(),9800);
  assert.deepEqual(guard.gain.events.at(-1),['ramp',0,10.1]);
  song.currentTime=2;mic.currentTime=2;s.p.update({speed:1.25});
  assert.ok(Math.abs(guard.gain.events.at(-1)[2]-(1+7.8/1.25-.7))<1e-8);
  s.p.analysis.m1={introMs:2800};s.dispatch('analysis');
  assert.equal(s.p.voice,null);assert.equal(s.p.ms,2000);assert.equal(song.plays,1);
  assert.equal(s.p.history.at(-1).interrupted,true);
  assert.equal(guard.gain.value,1);
});

test('Durante la mezcla, adelantar, saltar y apagar el DJ cancelan la voz con una única pista activa',async()=>{
  for(const action of ['seek','next','back','disable','silence','timer','talkIntro']){
    const s=await automatic({onset:9800,duration:4.2});
    const p=s.p,mic=s.mic(),song=s.deck('m1'),late=mic.onended;mic.currentTime=1.5;song.currentTime=1.5;
    if(action==='seek')p.seek(42400);
    else if(action==='disable')p.update({enabled:false});
    else if(action==='timer'){
      p.timer=Date.now()-1;p.progress();
      assert.equal(p.isPlaying,false);assert.ok(song.paused&&mic.paused);continue;
    }else if(action==='talkIntro'){
      p.update({talkIntro:false});assert.equal(song.paused,true);assert.equal(mic.paused,false);
      mic.end();
    }else p[action]();
    await flush();late();assert.equal(p.voice,null);assert.equal(s.music().length,1);
    assert.equal(s.active.size,0);
    if(action==='seek')assert.equal(p.ms,42400);
    if(action==='next')assert.equal(p.track.id,'m2');
    if(action==='back')assert.equal(p.track.id,'m0');
    if(action==='talkIntro')assert.equal(p.ms,1500);
  }
});

test('Una coletilla pregrabada que vuelve al saltar da paso a la música sin bloquearla',async()=>{
 const s=station(),p=s.p;
 await p.play();
 s.renders[0].ok('Vuelta al estudio con el primer tema.');
 s.renders[1].ok('Vuelta al estudio con el segundo tema.');
 await flush();p.next();await flush();
 assert.equal(p.history.length,1);
 s.mic().end();await flush();p.next();await flush();
 assert.equal(p.voice,null);assert.equal(p.history.length,1);
 assert.equal(s.music()[0].src,'audio/m2');assert.equal(s.active.size,0);
});

test('El modo amplio programa ambas curvas, evita choques largos y puede cancelarse sin reiniciar',async()=>{
 const s=await mixFixture({},80),p=s.p;
 assert.equal(p.options.wideMix,true);
 assert.match(p.mixStatus,/2∶3/);
 const a=s.deck('m0'),b=s.deck('m1');
 const grid=bpm=>({bpm,confidence:.9,phase:0});
 const plan=require('../ui/beats.js').plan(grid(120),grid(80),p.options);
 a.currentTime=100-plan.span;p.progress();await flush();
 assert.ok(p.mixing);assert.equal(s.music().length,2);assert.equal(b.playbackRate,1);
 const ramps=d=>s.context.inputs.get(d).to.to.gain.events.filter(e=>e[0]==='ramp');
 const ra=ramps(a),rb=ramps(b);assert.equal(ra.length,192);assert.equal(rb.length,192);
 assert.ok(rb[48][1]<.15);assert.ok(ra[144][1]<.15);
 for(let i=0;i<ra.length;i++)assert.ok(Math.abs(ra[i][1]**2+rb[i][1]**2-1)<1e-8);
 p.update({wideMix:false});assert.equal(s.music().length,1);
 assert.equal(a.currentTime,100-plan.span);
 assert.equal(b.currentTime,0);assert.equal(p.mixing,false)
});

test('Saltos de tramo replanifican sin mover el tema elegido, las peticiones ni las voces obsoletas',async()=>{
 const s=station({n:60}),p=s.p;
 const original=[...p.queue];p.start(original,0,true);
 assert.equal(p.sessionMood,'Apertura');
 const first=[...p.queue],outgoing=s.renders.slice();
 p.jump(10);
 assert.equal(p.sessionMood,'Cima');assert.equal(p.track.id,first[10]);
 assert.deepEqual([...p.queue.slice(0,11)],first.slice(0,11));
 assert.deepEqual([...p.queue].sort(),[...original].sort());
 for(const r of outgoing){assert.ok(s.aborts().includes(r.id));r.ok()}
 await flush();assert.equal(p.voice,null);
 const request=p.queue[40],second=p.queue[28];
 p.move(40,11);assert.equal(p.queue[11],request);
 p.add(second,true);assert.equal(p.queue[11],second);assert.equal(p.queue[12],request);
 p.remove(11);assert.equal(p.queue[11],request);
 assert.equal(p.track.id,first[10]);
 await p.saveNow();
 const loaded=station({n:60,saved:s.last('save')});
 loaded.p.update({djShuffle:false});assert.equal(loaded.p.sessionMood,'');
 loaded.p.update({djShuffle:true});assert.equal(loaded.p.queue[11],request);
 loaded.p.shuffleQueue();
 assert.deepEqual([...loaded.p.queue],original);
 assert.equal(loaded.p.track.id,first[10]);
});

test('Editar la lista activa actualiza la reserva. La sesión normal conserva su orden y sus peticiones',async()=>{
 const s=station({n:10}),p=s.p;
 p.start(['m0','m2','m3','m4'],0,false,[],'lista-1');
 const music=s.music()[0];music.currentTime=27;
 p.syncList('otra','m3',false);assert.deepEqual([...p.queue],['m0','m2','m3','m4']);
 p.syncList('lista-1','m2',false);p.syncList('lista-1','m7',true);
 assert.deepEqual([...p.queue],['m0','m3','m4','m7']);
 assert.ok(s.deck('m3').paused);assert.equal(s.music()[0],music);
 assert.equal(p.ms,27000);
 p.clearQueue();assert.deepEqual([...p.queue],['m0']);
 p.syncList('lista-1','m8',true);assert.deepEqual([...p.queue],['m0']);
 assert.deepEqual([...s.last('precache').ids],[])
});

test('El horizonte de caché respeta saltos, fin, repetición y temporizador. Cambiar su tamaño o el diseño conserva el DJ',async()=>{
 const s=station({n:8}),p=s.p;
 const ids=()=>[...s.last('precache').ids];
 assert.deepEqual(ids(),[]);
 await p.play();assert.deepEqual(ids(),['m1','m2','m3','m4']);
 const count=s.renders.length;
 p.update({streamCache:3,skinId:'classic'});assert.deepEqual(ids(),['m1','m2','m3']);
 assert.equal(s.renders.length,count);assert.equal(s.aborts().length,0);
 p.jump(6);assert.deepEqual(ids(),['m7','m0','m1']);
 p.repeatMode();assert.deepEqual(ids(),[]);
 p.repeatMode();assert.deepEqual(ids(),['m7']);
 p.repeatMode();p.setTimer(0,'track');assert.deepEqual(ids(),[]);
 p.setTimer(0,'');p.update({streamCache:0});assert.deepEqual(ids(),[]);
 assert.ok(s.deck('m7').paused);
 p.update({streamCache:4});p.pause();p.move(7,2);assert.deepEqual(ids(),['m0','m1','m7','m2']);
 const b=station();begin(b);b.p.setTimer(0,'block');assert.deepEqual([...b.last('precache').ids],['m1']);
});

test('Al reproducir Favoritas los cambios llegan a la cola sin repetir el tema en curso',async()=>{
 const s=station({n:6}),p=s.p;
 p.favs=['m1','m2','m4'];p.start(p.favs,0,false,[],':favs');
 const song=s.music()[0];song.currentTime=12;
 p.like('m2');assert.deepEqual([...p.queue],['m1','m4']);
 p.like('m1');p.like('m1');assert.deepEqual([...p.queue],['m1','m4']);
 p.like('m5');assert.deepEqual([...p.queue],['m1','m4','m5']);
 assert.equal(p.ms,12000);assert.equal(s.music()[0],song);
 await p.saveNow();const restored=station({n:6,saved:s.last('save')});
 restored.p.like('m4');assert.deepEqual([...restored.p.queue],['m1','m5']);
});
test('Pulsar el siguiente tema durante el cruce mantiene la mezcla avanzada',async()=>{
 const s=await mixFixture(),p=s.p;await s.begin();const b=s.deck('m1');
 b.currentTime=2.2;p.jump(1);
 assert.equal(p.ms,2200);assert.equal(s.music()[0],b);assert.equal(b.plays,1)
});
test('El avance continuo conserva la próxima docena de canciones y cubre toda la lista',()=>{
 const s=station({n:100,options:{enabled:false},repeat:0}),p=s.p;
 const first=[...p.queue],heard=[];
 p.start(first,0,true);
 for(let i=0;i<99;i++){
   const horizon=[...p.queue.slice(i+1,i+13)];heard.push(p.track.id);p.next();
   assert.deepEqual([...p.queue.slice(i+1,i+13)],horizon);
   assert.equal(p.index,i+1)
 }
 heard.push(p.track.id);
 assert.deepEqual(heard.sort(),first.sort())
});

test('Medición voluntaria con mezcla apagada, sin etiquetas, sin PCM en el estado y con caducidad por archivo y versión',async()=>{
 let n=0;
 const measureTempo=async t=>{n++;return {bpm:145.2,segments:3,samples:new Float32Array(2)}};
 const s=station({measureTempo,options:{enabled:false,beatMix:false}}),p=s.p,t=p.tracks.get('m3');
 t.bpm=80;
 assert.equal(p.tempoFor(t),0);assert.equal(p.cachedTempo(t.id),null);
 const [a,b]=await Promise.all([p.measureTempo(t.id),p.measureTempo(t.id)]);
 assert.equal(n,1);assert.equal(a.bpm,145.2);assert.equal(b.cached,false);
 assert.equal(p.tempoFor(t),145);assert.equal(t.bpm,80);
 assert.equal((await p.measureTempo(t.id)).cached,true);assert.equal(n,1);
 assert.equal((await p.measureTempo(t.id,true)).cached,false);assert.equal(n,2);
 p.saveNow();const saved=s.last('save');
 assert.deepEqual(Object.keys(saved.tempoReadings[0][1]).sort(),['bpm','stamp','version']);
 const restored=station({saved,measureTempo}).p;
 assert.equal((await restored.measureTempo(t.id)).bpm,145.2);assert.equal(n,2);
 assert.equal(station({saved,measureTempo,tempoVersion:3}).p.cachedTempo(t.id),null);
 const half=await restored.tempoChoice(t.id,.5);
 assert.equal(half.detectedBpm,145.2);assert.equal(half.beatManual,true);
 assert.equal(half.beatScale,.5);assert.equal(half.bpm,72.6);assert.equal(n,2);
 restored.reload(restored.library.map(x=>x.id===t.id?{...x,stamp:'archivo nuevo'}:x));
 assert.equal(restored.cachedTempo(t.id),null);assert.equal(restored.tempoFor(restored.tracks.get(t.id)),0);
 assert.equal((await restored.measureTempo(t.id)).beatManual,false);assert.equal(n,3);
 assert.equal(s.music().length,0);
});
test('La corrección del cuerpo y la mezcla comparten preferencia y recalculan la fase sin tocar velocidad',async()=>{
 const options={enabled:false,beatMix:true,mixSeconds:8,mixLimit:8};
 const beatEdge=(t,tail)=>({bpm:tail?162:81,phase:.1,halfPhase:.1+60/162,confidence:.85});
 const s=station({webAudio:true,options,beatEdge,measureTempo:async()=>({bpm:162})}),p=s.p;
 await p.play();s.expire(340);await flush();
 await p.tempoChoice('m0',.5);await p.tempoChoice('m1',.5);
 assert.equal(p.bpm,81);assert.equal(p.beatScale,.5);assert.equal(p.nextBpm,81);
 assert.equal(p.nextBeatManual,true);assert.equal(p.nextBeatScale,1);
 assert.equal(p.setBeatScale('m0',1),true);
 assert.equal(p.cachedTempo('m0').bpm,162);assert.equal(p.tempoFor(p.track),162);
 assert.equal(p.cachedTempo('m0').beatManual,false);assert.equal(s.deck('m0').playbackRate,1);
});
test('No se guardan estimaciones fallidas ni resultados de una edición que ya fue reemplazada',async()=>{
 let finish,signal;
 const p=station({measureTempo:(t,s)=>t.id==='m1'?null:new Promise(resolve=>{finish=resolve;signal=s})}).p;
 assert.match((await p.measureTempo('m1')).error,/pulso/);assert.equal(p.cachedTempo('m1'),null);
 const old=p.measureTempo('m2');
 p.reload(p.library.map(x=>x.id==='m2'?{...x,stamp:'nueva edición'}:x));
 assert.ok(signal.aborted);finish({bpm:120});
 assert.equal((await old).bpm,0);assert.equal(p.cachedTempo('m2'),null);
});
test('Corrección de pulso por pista sin volver a leer audio ni alterar la velocidad de reproducción',async()=>{
 const options={enabled:false,beatMix:true,mixSeconds:8,mixLimit:8};
 const measured=[];
 let tempo=162;
 const beatEdge=(t,tail)=>{measured.push(t.id);return {bpm:tail?tempo:81,phase:.1,halfPhase:.1+60/162,confidence:.85}};
 const s=station({webAudio:true,options,beatEdge}),p=s.p;
 await p.play();s.expire(340);await flush();
 assert.deepEqual([p.bpm,p.nextBpm,p.nextBeatId],[162,81,'m1']);
 assert.equal(p.setBeatScale('m2',.5),false);
 assert.equal(p.setBeatScale('m0',2),false);
 assert.equal(p.setBeatScale('m0',.5),true);
 assert.equal(p.setBeatScale('m1',2),true);
 assert.deepEqual([p.bpm,p.detectedBpm,p.beatScale,p.beatManual],[81,162,.5,true]);
 assert.deepEqual([p.nextBpm,p.nextDetectedBpm,p.nextBeatScale,p.nextBeatManual],[162,81,2,true]);
 assert.equal(s.deck('m0').playbackRate,1);
 assert.deepEqual(measured,['m0','m1']);
 p.saveNow();
 const saved=s.last('save');
 assert.equal(saved.beatChoices.length,2);
 tempo=81;
 const restored=station({webAudio:true,saved,beatEdge});
 await restored.p.play();restored.expire(340);await flush();
 assert.deepEqual([restored.p.bpm,restored.p.beatScale,restored.p.beatManual],[81,1,true]);
 assert.equal(restored.p.nextBpm,162);
 assert.equal(restored.p.setBeatScale('m1',1),true);
 assert.deepEqual([restored.p.nextBpm,restored.p.nextBeatManual],[81,false]);
 restored.p.saveNow();assert.equal(restored.last('save').beatChoices.length,1);
});

async function outroFixture({ready=true,options={},tailSilence=()=>5}={}){
 const s=station({webAudio:true,options,tailSilence});
 await s.p.play();s.deck('m0').readyState=4;s.deck('m1').readyState=4;
 if(ready){s.renders[0].ok('Las primeras notas de la siguiente canción.');await flush()}
 s.expire(340);await flush();
 return s
}
test('El DJ entra al final audible con o sin mezcla de BPM y cede a la canción reservada una sola vez',async()=>{
 for(const beatMix of [true,false]){
  const s=await outroFixture({options:{beatMix}}),{p}=s;
  const old=s.deck('m0');old.currentTime=93;p.progress();assert.equal(p.voice,null);
  old.currentTime=94;p.progress();await flush();
  const mic=s.mic();assert.equal(p.voice.index,1);assert(!old.paused&&!mic.paused);
  assert.equal(p.mixing,false);assert.equal(p.history.length,1);
  let duck=s.context.inputs.get(old).to;
  while(duck.to!==s.context.limiter)duck=duck.to;
  assert.equal(duck.gain.events.at(-1)[1],0);
  assert.ok(Math.abs(duck.gain.events.at(-1)[2]-2.06)<.01);
  mic.duration=5;mic.currentTime=1.1;p.lyricIntro.m1=12000;
  old.end();await flush();assert.equal(p.index,1);assert.equal(s.deck('m1').plays,1);
  assert.equal(mic.plays,1);assert.equal(p.voice.overlap,true);
  mic.end();await flush();assert.equal(p.history.length,1);assert.equal(p.voice,null);
  assert.equal(s.deck('m1').plays,1);assert.equal(s.music().length,1);assert.equal(s.active.size,0)
 }
});
test('Fundido al final físico si no hay silencio o el servidor rechaza la lectura parcial',async()=>{
 for(const tailSilence of [()=>0,()=>{throw Error('Sin rangos')}]){
  const s=await outroFixture({tailSilence}),old=s.deck('m0');
  old.currentTime=97;s.p.progress();assert.equal(s.p.voice,null);
  old.currentTime=99;s.p.progress();await flush();assert(s.p.voice);assert(!old.paused);
  s.expire(1000);await flush();assert.equal(s.p.index,1);
  assert.equal(s.music().length,0);s.mic().end();await flush();
  assert.equal(s.music().length,1);assert.equal(s.deck('m1').plays,1)
 }
});
test('Sin voz preparada y con parada programada o repetición no se atenúa el final',async()=>{
 for(const action of ['pending','repeat','timer','stopAfter']){
  const s=await outroFixture({ready:action!=='pending'});
  if(action==='repeat')s.p.repeatMode();
  if(action==='timer')s.p.timer=Date.now()+1000;
  if(action==='stopAfter')s.p.setTimer(0,'track');
  const old=s.deck('m0');old.currentTime=99;s.p.progress();await flush();
  assert.equal(s.p.voice,null);assert.equal(s.p.history.length,0);assert(!old.paused);
  assert.equal(s.music().length,1)
 }
});
test('Una pausa, un salto, una reordenación o un fallo de la locución no duplican el relevo',async()=>{
 for(const action of ['pause','next','seek','disable','move','error','silence']){
  const s=await outroFixture(),{p}=s,old=s.deck('m0');old.currentTime=94;p.progress();await flush();
  const mic=s.mic(),late=mic.onended;assert(mic);assert(!old.paused);
  if(action==='pause'){
   p.pause();assert(old.paused&&mic.paused);p.progress();assert.equal(p.index,0);
   await p.play();await flush();assert(!old.paused&&!mic.paused);assert.equal(p.history.length,1);
   old.end();mic.end()
  }else if(action==='seek')p.seek(25500);
  else if(action==='disable')p.update({enabled:false});
  else if(action==='move')p.move(1,2);
  else if(action==='error')mic.onerror();
  else p[action]();
  await flush();late();p.progress();await flush();
  assert.equal(s.active.size,0);assert.equal(p.voice,null);assert.equal(s.music().length,1);
  assert.equal(p.index,['pause','next'].includes(action)?1:0);
  if(action==='seek')assert.equal(p.ms,25500);
  assert.equal(p.history.length,1);
 }
});
test('Si el audio de la locución no arranca, la canción sigue sin bajar ni volver a disparar el DJ',async()=>{
 const s=await outroFixture(),{p}=s,old=s.deck('m0');
 s.elements[2].play=async()=>{throw Error('Audio dañado')};
 old.currentTime=94;p.progress();await flush();p.progress();await flush();
 assert.equal(p.voice,null);assert.equal(p.history.length,0);assert.equal(s.music().length,1);assert.equal(s.renders.length,2);
 assert.equal(s.active.size,0);assert(!old.paused);old.end();await flush();assert.equal(p.index,1);assert.equal(s.deck('m1').plays,1);
});

function receiver(s){
  const session='cast-test';
  const load=()=>s.last('castTrack');
  const ctrl=()=>s.last('castControl');
  const signal=(state,extra={})=>s.p.trackState({session,serial:load().serial,state,...extra});
  s.p.connectTracks(session);
  return {session,load,ctrl,signal};
}
test('DJ por pistas conserva la cola, separa voz y canción y descarta finales antiguos',async()=>{
  const s=station({options:{castMode:'dj',beatMix:true,bed:.4,talkIntro:true}});
  const {p}=s;
  await p.play();
  s.deck('m0').currentTime=8.5;
  s.renders[0].ok();
  await flush();
  const {load,ctrl,signal,session}=receiver(s);
  assert.equal(load().id,'m0');
  assert.equal(load().position,8500);
  assert.equal(load().serial,1);
  assert.equal(s.music().length,0);
  assert(!('options' in load()));
  signal('playing');
  signal('ended');
  assert.equal(p.track.id,'m1');
  assert.ok(p.castVoice);
  assert.deepEqual(Array.from(load().voice),[1,2,3]);
  assert.ok(!('id' in load())&&!('script' in load()));
  const voice=load().serial;
  signal('playing',{position:2100,duration:9000});
  assert.equal(p.history.length,1);
  p.pause();
  assert.equal(ctrl().action,'pause');
  p.seek(3200);
  assert.equal(ctrl().action,'seek');
  assert.equal(ctrl().position,3200);
  assert.equal(ctrl().playing,false);
  assert.equal(p.duration,9000);assert.equal(p.ms,3200);
  await p.saveNow();
  assert.equal(s.last('save').position,0);
  assert.equal(s.last('save').options.castMode,'dj');
  assert.equal(JSON.stringify(s.last('save')).includes('0":1,"1":2'),false);
  await p.play();assert.equal(ctrl().action,'play');
  p.next();
  assert.equal(load().id,'m1');
  assert.equal(p.voice,null);
  assert.equal(load().position,0);
  assert.ok(p.history.at(-1).interrupted);
  assert.ok(load().serial>voice);
  const song=load();
  signal('ended',{serial:voice});
  signal('ended',{session:'anterior'});
  assert.equal(song,load());
  p.move(3,2);
  p.next();
  assert.equal(load().id,'m3');
  assert.ok(s.elements.every(a=>a.paused));
  signal('playing',{position:7200});
  p.disconnectTracks(session,true);
  assert.ok(p.paused&&s.elements.every(a=>a.paused));
  s.deck('m3').emit('loadedmetadata');
  assert.ok(Math.abs(p.ms-7200)<100);
});
test('Una voz preparada acaba antes de cargar el tema y el temporizador sigue deteniendo la cola',async()=>{
  const s=station();
  await s.p.play();
  s.renders[0].ok();
  await flush();
  const {load,signal}=receiver(s);
  signal('ended');signal('playing',{position:500,duration:7100});
  const clip=load();
  assert.ok(clip.voice);
  assert.equal(s.p.index,1);
  s.p.progress();
  assert.equal(clip,load());
  signal('ended');
  assert.equal(load().id,'m1');
  assert.equal(load().playing,true);
  assert.equal(s.p.track.id,'m1');
  assert.equal(s.p.voice,null);
  assert.ok(!s.p.history.at(-1).interrupted);
  s.p.setTimer(0,'track');
  signal('ended');
  assert.equal(s.p.track.id,'m2');
  assert.ok(s.p.paused&&s.elements.every(a=>a.paused));
  await s.p.play();
  assert.equal(load().id,'m2');
});
test('Habla ahora espera al audio sin pausar y devuelve la canción a su posición',async()=>{
  const s=station({options:{enabled:false}});
  const {p}=s;
  await p.play();
  const {session,load,ctrl,signal}=receiver(s);
  signal('playing',{position:30500});
  const job=p.speak();
  assert.ok(p.isPlaying&&!ctrl());
  assert.equal(load().id,'m0');
  signal('playing',{position:34000});
  s.renders.at(-1).ok();
  await job;
  assert.ok(load().voice);
  signal('playing',{position:1900,duration:8000});
  const pos=p.songMs;
  assert.ok(pos>=34000&&pos<34500);
  assert.equal(p.history.length,1);
  signal('ended');
  assert.equal(load().id,'m0');
  assert.equal(load().position,pos);
  signal('playing',{position:38000});
  p.seek(67000);
  assert.equal(ctrl().action,'seek');
  assert.equal(ctrl().position,67000);
  assert.equal(ctrl().playing,true);
  assert.ok(s.elements.every(a=>a.paused));
  p.disconnectTracks(session,false);
  const music=s.deck('m0');music.emit('loadedmetadata');
  assert.equal(p.ms,67000);
  assert.deepEqual(s.music(),[music]);
});
test('Adelantar sin voz lista no retrasa la música ni deja entrar una voz obsoleta',async()=>{
  const s=station();
  await s.p.play();
  const {load,signal}=receiver(s);
  const old=s.renders[0];
  s.p.next();
  assert.equal(load().id,'m1');
  old.ok();await flush();
  assert.ok(!s.p.voice);
  assert.equal(load().id,'m1');
  signal('playing',{position:14000});
  signal('error',{error:'Error de prueba'});
  assert.ok(s.p.paused&&s.elements.every(a=>a.paused));
  await s.p.play();
  assert.equal(load().id,'m1');
  assert.ok(load().position>=14000);
});
test('Al conectar durante la locución se conserva su reloj y permanece en pausa si lo estaba',async()=>{
  const s=station({options:{enabled:false}});
  const job=s.p.speak();
  s.renders.at(-1).ok();await job;
  s.mic().currentTime=1.75;
  s.p.pause();
  const {load,ctrl,signal}=receiver(s);
  assert.ok(load().voice&&!load().playing);
  assert.equal(load().position,1750);
  assert.ok(s.elements.every(a=>a.paused));
  await s.p.play();
  assert.equal(ctrl().action,'play');
  signal('playing',{position:3000,duration:4500});
  signal('ended');
  assert.equal(s.p.history.length,1);
  assert.ok(!s.p.voice&&s.p.paused);
  assert.equal(load().serial,1);
});
test('Una voz rechazada no se cuenta como escuchada y da paso a la canción',async()=>{
  const s=station();
  await s.p.play();s.renders[0].ok();await flush();
  const {load,signal}=receiver(s);
  s.p.next();
  assert.ok(load().voice);
  signal('error',{error:'El receptor no admite el formato de voz.'});
  assert.equal(s.p.history.length,0);
  assert.equal(load().id,'m1');
  assert.ok(s.elements.every(a=>a.paused));
});
