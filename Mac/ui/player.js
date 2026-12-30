'use strict';
window.player=(()=>{
 const api=window.api;
 let main=new Audio(),reserve=new Audio(),reserveId='',opening=null,cursor=0;
 const mic=new Audio(),bed=new Audio();
 const ampHz=[60,170,310,600,1000,3000,6000,12000,14000,16000];
 const defaults={theme:'dark',accent:'coral',shape:'round',tray:true,volume:.8,speed:1,fade:1,skip:10,resume:true,eq:[0,0,0,0,0],autoAnalyse:true,
    ampBands:ampHz.map(()=>0),ampOn:false,ampPre:0,ampBalance:0,
    beatMix:false,mixSeconds:8,mixLimit:8,wideMix:true,djShuffle:true,skinId:'classic',platterSpeed:'33',streamCache:4,castMode:'radio',
    enabled:true,engine:'system',voice:'',writer:false,research:false,rate:1,interval:0,mode:'auto',min:2,max:5,
    studioMode:'local',studioLocalVoice:'default',studioServerVoice:'default',studioModel:'tts-1',studioRevision:0,
    writerProvider:'local',scriptVariety:'auto',elevenVoice:'',elevenModel:'eleven_multilingual_v2',soul:'',
    station:'Ondia',listener:'',dedication:'',style:'close',bias:'auto',length:'auto',blockSize:0,blockMode:'mix',overrides:{},
    bed:.14,backing:'auto',djGain:6,djMuted:false,talkIntro:true,levelMusic:true,dialect:'es-ES',expression:'natural',voiceModel:'mini',magModel:'v4',magStability:50,magSpeed:100};
 const p={library:[],tracks:new Map(),queue:[],original:[],index:0,blocks:[],favs:[],lists:[],stations:[],recentStations:[],tags:{},history:[],analysis:{},lyricIntro:Object.create(null),options:{...defaults},shuffle:false,repeat:1,
   get track(){return p.tracks.get(p.queue[p.index])||p.library[0]},get current(){return want||!main.paused},
   get isPlaying(){if(remote)return remote.item?.playing??want;return p.voice?!mic.paused:p.current},
   get castVoice(){return !!(remote&&p.voice)},get songMs(){return remote?remotePosition():p.ms},get paused(){return !p.isPlaying},
   get trialPending(){return manual.startsWith('trial-')},
   get manualPending(){return !!manual},
   mixStatus:'Mezcla desactivada',bpm:0,nextBpm:0,mixing:false,beatScale:1,nextBeatScale:1,detectedBpm:0,nextDetectedBpm:0,beatManual:false,nextBeatManual:false,nextBeatId:'',
   get sessionMood(){return adaptive()?DJ.sessionMood(p.index,p.queue.length):''},
   trialError:'',
   get duration(){if(remote)return remote.item?.duration??(p.track?.duration||0);return isFinite(main.duration)&&main.duration?main.duration*1000:p.track?.duration||0},
   get ms(){if(remote)return clockMs();return hand?Math.round(hand.anchor+hand.delta):Math.round(main.currentTime*1000)||startAt||0},voice:null,studio:'',timer:0,stopAfter:'',ready:false};
 let seq=0,sourceSeq=0,startAt=0,voiceSeq=0,manual='',voiceUrl='',resumeAfter=false,want=false,graph,fadeAt=0,failed=0,wasPCM=false;
 let pair=null,cross=null,recovery=null,launchTimer,pins=new Set(),listId='',cacheArmed=false;
 let tailProbe=null,outro=null,announced=null;
 let remote=null,voiceClip=null;
 const prepared=new Map(),measuredTempo=new Map(),beatChoices=new Map(),clamp=(n,a,b)=>Math.max(a,Math.min(b,n));
 main.preload='metadata';mic.preload='auto';bed.loop=true;
 const say=(msg)=>window.toast?.(msg);
 function sync(ev){if(!p.ready)return;window.onPlayer?.(ev);nowPlaying(ev)}
 const opt=()=>p.options;
 const tempoReadings=new Map(),tempoTasks=new Map();
 function pack(){
  const {queue,original,index,blocks,favs,lists,options,repeat,shuffle,history,analysis}=p;
  return {queue,original,index,blocks,favs,lists,stations:p.stations,recentStations:p.recentStations,tags:p.tags,options,repeat,shuffle,history,analysis,cursor,position:p.songMs,pins:[...pins],listId,beatChoices:[...beatChoices],tempoReadings:[...tempoReadings]}
 }
 let saveTimer;
 function save(){clearTimeout(saveTimer);saveTimer=setTimeout(()=>api.call('save',pack()),120)}
 function valid(ids){return (ids||[]).filter(id=>p.tracks.has(id))}
 function setLibrary(tracks){
  measuredTempo.clear();
  p.library=tracks;p.tracks=new Map(tracks.map(t=>[t.id,t]));
  for(const [id,task] of tempoTasks){
    if(!p.tracks.has(id)||task.stamp!==beatStamp(p.tracks.get(id))){
      task.controller.abort();tempoTasks.delete(id);
    }
  }
  for(const [id,value] of tempoReadings)if(!validTempo(p.tracks.get(id),value))tempoReadings.delete(id);
  for(const [id,choice] of beatChoices){
    const t=p.tracks.get(id);
    if(!t||choice.stamp!==beatStamp(t)||![.5,2].includes(choice.scale)||!(choice.target>=35&&choice.target<=300))beatChoices.delete(id);
  }
  for(const t of tracks)refreshTempo(t);
  if(window.Analyze?.restore)window.Analyze.restore(p);
  else for(const t of tracks)Object.assign(t,p.analysis[t.id]||{});
 }
 function reload(tracks,first){
  finishHand();stopMotor();forgetPair();
  const was=p.track?.id,oldLength=p.queue.length;resetCabin(false);setLibrary(tracks);
  const validPins=new Set(),remaining=[];
  p.queue.forEach((id,i)=>{
    if(!p.tracks.has(id))return;
    if(pins.has(i))validPins.add(remaining.length);
    if(i===p.index)p.index=remaining.length;
    remaining.push(id)
  });
  p.queue=remaining;p.original=valid(p.original);pins=validPins;
  if(p.queue.length!==oldLength)p.blocks=[];
  if(!p.queue.length){p.queue=tracks.map(t=>t.id);p.original=[...p.queue];p.shuffle=false;listId=''}
  if(!p.queue.includes(was)){cursor=0;const i=Math.max(0,p.queue.indexOf(first));arrange(i+1);load(i,false)}
  else{if(p.queue[p.index]!==was)p.index=p.queue.indexOf(was);arrange(p.index+1);if(want&&!remote&&main.paused&&!p.voice)void play(true);window.Lyrics?.cueNext?.();gain();warm();sync('queue')}
  save()
 }
 function setup(tracks,s={}){
  p.options={...defaults,...s.options};
  if(p.options.castMode!=='dj')p.options.castMode='radio';
  const savedBands=Array.isArray(p.options.ampBands)?p.options.ampBands:[];
  p.options.ampBands=ampHz.map((_,i)=>clamp(Number(savedBands[i])||0,-12,12));
  p.options.ampPre=clamp(Number(p.options.ampPre)||0,-12,12);
  p.options.ampBalance=clamp(Number(p.options.ampBalance)||0,-100,100);
  if(!['local','openai','gemini','chatgpt','google','grok'].includes(s.options?.writerProvider))
   p.options.writerProvider=s.options?.writer?'openai':'local';
  p.options.writer=p.options.writerProvider!=='local';
  // En 1.0 el control lineal solo atenuaba. Mantener el silencio y las
  // atenuaciones elegidas. El antiguo máximo era también el valor de fábrica.
  if(s.options?.djGain==null && s.options?.micLevel>=0 && s.options.micLevel<1){
    p.options.djMuted=s.options.micLevel===0;
    p.options.djGain=clamp(Math.round(20*Math.log10(s.options.micLevel)),-12,0)
  }
  delete p.options.micLevel;
  for(const k of ['lists','favs','stations','recentStations','tags','history','analysis','shuffle','repeat'])if(s[k]!==undefined)p[k]=s[k];
  p.history=p.history.slice(-32);
  if(Array.isArray(s.beatChoices))for(const item of s.beatChoices){
    if(Array.isArray(item)&&typeof item[0]==='string'&&item[1]?.stamp)beatChoices.set(item[0],item[1]);
  }
  if(Array.isArray(s.tempoReadings))for(const item of s.tempoReadings){
    if(Array.isArray(item)&&typeof item[0]==='string'&&item[1]?.stamp){
      const {stamp,bpm,version}=item[1];
      tempoReadings.set(item[0],{stamp,bpm,version});
    }
  }
  setLibrary(tracks);p.queue=valid(s.queue);p.original=valid(s.original);
  if(!p.queue.length)p.queue=tracks.map(t=>t.id);
  if(!p.original.length)p.original=[...p.queue];
  p.index=Number.isInteger(s.index)&&p.queue[s.index]&&p.queue[s.index]===s.queue?.[s.index]?s.index:Math.max(0,p.queue.indexOf(s.queue?.[s.index]));
  cursor=Number.isInteger(s.cursor)&&s.cursor>=0&&s.cursor<=8192?s.cursor:p.index;
  if(p.queue.length===s.queue?.length)p.blocks=s.blocks||[];
  if(p.queue.length===s.queue?.length&&Array.isArray(s.pins))pins=new Set(s.pins.filter(i=>Number.isInteger(i)&&i>=0&&i<p.queue.length));
  listId=s.listId===':favs'||p.lists.some(l=>l.id===s.listId)?s.listId:'';
  p.ready=true;load(p.index,false,p.options.resume&&s.queue?.[s.index]===p.track?.id?s.position:0);
  if(navigator.mediaSession){
    const commands={play:play,pause:pause,previoustrack:back,nexttrack:next,seekto:e=>seek(e.seekTime*1000),seekbackward:e=>seek(p.ms-(e.seekOffset||10)*1000),seekforward:e=>seek(p.ms+(e.seekOffset||10)*1000),stop:()=>{pause();seek(0)}};
    for(const [k,v] of Object.entries(commands))try{navigator.mediaSession.setActionHandler(k,v)}catch{}
  }
 }
 function nowPlaying(ev){
   const t=p.track,m=navigator.mediaSession;
   if(!t)return;
   if(m)try{
     if(ev==='track'||ev==='queue'||remote&&ev==='update')m.metadata=new MediaMetadata({title:p.castVoice?'DJ · '+(opt().station||'Ondia'):t.title,artist:p.castVoice?'Después · '+t.title:t.artist,album:t.album,artwork:t.art?[{src:t.src==='demo'?'demo/covers.png':`art/${t.id}`}]:[]});
     m.playbackState=p.isPlaying?'playing':'paused';
     if(p.duration>0)m.setPositionState({duration:p.duration/1000,position:Math.min(p.ms,p.duration)/1000,playbackRate:remote?1:main.playbackRate});
   }catch{}
   const clock=mixFrame(),incoming=clock&&p.tracks.get(clock.mixTo);
   const nextTrack=incoming?{id:incoming.id,title:incoming.title,artist:incoming.artist,art:incoming.art,src:incoming.src,album:incoming.album}:null;
   api.call('snapshot',{clock,nextTrack,skinId:opt().skinId,theme:opt().theme,album:t.album,title:p.castVoice?'DJ · '+(opt().station||'Ondia'):t.title,artist:p.castVoice?'Después · '+t.title:t.artist,id:t.id,art:t.art,src:t.src,duration:p.duration,ms:p.ms,playing:p.isPlaying,liked:p.favs.includes(t.id),shuffle:p.shuffle,voice:!!p.voice,accent:opt().accent});
 }
 const db=value=>10**(value/20);
 function adjust(node,value,seconds){
   if(node.aim===value && seconds)return;
   const param=node.gain,now=graph.ctx.currentTime;
   const current=param.value;
   param.cancelScheduledValues(now);
   if(seconds && node.aim!==undefined){
     // Anclar el comienzo de la rampa al instante actual. Un valor fijado
     // hace varios segundos no debe adelantar la recuperación del volumen.
     param.setValueAtTime(current,now);
     param.linearRampToValueAtTime(value,now+seconds)
   }
   else param.setValueAtTime(value,now);
   node.aim=value
 }
 function equalize(fresh=false){
   const o=opt();tempo();
   if(graph){
     graph.nodes.forEach((f,i)=>{f.gain.value=o.eq[i]||0});
     ampSettings(o,fresh)
   }
   gain(fresh)
 }
 // Una segunda cadena en la rama musical mantiene intactos el micro y la base del DJ.
 function createAmp(ctx){
   const pre=ctx.createGain(),left=ctx.createGain(),right=ctx.createGain();
   const split=ctx.createChannelSplitter(2),join=ctx.createChannelMerger(2);
   pre.channelCountMode='explicit';pre.channelCount=2;
   let last=pre;
   const filters=ampHz.map(hz=>{
     const f=ctx.createBiquadFilter();f.type='peaking';f.frequency.value=Math.min(hz,ctx.sampleRate*.49);
     f.Q.value=hz>=12000?3.5:1.35;last.connect(f);last=f;return f
   });
   last.connect(split);split.connect(left,0);split.connect(right,1);
   left.connect(join,0,0);right.connect(join,0,1);
   const meter=ctx.createAnalyser();
   meter.fftSize=2048;meter.minDecibels=-90;meter.maxDecibels=-18;meter.smoothingTimeConstant=.65;
   const data=new Uint8Array(meter.frequencyBinCount),bins=[1];
   for(let i=1;i<=19;i++){
     const hz=40*Math.pow(Math.min(ctx.sampleRate/2,20000)/40,i/19);
     bins.push(Math.min(data.length,Math.max(bins[i-1]+1,Math.round(hz*meter.fftSize/ctx.sampleRate))))
   }
   return {pre,left,right,join,filters,meter,data,bins,levels:new Array(19).fill(0)}
 }
 function ampSettings(o,fresh){
   const {ctx,level,nodes,fade,master}=graph;
   const use=o.skinId==='winamp'&&!!ctx.createChannelSplitter&&!!ctx.createAnalyser;
   if(use!==!!graph.amp){
     if(use){
       const amp=graph.amp=createAmp(ctx);
       level.disconnect(nodes[0]);nodes[nodes.length-1].disconnect(fade);
       level.connect(amp.pre);amp.join.connect(fade);master.connect(amp.meter)
     }else{
       const {pre,join,meter}=graph.amp;
       level.disconnect(pre);join.disconnect(fade);master.disconnect(meter);
       level.connect(nodes[0]);nodes[nodes.length-1].connect(fade);graph.amp=null
     }
     fresh=true
   }
   if(!use)return;
   const {pre,left,right,filters}=graph.amp;
   const balance=clamp(Number(o.ampBalance)||0,-100,100)/100;
   const amount=n=>o.ampOn?clamp(Number(n)||0,-12,12):0;
   const ramp=fresh?0:.018;
   adjust(left,1-Math.max(0,balance),ramp);
   adjust(right,1+Math.min(0,balance),ramp);
   adjust(pre,db(amount(o.ampPre)),ramp);
   filters.forEach((f,i)=>adjust(f,amount(o.ampBands?.[i]),ramp))
 }
 function ampLevels(){
   if(!graph?.amp||!p.isPlaying)return null;
   const {meter,data,bins,levels}=graph.amp;
   meter.getByteFrequencyData(data);
   for(let i=0;i<levels.length;i++){
     let peak=0;
     for(let j=bins[i];j<bins[i+1];j++)peak=Math.max(peak,data[j]);
     levels[i]=peak/255
   }
   return levels
 }
 function ampInfo(){
   const t=p.track||{};
   return {kbps:t.kbps||0,khz:(t.sampleRate||0)/1000,channels:t.channels||0}
 }
 function musicGain(t){
   return opt().levelMusic ? db(clamp(Number(p.analysis[t?.id]?.gainDb??t?.gainDb)||0,-12,9)):1
 }
 function gain(fresh=false){
   const o=opt(),t=p.track;
   const level=musicGain(t);
   const voice=o.djMuted?0:db(clamp(Number(o.djGain)||0,-12,12));
   const overlap=p.voice?.overlap,duck=overlap?db(-14):1;
   const bedLevel=overlap?0:clamp(o.bed,0,.65),volume=clamp(o.volume,0,1);
   const fade=fadeAt&&o.fade?clamp((performance.now()-fadeAt)/(o.fade*1000),0,1):1;
   if(!graph){
     main.volume=clamp(volume*level*fade*duck,0,1)*(outro?.level??1);
     mic.volume=clamp(volume*voice,0,1);bed.volume=volume*bedLevel;
     return
   }
   // Al cambiar de pista la nueva ganancia se aplica antes de la primera
   // muestra. Si el nivel llega con la canción en curso, la transición es suave.
   if(graph.decks){
     adjust(graph.decks.get(main).trim,level,fresh?0:.75);
     if(cross)adjust(graph.decks.get(reserve).trim,musicGain(p.tracks.get(reserveId)),.75);
   }else adjust(graph.level,level,fresh ? 0 : .75);
   adjust(graph.fade,fade,fresh ? 0 : .12);
   if(!outro?.active)adjust(graph.duck,duck,fresh||overlap ? 0 : .45);
   adjust(graph.speech,voice,.035);
   adjust(graph.bed,bedLevel,overlap ? .18 : .06);
   adjust(graph.master,volume,volume ? .025 : 0)
 }
 function createMixer(){
   const ctx=new AudioContext(),nodes=[];
   const level=ctx.createGain(),duck=ctx.createGain(),fade=ctx.createGain();
   const speech=ctx.createGain(),guard=ctx.createGain(),bedGain=ctx.createGain(),master=ctx.createGain();
   const limiter=ctx.createDynamicsCompressor();
   limiter.threshold.value=0;limiter.knee.value=0;limiter.ratio.value=20;
   limiter.attack.value=.001;limiter.release.value=.14;
   let from=level;
   for(const frequency of [80,250,1000,4000,12000]){
     const f=ctx.createBiquadFilter();f.type='peaking';f.frequency.value=frequency;f.Q.value=1;from.connect(f);nodes.push(f);from=f
   }
   from.connect(fade);fade.connect(duck);duck.connect(limiter);
   speech.connect(guard);guard.connect(limiter);bedGain.connect(limiter);
   // La suma se limita antes del mando general. El compresor controla los
   // picos sostenidos y la curva absorbe transitorios sin recortar a 0 dBFS.
   // La sección lineal conserva el nivel de las muestras hasta 0,82.
   const headroom=ctx.createGain(),peak=ctx.createWaveShaper();
   let nativeCurve;
   try{nativeCurve=globalThis.OndiaEngine?.shape()}catch{}
   const curve=nativeCurve||new Float32Array(65537);
   if(!nativeCurve)for(let i=0;i<curve.length;i++){
     const x=(i-32768)/4096,a=Math.abs(x);
     curve[i]=a<=.82?x:Math.sign(x)*(.82+.16*Math.tanh((a-.82)/.16))
   }
   headroom.gain.value=.125;peak.curve=curve;
   limiter.connect(headroom);headroom.connect(peak);peak.connect(master);master.connect(ctx.destination);
   const feeds=new Map();
   for(const [audio,input] of [[main,level],[reserve,level],[mic,speech],[bed,bedGain]]){
     const src=ctx.createMediaElementSource(audio);
     src.connect(input);audio.volume=1;
     if(input===level)feeds.set(audio,src)
   }
   window.Dial?.connect(ctx,level);
   return {ctx,nodes,level,fade,duck,speech,guard,bed:bedGain,master,feeds}
 }
 function unlock(){
  try{
   if(!graph){graph=createMixer();equalize(true)}
   graph.ctx.resume().catch(()=>{});
  }catch{}
 }
 window.addEventListener?.('analysis',()=>{if(p.ready){gain();checkIntro()}});
 window.addEventListener?.('lyricIntro',checkIntro);
 function seek(ms){
   if(remote){
     const time=clamp(Number(ms)||0,0,p.duration);
     if(remote.item)command('seek',time);
     else{remote.position=time;cancelOpening(true)}
     sync('tick');save();return
   }
   const restore=!!hand&&want;finishHand();stopMotor();platter?.node.port.postMessage({cmd:'reset'});
   cancelCross();recovery=null;tempo();
   cancelOpening(true);if(p.voice)finishVoice();
   const time=clamp(Number(ms)||0,0,p.duration);
   if(main.readyState===0)startAt=time;
   else main.currentTime=time/1000;
   if(restore)void play(true);sync('tick');save()
 }
 function progress(){
   if(recovery)tempo();
   if(want)watchOutro();
   if(opt().beatMix&&want&&!main.paused)watchMix();
   if(p.voice)checkIntro();
   if(fadeAt){gain();if(performance.now()-fadeAt>=opt().fade*1000)fadeAt=0}
   if(hand||!main.paused||p.timer||p.voice||remote?.item?.running){window.onPlayer?.('tick')}
   if(p.timer&&Date.now()>=p.timer){p.timer=0;pause();say('Temporizador finalizado.')}
 }
 setInterval(progress,160);
 setInterval(()=>{if(!main.paused||remote?.item?.running){api.call('clock',{ms:p.songMs});nowPlaying('tick')}},1000);
 function setTimer(minutes=0,after=''){
   forgetPair();p.timer=minutes?Date.now()+minutes*60000:0;p.stopAfter=after;
   if(outro&&blockEnd())finishVoice();
   warm();sync('update')
 }
 function details(index){return p.blocks.find(b=>b.start<=index&&b.start+b.count>index)}
 function blockEnd(){
   const b=details(p.index);
   return p.stopAfter==='track'||p.stopAfter==='block'&&(!b||p.index+1>=b.start+b.count)
 }
 function clearReserve(){
   reserveId='';reserve.pause();reserve.removeAttribute('src');reserve.load()
 }
 function ahead(){
   const n=p.queue.length,ids=[],streamCache=clamp(Math.trunc(+opt().streamCache)||0,0,4);
   // Tras la primera reproducción una pausa no debe borrar la reserva,
   // ni siquiera si se edita una lista o se cambia la voz sin cobertura.
   if(want)cacheArmed=true;
   if(cacheArmed&&streamCache&&p.repeat!==2&&!blockEnd()){
     const block=p.stopAfter==='block'&&details(p.index);
     for(let j=1;j<=streamCache&&j<n;j++){
       const i=p.index+j;
       if(i>=n&&p.repeat!==1||block&&i>=block.start+block.count)break;
       ids.push(p.queue[i%n])
     }
   }
   // El proceso principal solo descarga pistas de servidor. La reserva
   // inmediata sigue lista incluso si el usuario desactiva la caché.
   void api.call('precache',{ids,active:p.track?.id,streamCache}).catch(()=>{})
 }
 function bufferNext(){
   ahead();if(remote)return;
   const next=p.index+1<p.queue.length?p.index+1:p.repeat===1?0:-1;
   const id=(want&&p.repeat!==2&&!blockEnd()&&p.queue.length>1&&next!==-1)?p.queue[next]:'';
   if(id===reserveId)return;
   if(!id)return clearReserve();
   reserveId=id;reserve.preload='auto';reserve.src='audio/'+id;reserve.load()
 }
 // Separamos los dos platos solo cuando se pide una transición. Cada uno
 // conserva su nivel medido. El ecualizador, el limitador y la salida siguen
 // siendo comunes, incluidos los cambios de dispositivo en plena sesión.
 function splitDecks(){
   if(!graph)return false;
   if(graph.decks)return true;
   const decks=new Map();
   for(const [audio,source] of graph.feeds){
     if(!source.disconnect)return false;
     const trim=graph.ctx.createGain(),fader=graph.ctx.createGain();
     trim.connect(fader);fader.connect(graph.level);
     adjust(trim,musicGain(audio===main?p.track:p.tracks.get(reserveId)),0);
     decks.set(audio,{trim,fader})
   }
   for(const [audio,source] of graph.feeds){
     source.disconnect(graph.level);source.connect(decks.get(audio).trim)
   }
   graph.decks=decks;adjust(graph.level,1,0);return true
 }
 const baseSpeed=()=>Number(opt().speed)||1;
 // Surco toma una copia de la señal previa al ecualizador. El canal de
 // scratch vuelve por el mismo nivelador, EQ, limitador y salida que la música.
 let platter=null,hand=null,motor=null,processorLoad;
 function recording(active){
   platter?.node.port.postMessage({cmd:'record',active,speed:main.playbackRate})
 }
 function dropPlatter(){
   if(!platter)return;
   const {source,trim,direct,node}=platter;
   platter=null;
   source.disconnect(node);source.disconnect(direct);source.connect(trim);
   direct.disconnect();node.disconnect();node.port.postMessage({cmd:'drop'});node.port.close()
 }
 function armPlatter(){
   if(remote||opt().skinId!=='surco'||!p.track){dropPlatter();return}
   if(platter?.audio===main||!graph?.ctx.audioWorklet||typeof AudioWorkletNode==='undefined')return;
   const audio=main,ticket=sourceSeq;
   processorLoad??=graph.ctx.audioWorklet.addModule('groove-processor.js');
   processorLoad.then(()=>{
     if(remote||ticket!==sourceSeq||main!==audio||opt().skinId!=='surco'||platter?.audio===audio)return;
     dropPlatter();
     if(!splitDecks())return;
     const ctx=graph.ctx,source=graph.feeds.get(audio),trim=graph.decks.get(audio).trim;
     const node=new AudioWorkletNode(ctx,'ondia-groove',{outputChannelCount:[2]});
     const direct=ctx.createGain();adjust(direct,1,0);
     source.connect(direct);direct.connect(trim);
     source.connect(node);node.connect(trim);
     source.disconnect(trim);
     platter={audio,source,trim,direct,node};
     node.onprocessorerror=()=>{
       if(platter?.node===node){finishHand('cancel');dropPlatter()}
     };
     recording(!audio.paused&&!audio.seeking)
   }).catch(()=>{processorLoad=null})
 }
 function coast(){
   if(!motor)return;
   const t=clamp((performance.now()-motor.start)/850,0,1);
   main.playbackRate=baseSpeed()+(motor.rate-baseSpeed())*(1-t)**2;
   recording(!main.paused&&!main.seeking);
   if(t===1)stopMotor();else motor.timer=setTimeout(coast,24)
 }
 function stopMotor(){
   if(!motor)return;
   clearTimeout(motor.timer);motor=null;
   main.preservesPitch=true;tempo();recording(!main.paused&&!main.seeking)
 }
 function finishHand(mode='abort',rate=0){
   const h=hand;
   if(!h)return;
   hand=null;clearTimeout(h.timeout);clearTimeout(h.brake);
   const delta=mode==='release'?h.delta:0;
   const resume=mode!=='abort'&&want&&h.audio===main&&h.ticket===sourceSeq;
   main.pause();
   platter?.node.port.postMessage({cmd:'cue',delta});
   main.preservesPitch=true;tempo();
   if(main.readyState>0)main.currentTime=(h.anchor+delta)/1000;
   if(platter)adjust(platter.direct,1,.012);
   if(!resume)return;
   // La inercia afecta al tono además del tiempo. Después se recupera
   // exactamente la velocidad elegida, también si era distinta de 1×.
   if(mode==='release'&&rate>baseSpeed()+.08){
     main.preservesPitch=false;
     motor={rate:Math.min(2.2,rate),start:performance.now()};
     coast()
   }
   void play(true);save()
 }
 function vinyl({id,phase,delta=0,rate=0}={}){
   if(!['hold','move','release','cancel'].includes(phase)||id!==p.track?.id||
      !Number.isFinite(delta)||!Number.isFinite(rate))return false;
   if(phase==='hold'){
     if(hand||!want||main.paused||main.seeking||main.readyState<2||cross||p.voice||opening||manual||
        opt().skinId!=='surco'||platter?.audio!==main||!Number.isFinite(main.duration))return false;
     cancelCross();stopMotor();recovery=null;
     const h=hand={audio:main,ticket:sourceSeq,anchor:p.ms,delta:0};
     adjust(platter.direct,0,.008);
     main.preservesPitch=false;main.playbackRate=2;
     platter.node.port.postMessage({cmd:'hold',speed:2});
     h.brake=setTimeout(()=>{if(hand===h){recording(false);main.pause()}},4200)
   }else if(!hand||hand.ticket!==sourceSeq)return false;
   if(phase==='move'||phase==='release'){
     hand.delta=clamp(delta,Math.max(-8000,-hand.anchor),Math.max(0,Math.min(8000,p.duration-hand.anchor-50)));
     platter.node.port.postMessage({cmd:'move',delta:hand.delta})
   }
   if(phase==='release'||phase==='cancel')finishHand(phase,rate);
   else{
     clearTimeout(hand.timeout);
     hand.timeout=setTimeout(()=>finishHand('cancel'),1800)
   }
   return true
 }
 function tempo(){
   if(hand||motor)return;
   let ratio=1;
   if(recovery){
     // Reloj de la grabación. Pausar también detiene el retorno de tempo.
     const u=clamp((main.currentTime-recovery.at)/recovery.length,0,1);
     ratio+=(recovery.ratio-1)*(1-u*u*(3-2*u));
     if(u>=1)recovery=null;
   }
   const rate=baseSpeed()*ratio;
   if(main.playbackRate!==rate){main.playbackRate=rate;recording(!main.paused&&!main.seeking)}
 }
 // Exponer una lectura del mismo reloj que guía los dos faders. La vista
 // nunca programa el audio, ni anticipa el cruce mientras arranca el segundo plato.
 function mixFrame(){
   if(!cross?.ready||!reserveId||!p.track||!Number.isFinite(main.duration))return null;
   const mixIndex=(p.index+1)%p.queue.length;
   if(p.queue[mixIndex]!==reserveId)return null;
   const left=Math.max(0,main.duration-main.currentTime);
   return {mixing:true,mixFrom:p.track.id,mixTo:reserveId,mixIndex,
     mixProgress:clamp(1-left/cross.span,0,1),mixPivot:cross.plan.wide?cross.at/cross.span:.5,
     mixRemainingMs:1000*left/baseSpeed(),mixRunning:want&&!main.paused&&!cross.frozen};
 }
 const beatStamp=t=>[t.src,t.stamp,t.duration].join('|');
 function tempoFor(t){
   return Math.round(t?.deckBpm||t?.measuredBpm||measuredTempo.get(t?.id)||0);
 }
 // Las medidas completas se guardan por separado de las rejillas de
 // transición. El PCM y los datos de acceso nunca forman parte del estado.
 function validTempo(t,r){
   return !!(t&&r&&r.stamp===beatStamp(t)&&r.version===window.Analyze?.tempoVersion&&
     Number.isFinite(r.bpm)&&r.bpm>=35&&r.bpm<=300);
 }
 function cachedTempo(id){
   const t=p.tracks.get(id),r=tempoReadings.get(id);
   if(!validTempo(t,r))return null;
   const actual=chosenGrid(t,{bpm:r.bpm,phase:0}),manual=!!actual.scale;
   return {id,bpm:Math.round(actual.bpm*10)/10,detectedBpm:r.bpm,manual,beatManual:manual,beatScale:actual.scale||1,cached:true};
 }
 function refreshTempo(t){
   const choice=beatChoices.get(t.id),result=cachedTempo(t.id);
   if(result)t.deckBpm=result.bpm;
   else if(choice?.stamp===beatStamp(t))t.deckBpm=choice.target;
   else delete t.deckBpm;
 }
 const tempoError=(id,error)=>({id,bpm:0,detectedBpm:0,beatScale:1,beatManual:false,manual:false,cached:false,error});
 async function measureTempo(id,force=false){
   const t=p.tracks.get(id);
   if(!t)return tempoError(id,'La canción ya no está en la biblioteca.');
   if(tempoTasks.has(id))return tempoTasks.get(id).promise;
   const cached=cachedTempo(id);
   if(cached&&!force)return cached;
   if(tempoTasks.size>=2)return tempoError(id,'Espera a que termine una de las mediciones en curso.');
   const task={stamp:beatStamp(t),controller:new AbortController()};
   const signal=AbortSignal.any([task.controller.signal,AbortSignal.timeout(45000)]);
   tempoTasks.set(id,task);
   task.promise=(async()=>{
     try{
       const reading=await window.Analyze.measureTempo(t,signal);
       const now=p.tracks.get(id);
       if(!now||beatStamp(now)!==task.stamp||signal.aborted)throw Error('Medición cancelada');
       const value={stamp:task.stamp,version:window.Analyze.tempoVersion,bpm:reading?.bpm};
       if(!validTempo(now,value))return tempoError(id,'No se distinguió un pulso estable en la canción.');
       tempoReadings.set(id,value);refreshTempo(now);save();
       return {...cachedTempo(id),cached:false};
     }catch{
       return tempoError(id,signal.aborted?'La medición se interrumpió. Vuelve a intentarlo.':'No se pudo leer el audio de la canción.');
     }finally{
       if(tempoTasks.get(id)===task)tempoTasks.delete(id);
     }
   })();
   return task.promise;
 }
 async function tempoChoice(id,value){
   if(![.5,1,2].includes(value))return tempoError(id,'Selecciona medio tempo, automático o doble tempo.');
   const reading=await measureTempo(id);
   if(reading.error)return reading;
   const t=p.tracks.get(id),target=reading.detectedBpm*value;
   if(!t||!cachedTempo(id))return tempoError(id,'La canción ha cambiado. Mide de nuevo su tempo.');
   if(target<35||target>300)return tempoError(id,'Ese ajuste queda fuera del intervalo de 35 a 300 BPM.');
   const active=id===p.track?.id||id===pair?.id;
   if(cross&&active)return tempoError(id,'Espera a que termine la mezcla.');
   applyBeatChoice(t,value,target);
   if(active){
     if(pair?.ready){clearTimeout(launchTimer);launchTimer=null;prepareGrid(pair)}
     else mixState(p.mixStatus);
   }
   save();
   return {...cachedTempo(id),cached:reading.cached};
 }
 function applyBeatChoice(t,value,target){
   if(value===1){beatChoices.delete(t.id);measuredTempo.delete(t.id)}
   else beatChoices.set(t.id,{stamp:beatStamp(t),target,scale:value});
   refreshTempo(t);
 }
 function chosenGrid(t,raw){
   const choice=t&&beatChoices.get(t.id);
   if(!raw||!choice||choice.stamp!==beatStamp(t)||![.5,2].includes(choice.scale))return raw;
   // Una intro y una salida pueden estar acentuadas de distinta forma.
   // Buscar la lectura indicada sin volver a dividir un tempo ya correcto.
   for(const factor of [1,.5,2]){
     const bpm=raw.bpm*factor;
     if(bpm>=35&&bpm<=300&&Math.abs(bpm/choice.target-1)<=.10){
       const phase=factor<1?raw.halfPhase??raw.phase:raw.phase;
       return {...raw,bpm,phase:((phase%(60/bpm))+60/bpm)%(60/bpm),detectedBpm:raw.bpm,scale:factor};
     }
   }
   return raw;
 }
 function prepareGrid(current){
   const from=p.track,next=p.tracks.get(current.id);
   const out=chosenGrid(from,current.rawOut),into=chosenGrid(next,current.rawInto);
   const plan=window.Beats.plan(out,into,opt());
   if(out?.bpm)measuredTempo.set(from.id,out.bpm);
   if(into?.bpm)measuredTempo.set(next.id,into.bpm);
   Object.assign(current,{ready:true,out,into,plan});
   mixState(plan.wide?plan.reason+' · Preparado':plan.sync?'Mezcla preparada':plan.reason)
 }
 function setBeatScale(id,value){
   if(cross||![.5,1,2].includes(value))return false;
   const t=p.tracks.get(id),raw=id===p.track?.id?pair?.rawOut:id===pair?.id?pair.rawInto:null;
   if(!t||!(id===p.track?.id||id===p.nextBeatId))return false;
   const target=raw?.bpm*value;
   if(value!==1&&!(target>=35&&target<=300))return false;
   applyBeatChoice(t,value,target);
   if(!pair?.ready){mixState(p.mixStatus);save();return true}
   clearTimeout(launchTimer);launchTimer=null;
   prepareGrid(pair);save();return true
 }
 function mixState(text,out=pair?.out,into=pair?.into){
   const bpm=Math.round(out?.bpm||0),nextBpm=Math.round(into?.bpm||0),mixing=!!cross?.ready;
   const beatScale=out?.scale||1,nextBeatScale=into?.scale||1;
   const nextBeatId=pair?.id||(opt().beatMix&&p.repeat!==2&&!blockEnd()?
     p.queue[p.index+1]||(p.repeat===1?p.queue[0]:''):'')||'';
   const fixed=t=>!!t&&beatChoices.get(t.id)?.stamp===beatStamp(t);
   const beatManual=fixed(p.track),nextBeatManual=fixed(p.tracks.get(nextBeatId));
   const detectedBpm=Math.round((out?.detectedBpm||out?.bpm||0)*10)/10,
     nextDetectedBpm=Math.round((into?.detectedBpm||into?.bpm||0)*10)/10;
   if(p.mixStatus===text&&p.bpm===bpm&&p.nextBpm===nextBpm&&p.mixing===mixing&&
      p.detectedBpm===detectedBpm&&p.nextDetectedBpm===nextDetectedBpm&&
      p.beatScale===beatScale&&p.nextBeatScale===nextBeatScale&&p.nextBeatId===nextBeatId&&
      p.beatManual===beatManual&&p.nextBeatManual===nextBeatManual)return;
   Object.assign(p,{mixStatus:text,bpm,nextBpm,mixing,beatScale,nextBeatScale,detectedBpm,nextDetectedBpm,beatManual,nextBeatManual,nextBeatId});
   window.dispatchEvent?.(new Event('mix'));
   if(mixing&&p.ready)nowPlaying('tick')
 }
 function cancelCross(){
   clearTimeout(launchTimer);launchTimer=null;
   if(!cross)return;
   cross=null;
   reserve.pause();
   try{reserve.currentTime=0;reserve.playbackRate=baseSpeed()}catch{}
   const when=graph.ctx.currentTime;
   for(const [audio,{fader}] of graph.decks){
     const param=fader.gain,current=param.value;
     param.cancelScheduledValues(when);
     if(audio===main&&!audio.paused){
       param.setValueAtTime(current,when);param.linearRampToValueAtTime(1,when+.08)
     }else param.setValueAtTime(1,when)
   }
   mixState(pair?.plan?.reason||'Mezcla en espera')
 }
 function forgetPair(){
   cancelCross();
   if(pair){clearTimeout(pair.timer);pair.abort.abort();pair=null}
   mixState(remote?'DJ por pistas · Sin mezcla':opt().beatMix?'Mezcla en espera':'Mezcla desactivada')
 }
 function fallbackMix(){
   cancelCross();if(pair)pair.blocked=true;
   mixState('Cambio normal · Sin búfer suficiente')
 }
 function hasSpot(){
   if(outro)return true;
   const entry=prepared.get(cursor+1);
   return !!entry&&!entry.done&&entry.plan.id===reserveId
 }
 function preparePair(){
   if(remote){mixState('DJ por pistas · Sin mezcla');return}
   const next=p.tracks.get(reserveId);
   let reason='';
   if(!opt().beatMix)reason='Mezcla desactivada';
   else if(!want)reason='Mezcla en espera';
   else if(blockEnd()||p.repeat===2||!next||!p.track||next.id===p.track.id)reason='Sin transición prevista';
   else if(hasSpot())reason='Siguiente cambio con locución';
   else if(!window.Beats||!window.Analyze?.beatEdge)reason='Cambio normal · Sin detector';
   if(reason){
     if(pair)forgetPair();
     mixState(reason);return
   }
   if(pair?.source===sourceSeq&&pair.id===reserveId)return;
   forgetPair();
   const from=p.track,current=pair={source:sourceSeq,id:reserveId,abort:new AbortController()};
   mixState('Analizando los dos ritmos…');
   // Evitar solicitar datos por cada pulsación al recorrer la cola.
   current.timer=setTimeout(async()=>{
     if(pair!==current)return;
     const signal=AbortSignal.any([current.abort.signal,AbortSignal.timeout(14000)]);
     const edge=async(t,tail)=>{
       try{return await window.Analyze.beatEdge(t,tail,signal)}catch{return null}
     };
     const [out,into]=await Promise.all([edge(from,true),edge(next,false)]);
     if(pair!==current||current.abort.signal.aborted)return;
     current.rawOut=out;current.rawInto=into;prepareGrid(current);
   },340)
 }
 function mixAllowed(){
   return !hand&&!motor&&want&&opt().beatMix&&pair?.ready&&!pair.blocked&&pair.source===sourceSeq&&
     pair.id===reserveId&&p.repeat!==2&&!blockEnd()&&!opening&&!manual&&!p.voice&&!hasSpot()
 }
 function watchMix(){
   if(!mixAllowed()||recovery||launchTimer!=null||main.seeking||reserve.seeking)return;
   const plan=pair.plan,speed=baseSpeed(),left=main.duration-main.currentTime;
   if(cross){
     if(cross.ready&&!cross.frozen&&plan.sync){
       const elapsed=cross.span-left;
       if(!cross.checked&&elapsed>=cross.span*.12&&reserve.currentTime>0){
         cross.checked=true;
         const error=elapsed*cross.ratio-reserve.currentTime;
         const corrected=plan.wide&&!plan.wide.figure?cross.ratio:window.Beats.compensate(cross.ratio,error,cross.at-elapsed,opt().mixLimit);
         if(corrected!==cross.ratio){reserve.playbackRate=speed*corrected;cross.correcting=true}
       }
       if(cross.correcting&&elapsed>=cross.at){
         reserve.playbackRate=speed*cross.ratio;cross.correcting=false
       }
     }
     return
   }
   if(!(left>0)||left>plan.span+speed*.45)return;
   if(p.timer&&p.timer<=Date.now()+1000*left/speed)return;
   if(reserve.error||!graph)return fallbackMix();
   if(reserve.readyState<3||!Number.isFinite(reserve.duration)||main.readyState<3){
     mixState('Esperando el audio para mezclar');return
   }
   // Si se ha adelantado hasta los últimos segundos, usar el siguiente
   // pulso completo. Evitar dobles cambios en cuñas y grabaciones cortas.
   const max=Math.min(main.duration/3,reserve.duration/(3*plan.ratio));
   const {span,at}=window.Beats.windowFor(plan,Math.min(max,left+(plan.sync ? .025*speed : 0)));
   if(span/speed<1.6){mixState('Cambio normal · Sin margen de mezcla');return}
   if(left>span+speed*.45)return;
   const delay=(left-span)/speed;
   if(delay>.008){
     launchTimer=setTimeout(()=>{launchTimer=null;if(!main.paused)watchMix()},Math.max(1,delay*1000-3));
     return
   }
   if(!splitDecks())return fallbackMix();
   const incoming=graph.decks.get(reserve);
   adjust(incoming.trim,musicGain(p.tracks.get(reserveId)),0);
   adjust(incoming.fader,0,0);
   const active=cross={span,at,plan,ratio:plan.ratio};
   try{
     reserve.preservesPitch=true;reserve.playbackRate=speed*plan.ratio;
     reserve.play().then(()=>{
       if(cross!==active)return;
       if(!mixAllowed()||reserve.paused||main.paused)return cancelCross();
       // Un segundo plato que tarda demasiado en arrancar no debe tapar
       // la salida de la pista que ya está sonando.
       const late=span-(main.duration-main.currentTime)-reserve.currentTime/plan.ratio;
       if(late>=.25)return fallbackMix();
       active.ready=true;envelope(false);
       mixState(plan.wide?plan.reason:plan.sync?'Mezclando al mismo pulso':'Fundido suave')
     }).catch(()=>{if(cross===active)fallbackMix()})
   }catch{fallbackMix()}
 }
 function envelope(freeze){
   if(!cross?.ready)return;
   const now=graph.ctx.currentTime,left=Math.max(0,main.duration-main.currentTime);
   const start=clamp(1-left/cross.span,0,1);
   const position=u=>window.Beats.crossPosition(cross.plan,cross.span,cross.at,cross.span*u);
   // Potencia constante. Las rampas se programan en el reloj de audio y no
   // dependen del repintado de las letras o de la ventana en segundo plano.
   for(const [audio,{fader}] of graph.decks){
     const curve=audio===main?Math.cos:Math.sin,param=fader.gain;
     param.cancelScheduledValues(now);
     param.setValueAtTime(curve(position(start)*Math.PI/2),now);
     if(freeze||left<=0)continue;
     const steps=cross.plan.wide?192:48;
     for(let j=1;j<=steps;j++){
       const u=j/steps;
       param.linearRampToValueAtTime(curve(position(start+(1-start)*u)*Math.PI/2),now+u*left/baseSpeed())
     }
   }
 }
 function resumeCross(){
   const active=cross;active.frozen=false;
   reserve.play().then(()=>{
     if(cross===active&&want&&!active.frozen)envelope(false)
   }).catch(()=>{if(cross===active&&want)fallbackMix()})
 }
 function handoff(){
   if(!cross?.ready||!mixAllowed()||reserve.paused||reserve.error)return false;
   const index=(p.index+1)%p.queue.length;
   if(p.queue[index]!==reserveId)return false;
   const {ratio,span}=cross;
   // La entrante ya está sonando. No llamar a load() ni volver al segundo cero.
   dropPlatter();cross=null;forgetPair();++sourceSeq;
   main.pause();[main,reserve]=[reserve,main];clearReserve();
   for(const {fader} of graph.decks.values())adjust(fader,1,0);
   p.index=index;cursor++;prepared.delete(cursor);if(cursor>8192){cursor=0;resetCabin(false)}
   extend(index);
   startAt=0;wasPCM=false;fadeAt=0;failed=0;
   recovery=ratio===1?null:{at:main.currentTime,length:clamp(span*.8,4,10),ratio};
   equalize(true);armPlatter();api.call('priority',{id:p.track.id});window.Lyrics?.cueNext?.();sync('track');save();warm();
   return true
 }
 function load(i,autoplay=true,at=0,entry,open=false,carryVoice=false){
   finishHand();stopMotor();dropPlatter();
   forgetPair();cancelTailProbe();recovery=null;
   const token=++sourceSeq;
   stopManual();cancelOpening();if(!carryVoice)finishVoice(false);main.pause();
   if(!p.queue.length){
     stopItem();if(remote)remote.position=0;
     p.index=0;want=false;startAt=0;main.removeAttribute('src');main.load();clearReserve();ahead();sync('queue');return
   }
   p.index=clamp(i,0,p.queue.length-1);
   startAt=Number(at)||0;want=autoplay;wasPCM=false;fadeAt=0;
   const id=p.track.id;
   if(remote){
     if(!autoplay||open)stopItem();
     remote.item=null;remote.position=startAt;startAt=0
   }else if(id===reserveId&&!reserve.error){
     [main,reserve]=[reserve,main];clearReserve()
   }else{
     if(reserveId===id)clearReserve();
     main.preload=autoplay?'auto':'metadata';main.src='audio/'+id;main.load()
   }
   equalize(true);api.call('priority',{id});window.Lyrics?.cueNext?.();sync('track');save();
   if(!autoplay){bufferNext();return}
   if(carryVoice){
     automaticIntro=!!opt().talkIntro;introLimit=Infinity;
     checkIntro();startBed();
   }
   else if(entry?.audio&&opt().enabled&&!(remote&&opt().djMuted))void present(entry.plan,entry.audio,true,token,true);
   else if(open&&opt().enabled&&!(remote&&opt().djMuted)&&details(p.index)?.start===p.index)openBlock(token);
   else void play(true);
   warm()
 }
 // El elemento en espera nunca puede avanzar la cola ni cambiar la carátula.
 for(const audio of [main,reserve]){
   audio.addEventListener('loadedmetadata',()=>{
     if(remote||audio!==main)return;
     if(startAt>0&&startAt<p.duration)main.currentTime=startAt/1000;
     startAt=0;equalize();checkIntro();sync('update')
   });
   audio.addEventListener('playing',()=>{
     if(remote){audio.pause();return}
     if(audio!==main||audio.paused||p.voice&&!p.voice.overlap)return;
     armPlatter();recording(true);failed=0;sync('update')
   });
   audio.addEventListener('pause',()=>{if(audio===main&&audio.paused)recording(false)});
   audio.addEventListener('seeked',()=>{if(audio===main&&!audio.paused&&audio.readyState>=3)recording(true)});
   audio.addEventListener('error',()=>{
     if(remote)return;
     if(audio===main){finishHand();stopMotor();dropPlatter()}
     if(cross&&audio.error)fallbackMix();
     if(audio!==main||!audio.error||!p.track)return;
     if(outro){advanceOutro();return}
     if(!wasPCM&&p.track.src!=='demo'&&[3,4].includes(main.error.code)){
       wasPCM=true;startAt=p.ms;main.src='audio/'+p.track.id+'?pcm=1';main.load();
       if(want&&!p.voice&&!opening)void play();return
     }
     say('No se pudo reproducir «'+p.track.title+'». Comprueba la red o el formato.');
     if(want&&++failed<Math.min(p.queue.length,4)&&!blockEnd()&&(p.repeat===1||p.index+1<p.queue.length)){
       const token=sourceSeq;setTimeout(()=>{if(token===sourceSeq&&want&&main.error)next()},1000)
     }else{cancelOpening();finishVoice(false);want=false;sync('update')}
   });
   audio.addEventListener('ended',()=>{
     if(remote)return;
     if(audio===reserve&&cross){fallbackMix();return}
     if(audio!==main||!want||opening)return;
     if(hand){recording(false);return}
     if(outro){advanceOutro();return}
     if(handoff())return;
     if(p.voice?.overlap)finishVoice(false);
     else if(p.voice)return;
     musicEnded()
   });
   audio.addEventListener('waiting',()=>{if(audio===main)recording(false);if(cross?.ready&&want&&!audio.paused&&audio.readyState<3)fallbackMix()})
 }
 function musicEnded(){
   const atEnd=p.index===p.queue.length-1;
   if(blockEnd()){
     p.stopAfter='';cursor++;resetCabin();load(atEnd?0:p.index+1,false);return
   }
   if(p.repeat===2||p.queue.length===1&&p.repeat===1){load(p.index);return}
   if(atEnd&&!p.repeat){pause();seek(0);return}
   next()
 }
 async function play(fresh=false){
   if(window.Collection24?.isRadio())window.Collection24.stop();
   if(!p.track||opening||hand)return;
   if(remote){
     want=p.voice?resumeAfter:true;
     if(remote.item)command('play');else loadItem(false,true);
     if(fresh!==true)warm();
     sync('update');return
   }
   unlock();armPlatter();
   if(p.voice){
     const id=voiceSeq;want=resumeAfter;
     if(outro&&main.paused&&!main.ended)main.play().catch(()=>{if(id===voiceSeq&&outro&&want)advanceOutro()});
     mic.play().then(()=>{
       if(id!==voiceSeq||mic.paused)return;
       startedVoice();if(!bed.src)startBed()
     }).catch(error=>voiceError(id,error));
     if(p.voice.overlap){
       checkIntro();
       if(p.voice?.overlap)joinMusic()
     }
     else if(opt().bed&&bed.src)bed.play().catch(()=>{});
     sync('update');return
   }
   want=true;
   if(fresh===true&&opt().fade&&p.ms<500){fadeAt=performance.now();gain(true)}
   const token=sourceSeq;
   try{
     const pending=main.play();
     if(cross?.frozen)resumeCross();
     if(fresh!==true)warm();
     await pending;
     if(token===sourceSeq&&want&&!main.paused)sync('update')
   }catch(e){
     if(remote||token!==sourceSeq||e.name==='AbortError'||!want)return;
     if(!main.error){want=false;say(e.name==='NotAllowedError'?'Pulsa reproducir para activar el sonido.':'No se puede iniciar el audio.')}
     sync('update')
   }
 }
 function pause(){
   if(remote){
     want=false;stopManual();cancelOpening();command('pause');sync('update');save();return
   }
   finishHand();stopMotor();recording(false);
   clearTimeout(launchTimer);launchTimer=null;
   if(cross){
     if(cross.ready){cross.frozen=true;reserve.pause();envelope(true)}
     else cancelCross()
   }else if(!pair?.ready)forgetPair();
   want=false;stopManual();cancelOpening();
   if(p.voice){mic.pause();bed.pause();disarm();if(outro)freezeOutro()}
   main.pause();sync('update');save()
 }
 function toggle(){if(p.isPlaying)pause();else void play()}
 function jump(i,allow=true,advance){
   if(!Number.isInteger(i)||i<0||i>=p.queue.length)return;
   if(allow&&advance==null&&i===(p.index+1)%p.queue.length&&handoff())return;
   if(p.voice)finishVoice(false);
   const delta=advance??(i-p.index);
   cursor=Math.max(0,cursor+delta);
   if(cursor>8192)cursor=0;
   if(adaptive()&&advance==null&&Math.abs(delta)>1){
     // El tema elegido y el historial permanecen intactos. Las voces
     // calculadas para el tramo anterior ya no describen el nuevo orden.
     resetCabin(false);arrange(i+1)
   }else if(delta===1)extend(i);
   const entry=prepared.get(cursor);
   // Evita enlazar verbalmente con una canción que el oyente se ha saltado.
   const contextual=delta>1&&['link','callback'].includes(entry?.plan.kind);
   const usable=allow&&!contextual&&entry?.audio&&entry.plan.index===i&&entry.plan.id===p.queue[i];
   if(entry){prepared.delete(cursor);if(!usable)drop(entry)}
   if(delta<=0||cursor===0)resetCabin(false);
   load(i,true,0,usable?entry:null)
 }
 function next(){
   if(remote&&p.voice){want=resumeAfter=true;finishVoice();return}
   if(!handoff())jump((p.index+1)%p.queue.length,true,1)}
 function back(){if(p.ms>4000&&!p.voice)seek(0);else jump((p.index+p.queue.length-1)%p.queue.length,false,-1)}

 function randomize(a){for(let i=a.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[a[i],a[j]]=[a[j],a[i]]}return a}
 function adaptive(){return p.shuffle&&!!opt().djShuffle&&!p.blocks.length}
 function arrange(from,count=20){
   if(adaptive()&&from+1<p.queue.length)DJ.arrange(p.queue,p.tracks,from,count,pins,{overrides:opt().overrides,measuredTempo})
 }
 // Nunca deshacer el horizonte de 12 temas que conoce la cabina. Generar
 // el siguiente tramo por adelantado, también para listas muy grandes.
 function extend(index){if(index>0&&index%8===0)arrange(index+13)}
 function shuffleTail(){
   const slots=[];
   for(let i=p.index+1;i<p.queue.length;i++)if(!pins.has(i))slots.push(i);
   const values=randomize(slots.map(i=>p.queue[i]));
   slots.forEach((i,k)=>p.queue[i]=values[k]);
   arrange(p.index+1,40)
 }
 function start(ids,at=0,shuffle=false,blocks=[],sourceList=''){
   const songs=valid(ids);if(!songs.length)return say('Añade canciones para empezar.');
   cursor=0;resetCabin(false);pins.clear();listId=sourceList;
   p.original=songs;p.queue=shuffle?randomize([...songs]):[...songs];p.blocks=shuffle||ids.length!==songs.length?[]:blocks;p.shuffle=shuffle;
   if(!p.blocks.length&&p.stopAfter==='block')p.stopAfter='';
   arrange(0,40);failed=0;load(at,true,0,null,p.blocks.length>0)
 }
 function shuffle(){
   if(!p.track)return;
   const id=p.track.id;p.shuffle=!p.shuffle;p.blocks=[];
   if(p.shuffle){
     p.original=[...p.queue];
     if(p.index===p.queue.length-1&&p.index>0){
       p.queue=[id,...p.queue.slice(0,-1)];p.index=0;pins.clear()
     }
     shuffleTail()
   }else{
     let nth=p.queue.slice(0,p.index).filter(v=>v===id).length;
     p.queue=[...p.original];pins.clear();
     p.index=Math.max(0,p.queue.findIndex(v=>v===id&&nth--===0))
   }
   changed(false)
 }
 function changed(replan=true){
   p.blocks=[];
   if(p.stopAfter==='block')p.stopAfter='';
   if(!p.shuffle)p.original=[...p.queue];
   if(replan)arrange(p.index+1);
   resetCabin();window.Lyrics?.cueNext?.();warm();save();sync('queue')
 }
 function clearQueue(){
   if(!p.track)return;
   p.queue=[p.track.id];p.index=0;p.shuffle=false;pins.clear();listId='';changed()
 }
 function syncList(id,song,added){
   if(!id||id!==listId)return;
   if(!song){listId='';save();return}
   if(added){
     if(!p.tracks.has(song)||p.queue.includes(song))return;
     p.queue.push(song);if(p.shuffle)p.original.push(song);changed()
   }else{
     const at=p.queue.findIndex((v,i)=>v===song&&i>p.index&&!pins.has(i));
     if(at!==-1)remove(at)
   }
 }
 function leaveBlocks(){
   if(!p.blocks.length)return;
   p.blocks=[];cursor=0;
   if(p.stopAfter==='block')p.stopAfter='';
   resetCabin();
   if(p.voice?.kind==='block')finishVoice();
   warm();save();sync('queue')
 }
 function add(id,top=false){
   if(!p.tracks.has(id))return;
   const at=top?p.index+1:p.queue.length;
   pins=new Set([...pins].map(n=>n>=at?n+1:n));pins.add(at);
   p.queue.splice(at,0,id);if(p.shuffle)p.original.push(id);
   changed();say(top?'Sonará a continuación.':'Añadida a la cola.')
 }
 function move(i,j){
   if(!Number.isInteger(i)||!Number.isInteger(j)||i<0||i>=p.queue.length||j<0||j>=p.queue.length||i===j)return;
   const shifted=n=>n===i?j:n>i&&n<=j?n-1:n<i&&n>=j?n+1:n;
   pins=new Set([...pins].map(shifted));pins.add(j);
   const val=p.queue.splice(i,1)[0];p.queue.splice(j,0,val);
   p.index=shifted(p.index);
   changed()
 }
 function remove(i){
   if(!Number.isInteger(i)||i===p.index||i<0||i>=p.queue.length)return;
   const requested=pins.has(i);
   pins=new Set([...pins].filter(n=>n!==i).map(n=>n>i?n-1:n));
   const id=p.queue.splice(i,1)[0];
   if(p.shuffle){
     // Las peticiones nuevas se guardaron al final del orden original.
     const at=requested?p.original.lastIndexOf(id):p.original.indexOf(id);
     if(at>=0)p.original.splice(at,1)
   }
   if(i<p.index)p.index--;changed()
 }
 function like(id=p.track.id){
   const i=p.favs.indexOf(id);
   if(i<0)p.favs.unshift(id);else p.favs.splice(i,1);
   syncList(':favs',id,i<0);save();sync('fav')
 }
 function repeat(){p.repeat=(p.repeat+1)%3;resetCabin();warm();save();sync('update')}
 function drop(e){if(!e.audio&&!e.done)api.call('abortVoice',{id:e.key})}
 function resetCabin(resume=true){
   cancelTailProbe();
   if(outro)finishVoice(resume);
   forgetPair();
   for(const e of prepared.values())drop(e);prepared.clear();p.studio='';stopManual();cancelOpening(resume)
   if(reserveId&&p.queue.length<2)clearReserve()
 }
 function stopManual(){if(manual){api.call('abortVoice',{id:manual});manual='';p.studio=''}}
 function report(text){p.studio=text;sync('studio')}
 function optionsForDJ(){return {...opt(),blocks:p.blocks,index:p.index}}
 function args(plan,index,key,extra={}){
    const at=i=>p.tracks.get(p.queue[i]),loop=p.repeat===1&&p.queue.length>1;
    const prev=at(index-1)||(loop&&(plan.slot??cursor)>0?at(p.queue.length-1):undefined);
    const next=at(index+1)||(loop?at(0):undefined);
    return {...plan,id:key,track:at(index),prev,next,recent:p.history.filter(h=>!h.interrupted).slice(-32).map(h=>h.script),options:{...opt(),overrides:undefined},...extra}
 }
 async function render(entry,active){
   const req=args(entry.plan,entry.plan.index,entry.key);
   try{return await api.call('render',req)}
   catch(e){
     if(!active()||req.options.engine==='system'&&!req.options.writer)throw e;
     report('Uso la voz del Mac. '+e.message);
     const audio=await api.call('render',{...req,options:{...req.options,engine:'system',voice:'',writer:false,writerProvider:'local'}});
     return {...audio,warning:'Uso la voz del Mac. '+e.message}
   }
 }
 function cancelOpening(resume=false){
   if(!opening)return;
   const pending=opening;opening=null;clearTimeout(pending.timer);drop(pending);
   if(resume&&want&&!p.voice)void play(true)
 }
 // Solo el botón de tandas puede esperar una presentación inicial, con límite.
 // En un salto o un cambio natural la música siempre tiene prioridad.
 function openBlock(token){
   const tracks=p.queue.map(id=>p.tracks.get(id));
   const plan=DJ.schedule(tracks,p.index-1,{...optionsForDJ(),maxSpots:1},p.history).find(e=>e.index===p.index);
   if(!plan){void play(true);return}
   const entry=opening={plan,key:'dj-'+(++seq)};
   const active=()=>opening===entry&&token===sourceSeq;
   report('Preparando la primera tanda…');
   entry.timer=setTimeout(()=>{if(active()){cancelOpening(true);report('')}},2500);
   render(entry,active).then(audio=>{
     if(!active())return;
     entry.done=true;cancelOpening();
     if(want)void present(plan,audio,true,token,true)
   }).catch(e=>{if(active()){entry.done=true;cancelOpening(true);report(e.message)}})
 }
 // El cursor de programa continúa al volver al principio de la cola. Así un
 // intervalo de cinco funciona también con una lista de solo tres canciones.
 function futurePlans(){
   if(!opt().enabled||remote&&opt().djMuted||p.repeat===2||blockEnd()||p.queue.length<2)return [];
   const n=p.queue.length;
   const horizon=p.blocks.length?8:12;
   let end=p.repeat===1?cursor+horizon:Math.min(cursor+horizon,cursor+n-1-p.index);
   if(p.stopAfter==='block')end=Math.min(end,cursor+details(p.index).start+details(p.index).count-1-p.index);
   if(end<=cursor)return [];
   const indexAt=slot=>((slot-cursor+p.index)%n+n)%n;
   const tracks=Array.from({length:end+1},(_,slot)=>p.tracks.get(p.queue[indexAt(slot)]));
   const options={...optionsForDJ(),maxSpots:2};
   if(p.blocks.length){
     options.blocks=[];
     for(let slot=Math.max(0,cursor-8);slot<=end;slot++){
       const i=indexAt(slot),block=details(i);
       if(block?.start===i)options.blocks.push({...block,start:slot})
     }
     if(!options.blocks.length)return []
   }
   const current=opening?.plan||p.voice;
   const past=current&&!current.preview&&!p.history.includes(current)?[...p.history,current]:p.history;
   return DJ.schedule(tracks,cursor,options,past).map(plan=>({...plan,slot:plan.index,index:indexAt(plan.index)}))
 }
 function warm(){
   if(!want){ahead();return}
   if(outro)return;
   bufferNext();
   const plans=futurePlans();
   for(const [slot,e] of prepared)if(!plans.some(item=>item.slot===slot&&item.id===e.plan.id)){
     drop(e);prepared.delete(slot)
   }
   if(!plans.length&&!manual&&!opening&&!p.voice&&p.studio)report('');
   for(const plan of plans){
     if(announced?.source===sourceSeq&&announced.id===plan.id&&plan.slot===cursor+1)continue;
     if(prepared.has(plan.slot))continue;
     const entry={key:'dj-'+(++seq),plan};prepared.set(plan.slot,entry);
     const active=()=>prepared.get(plan.slot)===entry;
     if(!opening)report('Preparando la próxima intervención…');
     render(entry,active).then(audio=>{
       if(!active())return;
       entry.audio=audio;prepareOutro();report(audio.warning||'Locución preparada para «'+p.tracks.get(p.queue[plan.index])?.title+'».')
     }).catch(e=>{if(active()){entry.done=true;report(e.message);if(want)preparePair()}})
   }
   prepareOutro();preparePair()
 }

 // El cierre pertenece a la pista saliente. Solo analizamos su cola si ya
 // existe la voz para la pista reservada. Ninguna descarga se espera al aire.
 function cancelTailProbe(){
   if(!tailProbe)return;
   clearTimeout(tailProbe.timer);tailProbe.abort.abort();tailProbe=null
 }
 function prepareOutro(){
   if(remote)return;
   const entry=prepared.get(cursor+1);
   if(tailProbe&&tailProbe.entry!==entry)cancelTailProbe();
   if(!entry?.audio||!hasSpot()||tailProbe||!window.Analyze?.tailSilence||opt().djMuted)return;
   const t=p.track,probe=tailProbe={entry,abort:new AbortController(),seconds:0};
   probe.timer=setTimeout(async()=>{
     try{
       const signal=AbortSignal.any([probe.abort.signal,AbortSignal.timeout(14000)]);
       const quiet=await window.Analyze.tailSilence(t,signal);
       if(probe===tailProbe&&Number.isFinite(quiet))probe.seconds=clamp(quiet,0,20);
     }catch{} // Sin rango o sin decodificador se usa la duración del reproductor.
   },340)
 }
 function watchOutro(){
   if(remote)return;
   if(outro){
     if(outro.active&&!graph&&!mic.paused){
       const left=clamp((outro.until-performance.now())/outro.span,0,1);
       outro.level=left**3;gain()
     }
     return
   }
   if(!opt().enabled||opt().djMuted||p.voice||manual||opening||cross||hand||motor||blockEnd()||
      p.repeat===2||main.paused||main.seeking||main.error||main.readyState<3||!Number.isFinite(main.duration))return;
   const entry=prepared.get(cursor+1);
   if(!entry?.audio||!hasSpot()||entry.plan.index!==(p.index+1)%p.queue.length)return;
   const speed=main.playbackRate||1,total=main.duration;
   const quiet=tailProbe?.entry===entry?tailProbe.seconds:0;
   const end=quiet>0&&quiet<total-2?total-quiet+.06:total;
   const left=(end-main.currentTime)/speed;
   if(left>Math.min(1.35,end/(4*speed))||main.currentTime<1||
      p.timer&&p.timer<=Date.now()+1000*(total-main.currentTime)/speed)return;
   announced={source:sourceSeq,id:entry.plan.id};
   prepared.delete(cursor+1);cancelTailProbe();
   void present(entry.plan,entry.audio,true,sourceSeq,true,{end,index:entry.plan.index})
 }
 // La curva se dispara al confirmar play() del micro. Hasta entonces la
 // música sigue intacta, incluso si la pista de voz está dañada.
 function armOutro(){
   const cue=outro;
   if(!cue||!want||mic.paused)return;
   const span=Math.min(1.35,(cue.end-main.currentTime)/(main.playbackRate||1));
   if(span<=.02||main.ended)return advanceOutro();
   cue.active=true;cue.until=performance.now()+span*1000;cue.span=span*1000;
   if(graph){
     const now=graph.ctx.currentTime,param=graph.duck.gain,level=param.value;
     if(!cue.voiced){
       const voice=graph.guard.gain;
       voice.setValueAtTime(.32,now);voice.linearRampToValueAtTime(1,now+.055);
       guardAt=now+.055;cue.voiced=true
     }
     param.cancelScheduledValues(now);param.setValueAtTime(level,now);
     // Dejar sitio a la primera sílaba, después extinguir el fondo.
     param.linearRampToValueAtTime(Math.min(.27,level),now+Math.min(.24,span/2));
     param.linearRampToValueAtTime(0,now+span);
     graph.duck.aim=0
   }
   clearTimeout(cue.timer);
   cue.timer=setTimeout(()=>{if(cue===outro&&want)advanceOutro()},cue.span)
 }
 function freezeOutro(){
   clearTimeout(outro.timer);
   if(graph&&outro.active)adjust(graph.duck,graph.duck.gain.value,0)
 }
 function advanceOutro(){
   const cue=outro;
   if(!cue||!want)return;
   clearTimeout(cue.timer);outro=null;disarm();
   // Conservar la misma locución y su reloj al entregar la reserva. Así
   // vuelve a aplicarse el margen vocal sobre la intro de la entrante.
   cursor++;extend(cue.index);
   if(cursor>8192){cursor=0;resetCabin(false)}
   load(cue.index,true,0,null,false,true)
 }
 let automaticIntro=false,guardAt=0,bedTimer,introLimit=Infinity;
 function stopBed(){clearTimeout(bedTimer);bed.pause();bed.removeAttribute('src');bed.load()}
 function startBed(){
   if(remote)return;
   if(outro||!p.voice||p.voice.preview||p.voice.overlap||!opt().bed||opt().backing==='off'||mic.paused)return;
   clearTimeout(bedTimer);
   const choice=opt().backing==='auto'?(/rock|metal|punk/i.test(p.track.genre)?'rock':opt().style==='night'?'night':'groove'):opt().backing;
   bed.src='booth/'+choice+'.mp3';bed.play().catch(()=>{})
 }
 function introTime(){
   const t=p.track;if(!t)return -1;
   const audio=p.analysis[t.id]?.introMs??t.introMs,lyrics=p.lyricIntro[t.id];
   const times=[audio,lyrics].filter(ms=>Number.isFinite(ms)&&ms>=0);
   if(!times.length)return -1;
   // Una entrada vocal inmediata tiene prioridad incluso si la otra
   // estimación es posterior. No interpretar un dato ausente como permiso.
   return Math.min(...times,p.duration>0?p.duration:Infinity)
 }
 function disarm(){
   if(graph&&guardAt){
     const param=graph.guard.gain;
     param.cancelScheduledValues(graph.ctx.currentTime);
     param.setValueAtTime(1,graph.ctx.currentTime)
   }
   guardAt=0
 }
 function protect(seconds){
   // El reloj de audio también apaga la voz si la interfaz se retrasa. En
   // caso de búfer, pausa o cambio de velocidad se recalcula desde la pista.
   if(!graph)return;
   const now=graph.ctx.currentTime,end=now+seconds;
   if(Math.abs(guardAt-end)<.06)return;
   disarm();guardAt=end;
   graph.guard.gain.setValueAtTime(1,Math.max(now,end-.1));
   graph.guard.gain.linearRampToValueAtTime(0,end)
 }
 function joinMusic(){
   const id=voiceSeq;
   main.play().catch(()=>{
     if(id!==voiceSeq||!p.voice?.overlap||!want)return;
     // Un flujo sin datos puede reintentarse al acabar la presentación.
     automaticIntro=false;p.voice.overlap=false;disarm();gain();startBed();sync('update')
   })
 }
 function checkIntro(){
   if(remote||!automaticIntro||!p.voice)return;
   const line=p.voice;
   if(!opt().talkIntro){
     automaticIntro=false;
     if(line.overlap){
       main.pause();line.overlap=false;disarm();gain();startBed();sync('update')
     }
     return
   }
   if(mic.paused||!want)return;
   const measured=introTime(),speed=main.playbackRate||1;
   if(measured>=0)introLimit=Math.min(introLimit,measured);
   const onset=introLimit;
   if(!line.overlap){
     if(!Number.isFinite(onset)||onset<=0||!(p.duration>0)||!Number.isFinite(mic.duration)||mic.duration<=0)return;
     // Medir la voz ya sintetizada, no contar palabras. Una voz larga
     // conserva el fondo de cabina hasta que quepa su tramo final.
     let available=(onset-1500)/speed;
     try{available=globalThis.OndiaEngine?.window(onset,p.duration,speed)??available}catch{}
     const left=(mic.duration-mic.currentTime)*1000/(mic.playbackRate||1);
     if(available<2000||left>available||left<500)return;
     line.overlap=true;
     if(opt().fade)fadeAt=performance.now();
     gain(true);
     if(bed.src)bedTimer=setTimeout(stopBed,220);
     joinMusic();sync('update')
   }
   // Si la velocidad aumenta o una letra más precisa adelanta la entrada,
   // el cantante tiene prioridad. Reservar espacio para recuperar el nivel.
   let until=(onset-p.ms)/speed-700;
   try{until=globalThis.OndiaEngine?.remaining(onset,p.ms,speed)??until}catch{}
   if(until<=0){finishVoice();return}
   protect(until/1000)
 }
 function voiceError(id,error){
   // Pausar antes de oír la primera muestra interrumpe la promesa de
   // play(). El mismo audio puede reanudarse sin generar otra locución.
   if(id!==voiceSeq||error?.name==='AbortError'&&mic.paused)return;
   finishVoice()
 }
 function startedVoice(){
   const line=p.voice;
   if(line&&!line.preview&&!p.history.includes(line)){
     p.history.push(line);p.history=p.history.slice(-32);save()
   }
   if(outro)armOutro();
   else checkIntro()
 }
 function finishVoice(resume=true,completed=false){
   if(!p.voice)return;
   if(outro&&completed&&want)advanceOutro();
   const closing=outro;
   if(outro){clearTimeout(outro.timer);outro=null}
   ++voiceSeq;const go=resume&&resumeAfter&&want,joined=p.voice.overlap||!!closing;
   automaticIntro=false;
   const cut=!completed&&!p.voice.preview&&(!closing||closing.active);
   if(cut){
     p.voice.interrupted=true;
     // Los guiones pendientes podían dar por escuchado un remate que se cortó.
     for(const e of prepared.values())drop(e);
     prepared.clear();p.studio='';save()
   }
   mic.onended=mic.onerror=null;
   if(remote?.item?.voice){
     if(!go&&!completed)stopItem();
     remote.item=null
   }
   voiceClip=null;p.voice=null;mic.pause();mic.removeAttribute('src');mic.load();stopBed();disarm();gain();
   if(voiceUrl){URL.revokeObjectURL(voiceUrl);voiceUrl=''}
   if(go&&(!joined||main.paused))play(!joined);
   if(go&&cut)warm();
   sync('studio');sync('update')
 }
 async function present(plan,result,go,token,automatic=false,cue=null){
   if(token!==sourceSeq)return;
   if(remote&&opt().djMuted){if(go)void play(automatic);return}
   if(!plan.preview){
     // Una intervención manual puede haber cambiado el historial desde la precarga.
     const rules=DJ.scriptRules(opt().soul,p.history,[cue?p.tracks.get(plan.id):p.track],result.scriptVariety||opt().scriptVariety);
     const text=result.script||plan.script;
     if(rules.blocked(text)||rules.echo(text)){
       if(go&&!cue)void play(automatic);
       return;
     }
   }
   finishHand();stopMotor();finishVoice(false);if(!cue)main.pause();if(!remote)unlock();const id=++voiceSeq;
   resumeAfter=go;want=go;
   const line={...plan,script:result.script||plan.script,sourceUrl:result.sourceUrl||plan.sourceUrl,sourceTitle:result.sourceTitle||plan.sourceTitle};
   Object.defineProperty(line,'overlap',{value:false,writable:true});
   voiceClip={voice:result.data instanceof Uint8Array?result.data:new Uint8Array(result.data),mime:result.mime||'audio/wav'};
   if(remote){
     remote.position=remotePosition();
     p.voice=line;loadItem(true,true);
     report(result.warning||'');sync('update');return
   }
   const url=voiceUrl=URL.createObjectURL(new Blob([result.data],{type:voiceClip.mime}));
   outro=cue;
   automaticIntro=!cue&&automatic&&go&&opt().talkIntro&&!plan.preview&&p.ms<200;introLimit=Infinity;
   p.voice=line;mic.src=url;equalize();
   if(cue&&graph){
     const now=graph.ctx.currentTime;
     graph.guard.gain.setValueAtTime(.32,now);guardAt=now+.055
   }
   mic.onended=()=>{if(id===voiceSeq)finishVoice(true,true)};
   mic.onerror=()=>{if(id===voiceSeq){finishVoice();report('No he podido leer esta locución.')}};
   try{
     await mic.play();if(id!==voiceSeq||mic.paused)return;
     startedVoice();startBed();
     report(result.warning||'');sync('update')
   }catch(error){voiceError(id,error)}
 }
 async function speak(preview=false,sample='',trial=''){
   finishHand('cancel');stopMotor();cancelCross();
   if(!remote)unlock();stopManual();cancelOpening(true);if(p.voice)finishVoice();
   p.trialError='';
   const i=p.index,t=p.track,key=manual=(preview&&trial?'trial-':'now-')+(++seq),token=sourceSeq;
   const plan=preview?{script:'Hola, esto es '+(opt().station||'Ondia')+'. Ponte cómodo. Hoy me toca a mí elegir con qué canción empieza el viaje.',intent:'muestra',preview:true}:DJ.now(t,p.tracks.get(p.queue[i-1]),p.tracks.get(p.queue[i+1]),optionsForDJ(),p.history);
   if(!plan){manual='';report('No hay una intervención disponible que respete tus pautas.');return}
   if(preview&&['studio','eleven'].includes(opt().engine)&&trial.trim())plan.script=trial.trim().slice(0,200);
   report('Preparando la voz…');
   try{
     const result=sample?{data:await (await fetch(`voces/${sample}.wav`)).arrayBuffer(),mime:'audio/wav',script:'Muestra de Kokoro'}:await api.call('render',args(plan,i,key,{preview,moment:'now'}));
     if(manual!==key||token!==sourceSeq)return;
     manual='';await present(plan,result,want,token)
   }catch(e){if(manual===key){manual='';if(preview&&trial)p.trialError=e.message;report(e.message);say(e.message)}}
 }
 function update(changes){
   const mixChanged=['speed','beatMix','mixSeconds','mixLimit','wideMix'].some(k=>k in changes);
   const reshuffle=p.shuffle&&'djShuffle' in changes&&!!changes.djShuffle!==!!opt().djShuffle;
   if(mixChanged||'skinId' in changes){finishHand('cancel');stopMotor()}
   if(mixChanged){forgetPair();recovery=null}
   if('voice' in changes||'engine' in changes||'studioMode' in changes)p.trialError='';
   if('djGain' in changes)p.options.djMuted=false;
   Object.assign(p.options,changes);equalize();checkIntro();
   if(remote){
     if(p.voice&&opt().djMuted)finishVoice();
     if(['volume','djGain','levelMusic','djMuted'].some(k=>k in changes))command('volume');
   }
   if(outro?.active&&'speed' in changes)armOutro();
   if('skinId' in changes)armPlatter();
   if(changes.backing==='off'&&bed.src)stopBed();
   if(changes.bed>0&&!bed.src)startBed();
   if(reshuffle||adaptive()&&'overrides' in changes){
     if(reshuffle)shuffleTail();
     changed(!reshuffle)
   }else if(!Object.keys(changes).every(k=>['ampOn','ampBands','ampPre','ampBalance','volume','speed','eq','fade','shape','theme','accent','skinId','platterSpeed','bed','djGain','levelMusic','talkIntro','skip','resume','tray','autoAnalyse','beatMix','mixSeconds','mixLimit','wideMix','djShuffle','streamCache','castMode'].includes(k))){
     resetCabin();if(!opt().enabled&&p.voice)finishVoice();warm()
   }else if(mixChanged)preparePair();
   if('streamCache' in changes)ahead();
   save();sync('options')
 }
 // En DJ por pistas, solo el receptor reproduce audio. La cola, la
 // preparación de voces y los planes del DJ se conservan en este proceso.
 // El reloj de la locución nunca sobrescribe la posición de la canción.
 function clockMs(){
   const item=remote.item;
   if(!item)return remote.position;
   const elapsed=item.running?Math.max(0,performance.now()-item.at):0;
   return Math.round(clamp(item.ms+elapsed,0,item.duration||Infinity))
 }
 function remotePosition(){
   return remote.item?.voice?remote.position:clockMs()
 }
 function mediaVolume(voice){
   const scale=voice?db(clamp(Number(opt().djGain)||0,-12,12)):musicGain(p.track);
   return clamp(opt().volume*scale,0,1)
 }
 function sendItem(method,payload){
   const {session,serial}=remote;
   api.call(method,{session,serial,...payload}).catch(e=>{
     trackState({session,serial,state:'error',error:e.message})
   })
 }
 function loadItem(voice,playing,position=voice?0:remote.position,duration=voice?0:p.track.duration){
   const item=remote.item={voice,playing,running:false,at:0,ms:position,duration:Math.round(duration)||0};
   remote.serial++;
   // El proceso principal resuelve el identificador de catálogo. Los
   // binarios de voz viven solo en memoria, fuera del historial y la copia.
   const source=voice?{...voiceClip,title:'DJ · '+(opt().station||'Ondia'),artist:'Después · '+p.track.title}:
     {id:p.track.id,title:p.track.title,artist:p.track.artist};
   sendItem('castTrack',{...source,position,playing,duration:item.duration,volume:mediaVolume(voice)})
 }
 function command(action,position){
   const item=remote?.item;if(!item)return;
   if(action==='pause'||action==='play')item.playing=action==='play';
   if(action==='seek'||action==='pause'){
     item.ms=position??clockMs();item.running=false
   }
   sendItem('castControl',{action,position,playing:item.playing,volume:mediaVolume(item.voice)})
 }
 function stopItem(){
   if(!remote?.item)return;
   command('stop');remote.item=null
 }
 function trackState({session,serial,state,position,duration,error}){
   const item=remote?.item;
   if(!item||session!==remote.session||serial!==remote.serial)return;
   if(state==='error'){
     const message=error||'El receptor no ha podido reproducir esta pista.';
     if(item.voice)finishVoice();
     else{
       remote.position=clockMs();remote.item=null;want=false;
       sync('update');save()
     }
     report(message);say(message);return
   }
   if(state==='ended'){
     remote.item=null;
     if(item.voice)finishVoice(true,true);
     else{remote.position=0;if(want)musicEnded();else sync('update')}
     return
   }
   const previous=item.playing;
   if(duration>0&&Number.isFinite(duration))item.duration=Math.round(duration);
   item.ms=Number.isFinite(position)?Math.max(0,Math.round(position)):clockMs();
   item.at=performance.now();item.running=state==='playing';
   if(state==='playing'||state==='paused'){
     item.playing=item.running;
     want=item.playing&&(!item.voice||resumeAfter);
     if(item.voice&&item.running)startedVoice();
     if(!previous&&want)warm()
   }
   if(previous!==item.playing)save();
   sync(previous===item.playing?'tick':'update')
 }
 function connectTracks(session){
   if(remote||!p.track)throw Error('Elige una canción para enviarla al receptor.');
   finishHand();stopMotor();dropPlatter();forgetPair();cancelTailProbe();
   const playing=p.isPlaying,voiceMs=Math.round(mic.currentTime*1000)||0;
   const voiceDuration=Number.isFinite(mic.duration)?Math.round(mic.duration*1000):0;
   let position=p.ms;
   if(outro){
     // La presentación pertenece a la entrante, incluso al conectar durante el fundido.
     clearTimeout(outro.timer);p.index=outro.index;cursor++;extend(p.index);
     outro=null;position=0
   }
   automaticIntro=false;recovery=null;fadeAt=0;disarm();
   if(p.voice)p.voice.overlap=false;
   remote={session,serial:0,item:null,position};
   main.pause();main.removeAttribute('src');main.load();clearReserve();
   mic.onended=mic.onerror=null;mic.pause();stopBed();
   if(p.voice&&voiceClip)loadItem(true,playing,voiceMs,voiceDuration);
   else if(!opening)loadItem(false,playing);
   mixState('DJ por pistas · Sin mezcla');
   warm();sync('track');save()
 }
 function disconnectTracks(session,failed){
   if(!remote||remote.session!==session)return;
   const position=remotePosition(),resume=!failed&&want;
   remote=null;
   load(p.index,resume,position)
 }
 // Único punto de toma del programa final, después del limitador y el
 // volumen. El envío no cambia la mezcla, el deck activo ni el ecualizador.
 function castSource(){
   unlock();
   if(!graph)throw Error('No se pudo iniciar la mesa de audio.');
   return {ctx:graph.ctx,master:graph.master};
 }
 async function output(id){
   if(window.CastAudio)await window.CastAudio.stop();
   unlock();
   if(graph){await graph.ctx.setSinkId(id);return}
   await Promise.all([main,reserve,mic,bed].map(a=>a.setSinkId(id)))
 }
 Object.assign(p,{measureTempo,tempoChoice,cachedTempo,tempoFor,setBeatScale,ampLevels,ampInfo,vinyl,mixFrame,setup,reload,setTimer,valid,save,progress,seek,play,pause,toggle,jump,next,back,shuffleQueue:shuffle,start,leaveBlocks,move,remove,add,clearQueue,syncList,repeatMode:repeat,like,speak,details,update,output,castSource,connectTracks,disconnectTracks,trackState,resetCabin,
   silence:()=>{stopManual();cancelOpening(true);finishVoice();report('')},
   texts:()=>p.history.slice(-6).reverse(),optionsForDJ,introMs:introTime,saveNow:()=>api.call('save',pack())});
 return p
})();

