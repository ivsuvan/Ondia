'use strict';
window.ClassicWheel=(function(){
 let turn=null,delta=0,skip=false;
 const choices=[['En reproducción',''],['Música','library'],['Listas','library'],['Emisoras','stations24'],['Estadísticas','stats24'],['Mi DJ','dj'],['Ajustes','settings']];
 let item=0;
 function html(){
  turn=null;item=0;
  const t=p.track;
  return `<div class="cwDesk">
   <div class="cwMetal">
    <div class="cwGlass">
     <header><span id="cwStatus">${p.isPlaying?'▶':'Ⅱ'}</span><b>Ahora suena</b><i></i></header>
     <div class="cwMusic">
      <button class="cwArt" ${act('lyrics')} title="Ver letra">${cover(t)}</button>
      <div><b class="ell" title="${esc(t.title)}">${esc(t.title)}</b><span class="ell">${esc(t.artist)}</span><span class="ell">${esc(t.album)}</span>
       <small>${p.index+1} de ${p.queue.length}</small></div>
     </div>
     <div class="cwLine"><span id="cwPos">${fmt(p.ms)}</span><div><i id="cwTime"></i></div><span>−${fmt(p.duration-p.ms)}</span></div>
     <div class="cwScreenMenu" hidden>${choices.map(([text],i)=>`<button data-cwm="${i}">${text} ${I('chevron-right',12)}</button>`).join('')}</div>
    </div>
    <div class="cwWheel" aria-label="Rueda de control" title="Arrastra para buscar en la canción. Pulsa MENU para navegar.">
     <button data-cw="menu" aria-label="Abrir menú">MENU</button><button data-cw="back" aria-label="Anterior">${I('skip-back',24)}</button>
     <button data-cw="toggle" aria-label="Reproducir o pausar">${I('play',18)}${I('pause',18)}</button>
     <button data-cw="next" aria-label="Siguiente">${I('skip-forward',24)}</button>
     <button data-cw="center" aria-label="Seleccionar"></button>
    </div>
   </div>
   <div class="cwActions">${btn('setting','settings','Personalizar','','look')}${favorite(t.id)}${btn('menu','ellipsis','Opciones','',t.id)}${btn('speak','mic','Pedir una intervención')}</div>
  </div>`
 }
 function sync(){
  const time=$('#cwTime');if(!time)return;
  const value=turn?turn.cursor:p.ms;
  time.style.width=Math.max(0,Math.min(100,100*value/(p.duration||1)))+'%';
  $('#cwPos').textContent=fmt(value);
  $('.cwLine>span:last-child').textContent='−'+fmt(Math.max(0,p.duration-value));
  $('#cwStatus').textContent=p.isPlaying?'▶':'Ⅱ'
 }
 function select(i){
  item=(i+choices.length)%choices.length;
  $$('.cwScreenMenu button').forEach((el,k)=>el.classList.toggle('selected',k===item));
 }
 function choose(i){
  $('.cwScreenMenu').hidden=true;
  const to=choices[i][1];
  if(i===2){$('.listShelf').click()}
  else if(to)navigate(to)
 }
 document.addEventListener('click',e=>{
   const el=e.target.closest('[data-cw],[data-cwm]');if(!el)return;
   if(skip&&e.detail){skip=false;return}
   const menu=$('.cwScreenMenu');
   if(el.hasAttribute('data-cwm'))return choose(+el.dataset.cwm);
   const id=el.dataset.cw;
   if(id==='menu'){menu.hidden=!menu.hidden;select(0)}
   else if(id==='center'){if(menu.hidden)navigate('lyrics');else choose(item)}
   else if(!menu.hidden&&id!=='toggle')select(item+(id==='back'?-1:1));
   else p[id]();
 });
 const angle=(e,w)=>Math.atan2(e.clientY-w.top-w.height/2,e.clientX-w.left-w.width/2);
 document.addEventListener('pointerdown',e=>{
   const wheel=e.target.closest('.cwDesk .cwWheel');if(!wheel||e.target.closest('[data-cw=center]'))return;
   const box=wheel.getBoundingClientRect();
   turn={box,last:angle(e,box),id:e.pointerId,cursor:p.ms};delta=0;skip=false;
   e.target.setPointerCapture?.(e.pointerId)
 });
 document.addEventListener('pointermove',e=>{
   if(!turn||e.pointerId!==turn.id)return;
   const a=angle(e,turn.box),d=Math.atan2(Math.sin(a-turn.last),Math.cos(a-turn.last));
   turn.last=a;delta+=d;
   if(Math.abs(delta)>.08)skip=true;
   if(!$('.cwScreenMenu').hidden){
     if(Math.abs(delta)>.48){select(item+Math.sign(delta));delta=0}
   }else{turn.cursor=Math.max(0,Math.min(p.duration,p.ms+delta*60000/(2*Math.PI)));sync()}
 });
 document.addEventListener('pointerup',e=>{
  if(!turn||turn.id!==e.pointerId)return;
  if(skip&&$('.cwScreenMenu').hidden&&p.duration)p.seek(turn.cursor);
  turn=null;sync();setTimeout(()=>skip=false,180)
 });
 document.addEventListener('pointercancel',()=>{turn=null;sync()});
 return {html,sync}
})();
