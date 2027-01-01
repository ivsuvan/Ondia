'use strict';
// Los detalles de cada edición usan la cola y el reloj de la emisora.
window.Air=(()=>{
 const phone=!!document.getElementById('main');
 const pad=i=>String(i).padStart(2,'0');
 const slot=()=>(phone?state.index:player.index)??0;
 const catalog=()=>(phone?queue?.ids:player.queue)||[];
 const song=id=>phone?lookup.get(id):player.tracks.get(id);
 function after(step,at=slot()){
   const items=catalog(),n=items.length;
   const repeat=phone?queue.repeat:player.repeat;
   if(n<=step||repeat===2||repeat!==1&&at+step>=n)return null;
   if(phone){
     if(state.stopAfter===1)return null;
     if(state.stopAfter===2){
       if(!hasBlocks()||at+step>=n)return null;
       for(let i=1;i<=step;i++)if(queue.blocks[at+i])return null;
     }
   }else{
     const b=player.stopAfter==='block'&&player.details(at);
     if(player.stopAfter==='track'||player.stopAfter==='block'&&(!b||at+step>=b.start+b.count))return null;
   }
   const t=song(items[(at+step)%n]);
   return t&&t.id!==items[at]?t:null;
 }
 // Las fundas reflejan posiciones de la cola, incluso con temas repetidos.
 // El temporizador y repetir tema solo afectan al avance automático.
 function sleeves(t){
   const items=catalog(),n=items.length,repeat=phone?queue.repeat:player.repeat;
   let at=slot();
   // Al reordenar puede llegar la cola nueva antes que la posición actualizada.
   if(phone&&items[at]!==t?.id)at=queue.index;
   if(!t||n<2||items[at]!==t.id)return '';
   const prev=at>0?song(items[at-1]):repeat===1?song(items[n-1]):null;
   const next=at+1<n?song(items[at+1]):repeat===1?song(items[0]):null;
   if(!prev&&!next)return '';
   return '<span class="sleeveStack" aria-hidden="true">'+(prev?cover(prev,'prevSleeve'):'')+(next?cover(next,'nextSleeve'):'')+'</span>';
 }
 function number(index=slot()){
   const n=catalog().length;
   return n?'<span class="cutNo">'+pad(index+1)+'<span> / '+pad(n)+'</span></span>':'';
 }
 function context(t,skin){
   const a=skin==='prisma'?after(1):null,genre=phone?styleOf(t):style(t);
   const title=t.album||genre||t.artist;
   if(skin==='cyber'||skin==='pixel'){
     return '<span class="arcadeIndex"><span>Pista</span>'+number()+'<span class="recordName">'+esc(genre||title)+'</span></span>';
   }
   if(skin==='linde'||skin==='brisa')return '<span class="folioEntry"><span class="recordName">'+esc(title)+'</span>'+number()+'</span>';
   if(skin==='classic'){
     const ids=catalog(),at=phone&&ids[slot()]!==t.id?queue.index:slot();
     const valid=ids[at]===t.id;
     const count=valid?number(at):'';
     const next=phone&&valid?after(1,at):null;
     const caption='<span class="sleeveCaption">'+count+'<span class="recordName">'+esc(title)+'</span></span>';
     if(!next)return caption;
     return caption+'<span class="nextCut">'+cover(next,'nextArt')+
       '<span class="nextCopy"><small>Después</small><span class="ellipsis"><b>'+esc(next.title)+'</b>'+
       (next.artist?' · '+esc(next.artist):'')+'</span></span>'+count+'</span>';
   }
   if(skin==='surco')return '<span class="sleeveCaption">'+number()+'<span class="recordName">'+esc(t.year>0?title+' · '+t.year:title)+'</span></span>';
   if(skin==='prisma'&&a)return '<span class="nextScene"><span>Después</span><span class="sceneTitle">'+esc(a.title)+'</span></span>';
   if(skin==='cinta')return '<span class="tapeCounter">'+number()+'<span class="recordName">'+esc(genre||t.artist)+'</span><span class="tapeClock" aria-label="Tiempo transcurrido">'+fmt(phone?state.position:player.ms)+'</span></span>';
   return '';
 }
 function scope(t,skin){
   if(!t)return '';
   const info=context(t,skin);
   if(!info)return '';
   const command=phone?'data-a="queue"'+(skin==='classic'?' aria-description="Abrir cola de reproducción"':' aria-label="Abrir cola de reproducción"'):'data-act="queue" title="Mostrar u ocultar cola" aria-label="Mostrar u ocultar cola"';
   return '<button class="airMeta" '+command+'>'+info+'</button>';
 }
 function time(ms){
   const el=document.querySelector('.tapeClock');
   if(el){const text=fmt(ms);if(el.textContent!==text)el.textContent=text}
 }
 const snapshots=new WeakMap();
 function update(el,markup){
   if(el&&snapshots.get(el)!==markup){
     if(el.innerHTML!==markup)el.innerHTML=markup;
     snapshots.set(el,markup);
   }
 }
 function refresh(){
   const container=document.querySelector('.airContext');
   if(!container)return;
   const key=document.documentElement.dataset.skin,t=phone?track():player.track;
   const html=scope(t,key);
   update(container,html);
   const stack=document.querySelector('.stackPlace');
   if(stack&&key==='classic')update(stack,sleeves(t));
 }
 function entry(t,key){return '<div class="airContext">'+scope(t,key)+'</div>'}
 function art(t,key){
   const sides=key==='classic'?'<span class="stackPlace">'+sleeves(t)+'</span>':'';
   return cover(t,phone?'heroArt':'').replace('loading="lazy"','loading="eager" fetchpriority="high"')+
     sides+Scenes.art(key,t,slot(),phone?styleOf(t):style(t),cover);
 }
 return {entry,art,time,refresh};
})();
