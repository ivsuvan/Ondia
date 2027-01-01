'use strict';
// Las dos pistas comparten el reloj del mezclador. Para saltos sin cruce
// se usa una animación corta, independiente de la carga y del audio.
window.MixWheel=(()=>{
 const root=document.documentElement;
 const phone=!!document.getElementById('main'), pop=!!document.getElementById('sleeve');
 const desktop=!phone&&!pop, motion=matchMedia('(prefers-reduced-motion: reduce)');
 const unit=x=>Math.max(0,Math.min(1,x));
 const smooth=x=>{const k=unit(x);return k*k*(3-2*k)};
 const query=s=>document.querySelector(s);
 const node=cls=>{const n=document.createElement('div');n.className=cls;return n};
 const skin=()=>root.dataset.skin||'classic';
 const framed=new Set(['cyber','brisa','pixel','linde']);
 const held=()=>document.hidden||root.hasAttribute('data-deck-touch');
 let sample=null,stamp=0,timer=0,panels=[],pair='',oldTrack,newTrack;
 let prior=null,cut=null,overlap=null;

 function reset(){
   cancelAnimationFrame(timer);timer=0;
   for(const {host,port} of panels){
     port.remove();host.classList.remove('mixWheel');
   }
   panels=[];pair='';
 }
 function lettering(t,kind){
   const name=esc(t.title),artist=esc(t.artist||'Artista desconocido');
   if(kind==='small')return '<b class="ellipsis">'+name+'</b><small class="ellipsis">'+artist+'</small>';
   if(pop)return '<h1 class="ell popupName">'+name+'</h1><p class="ell popupSinger">'+artist+'</p>';
   if(phone)return '<h1 class="ellipsis">'+name+'</h1><div class="artist ellipsis">'+artist+'</div>';
   return '<h1 class="ell">'+name+'</h1><div class="credits"><span class="artist ell">'+artist+'</span>'+
     (t.album?'<span>·</span><span class="albumLink ell">'+esc(t.album)+'</span>':'')+'</div>';
 }
 function picture(t,kind,incoming,clock){
   if(kind==='thumb')return cover(t);
   const index=incoming?clock.mixIndex:clock.fromIndex??(phone?state.index:player.index);
   const label=phone?styleOf(t):style(t);
   // El marco y el brazo del plato se conservan. El dibujo no se duplica
   // en las dos caras para que cada referencia SVG siga siendo única.
   const decor=skin()==='surco'||framed.has(skin())?'':Scenes.art(skin(),t,index,label,cover);
   return cover(t,phone?'heroArt':'')+decor;
 }
 function face(kind,t,incoming,clock){
   const n=node('wheelFace '+(incoming?'wheelIn':'wheelOut'));
   if(kind==='name'||kind==='small')n.innerHTML=lettering(t,kind);
   else{
     n.innerHTML=picture(t,kind,incoming,clock);
     for(const img of n.querySelectorAll('img'))img.loading='eager';
     const bpm=n.querySelector('.psNumber b'),data=phone?state:window.player;
     const value=clock===cut?(incoming?data?.bpm:clock.fromBpm):(incoming?data?.nextBpm:data?.bpm);
     if(bpm&&value>0){
       bpm.textContent=Math.round(value);bpm.nextElementSibling.textContent='BPM';
       bpm.parentElement.classList.toggle('long',bpm.textContent.length>=3);
     }
     const decor=n.querySelector('.skinDecor');
     if(decor&&!incoming)decor.style.cssText=query('.skinDecor')?.style.cssText||'';
   }
   return n;
 }
 function mount(host,kind,from,to,clock){
   if(!host)return;
   const label=kind==='name'||kind==='small';
   const port=node('wheelPort '+(label?'wheelLabel':kind==='thumb'?'wheelThumb':'wheelArt'));
   port.setAttribute('aria-hidden','true');port.inert=true;
   if(!motion.matches&&framed.has(skin()))port.dataset.effect=skin();
   const out=face(kind,from,false,clock),into=face(kind,to,true,clock);
   port.append(out,into);
   // Los originales siguen dando tamaño y nombre accesible al control.
   host.classList.add('mixWheel');host.append(port);
   panels.push({host,port,out,into,label,thumb:kind==='thumb'});
 }
 function bind(art,thumb,clock,from,to){
   const key=[from.id,to.id,clock.mixIndex,skin()].join('|');
   if(pair===key&&panels.every(v=>v.port.isConnected)&&
      (art?panels[0]?.host===art:!panels.some(v=>v.port.classList.contains('wheelArt')))&&
      (!thumb||thumb.classList.contains('mixWheel')))return;
   reset();pair=key;
   if(art){
     mount(art,'art',from,to,clock);
     mount(query(phone?'.radio .info>.between>.grow':'.htitle>.grow'),'name',from,to,clock);
   }
   if(thumb){
     mount(thumb,'thumb',from,to,clock);
     mount(query(phone?'#mini .miniContent>.row>.grow':pop?'.track-info>.grow':'.dockArt>.info'),pop?'name':'small',from,to,clock);
   }
   for(const v of panels){
     const height=Math.max(1,v.host.clientHeight);
     v.depth=Math.max(100,Math.round(Math.max(height,v.host.clientWidth)*2.85));
     if(v.label){
       // En escritorio, una línea adicional no debe desplazar los controles.
       const top=v.out.firstElementChild,bottom=v.into.firstElementChild;
       if(bottom.clientHeight+v.into.lastElementChild.offsetHeight>height+2)bottom.classList.add('wheelShort');
       if(top.clientHeight+v.out.lastElementChild.offsetHeight>height+2)top.classList.add('wheelShort');
       v.shrink=Math.min(.88,.46*height/Math.max(1,top.clientHeight,bottom.clientHeight));
       v.top=.25-.5*v.shrink*top.clientHeight/height;
       v.bottom=.75-.5*v.shrink*bottom.clientHeight/height;
       continue;
     }
     const source=v.host.querySelector(':scope > .heroArt,:scope > .art');
     if(source&&framed.has(skin())){
       // La ventana de mezcla cubre el hueco del disco, no la orla del
       // reproductor. Medir una sola vez, también al cambiar de tamaño.
       const face=getComputedStyle(source);
       const {offsetLeft:x,offsetTop:y,offsetWidth:w,offsetHeight:h}=source;
       Object.assign(v.port.style,{inset:'auto',left:x+'px',top:y+'px',width:w+'px',height:h+'px',
         clipPath:face.clipPath,borderRadius:face.borderRadius});
     }else if(!source||skin()==='classic')v.port.style.borderRadius=getComputedStyle(source||v.host).borderRadius;
     if(skin()==='linde'){
       const surface=source||v.host,corner=getComputedStyle(surface).borderTopLeftRadius;
       const {offsetWidth:w,offsetHeight:h}=surface;
       v.round=Math.abs(w-h)<3&&parseFloat(corner)>=(corner.includes('%')?49:w/2-1);
     }
     // El vinilo y las bobinas que ya giraban mantienen su fase.
     const previous=v.host.getAnimations({subtree:true}).filter(a=>!v.port.contains(a.effect.target));
     for(const a of v.port.getAnimations({subtree:true})){
       const original=previous.find(b=>b.animationName===a.animationName);
       if(original&&original.currentTime!=null)a.currentTime=original.currentTime;
     }
   }
 }

 // Al cruzarse los temas no se deben superponer fragmentos de palabras.
 // Durante el relevo el artista deja espacio al título que va a entrar.
 function titles(v,phase){
   const {out,into,shrink}=v,key=skin();
   const u=key==='pixel'?Math.round(phase*18)/18:phase;
   const enter=smooth((u-.07)/.36),leave=smooth((u-.57)/.36);
   const center=enter-leave;
   let x=0,y=-52*leave,dy=72*(1-enter),dx=0,exit='',entry='';
   switch(key){
     case 'classic':
       x=-100*leave;dx=100*(1-enter)+6*center;
       out.style.filter='blur('+(leave*2).toFixed(1)+'px)';
       break;
     case 'surco':
       exit='rotate('+(-15*leave)+'deg)';entry='rotate('+(15*(1-enter))+'deg)';
       y=-41*leave;dy=61*(1-enter);
       break;
     case 'pulso':
       x=45*leave;dx=-45*(1-enter);y=-75*leave;dy=80*(1-enter);
       break;
     case 'prisma':
       exit='scale('+(1+.14*leave)+')';entry='scale('+(1+.14*(1-enter))+')';
       break;
     case 'cyber':
       out.style.clipPath='polygon(0 0,'+(120-120*leave)+'% 0,'+(100-120*leave)+'% 100%,0 100%)';
       into.style.clipPath='polygon('+(120*(1-enter))+'% 0,100% 0,100% 100%,'+(100-120*enter)+'% 100%)';
       break;
     case 'brisa':
       x=-21*leave;dx=21*(1-enter);
       exit='rotate('+(-2*leave)+'deg)';entry='rotate('+(2*(1-enter))+'deg)';
       break;
     case 'pixel':
       out.style.clipPath='inset(0 0 '+Math.floor(leave*8)*12.5+'% 0)';
       into.style.clipPath='inset('+Math.floor((1-enter)*8)*12.5+'% 0 0 0)';
       break;
     case 'linde':
       exit='scale('+(1+.07*leave)+')';entry='scale('+(1-.09*(1-enter))+')';
       into.style.clipPath='circle('+(110*enter)+'% at 50% 34%)';
       break;
     default:
       y=-68*leave;dy=100*(1-enter);
   }
   out.style.transform='translate3d('+x+'%,'+(y+100*enter*v.top)+'%,0) scale('+(1-(1-shrink)*enter)+') '+exit;
   into.style.transform='translate3d('+dx+'%,'+(dy+100*center*v.bottom)+'%,0) scale('+(shrink+(1-shrink)*leave)+') '+entry;
   out.style.opacity=(1-leave)*(1-.25*enter);
   into.style.opacity=enter;
   out.lastElementChild.style.opacity=1-smooth((u-.02)/.19);
   into.lastElementChild.style.opacity=smooth((u-.79)/.19);
 }
 // Original. La pista que sale pierde foco a medida que se desplaza.
 function slide({out,into,thumb},u){
   const r=1-u,blur=thumb?1.8:5;
   out.style.transform='translate3d('+(-100*u)+'%,0,0)';
   into.style.transform='translate3d('+(100*r)+'%,0,0)';
   out.style.opacity=1-u*u;
   into.style.opacity=1-r*r;
   out.style.filter='blur('+(blur*u*u).toFixed(2)+'px)';
   into.style.filter='blur('+(blur*r*r*.6).toFixed(2)+'px)';
 }
 function groove({out,into,thumb},u){
   const disc=thumb||root.dataset.compactCover==='yes';
   const pivot=disc?'50% 50%':'var(--hub,47.5%) 50%';
   out.style.transform='rotate('+(125*u)+'deg) scale('+(1-.27*u)+')';
   into.style.transform='rotate('+(-125*(1-u))+'deg)';
   into.style.clipPath='circle('+(u*(disc?72:22))+'% at '+pivot+')';
 }
 function diagonal({out,into},u){
   const line=118-136*u;
   const edge=(line+18)+'% 0,'+(line-18)+'% 100%';
   out.style.clipPath='polygon(0 0,'+edge+',0 100%)';
   into.style.clipPath='polygon(100% 0,'+edge+',100% 100%)';
 }
 function dissolve({out,into},u){
   out.style.transform='scale('+(1+.17*u)+')';
   into.style.transform='scale('+(1+.17*(1-u))+')';
   into.style.opacity=smooth(u);
 }
 function tape({out,into,depth},u){
   const r=1-u,p='%,0) perspective('+depth+'px) rotateX(';
   out.style.transform='translate3d(0,'+(-100*u)+p+(86*u)+'deg)';
   into.style.transform='translate3d(0,'+(100*r)+p+(-86*r)+'deg)';
   out.style.opacity=1-u**3;into.style.opacity=1-r**3;
 }
 // Cyberpunk. Dos tintas de imprenta acompañan el corte oblicuo.
 function pressCut({into,port},u){
   const x=-38+176*smooth(u),top=x+29,bottom=x-29;
   const edge=d=>(top+d)+'% 0,'+(bottom+d)+'% 100%';
   into.style.clipPath='polygon(0 0,'+edge(0)+',0 100%)';
   port.style.setProperty('--ink-cut','polygon('+edge(0)+','+(bottom+8)+'% 100%,'+(top+8)+'% 0)');
   port.style.setProperty('--red-cut','polygon('+edge(1)+','+(bottom+5)+'% 100%,'+(top+5)+'% 0)');
 }
 // Brisa. Una única máscara de nubes cruza la escena de derecha a izquierda.
 // Las dos imágenes se mueven a velocidades diferentes bajo la misma bruma.
 function cloud({out,into,port},u){
   const r=1-u;
   out.style.transform='translateX('+(-6*u)+'%) scale('+(1+.14*u)+')';
   into.style.transform='translateX('+(4*r)+'%) scale('+(1+.1*r)+')';
   into.style.maskPosition=100*u+'% 50%';
   port.style.setProperty('--wind',(100-200*u)+'%');
 }
 // 8 bits. Las columnas del LCD bajan por pares en pasos de un píxel lógico.
 // Solo hay dos recortes, incluso en el reproductor de escritorio.
 function lcd(v,u){
   const cols=v.thumb?8:20,step=Math.round((cols*1.5)*u);
   if(step===v.step)return;
   v.step=step;
   let edge='',tip='';
   for(let i=0;i<cols;i++){
     const n=step-Math.floor(i/2),x=100*i/cols,x1=100*(i+1)/cols;
     const y=100*unit((n-1)/cols),y1=100*unit(n/cols);
     edge+=x+'% '+y+'%,'+x1+'% '+y+'%,';
     tip+=x+'% '+y1+'%,'+x1+'% '+y1+'%,';
   }
   v.into.style.clipPath='polygon(0 0,'+edge+'100% 0)';
   v.port.style.setProperty('--lcd-step','polygon(0 0,'+tip+'100% 0)');
 }
 // Linde. La superficie del círculo sigue el relevo de los dos temas.
 function eclipse({out,into,port,round},u){
   const size=(round?1:Math.SQRT2)*Math.sin(u*Math.PI/2);
   const shade=Math.sin(u*Math.PI);
   into.style.clipPath='circle('+50*size+'% at 50% 50%)';
   out.style.filter='brightness('+(1-.32*shade)+')';
   port.style.setProperty('--iris',size);
   port.style.setProperty('--halo',Math.min(1,shade*2));
 }
 const transitions={classic:slide,surco:groove,pulso:diagonal,prisma:dissolve,cinta:tape,
   cyber:pressCut,brisa:cloud,pixel:lcd,linde:eclipse};
 function paint(u){
   if(motion.matches){
     for(const {out,into} of panels){
       out.style.opacity=u<.5?1:0;
       into.style.opacity=u<.5?0:1;
     }
     return;
   }
   const transition=transitions[skin()]||slide;
   for(const v of panels)(v.label?titles:transition)(v,u);
 }

 function show(from,to,clock,u){
   const art=pop?null:query(phone?'.radio>.hero':'.mainart');
   const thumb=phone?(art?null:query('#mini:not([hidden]) .miniContent>.row>.cover')):query(pop?'#sleeve>.art':'.dockArt>.art');
   bind(art,thumb,clock,from,to);
   paint(u);
 }
 function draw(now){
   timer=0;
   if(held())return reset();
   const clock=desktop?window.player?.mixFrame?.():sample;
   if(!clock?.mixing){
     if(!cut)return reset();
     const u=unit((now-cut.start)/cut.duration);
     if(u>=1){cut=null;return reset()}
     show(cut.from,cut.to,cut,smooth(u));
     start();
     return;
   }
   cut=null;
   const from=phone?lookup.get(state.id):pop?oldTrack:player.track;
   const to=phone?lookup.get(queue.ids[clock.mixIndex]):pop?newTrack:player.tracks.get(clock.mixTo);
   if(!from||!to||from.id!==clock.mixFrom||to.id!==clock.mixTo||!Number.isFinite(clock.mixProgress))return reset();
   overlap={from:from.id,to:to.id};
   let progress=clock.mixProgress;
   // Interpolar únicamente entre las muestras recientes del servicio.
   const span=pop?1100:240,dt=Math.max(0,now-stamp);
   if(!desktop&&clock.mixRunning&&clock.mixRemainingMs>0)progress+=(1-progress)*Math.min(span,dt)/clock.mixRemainingMs;
   // En un cambio de tempos muy distintos el relevo puede ser asimétrico.
   const pivot=clock.mixPivot>0&&clock.mixPivot<1?clock.mixPivot:.5;
   const u=unit(progress<pivot ? .5*progress/pivot : .5+.5*(progress-pivot)/(1-pivot));
   show(from,to,clock,u*(.58+.42*u*(3-2*u)));
   if(clock.mixRunning&&(desktop||progress<1&&dt<span))start();
 }
 function start(){if(!timer)timer=requestAnimationFrame(draw)}
 function follow(track,data,mixing){
   const now=performance.now(),before=prior;
   prior=track?.id?{track,index:data?.index,bpm:data?.bpm}:null;
   if(!prior||!before){cut=null;overlap=null;return}
   if(mixing){cut=null;return}
   // El mezclador puede apagar su reloj justo antes de cambiar el id.
   // Conservamos brevemente la pareja para no repetir la transición.
   if(overlap&&!overlap.until)overlap.until=now+800;
   if(before.track.id===track.id)return;
   const handed=overlap&&now<overlap.until&&overlap.from===before.track.id&&overlap.to===track.id;
   overlap=null;
   // Al entrar o salir de un viaje se sustituye todo el catálogo y se libera
   // la caché de portadas anterior. No intentamos abrir una pista retirada.
   const removed=phone?!lookup.has(before.track.id):desktop&&!player.tracks.has(before.track.id);
   if(handed||held()||motion.matches||removed){cut=null;return}
   cut={from:before.track,to:track,fromIndex:before.index,mixIndex:data?.index,fromBpm:before.bpm,
     start:now,duration:skin()==='linde'?680:skin()==='pixel'?430:550};
 }
 function accept(clock,from,to){
   sample=clock?.mixing?clock:null;stamp=performance.now();oldTrack=from;newTrack=to;
   if(pop)follow(from,from,!!sample);
   else if(phone&&clock?.id)follow(lookup.get(clock.id),clock,!!sample);
   else if(!sample&&overlap&&!overlap.until)overlap.until=stamp+800;
   if(!sample&&!cut)reset();else resume();
 }
 function resume(){
   if(held()){cut=null;reset()}
   else if(cut||sample||desktop&&window.player?.mixing)start();
   else if(panels.length)reset();
 }
 // La vista puede reconstruirse en pausa, sin nuevas muestras del reloj.
 // Solo observamos los padres directos para no observar la animación misma.
 if(!pop){
   const changes=new MutationObserver(()=>{
     if(desktop&&window.player?.ready)follow(player.track,player,player.mixing);
     resume();
   });
   for(const target of desktop?[query('#stage'),query('#transport')]:[query('#main'),query('#mini')]){
     if(target)changes.observe(target,{childList:true});
   }
 }
 if(desktop)window.addEventListener('mix',resume);
 // Un gesto tiene prioridad, incluso si se toca el disco nada más saltar.
 document.addEventListener('pointerdown',()=>{if(cut){cut=null;reset()}},true);
 window.addEventListener('resize',()=>{if(panels.length){reset();resume()}});
 window.addEventListener('deck-touch',resume);
 document.addEventListener('visibilitychange',resume);
 motion.addEventListener('change',()=>{cut=null;reset();resume()});
 if(desktop&&window.player?.ready)follow(player.track,player,player.mixing);
 resume();
 return {accept};
})();
