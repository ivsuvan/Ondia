// SPDX-License-Identifier: GPL-3.0-only
'use strict';
// La escala y el reloj usan los milisegundos del reproductor. El lienzo
// no captura gestos. El control de rango conserva el teclado y VoiceOver.
(function () {
 const count=224, cache=new Map();
 let meter,samples,pending,remaining=false;
 const clamp=x=>Math.min(1,Math.max(0,Number.isFinite(x)?x:0));
 const keyOf=t=>[t.src,t.id,t.stamp,t.duration].join('/');
 function trace(channels,size=count) {
   const n=channels[0]?.length||0;
   if(!n||channels.some(c=>c.length!==n))return [];
   const bins=new Float32Array(Math.min(n,size));
   for(let i=0;i<bins.length;i++){
     const a=Math.floor(n*i/bins.length), b=Math.floor(n*(i+1)/bins.length);
     let energy=0;
     for(const c of channels)for(let j=a;j<b;j++)energy+=c[j]*c[j];
     bins[i]=clamp(energy/((b-a)*channels.length));
   }
   return bins;
 }
 function columns(data,limit) {
   if(!data?.length||limit<1)return [];
   const n=Math.min(256,limit,data.length), out=[];
   let top=0;
   for(let i=0;i<n;i++) {
     const a=Math.floor(i*data.length/n), b=Math.floor((i+1)*data.length/n);
     let peak=0,sum=0;
     for(let j=a;j<b;j++){peak=Math.max(peak,data[j]);sum+=data[j]}
     const v=.75*sum/(b-a)+.25*peak;
     top=Math.max(top,v);out.push(v);
   }
   return top>0?out.map(v=>v/top):[];
 }
 function ticks(duration,width) {
   if(!Number.isFinite(duration)||duration<=0||!Number.isFinite(width)||width<=0)return [];
   const limit=Math.min(128,Math.max(1,Math.floor(width/5))), seconds=duration/1000;
   const step=[1,2,5,10,15,30,60,120,300,600,900,1800,3600,7200,18000,36000]
     .find(v=>seconds/v<=limit)||seconds/limit;
   const every=[10,600].includes(step)?6:[15,900].includes(step)?4:5;
   const positions=[];
   for(let i=0;i<=limit && step*i<seconds;i++){
     const x=step*i/seconds*width;
     if(!i||width-x>=3)positions.push([x,i%every===0]);
   }
   positions.push([width,true]);return positions;
 }
 // Se lee únicamente el archivo local actual. Las emisiones y Subsonic
 // se miden en el bus musical, sin volver a pedir audio al servidor.
 async function decode(t,entry,signal) {
   const response=await fetch('audio/'+encodeURIComponent(t.id),{signal,cache:'no-store'});
   const length=Number(response.headers.get('content-length'));
   if(!response.ok||!Number.isSafeInteger(length)||length<1||length>32*1024*1024){
     await response.body?.cancel();return;
   }
   const bytes=await response.arrayBuffer();
   if(bytes.byteLength!==length||signal.aborted)return;
   const pcm=await new OfflineAudioContext(1,1,8000).decodeAudioData(bytes);
   if(signal.aborted||pcm.duration>720||!pcm.length)return;
   const channels=Array.from({length:Math.min(2,pcm.numberOfChannels)},(_,i)=>pcm.getChannelData(i));
   entry.bins=trace(channels);entry.complete=true;entry.revision++;
   draw();
 }
 function prepare(track) {
   const key=keyOf(track);
   if(pending&&pending.key!==key){
     clearTimeout(pending.timer);pending.controller.abort();cache.delete(pending.key);pending=null;
   }
   let entry=cache.get(key);
   if(entry)return entry;
   if(cache.size>=24)cache.delete(cache.keys().next().value);
   entry={bins:new Float32Array(count),revision:0,complete:false};cache.set(key,entry);
   if((track.src==='demo'||track.src==='local')&&track.duration>0&&track.duration<=720000){
     const controller=new AbortController();
     const timer=setTimeout(()=>decode(track,entry,controller.signal).catch(()=>{}).finally(()=>{
       if(pending?.controller===controller)pending=null;
     }),180);
     pending={key,controller,timer};
   }
   return entry;
 }
 function connect(ctx,bus) {
   if(!ctx.createAnalyser)return;
   try{
     const node=ctx.createAnalyser();node.fftSize=2048;
     samples=new Float32Array(node.fftSize);bus.connect(node);meter=node;
   }catch{meter=null}
 }
 function measure(entry,fraction) {
   if(!meter||entry.complete||!p.isPlaying||p.voice||p.mixing||drag)return;
   meter.getFloatTimeDomainData(samples);
   let sum=0;
   for(const v of samples)sum+=v*v;
   const i=Math.min(count-1,Math.floor(fraction*count));
   const energy=clamp(sum/samples.length);
   if(energy>entry.bins[i]){entry.bins[i]=energy;entry.revision++}
 }
 function stencil(colors,ctx,w,h,bins,k,active) {
   const step=w/bins.length, mid=h/2+4, width=Math.max(1,Math.min(7,step-1.4));
   const wave=new Path2D(),tips=new Path2D();
   let prevX=0,prevY=mid;
   if(k==='brisa')wave.moveTo(0,h+4);
   for(let i=0;i<bins.length;i++){
     const x=(i+.5)*step, v=bins[i]*(active?1:.9), a=Math.max(2,h*v);
     switch(k){
       case 'classic':case 'prisma':wave.roundRect(x-width/2,mid-a/2,width,a,width/2);break;
       case 'surco':wave.roundRect(x-.8,mid-a/2,1.6,a,.8);break;
       case 'pulso':wave.roundRect(x-width/2,4+h-a,width,a,2);break;
       case 'cinta':wave.rect(x-width/2,4+h-a,width,a);tips.rect(x-width/2,4+h-a,width,2);break;
       case 'cyber':wave.rect(x-width/2,mid-a*.7,width,a*.7);tips.rect(x-width/2,mid+1,width,a*.29);break;
       case 'brisa': {
         const y=4+h-a;
         wave.quadraticCurveTo(prevX,prevY,(prevX+x)/2,(prevY+y)/2);prevX=x;prevY=y;break;
       }
       case 'linde':wave.moveTo(x,mid-a/2);wave.lineTo(x+1.3,mid);wave.lineTo(x,mid+a/2);wave.lineTo(x-1.3,mid);wave.closePath();break;
       case 'pixel':case 'winamp': {
         const stride=k==='pixel'?5:3, n=Math.max(1,Math.floor(a/stride));
         for(let j=0;j<n;j++)(k==='winamp'&&j===n-1?tips:wave).rect(x-width/2,4+h-(j+1)*stride,width,stride-1);
         break;
       }
       default:wave.rect(x-width/2,mid-a/2,width,a);
     }
   }
   if(k==='brisa'){wave.lineTo(prevX,prevY);wave.lineTo(w,h+4);wave.closePath()}
   ctx.fillStyle=k==='cinta'?colors.ink:colors.play;
   ctx.globalAlpha=1;ctx.fill(wave);
   ctx.fillStyle=colors.tip;ctx.fill(tips);
 }
 function plot(canvas,entry,position,total,skin) {
   const w=canvas.clientWidth-4,h=canvas.clientHeight,scale=Math.min(devicePixelRatio||1,3);
   if(w<6||h<8)return;
   const x=clamp(position/total)*w;
   const accent=document.documentElement.dataset.accent, mode=document.documentElement.dataset.theme;
   const serial=[w,h,scale,skin,accent,mode,entry?.revision,total,Math.round(x*scale),drag].join('/');
   if(canvas._serial===serial&&canvas._entry===entry)return;
   canvas._serial=serial;canvas._entry=entry;
   const ctx=canvas.getContext('2d');if(!ctx)return;
   const width=Math.round((w+4)*scale),height=Math.round(h*scale);
   if(canvas.width!==width||canvas.height!==height){canvas.width=width;canvas.height=height}
   ctx.resetTransform();ctx.clearRect(0,0,width,height);ctx.scale(scale,scale);ctx.translate(2,0);
   const css=getComputedStyle(canvas), ink=css.color,play=css.getPropertyValue('--dial-ink')||ink;
   const tip=skin==='winamp'?'#ffbf57':play;
   const density={classic:5.3,pixel:5.3,surco:3,linde:3,pulso:5,prisma:5,brisa:2.4}[skin]||4;
   const bins=columns(entry?.bins,Math.floor(w/density));
   if(['classic','prisma','brisa','linde'].includes(skin)){
     // La misma escala sirve para escuchar y buscar. Una pista sin datos
     // de energía tiene una línea de progreso hasta que lleguen las muestras.
     if(bins.length){
       const color=ctx.createLinearGradient(0,0,w,0),point=x/w;
       color.addColorStop(0,play);color.addColorStop(point,play);
       color.addColorStop(point,ink);color.addColorStop(1,ink);
       stencil({ink,play:color,tip},ctx,w,h-8,bins,skin,drag);
       ctx.globalCompositeOperation='destination-out';ctx.fillStyle='#000';
       ctx.globalAlpha=.62;ctx.fillRect(x,0,w-x,h);
       ctx.globalCompositeOperation='source-over';ctx.globalAlpha=1;
       if(total){ctx.fillStyle=play;ctx.fillRect(x-1,1,2,h-2)}
     }else{
       ctx.fillStyle=ink;ctx.globalAlpha=.22;ctx.fillRect(0,h/2-2,w,4);
       ctx.globalAlpha=1;
       if(total){
         ctx.fillStyle=play;ctx.fillRect(0,h/2-2,x,4);
         ctx.beginPath();ctx.arc(Math.max(5,Math.min(w-5,x)),h/2,5,0,Math.PI*2);ctx.fill();
       }
     }
     return;
   }
   ctx.fillStyle=ink;ctx.globalAlpha=.48;
   for(const [at,major] of ticks(total,w)){
     const length=bins.length?(major?7:3):h*(major?.5:.23);
     ctx.fillRect(at-.5,(bins.length?h-1:h*.72)-length,major?1.5:1,length);
   }
   if(bins.length){
     stencil({ink,play,tip},ctx,w,h-14,bins,skin,drag);
     ctx.save();ctx.globalCompositeOperation='destination-out';ctx.fillStyle='#000';
     ctx.globalAlpha=mode==='light'?.71:.6;ctx.fillRect(x,0,w-x,h-9);ctx.restore();
   }
   if(!total)return;
   ctx.globalAlpha=1;
   ctx.fillStyle=css.getPropertyValue('--dial-ground')||'#fff';
   ctx.fillRect(x-2,0,4,h);ctx.fillStyle=play;ctx.fillRect(x-1,0,2,h);
   if(['cyber','winamp','pixel'].includes(skin))ctx.fillRect(x-3,0,6,5);
   else{
     ctx.beginPath();ctx.moveTo(x,6);ctx.lineTo(x-4,0);ctx.lineTo(x+4,0);ctx.fill();
   }
 }
 function update(el,text){if(el&&el.textContent!==text)el.textContent=text}
 function draw(){
   const seek=$('#seek');if(!seek||!p.track)return;
   const total=seek.disabled?0:Number(seek.max), at=Number(seek.value);
   const left=remaining&&total>0;
   const text=left?'−'+fmt(Math.ceil(Math.max(0,total-at)/1000)*1000):fmt(at);
   const state=left?'Restante':p.castVoice||p.voice?'DJ al micro':!p.isPlaying?'En pausa':o().enabled?'Radio con DJ':'Solo música';
   update($('#pos'),text);update($('#dialState'),state);
   const key=$('.dialClock');
   key.dataset.digits=text.length;
   key.setAttribute('aria-pressed',String(remaining));key.setAttribute('aria-label',(left?'Restante ':'Transcurrido ')+text+'. Alternar tiempo');
   key.classList.toggle('running',p.isPlaying);
   const entry=p.castVoice?null:prepare(p.track);
   if(entry&&total>0)measure(entry,at/total);
   const skin=document.documentElement.dataset.skin;
   for(const canvas of document.querySelectorAll('canvas.dialTrace')){
     const custom=canvas.closest('.waDial')?.querySelector('.wa-seek');
     plot(canvas,entry,custom?Number(custom.value):at,total,skin);
   }
 }
 function html(){
   return `<div class="dialRail"><button class="dialClock" type="button" title="Alternar tiempo transcurrido y restante" data-act="dialClock"><span id="pos"></span><small id="dialState"></small></button>
    <div class="dialScale"><canvas aria-hidden="true" class="dialTrace"></canvas><div class="dialBounds" aria-hidden="true"><span>0:00</span><span id="trackEnd"></span></div>
    <input id="seek" type="range" min="0" max="1" step="1" value="0" disabled aria-label="Posición en la canción"></div></div>`;
 }
 if(typeof document!=='undefined'){
   const observer=new ResizeObserver(()=>draw());
   observer.observe(document.querySelector('#transport'));
   window.addEventListener('resize',()=>draw());
   new MutationObserver(()=>draw()).observe(document.documentElement,{attributes:true,attributeFilter:['data-skin','data-theme','data-accent']});
   window.Dial={draw,html,connect,clock(){remaining=!remaining;draw()}};
 }else module.exports={trace,columns,ticks,clamp};
})();
