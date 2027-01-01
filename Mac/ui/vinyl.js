'use strict';
// Surco. Un solo punto de contacto para el dibujo, la aguja y el audio.
// La distancia es angular, medida en vueltas completas (no en píxeles).
(()=>{
 const phone=!!document.getElementById('main'),root=document.documentElement;
 const clamp=(v,a,b)=>Math.min(b,Math.max(a,v)),turn=2*Math.PI;
 const reduced=matchMedia('(prefers-reduced-motion: reduce)');
 let hand=null,swallow=null,glide=0;
 function read(){
   if(phone)return {id:state.id,index:state.index,ms:state.position,duration:state.duration,
     playable:state.playing&&!state.live&&!state.holding&&!state.preview&&!state.loading&&!state.mixing};
   const p=window.player;
   return {id:p.track?.id,index:p.index,ms:p.ms,duration:p.duration,playable:p.isPlaying&&!p.voice&&!p.mixing};
 }
 function valid(h){
   const t=read();
   return h.host.isConnected&&root.dataset.skin==='surco'&&!document.hidden&&
     t.id===h.id&&t.index===h.index&&t.playable&&!h.host.classList.contains('mixWheel');
 }
 function deliver(h,phase,rate=h.rate){
   h.sent=performance.now();
   const event={id:h.id,phase,delta:Math.round(h.delta),rate:clamp(rate,-5,5)};
   if(phone)send('vinyl',event);
   else return player.vinyl(event);
 }
 function write(h,rpm){
   const speed=Math.round(rpm*60000/h.msTurn);
   h.dial.textContent=speed===0?'FRENO':(speed<0?'↶ ':'↷ ')+Math.abs(speed)+' rpm';
 }
 function grip(h){
   if(!valid(h)||root.hasAttribute('data-deck-touch'))return stop(true);
   clearTimeout(h.press);
   if(deliver(h,'hold',0)===false)return stop(true);
   h.gripped=true;
   cancelAnimationFrame(glide);
   window.dispatchEvent(new Event('vinyl-grab'));
   h.host.classList.add('vinylTouch');
   h.motors=h.host.getAnimations({subtree:true}).filter(a=>a.animationName==='revolutions');
   for(const a of h.motors)a.playbackRate=1;
   const pos=h.motors[0]?.currentTime||0;
   h.span=h.motors[0]?.effect.getTiming().duration||h.msTurn;
   h.origin=h.span+(pos%h.span);
   h.dial=h.host.querySelector('.platter .needleReadout');
   write(h,0);
   h.watch=setInterval(()=>{
     if(!valid(h))return stop(true);
     if(performance.now()-h.sent>=425)deliver(h,'move',0);
   },125);
 }
 function down(e){
   if(hand&&e.pointerId!==hand.pointer)stop(true);
   if(root.dataset.skin!=='surco'||!e.isPrimary||e.button!==0)return;
   const host=e.target.closest(phone?'.radio>.hero':'.mainart');
   if(!host||host.classList.contains('mixWheel')||root.hasAttribute('data-deck-touch'))return;
   const disc=host.querySelector('.groove'),t=read();
   if(!disc||!t.id||!t.playable||!t.duration)return;
   const box=disc.getBoundingClientRect(),radius=box.width/2,cx=box.left+radius,cy=box.top+box.height/2;
   const x=e.clientX-cx,y=e.clientY-cy,r=Math.hypot(x,y);
   if(!radius||r>radius)return;
   const h=hand={host,pointer:e.pointerId,id:t.id,index:t.index,msTurn:root.dataset.rpm==='45'?4000/3:1800,
      cx,cy,radius,px:x,py:y,r,angle:Math.atan2(y,x),moved:performance.now(),
      originMs:t.ms||0,min:-Math.min(8000,t.ms||0),max:clamp(t.duration-t.ms-50,0,8000),delta:0,rate:0};
   // Un toque breve conserva el clic, el doble toque y los gestos del centro.
   h.press=setTimeout(()=>{if(hand===h)grip(h)},145);
   if(!phone)try{host.setPointerCapture(h.pointer)}catch{}
 }
 function move(e){
   const h=hand;
   if(!h||e.pointerId!==h.pointer)return;
   const x=e.clientX-h.cx,y=e.clientY-h.cy,r=Math.hypot(x,y);
   let a=Math.atan2(y,x);
   if(!h.gripped){
     if(Math.hypot(x-h.px,y-h.py)<5)return;
     // Un barrido por el eje central sigue cambiando de pista o plegando
     // el reproductor. Cerca del borde se puede rayar sin esperar la pulsación.
     const along=Math.abs((x-h.px)*h.py-(y-h.py)*h.px)/h.r;
     // En el móvil la etiqueta sirve también para minimizar deslizando hacia abajo.
     if(h.r<h.radius*(phone ? .43 : .27)||along<.62*Math.hypot(x-h.px,y-h.py))return stop(true);
     grip(h);
     if(!h.gripped)return;
   }
   if(!valid(h))return stop(true);
   // Cruzar el eje o pasar de +π a −π no debe adelantar una vuelta.
   const angle=r<h.radius*.12||h.r<h.radius*.12?0:Math.atan2(Math.sin(a-h.angle),Math.cos(a-h.angle));
   h.r=r;h.angle=a;
   const now=performance.now(),dt=clamp(now-h.moved,5,80);
   const delta=clamp(h.delta+angle*h.msTurn/turn,h.min,h.max);
   const instant=clamp((delta-h.delta)/dt,-5,5);
   h.rate=h.rate*instant<0?instant:.38*h.rate+.62*instant;
   h.moved=now;h.delta=delta;
   const rotation=delta/h.msTurn;
   for(const motor of h.motors)motor.currentTime=h.origin+h.span*(6+rotation);
   if(!h.motors.length)h.host.style.setProperty('--by-hand',rotation+'turn');
   write(h,h.rate);
   if(phone)progress(h.originMs+delta);
   if(now-h.sent>=25)deliver(h,'move');
   else if(!h.flush)h.flush=setTimeout(()=>{
     h.flush=null;
     if(hand===h&&performance.now()-h.sent>=24)deliver(h,'move');
   },Math.ceil(26-(now-h.sent)));
   clearTimeout(h.brake);
   h.brake=setTimeout(()=>{
     if(hand===h){h.rate=0;write(h,0);deliver(h,'move',0)}
   },85);
 }
 function stop(canceled){
   const h=hand;if(!h)return;
   hand=null;
   clearTimeout(h.press);clearTimeout(h.brake);clearTimeout(h.flush);clearInterval(h.watch);
   if(!h.gripped)return;
   const rate=performance.now()-h.moved<90?h.rate:0;
   deliver(h,canceled?'cancel':'release',canceled?0:rate);
   if(phone&&state.id===h.id&&h.host.isConnected)progress(canceled?h.originMs:h.originMs+h.delta);
   h.host.classList.remove('vinylTouch');
   h.host.style.removeProperty('--by-hand');
   h.dial.textContent='';
   swallow={host:h.host,expires:performance.now()+370};
   const base=(phone?settings.speed/100:player.options.speed)||1;
   const boost=canceled||rate<=base?1:Math.min(rate,phone?1.4:2.2)/base;
   for(const a of h.motors){
     if(canceled)a.currentTime=h.origin;
     a.playbackRate=boost;
   }
   if(boost>1&&!reduced.matches){
     const start=performance.now();
     function settle(){
       const t=clamp((performance.now()-start)/(phone?740:850),0,1);
       if(!h.host.isConnected)return;
       for(const a of h.motors)a.playbackRate=1+(boost-1)*(1-t)**2;
       if(t<1)glide=requestAnimationFrame(settle);
     }
     glide=requestAnimationFrame(settle);
   }
 }
 document.addEventListener('pointerdown',down,true);
 document.addEventListener('pointermove',move,true);
 for(const ev of ['pointerup','pointercancel','lostpointercapture']){
   document.addEventListener(ev,e=>{
     if(hand&&hand.pointer===e.pointerId)stop(ev!=='pointerup'||!valid(hand));
   },true);
 }
 for(const ev of ['blur','pagehide','resize'])window.addEventListener(ev,()=>stop(true));
 document.addEventListener('visibilitychange',()=>stop(true));
 document.addEventListener('keydown',e=>{if(e.key==='Escape')stop(true)},true);
 for(const ev of ['dragstart','contextmenu','selectstart'])document.addEventListener(ev,e=>{
   if(hand&&hand.host.contains(e.target))e.preventDefault();
 },true);
 document.addEventListener('click',e=>{
   if(e.detail&&swallow?.host.contains(e.target)&&performance.now()<swallow.expires){
     e.preventDefault();e.stopImmediatePropagation();swallow=null;
   }
 },true);
})();
