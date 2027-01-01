'use strict';
// Controles táctiles del reproductor. Los gestos usan los mismos comandos
// que los botones y nunca cambian la cola durante una previsualización.
(()=>{
 const root=document.documentElement, main=$('#main'), panel=$('#sheet');
 const reduce=matchMedia('(prefers-reduced-motion: reduce)');
 const clamp=(n,a=0,b=1)=>Math.max(a,Math.min(n,b));
 const rect=el=>el.getBoundingClientRect(),shell=$('#shell'),bar=$('#mini');
 const motion=(el,frames,ms=235)=>{
   if(reduce.matches||!el?.animate)return;
   return el.animate(frames,{duration:ms,easing:'cubic-bezier(.22,.79,.26,1)'});
 };
 function element(tag,cls,html=''){
   const el=document.createElement(tag);el.className=cls;el.innerHTML=html;return el;
 }

 // El rodillo automático cede las mismas superficies al dedo hasta
 // terminar el gesto o completar la animación de vuelta.
 let active=null,lastTap=null,swallowed=null,cleanup=null;
 function touch(axis){
   if(axis)root.dataset.deckTouch=axis;
   else delete root.dataset.deckTouch;
   window.dispatchEvent(new Event('deck-touch'));
 }
 function release(ms,clear){
   let timer;
   cleanup=()=>{clearTimeout(timer);cleanup=null;clear?.();touch(null)};
   if(!ms||reduce.matches)cleanup();else timer=setTimeout(cleanup,ms);
 }
 // Android puede actualizar todo el reproductor en mitad del último
 // tramo de una transición. Completa ese tramo sobre la portada nueva.
 let arrival=null;
 function settle(){
   if(!arrival||arrival.id!==state.id||arrival.page!==page)return;
   const left=arrival.until-performance.now();
   if(left<=0){arrival=null;return}
   const x=arrival.shift*(left/140)**2;
   const art=arrival.mini?$('.miniContent>.row>.cover'):$('.radio>.hero');
   if(!art||Math.abs(x)<1)return;
   const start={transform:'translate3d('+x+'px,0,0)'},end={transform:'none'};
   if(arrival.crop){start.clipPath=cropToDeck(x);end.clipPath=cropToDeck(0)}
   motion(art,[start,end],left);
 }
 function mount(){
   const first=$('.radio header #routeButton,.radio header [data-a=timer]');
   if(!first||$('.gFold'))return;
   const toggle=element('button','icon gFold',I('down'));
   toggle.setAttribute('aria-label','Minimizar reproductor');
   first.before(toggle);settle();
 }
 function pull(g,dy){
   if(reduce.matches)return;
   const d=Math.max(0,g.mini?-dy:dy),t=clamp(d/175);
   if(!g.surface){
     g.surface=g.mini?bar:$('.radio');
     if(g.mini)bar.classList.add('gLift');
     else{
       const id=playerReturnPage();
       shell.dataset.return=tabs.find(tab=>tab[0]===id)?.[1]||(id==='trips'?'Sesiones sin conexión':'Fuentes');
       main.classList.add('gPull');
     }
   }
   if(g.mini)bar.style.transform=`translateY(${-Math.min(d*.65,100)}px) scale(${1+t*.024})`;
   else{
     shell.style.setProperty('--reveal',clamp((d-30)/55));
     g.surface.style.borderRadius=(24*t)+'px';
     g.surface.style.transform=`translateY(${Math.min(d*.88,innerHeight*.48)}px) scale(${1-t*.085})`;
   }
 }
 function unpull(g){
   if(!g?.surface)return;
   g.surface.style.removeProperty('transform');
   g.surface.style.removeProperty('border-radius');
   main.classList.remove('gPull');bar.classList.remove('gLift');
   delete shell.dataset.return;shell.style.removeProperty('--reveal');
 }
 // La portada real recorre la distancia entre las dos vistas. Las medidas
 // se toman antes y después de navegar, también en horizontal y en tablet.
 function switchPlayer(open,g){
   if(cleanup)cleanup();
   if(!g)touch(open?'mini':'fold');
   const hero='.radio>.hero',thumb='#mini .row>.cover';
   // En Cinta o Surco solo viaja el recuadro del álbum, no el decorado.
   const start=$(open?thumb:hero+' > .heroArt'),from=start&&rect(start);
   if(!open&&start&&settings.skinId==='surco'){
     // El rectángulo envolvente de un disco que gira cambia de tamaño.
     const rim=rect(start.parentElement);
     const size=start.offsetWidth*rim.width/start.parentElement.offsetWidth;
     from.x+=(from.width-size)/2;from.y+=(from.height-size)/2;
     from.width=from.height=size;
   }
   unpull(g);lastTap=null;
   if(open)changePage('radio');else minimizePlayer();
   const art=$(open?hero:thumb);
   if(!art||!from||reduce.matches){release(0);return}
   if(!open)bar.classList.add('gFlight');
   const to=rect(art),dx=from.left-to.left+(from.width-to.width)/2,dy=from.top-to.top+(from.height-to.height)/2;
   const scale=Math.min(from.width/to.width,from.height/to.height);
   const ms=open?295:265;
   const flight=motion(art,[{transform:`translate3d(${dx}px,${dy}px,0) scale(${scale})`},{transform:'none'}],ms);
   const rest=open?$$('.radio> :not(.hero)'):[main,...$$('#mini .row>.grow,#mini .miniContent>.icon,#miniprogress')];
   const fades=rest.map(el=>motion(el,[{opacity:0,transform:open?'translateY(26px)':'translateY(-9px)'},{opacity:1,transform:'none'}],ms));
   release(ms,()=>{bar.classList.remove('gFlight');flight?.cancel();fades.forEach(a=>a?.cancel())});
 }
 function endPull(g,ok){
   if(ok){switchPlayer(g.mini,g);return}
   const el=g.surface;
   if(!el?.isConnected){unpull(g);release(0);return}
   const first={transform:el.style.transform},last={transform:'none'};
   if(!g.mini){first.borderRadius=el.style.borderRadius;last.borderRadius='0px'}
   const back=motion(el,[first,last],185);
   release(185,()=>{back?.cancel();unpull(g)});
 }
 // Si Android reemplaza el nodo durante un toque se pierde la captura.
 // Desmonta inmediatamente el efecto aunque no llegue pointercancel.
 function refresh(callback){
   if(active&&!active.handle.isConnected)cancel();
   callback();
 }
 new MutationObserver(()=>refresh(mount)).observe(main,{childList:true});
 new MutationObserver(()=>refresh(settle)).observe(bar,{childList:true});
 function sheetChanged(){panel.classList.toggle('gQueue',sheet==='queue'&&!journey.active())}
 new MutationObserver(sheetChanged).observe(panel,{childList:true});
 mount();sheetChanged();

 // Una hoja puede cambiar de contenido sin cambiar de nodo (cola, Cast,
 // ajustes). La X que se tocó al empezar identifica la instancia exacta.
 function sheetGestures(){
   let gesture=null;
   const heads='#sheet>.sheethead,.ly-pop>.between:first-child';
   const reserved='input,textarea,select,label,summary,a,[contenteditable],[role=switch],[role=slider],[aria-pressed],[aria-checked],.gQueue [data-a=jump] .cover';
   const same=g=>g.close.isConnected&&g.box.contains(g.close)&&!g.layer.hidden;
   const watch=new MutationObserver(()=>{
     if(gesture&&!same(gesture))reset();
   });
   function reset(){
     const g=gesture;
     if(!g)return;
     gesture=null;watch.disconnect();
     g.box.removeEventListener('touchmove',move,true);
     g.slide?.cancel();g.shade?.cancel();
     g.box.classList.remove('gSheetDrag');
     g.box.style.removeProperty('transform');
     g.layer.style.removeProperty('background-color');
   }
   function candidate(e){
     if(gesture)reset();
     const finger=e.touches?.[0],hit=e.target;
     if(finger?e.touches.length!==1:e.pointerType==='touch'||!e.isPrimary||e.button!==0)return;
     const box=hit.closest('#sheet,.ly-pop');
     if(!box||hit.closest(reserved))return;
     const header=hit.closest(heads);
     if(header&&hit.closest('button'))return;
     if(!header){
       if(!finger||box.scrollTop>0||box.querySelector('input:focus,textarea:focus,select:focus'))return;
       // Un desplazamiento empezado dentro de una lista secundaria o más
       // abajo en la hoja nunca se convierte en un cierre a mitad de camino.
       for(let el=hit;el&&el!==box;el=el.parentElement){
         if((el.scrollHeight>el.clientHeight+1||el.scrollWidth>el.clientWidth+1)&&
           /auto|scroll/.test(getComputedStyle(el).overflow))return;
       }
     }
     const selected=document.getSelection();
     if(selected&&!selected.isCollapsed&&box.contains(selected.anchorNode))return;
     const close=box.querySelector(':scope>.sheethead [data-a=close],:scope>.between:first-child [data-ly=dismiss]');
     if(!close||close.disabled)return;
     const point=finger||e,layer=box.parentElement;
     gesture={box,layer,close,header,pid:e.pointerId,x:point.clientX,y:point.clientY,
       at:e.timeStamp,lastY:0,velocity:0,drag:false,height:box.offsetHeight};
     watch.observe(box,{childList:true});
     watch.observe(layer,{attributes:true,attributeFilter:['hidden']});
     // Solo este toque tiene un listener no pasivo. El resto del documento
     // conserva la inercia nativa del WebView.
     if(finger)box.addEventListener('touchmove',move,{capture:true,passive:false});
     else try{header.setPointerCapture(e.pointerId)}catch{reset()}
   }
   function move(e){
     const g=gesture;
     if(!g||e.pointerId!==g.pid||g.settling)return;
     if(!same(g)||e.touches?.length>1)return reset();
     const point=e.touches?.[0]||e;
     const dy=point.clientY-g.y,dx=point.clientX-g.x;
     if(!g.drag){
       if(Math.max(Math.abs(dx),Math.abs(dy))<7)return;
       if(dy<=Math.abs(dx)*1.2||(!g.header&&(g.box.scrollTop>0||!e.cancelable)))return reset();
       g.drag=true;
       g.box.classList.add('gSheetDrag');
       g.veil=getComputedStyle(g.layer).backgroundColor;
     }
     if(e.cancelable)e.preventDefault();
     const dt=e.timeStamp-g.at;
     if(dt>=5){
       g.velocity=(dy-g.lastY)/dt;
       g.lastY=dy;g.at=e.timeStamp;
     }
     g.distance=Math.max(0,dy);
     if(reduce.matches)return;
     g.box.style.transform='translate3d(0,'+g.distance+'px,0)';
     const visible=100*(1-clamp(g.distance/g.height));
     g.layer.style.backgroundColor='color-mix(in srgb,var(--veil) '+visible+'%,transparent)';
   }
   function end(e){
     const g=gesture;
     if(!g||e.pointerId!==g.pid||g.settling)return;
     if(!g.drag||!same(g))return reset();
     if(e.cancelable)e.preventDefault();
     const speed=e.timeStamp-g.at<90?g.velocity:0;
     const accepted=!e.type.endsWith('cancel')&&speed>-.45&&
       (g.distance>clamp(g.height*.18,60,114)||g.distance>32&&speed>.68);
     function done(){
       if(gesture!==g)return;
       reset();
       if(accepted&&same(g))g.close.click();
     }
     if(reduce.matches||!g.distance)return done();
     g.settling=true;
     const ms=accepted?clamp(195-Math.max(0,speed)*22,125,195):175;
     const target=accepted?Math.max(g.distance,g.box.offsetHeight+10):0;
     g.slide=motion(g.box,[{transform:g.box.style.transform},{transform:'translate3d(0,'+target+'px,0)'}],ms);
     if(!g.slide)return done();
     g.shade=motion(g.layer,[{backgroundColor:getComputedStyle(g.layer).backgroundColor},
       {backgroundColor:accepted?'transparent':g.veil}],ms);
     // Conserva el último fotograma hasta el clic de cierre, incluso si el
     // WebView entrega el callback un fotograma después de la animación.
     g.slide.effect?.updateTiming?.({fill:'forwards'});
     g.shade?.effect?.updateTiming?.({fill:'forwards'});
     g.slide.onfinish=done;
   }
   document.addEventListener('touchstart',candidate,{capture:true,passive:true});
   document.addEventListener('touchend',end,{capture:true,passive:false});
   document.addEventListener('touchcancel',end,{capture:true,passive:true});
   document.addEventListener('pointerdown',e=>{if(e.pointerType!=='touch')candidate(e)},true);
   document.addEventListener('pointermove',move,true);
   document.addEventListener('pointerup',end,true);
   document.addEventListener('pointercancel',end,true);
   document.addEventListener('lostpointercapture',e=>{
     if(gesture&&gesture.pid===e.pointerId&&!gesture.settling)reset();
   },true);
   window.addEventListener('blur',reset);
   window.addEventListener('resize',reset);
   document.addEventListener('visibilitychange',reset);
 }
 sheetGestures();

 function feedback(box,content,cls='',frac=.5){
   $('.gBurst')?.remove();
   const badge=element('div','gBurst '+cls,content);
   badge.setAttribute('aria-hidden','true');
   badge.style.left=clamp(box.x+box.width*frac,55,innerWidth-55)+'px';
   badge.style.top=box.y+box.height*.5+'px';
   document.body.append(badge);setTimeout(()=>badge.remove(),690);
 }
 function tap(g,e){
   if(g.kind!=='hero'||performance.now()-g.ts>450)return;
   const box=rect(g.handle),at=(e.clientX-box.left)/box.width;
   // La etiqueta giratoria cambia de rectángulo, pero el eje no se mueve.
   const spindle=settings.skinId==='surco'&&g.handle.querySelector('.spindle');
   const hub=spindle&&rect(spindle);
   const center=hub?(hub.left+hub.width/2-box.left)/box.width:.5;
   const half=hub?g.handle.querySelector('.heroArt').offsetWidth/(2*g.handle.offsetWidth):.13;
   const side=at<center-half?-1:at>center+half?1:0,now=performance.now();
   if(lastTap&&lastTap.id===state.id&&lastTap.side===side&&now-lastTap.at<335){
     lastTap=null;
     if(!side){
       const add=!fav(state.id);
       $('.radio [data-a=fav]')?.click();
       feedback(box,I('heart',add),add?'gHeart gLiked':'gHeart',center);
     }else if(settings.jumpSeconds){
       const seconds=side*settings.jumpSeconds;
       send('skipTime',{seconds});
       feedback(box,(side<0?'−':'+')+settings.jumpSeconds+' s','',side<0?.24:.76);
     }
   }else lastTap={at:now,id:state.id,side};
 }

 // Cubre la portada y el título reales con una sola portada y un solo
 // rótulo vecinos. El movimiento de cada cuadro sólo toca transform y opacity.
 function cropToDeck(x){
   // En horizontal las dos portadas respetan el límite del panel de controles.
   return 'inset(-18px '+Math.max(-10,x-10)+'px -18px '+Math.max(-10,-x-10)+'px)';
 }
 function carousel(g){
   // Desplaza el plato de vinilo o el casete completos para que la
   // miniatura incrustada conserve su posición también durante el gesto.
   const full=!g.mini;
   const holder=g.mini?g.handle:$('.radio');
   const art=holder.querySelector(full?'.hero':'.cover');
   const crop=full&&matchMedia('(min-width:560px) and (min-aspect-ratio:83/100), (max-width:559px) and (orientation:landscape)').matches;
   const text=g.mini?holder.querySelector('.grow'):$('.radio .info>.between>.grow');
   const origin=Array.from(text.children),width=art.offsetWidth;
   const step=width+Math.min(15,width*.09), distance=g.mini?145:step;
   const left=art.offsetLeft,top=art.offsetTop,height=art.offsetHeight;
   const label=element('span','gSong');label.setAttribute('aria-hidden','true');
   holder.classList.add('gSliding');text.classList.add('gSliding','gText');
   origin.forEach(n=>n.classList.add('gOrigin'));text.append(label);
   const cue=full?element('span','gCue'):null;
   const actions=full?Array.from(text.parentElement.querySelectorAll('button')):[];
   if(cue){
     cue.setAttribute('aria-hidden','true');
     text.parentElement.classList.add('gCueRow');text.parentElement.append(cue);
   }
   let side=0,incoming,target,lastOffset=0;
   function choose(dir){
     if(dir===side)return;
     side=dir;
     const n=g.queue.ids.length,index=(g.index+dir+n)%n;
     const item=lookup.get(g.queue.ids[index]);
     incoming?.remove();incoming=null;
     if(!item){target=null;return}
     target={index,id:item.id};
     if(full){
       incoming=element('div','hero gCover',cover(item,'heroArt')+
         Scenes.art(settings.skinId,item,index,styleOf(item),cover));
       incoming.style.setProperty('--elapsed','0%');
     }else{
       const temp=document.createElement('template');
       temp.innerHTML=cover(item,'gCover');
       incoming=temp.content.firstElementChild;
     }
     if(cue)cue.innerHTML=(dir<0?I('left'):'')+cover(item,'gTiny')+(dir>0?I('right'):'');
     incoming.setAttribute('aria-hidden','true');
     const img=incoming.querySelector('img');if(img)img.loading='eager';
     Object.assign(incoming.style,{left:left+'px',top:top+'px',width:width+'px',height:height+'px'});
     holder.append(incoming);
     label.textContent='';
     label.append(...origin.map((node,i)=>{
       const copy=node.cloneNode(false);
       copy.classList.remove('overlong','gOrigin','marquee','songViewport');
       copy.removeAttribute('style');copy.removeAttribute('title');
       copy.textContent=i===0?item.title:item.artist;return copy;
     }));
   }
   function draw(dx){
     if(dx!==0)choose(dx<0?1:-1);
     const p=clamp(Math.abs(dx)/distance);
     const outgoing=clamp(p/.115),arriving=clamp((p-.105)/.135);
     const set=(el,x,opacity,scale=1)=>{
       if(!el)return;
       el.style.transform='translate3d('+x+',0,0) scale('+scale+')';
       el.style.opacity=opacity;
     };
     const shift=reduce.matches?0:full?step*side:side*6;
     lastOffset=shift*(1-p);
     if(crop){
       art.style.clipPath=cropToDeck(-shift*p);
       if(incoming)incoming.style.clipPath=cropToDeck(lastOffset);
     }
     const fade=full&&!reduce.matches?p:clamp(p*2.7);
     set(art,(-shift*p)+'px',1-fade,1-(reduce.matches?0:p*.08));
     set(incoming,(shift*(1-p))+'px',Math.min(1,p*2.75),1-(reduce.matches?0:(1-p)*.08));
     origin.forEach(n=>set(n,(reduce.matches?0:-side*outgoing*26)+'px',1-outgoing));
     set(label,(reduce.matches?0:side*(1-arriving)*26)+'px',arriving);
     if(cue){
       cue.style.opacity=arriving;
       actions.forEach(n=>n.style.opacity=1-outgoing);
     }
   }
   function clear(){
     label.remove();incoming?.remove();cue?.remove();
     text.parentElement?.classList.remove('gCueRow');
     holder.classList.remove('gSliding');text.classList.remove('gSliding','gText');
     if(crop)art.style.removeProperty('clip-path');
     for(const el of [art,...origin,...actions]){
       el.style.removeProperty('transform');el.style.removeProperty('opacity');el.style.removeProperty('transition');
       el.classList.remove('gOrigin');
     }
   }
   function finish(ok){
     if(ok&&(!target||!valid(g)||g.queue!==queue))ok=false;
     if(!holder.isConnected||!side){clear();release(0);return}
     const ms=reduce.matches?0:ok?128:178;
     const shift=lastOffset;
     for(const el of [art,incoming,...origin,label,...actions,cue])if(el)el.style.setProperty('transition',`transform ${ms}ms cubic-bezier(.22,.77,.33,1),clip-path ${ms}ms cubic-bezier(.22,.77,.33,1),opacity ${ms}ms ease`,'important');
     draw(ok?-side*distance:0);
     if(!ok){release(ms,clear);return}
     // El salto solicita el id que se ve en la previsualización. El botón
     // «Anterior» conserva su función de volver al inicio del tema actual.
     release(740,clear);
     if(!reduce.matches)arrival={id:target.id,mini:g.mini,page:g.page,shift,crop,until:performance.now()+140};
     send('jump',target);
   }
   return {draw,finish};
 }

 // Arrastre por carátula en la cola. Las flechas siguen disponibles y
 // se puede desplazar la lista normalmente tocando el nombre de la pista.
 function reorder(g){
   const el=g.handle.closest('.track'),button=el.querySelector('[data-a=jump]');
   const rows=$$('#sheet .track').filter(n=>n.querySelector('[data-a=jump]'));
   const starts=rows.map(n=>rect(n).top+panel.scrollTop),index=rows.indexOf(el),h=el.offsetHeight;
   const initial=panel.scrollTop,clip=rect(panel),top=rect(panel.querySelector('.sheethead')).bottom;
   const source=Number(button.dataset.i);
   let last=index,frame=0,dy=0;
   el.classList.add('gMoving');
   for(const row of rows)if(row!==el)row.classList.add('gMoveSpace');
   function draw(){
     const diff=clamp(dy+panel.scrollTop-initial,starts[0]-starts[index],starts[rows.length-1]-starts[index]);
     el.style.transform='translateY('+diff+'px)';
     const pos=starts[index]+diff;
     let closest=index;
     for(let i=0;i<rows.length;i++)if(Math.abs(pos-starts[i])<Math.abs(pos-starts[closest]))closest=i;
     if(closest!==last){
       last=closest;
       rows.forEach((n,i)=>{
         if(n!==el)n.style.transform='translateY('+(i>index&&i<=last?-h:i<index&&i>=last?h:0)+'px)';
       });
     }
   }
   function scroll(){
     frame=0;
     if(!el.isConnected)return;
     const y=g.y+dy;
     const speed=clamp(y-(clip.bottom-43),0,32)-clamp(top+43-y,0,32);
     const prev=panel.scrollTop;
     if(speed)panel.scrollTop+=Math.sign(speed)*Math.ceil(Math.abs(speed)*.39);
     if(prev!==panel.scrollTop){draw();frame=requestAnimationFrame(scroll)}
   }
   return {
     draw(y){dy=y;draw();if(!frame)frame=requestAnimationFrame(scroll)},
     finish(ok){
       cancelAnimationFrame(frame);
       rows.forEach(n=>{n.style.removeProperty('transform');n.classList.remove('gMoving','gMoveSpace')});
       if(!ok||index===last||g.queue!==queue||journey.active()||sheet!=='queue'||!el.isConnected)return;
       const to=Number(rows[last].querySelector('[data-a=jump]').dataset.i);
       moveQueue(source,to,button.dataset.id,true);
     }
   };
 }

 function valid(g){
   return g.handle.isConnected&&state.id===g.id&&state.index===g.index&&sheet===g.sheet&&page===g.page;
 }
 function start(e){
   if(active&&!e.isPrimary){cancel();return}
   if(!e.isPrimary||e.button!==0)return;
   if(reduce.matches&&e.target.closest('.songViewport'))return;
   const hit=e.target,kind=hit.closest('.gQueue [data-a=jump] .cover')?'move':
     hit.closest('.miniContent>.row')?'mini':
     hit.closest('.radio .hero')&&!hit.closest('button')?'hero':
     hit.closest('.radio .info>.between>.grow')?'title':'';
   if(!kind)return;
   if(kind==='move')window.QueueMotion?.stop();
   const handle=hit.closest({move:'.cover',mini:'.miniContent>.row',hero:'.hero',title:'.grow'}[kind]);
   if(!handle)return;
   if(active)cancel();
   arrival=null;
   if(cleanup)cleanup();
   swallowed=null;
   const now=performance.now();
   active={kind,handle,pid:e.pointerId,mini:kind==='mini',id:state.id,index:state.index,queue,sheet,page,
     x:e.clientX,y:e.clientY,lastX:e.clientX,lastY:e.clientY,ts:now,lastTime:now,vx:0,vy:0,scroll:main.scrollTop};
   try{handle.setPointerCapture(e.pointerId)}catch{}
 }
 function drag(e){
   const g=active;
   if(!g||g.pid!==e.pointerId)return;
   if(!valid(g)){cancel();return}
   const dx=e.clientX-g.x,dy=e.clientY-g.y,ax=Math.abs(dx),ay=Math.abs(dy);
   if(!g.axis){
     if(Math.max(ax,ay)<8)return;
     lastTap=null;
     if(g.kind==='move'){
       g.axis='move';g.effect=reorder(g);
     }else if(ax>ay*1.09){
       if(!settings.swipe||queue.ids.length<2||g.queue!==queue||queue.ids[g.index]!==state.id)g.axis='inert';
       else g.axis='x';
     }else if(g.mini)g.axis='mini';
     else if(g.kind==='title')g.axis='inert';
     else if(dy>0&&g.scroll<3)g.axis='fold';
     else if(dy<0&&main.scrollHeight<=main.clientHeight+1)g.axis='queue';
     else g.axis='scroll';
     if(['x','fold','queue','mini'].includes(g.axis))touch(g.axis);
     if(g.axis==='x')g.effect=carousel(g);
   }
   const now=performance.now(),dt=now-g.lastTime;
   if(dt>5){
     g.vx=(e.clientX-g.lastX)/dt;g.vy=(e.clientY-g.lastY)/dt;
     g.lastTime=now;g.lastX=e.clientX;g.lastY=e.clientY;
   }
   if(g.axis==='x')g.effect.draw(dx);
   else if(g.axis==='move')g.effect.draw(dy);
   else if(g.axis==='scroll')main.scrollTop=g.scroll-dy;
   else if(g.axis==='fold'||g.axis==='mini')pull(g,dy);
   else if(g.axis==='queue'&&!reduce.matches)g.handle.style.transform='translateY('+clamp(dy*.32,-32,0)+'px)';
 }
 function finish(e,aborted=false){
   const g=active;
   if(!g||e&&g.pid!==e.pointerId)return;
   active=null;
   if(!g.axis){
     if(!aborted&&valid(g)&&Math.hypot(e.clientX-g.x,e.clientY-g.y)<9)tap(g,e);
     return;
   }
   const canceled=aborted||!valid(g);
   if(!aborted)swallowed={until:performance.now()+410,handle:g.handle};
   const dx=canceled?0:e.clientX-g.x,dy=canceled?0:e.clientY-g.y;
   const quick=performance.now()-g.lastTime<95;
   const passed=(amount,v,limit)=>amount>limit||amount>26&&quick&&v>.56;
   if(g.axis==='x'){
     const limit=g.mini?49:clamp(g.handle.offsetWidth*.24,55,88);
     if(!canceled)g.effect.draw(dx);
     g.effect.finish(!canceled&&passed(Math.abs(dx),Math.sign(dx)*g.vx,limit));return;
   }
   if(g.axis==='move'){g.effect.finish(!canceled);return}
   if(g.axis==='fold'||g.axis==='mini'){
     const d=g.mini?-dy:dy,v=g.mini?-g.vy:g.vy;
     endPull(g,!canceled&&passed(d,v,g.mini?46:58)&&!(quick&&v<-.65));return;
   }
   const node=g.handle;
   const transform=node.style.transform;
   if(g.axis==='queue')release(185);
   node.style.removeProperty('transform');
   if(transform&&node.isConnected)motion(node,[{transform},{transform:'none'}],185);
   if(canceled)return;
   if(g.axis==='queue'&&passed(-dy,-g.vy,74))$('.radio header [data-a=queue]')?.click();
 }
 function cancel(){finish(null,true);lastTap=null}
 document.addEventListener('pointerdown',start,{passive:true});
 document.addEventListener('pointermove',drag,{passive:true});
 document.addEventListener('pointerup',e=>finish(e),{passive:true});
 document.addEventListener('pointercancel',e=>finish(e,true),{passive:true});
 document.addEventListener('lostpointercapture',e=>finish(e,true),{passive:true});
 document.addEventListener('dragstart',e=>{if(active)e.preventDefault()});
 window.addEventListener('vinyl-grab',cancel);
 window.addEventListener('blur',cancel);
 window.addEventListener('resize',cancel);
 document.addEventListener('visibilitychange',cancel);
 document.addEventListener('click',e=>{
   if(swallowed&&performance.now()<swallowed.until&&e.detail!==0&&
     (swallowed.handle.contains(e.target)||e.target.contains(swallowed.handle))){
     swallowed=null;e.preventDefault();e.stopImmediatePropagation();return;
   }
   const open=!!e.target.closest('#mini .miniContent>.row');
   if(open||e.target.closest('.gFold')){
     e.preventDefault();e.stopImmediatePropagation();
     switchPlayer(open);
     if(!e.detail)queueMicrotask(()=>$(open?'.gFold':'#mini .miniContent>.row')?.focus({preventScroll:true}));
   }
 },true);

 // El indicador de tiempo acompaña al dedo sin cubrir el punto de búsqueda.
 let seekTimer;
 function removeTime(){$('.gSeekTime')?.remove()}
 document.addEventListener('input',e=>{
   const seek=e.target;
   if(seek.id!=='seek')return;
   const box=seek.closest('.odRail')||seek.closest('.scrub');
   let badge=box.querySelector('.gSeekTime');
   if(!badge){badge=element('span','gSeekTime');badge.setAttribute('aria-hidden','true');box.append(badge)}
   badge.textContent=fmt(Number(seek.value));
   badge.style.left='clamp(32px,'+100*Number(seek.value)/Math.max(1,Number(seek.max))+'%,calc(100% - 32px))';
   clearTimeout(seekTimer);seekTimer=setTimeout(removeTime,1900);
 });
 document.addEventListener('change',e=>{if(e.target.id==='seek'){clearTimeout(seekTimer);seekTimer=setTimeout(removeTime,190)}});
 document.addEventListener('pointercancel',removeTime);
})();
