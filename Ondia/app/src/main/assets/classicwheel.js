'use strict';
// iPod Classic. La rueda trabaja sobre el mismo transporte que el resto de
// Ondia. Durante el giro solo se previsualiza la posición. Al soltar se envía
// una única búsqueda, también cuando el audio está saliendo por Cast.
window.ClassicWheel=(()=>{
 const player=()=>document.querySelector('#main>.cw');
 function trackNumber(){
   return queue.ids.length?((state.index??0)+1)+' de '+queue.ids.length:'';
 }
 function dj(){
   if(journey.active())return journey.sessionStrip();
   const speaking=state.holding||state.live,b=blockAt(state.index);
   const detail=state.overlap?'DJ sobre la intro':state.live?'DJ al micrófono':state.holding?'Preparando al DJ…':
     b?blockName(b)+' · '+(state.index-b.start+1)+' de '+b.count:settings.enabled?'Mi DJ':'DJ en pausa';
   return `<div class="djstrip"><button class="voice" data-a="${speaking?'silence':settings.enabled?'request':'enable'}" aria-label="${speaking?'Interrumpir voz':'Llamar al DJ'}">${I(speaking?'stop':'mic')}</button>
    <button class="grow" data-a="detail"><b>${esc(detail)}</b>${state.live?'<small>'+esc(state.speech)+'</small>':''}</button>
    ${button('tab','right','Ajustes del DJ','','data-page="mic"')}</div>`;
 }
 function menu(t){
   const rows=[
     ...tabs.map(([id,label])=>[label,id==='radio'?'':tab(id)]),
     ['Cola de reproducción','data-a="queue"'], ['Letra','data-a="lyrics"'], ['Mezcla','data-a="beatPanel"'],
     ['Sonido','data-a="playSettings"'],['Temporizador','data-a="timer"'],['Personalizar','data-a="look"']
   ];
   return `<section class="cwMenu" id="cwMenu" aria-label="Menú del reproductor" hidden>
      <b class="cwBar">Ondia</b>
      <div class="cwList">${rows.map(([label,action])=>`<button ${action}>${label}${I('right')}</button>`).join('')}</div>
      <div class="cwPreview" aria-hidden="true">${cover(t)}<b class="ellipsis">${esc(t.title)}</b><span class="ellipsis">${esc(t.artist)}</span></div>
    </section>`;
 }
 function transport(){
   const skip='<path d="M1 4l10 8L1 20zm10 0 10 8-10 8zM21 4h3v16h-3z"/>';
   const icon=path=>'<svg aria-hidden="true" viewBox="0 0 24 24" fill="currentColor" stroke="none">'+path+'</svg>';
   return `<div class="cwBase"><div class="cwWheel" role="group" aria-label="Gira para buscar en la canción o desplazarte por el menú">
      <button class="cwTop" aria-controls="cwMenu" aria-expanded="false" aria-label="Menú del reproductor">MENU</button>
      <button class="cwPrev" data-a="prev" aria-label="Anterior">${icon(skip)}</button>
      <button class="cwNext" data-a="next" aria-label="${skipLabel()}">${icon(skip)}</button>
      <button class="cwPlay" data-a="toggle" aria-label="${state.playing?'Pausar':'Reproducir'}">${icon('<path d="M0 4l11 8-11 8zm14 0h3v16h-3zm6 0h3v16h-3z"/>')}</button>
      <button class="cwSelect" aria-label="Abrir cola"></button>
   </div></div>`;
 }
 function html(){
   const t=playingItem(),id='data-id="'+esc(t.id)+'"',off=journey.active()?'disabled':'';
   // La vista se reconstruye, entre otros motivos, al pausar o cambiar de pista.
   const selected=player()?.querySelector('.cwMenu:not([hidden]) .cwList .cwChosen');
   const cursor=selected?Array.prototype.indexOf.call(selected.parentElement.children,selected):-1;
   return `<div class="radio cw" data-cursor="${cursor}">
    <div class="cwLcd" aria-hidden="true"></div>
    <header class="between cwBar">
      <button class="cwTitle" data-a="look" aria-label="Personalizar Ondia">${I(playIcon())}<b>Ahora suena</b></button>
      <div class="flex"><span id="tripWork">${journey.radioStatus()}</span>${audioRoute.trigger()}${button('timer','moon','Temporizador',deadline>Date.now()||state.stopAfter?'active':'')}${button('queue','queue','Cola de reproducción')}</div>
    </header>
    <div class="hero">${cover(t,'heroArt')}</div>
    <div class="info"><div class="between"><div class="grow">
      <h1 class="ellipsis marquee"><span>${esc(t.title)}</span></h1>
      <div class="artist ellipsis marquee"><span>${esc(t.artist)}</span></div>
      <div class="cwAlbum ellipsis marquee"><span>${esc(t.album||styleOf(t))}</span></div>
      <div class="cwNo">${trackNumber()}</div>
    </div></div>
    <div class="cwTools">${button('fav','heart',fav(t.id)?'Quitar de favoritas':'Añadir a favoritas',fav(t.id)?'active':'',id,fav(t.id))}
      ${button('shuffle','shuffle','Orden aleatorio',queue.shuffle?'active':'',off)}
      ${button('repeat',queue.repeat===2?'one':'repeat','Repetición',queue.repeat?'active':'',off)}
      ${button('menu','more','Opciones de canción','',id)}
    </div></div>
    <div class="scrub"><span id="elapsed">0:00</span><input id="seek" type="range" min="0" value="0" aria-label="Posición"><span id="seekEnd"></span></div>
    <div class="cwDock">
     <button data-a="lyrics">${I('lyrics')}Letra</button>
     <button id="mixDeck" data-a="beatPanel" aria-label="Mezcla al ritmo">${I('blend')}<span>${deckCaption()}</span></button>
     <button data-a="playSettings">${I('sliders')}Sonido</button>
    </div>
    ${dj()}${menu(t)}${transport()}
   </div>`;
 }
 function highlight(lcd,n,focus=false){
   const list=lcd.querySelector('.cwList'),rows=list.children;
   const row=rows[Math.min(rows.length-1,Math.max(0,n))];
   list.querySelector('.cwChosen')?.classList.remove('cwChosen');
   row.classList.add('cwChosen');
   const top=row.offsetTop,bottom=top+row.offsetHeight-list.clientHeight;
   list.scrollTop=Math.min(top,Math.max(bottom,list.scrollTop));
   if(focus)row.focus({preventScroll:true});
 }
 function display(root,open,index=0,focus=false){
   const menu=root.querySelector('.cwMenu');
   menu.hidden=!open;
   root.querySelector('.cwTop').setAttribute('aria-expanded',String(open));
   root.querySelector('.cwSelect').setAttribute('aria-label',open?'Seleccionar':'Abrir cola');
   for(const node of root.children)if(!node.matches('.cwBase,.cwMenu'))node.inert=open;
   if(open)highlight(menu,index,focus);
   else if(focus)root.querySelector('.cwTop').focus({preventScroll:true});
 }
 function sync(pos){
   const root=player();if(!root)return;
   if(root.dataset.cursor!==undefined){
     const n=Number(root.dataset.cursor);
     delete root.dataset.cursor;
     if(n>=0)display(root,true,n);
   }
   if(pos!==undefined)return;
   root.querySelector('.cwNo').textContent=trackNumber();
   root.querySelector('[data-a=shuffle]').classList.toggle('active',!!queue.shuffle);
   const repeat=root.querySelector('[data-a=repeat]');
   repeat.classList.toggle('active',!!queue.repeat);
   repeat.innerHTML=I(queue.repeat===2?'one':'repeat');
 }
 let drag=null,ignoreUntil=0;
 document.addEventListener('click',e=>{
   const root=e.target.closest('.radio.cw');if(!root)return;
   if(e.detail&&e.target.closest('.cwWheel')&&performance.now()<ignoreUntil){
      e.preventDefault();e.stopImmediatePropagation();return;
   }
   const menu=root.querySelector('.cwMenu');
   if(e.target.closest('.cwTop'))display(root,menu.hidden,0,!e.detail);
   else if(e.target.closest('.cwSelect')){
      if(menu.hidden)root.querySelector('header [data-a=queue]').click();
      else menu.querySelector('.cwChosen').click();
   }else if(e.target.closest('.cwList button'))display(root,false,0,!e.detail);
 },true);
 function index(menu){
   const list=menu.querySelector('.cwList');
   return Array.prototype.indexOf.call(list.children,list.querySelector('.cwChosen'));
 }
 document.addEventListener('keydown',e=>{
   const menu=e.target.closest('.cw')?.querySelector('.cwMenu:not([hidden])');if(!menu)return;
   if(e.key==='Escape')display(player(),false,0,true);
   else if(e.key==='ArrowDown'||e.key==='ArrowUp')highlight(menu,index(menu)+(e.key==='ArrowDown'?1:-1),true);
   else return;
   e.preventDefault();
 });
 const angle=(e,d)=>Math.atan2(e.clientY-d.y,e.clientX-d.x);
 document.addEventListener('pointerdown',e=>{
   const wheel=e.target.closest('.cwWheel');
   if(!wheel||e.button!==0||!e.isPrimary)return;
   ignoreUntil=0;if(e.target.closest('.cwSelect'))return;
   const r=wheel.getBoundingClientRect(),root=player(),seek=root.querySelector('#seek'),menu=root.querySelector('.cwMenu');
   drag={wheel,seek,menu:menu.hidden?null:menu,origin:menu.hidden?Number(seek.value):index(menu),
     x:r.left+r.width/2,y:r.top+r.height/2,radius:r.width/2,pointer:e.pointerId,
     target:e.target,total:0,moved:false};
   drag.last=angle(e,drag);
   // Capturamos el botón de origen para que un toque normal conserve su click.
   e.target.setPointerCapture(e.pointerId);
 });
 document.addEventListener('pointermove',e=>{
   const d=drag;
   if(!d||d.pointer!==e.pointerId||!d.wheel.isConnected)return;
   const a=angle(e,d),delta=a-d.last;
   d.last=a;
   if(Math.hypot(e.clientX-d.x,e.clientY-d.y)<d.radius*.35)return;
   d.total+=Math.atan2(Math.sin(delta),Math.cos(delta));
   if(!d.moved&&Math.abs(d.total)<.13)return;
   d.moved=true;
   if(d.menu){
      const offset=Math.round(d.total/.36);
      if(offset!==d.step){d.step=offset;highlight(d.menu,d.origin+offset)}
   }else if(!d.seek.disabled){
      d.seek.value=Math.round(d.origin+d.total*60000/(2*Math.PI));
      d.seek.dispatchEvent(new Event('input',{bubbles:true}));
   }
 });
 function release(e){
   const d=drag;
   if(!d||d.pointer!==e.pointerId)return;
   drag=null;
   if(!d.moved)return;
   ignoreUntil=performance.now()+400;
   if(d.menu||d.seek.disabled)return;
   if(e.type==='pointerup'&&d.seek.isConnected){
     d.seek.dispatchEvent(new Event('change',{bubbles:true}));
   }else{
     dragging=false;
     if(d.seek.isConnected)progress(state.position);
   }
 }
 for(const type of ['pointerup','pointercancel','lostpointercapture'])document.addEventListener(type,release);
 return {html,sync};
})();
