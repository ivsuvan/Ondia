// SPDX-License-Identifier: GPL-3.0-only
'use strict';
(function(){
 const compare=new Intl.Collator('es',{numeric:true,sensitivity:'base'}).compare;
 const valid=row=>{
   if(typeof row?.url!=='string'||row.url.length>=2048)return false;
   try{const u=new URL(row.url);return u.protocol==='https:'&&!u.username&&!u.password}
   catch{return false}
 };
 const label=row=>String(row.name||'').trim()||new URL(row.url).hostname;
 function unique(rows){
   const seen=new Set(),out=[];
   for(const row of rows)if(valid(row)&&!seen.has(row.url)){
     seen.add(row.url);out.push({...row,name:label(row)})
   }
   return out;
 }
 function recent(rows,row){return unique([row,...rows]).slice(0,20)}
 // El orden del dial no cambia al adelantar una emisora en el historial.
 // La que suena sigue teniendo número aunque se quite de la colección.
 function bank(saved,history,playing){
   return unique([...saved,...history,playing]).sort((a,b)=>
     compare(a.name,b.name)||(a.url<b.url?-1:a.url>b.url?1:0));
 }
 function visible(length,index,width){
   if(!Number.isFinite(width)||width<=0||index<0||index>=length)return [];
   const n=Math.min(length,Math.max(1,Math.min(5,Math.floor(width/48))));
   const start=Math.min(length-n,Math.max(0,index-Math.floor(n/2)));
   return Array.from({length:n},(_,i)=>i+start);
 }
 function target(ids,x,w,dx,dy){
   if(!ids.length||![x,w,dx,dy].every(Number.isFinite)||w<=0)return null;
   if(Math.abs(dy)>6&&Math.abs(dy)>=Math.abs(dx))return null;
   return ids[Math.max(0,Math.min(ids.length-1,Math.floor(x/w*ids.length)))];
 }
 if(typeof document==='undefined'){module.exports={valid,unique,bank,recent,visible,target};return}
 let mode='all',query='',results=[],notice='',request=0,focusURL='';
 let channels=[],rows=[],saved,selected=-1,gesture=null;
 const live=()=>Collection24.active;
 const on=()=>!!live()&&Collection24.status!=='En pausa';
 const tune=row=>{
   if(!row)return;
   focusURL=row.url;
   if(row.url!==live()?.url||!on())Collection24.play(row);
 };
 const tuneNeighbor=delta=>tune(channels[selected+delta]);
 const pick=row=>row?.url===live()?.url?Collection24.toggle():tune(row);
 function toggleFavorite(row){
   if(!row)return;
   const source=Collection24.favorites().filter(s=>s.url!==row.url);
   if(!saved.has(row.url))source.unshift(row);
   Collection24.save(source);
 }
 const button=(action,icon,title,cls='',attrs='',size=18)=>
   `<button type="button" class="ib ${cls}" data-fm="${action}" title="${esc(title)}" aria-label="${esc(title)}" ${attrs}>${I(icon,size)}</button>`;
 const heart=(row,index)=>{
   const yes=row&&saved.has(row.url);
   return button('favorite','heart',(yes?'Quitar de favoritas':'Añadir a favoritas')+(row?' · '+row.name:''),yes?'favorite active':'mode',
     `aria-pressed="${!!yes}" data-row="${index}" ${row?'':'disabled'}`);
 };
 function keys(){
   return `<div class="dialKeys" role="group" aria-label="Controles de la radio">
     ${heart(channels[selected],-1)}
     ${button('back','skip-back','Emisora anterior','',selected>0?'':'disabled')}
     ${button('toggle',on()?'pause':'play',on()?'Pausar radio':'Escuchar emisora','play',selected>=0?'':'disabled',23)}
     ${button('next','skip-forward','Emisora siguiente','',channels[selected+1]&&selected>=0?'':'disabled')}
     ${button('stop','square','Detener radio y volver a la música','mode',live()?'':'disabled')}
   </div>`;
 }
 // Motivo gráfico de antena. El número es el de la memoria local. No se
 // presenta una intensidad o frecuencia inventada para señales de Internet.
 function mark(){
   let svg='';
   for(let i=-7;i<=7;i++)for(let j=-7;j<=7;j++){
     const d=Math.hypot(i,j),hot=d<1||Math.abs(d-4)<.36||Math.abs(d-7)<.3;
     svg+=`<circle cx="${40+5*i}" cy="${40+5*j}" r="${hot?1.18:.82}" fill="${hot?'var(--accent)':'currentColor'}" opacity="${hot?1:.32}"/>`;
   }
   return `<svg class="fmMark" viewBox="0 0 80 80" aria-hidden="true">${svg}</svg>`;
 }
 const status=(index,preview)=>preview?'Al soltar':live()?Collection24.status:index>=0?'Preparada':'Sin sintonizar';
 function showFace(index){
   const row=channels[index],box=$('.fmFace');
   if(!box)return;
   const preview=index!==selected;
   const signal=$('.fmSignal');
   signal.classList.toggle('online',!preview&&Collection24.status==='En directo');
   signal.textContent=status(index,preview);
   const dial=$('.fmNumber');dial.textContent=row?two(index+1):'––';
   dial.classList.toggle('long',index>=99);
   $('.fmTitle').textContent=row?.name||'Radio FM';
   $('.fmHost').textContent=row?new URL(row.url).hostname:'Emisoras por Internet';
   $('.fmPlace').textContent=row?two(index+1)+' / '+two(channels.length):'00';
   $$('.fmRule button').forEach(b=>b.classList.toggle('chosen',+b.dataset.channel===index));
 }
 function rule(){
   const el=$('.fmRule');if(!el||gesture)return;
   const ids=visible(channels.length,selected,el.clientWidth);
   el.innerHTML=ids.map(i=>`<button type="button" data-fm="preset" data-channel="${i}" aria-label="Canal ${two(i+1)} · ${esc(channels[i].name)}" aria-current="${i===selected}" class="${i===selected?'chosen':''}"><span></span>${two(i+1)}</button>`).join('');
 }
 function renderDial(){
   const root=$('#fmPanel');
   if(!root)return;
   if(!root.firstChild)root.innerHTML=`<div class="fmFace">
     <div class="fmSignal" role="status"></div>
     <div class="fmBadges"><div><small>Canal</small><span class="fmNumber"></span></div>${mark()}</div>
     <div class="fmTitle"></div><small class="fmHost ell"></small>
   </div><div class="fmScale"><div class="between"><b>Mi dial</b><small class="fmPlace"></small></div>
     <div class="fmRule" role="group" aria-label="Sintonizar al soltar"></div></div><div id="fmKeys"></div>`;
   $('.fmScale').hidden=!channels.length;
   $('#fmKeys').innerHTML=channels.length?keys():'';
   rule();showFace(selected);
 }
 function dock(){
   let el=$('#liveDock');
   if(!live()){el?.remove();return}
   if(!el){
     el=document.createElement('div');el.id='liveDock';
     el.innerHTML=`<button type="button" data-fm="open" class="fmNow" title="Abrir Radio FM"><strong></strong><span class="info"><b></b><small></small></span></button>
       <div id="fmDockKeys"></div>
       <button class="fmReturn" type="button" data-fm="resume">${I('play',15)}Reanudar mi música</button>
       <label class="fmLevel">${I('volume-2')}<input type="range" min="0" max="1" step=".01" id="fmVolume" aria-label="Volumen"></label>`;
     $('#shell').appendChild(el);
   }
   $('.fmNow strong').textContent=two(selected+1);
   $('.fmNow b').textContent=channels[selected]?.name??live().name;
   $('.fmNow small').textContent='Radio FM · '+Collection24.status;
   $('#fmDockKeys').innerHTML=keys();Collection24.volume()
 }
 function list(){
   const el=$('#fmList');if(!el)return;
   const favorites=unique(Collection24.favorites()),history=unique(p.recentStations).filter(s=>!saved.has(s.url));
   rows=mode==='search'?results:mode==='saved'?favorites:[...favorites,...history];
   $$('.fmTabs button').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.fm===mode)));
   const nums=new Map(channels.map((r,i)=>[r.url,i+1]));
   if(mode==='url'){
     if(!$('#fmName'))el.innerHTML=`<form id="fmAdd">
       <label>Nombre<input id="fmName" maxlength="100" placeholder="Nombre de la emisora"></label>
       <label>URL directa de la emisión<input id="fmURL" type="url" required maxlength="2047" placeholder="https://…"></label>
       <p>Usa un enlace HTTPS al audio, por ejemplo MP3 o AAC. Evita las direcciones con claves personales.</p>
       <button class="chip primary" type="submit">Guardar en favoritas</button></form>`;
     return;
   }
   const head=mode==='search'?`<h3>${esc(query?'Resultados · '+query:'España')}</h3>`:'';
   const empty=mode==='search'?'Sin emisiones HTTPS para esta búsqueda.':mode==='saved'?'Usa el corazón para guardar una emisora.':'Busca por nombre, explora España o añade una URL para estrenar el dial.';
   el.innerHTML=head+(rows.map((r,i)=>{
     const active=r.url===live()?.url,fav=saved.has(r.url),num=nums.get(r.url);
     const prefix=mode==='search'?'':i===0||i===favorites.length?`<h3>${fav?'Favoritas':'Recientes'}</h3>`:'';
     const detail=[active?Collection24.status:'',r.info||new URL(r.url).hostname].filter(Boolean).join(' · ');
     return `${prefix}<div class="fmRow ${active?'active':''}"><button type="button" data-fm="play" data-row="${i}" aria-current="${active}" aria-label="${active&&on()?'Pausar':'Escuchar'} ${esc(r.name)}">
       <strong>${num?two(num):I('radio-tower',20)}</strong>
       <span class="info"><b>${esc(r.name)}</b><small>${esc(detail)}</small></span>
       ${active?I(on()?'pause':'play',15):''}
     </button>${heart(r,i)}${!fav&&mode==='all'?button('forget','x','Quitar de recientes · '+r.name,'',`data-row="${i}"`,16):''}</div>`;
   }).join('')||`<p role="status">${esc(mode==='search'&&notice||empty)}</p>`);
 }
 function refresh(){
   const focus=document.activeElement,scope=focus?.closest('#fmList,#fmKeys,#fmDockKeys,.fmRule');
   const old=scope?.contains(focus)?[...scope.querySelectorAll('button')].indexOf(focus):-1;
   saved=new Set(Collection24.favorites().map(s=>s.url));
   channels=bank(Collection24.favorites(),p.recentStations,live());
   selected=channels.findIndex(s=>s.url===(live()?.url||focusURL));
   if(selected<0&&channels.length)selected=0;
   gesture=null;dock();renderDial();list();
   if(old>=0&&!focus.isConnected)scope.querySelectorAll('button')[old]?.focus({preventScroll:true});
 }
 const observer=new ResizeObserver(()=>rule());
 function mount(stage){
   observer.disconnect();
   stage.innerHTML=`<section class="fmStage" aria-label="Radio FM">
     <div id="fmPanel"></div><div id="fmBrowser">
       <h2>Emisoras</h2>
       <form id="fmSearch"><input type="search" aria-label="Buscar emisora por nombre" maxlength="120" placeholder="Buscar por nombre" value="${esc(query)}">
       <button type="submit" class="chip">${I('search',16)}Buscar</button></form>
       <div class="fmTabs"><button data-fm="all">Mi dial</button><button data-fm="saved">Favoritas</button><button data-fm="spain">España</button><button data-fm="url">${I('plus',14)} URL</button></div>
       <div id="fmList"></div>
       <small class="fmPrivacy">Radio Browser recibe tu búsqueda. Al escuchar, te conectas a la emisora.</small>
     </div></section>`;
   refresh();observer.observe($('.fmRule'))
 }
 function choose(modeId){
   ++request;mode=modeId;list();
 }
 async function search(q){
   query=q;results=[];notice='Buscando emisoras…';
   choose('search');
   const key=request;
   try{
     const response=await api.call('stationSearch',{query:q});
     if(request!==key)return;
     results=unique(response);notice='';
   }catch{
     if(request!==key)return;
     notice='No se ha podido consultar el directorio. Prueba tus favoritas o añade una URL.';
   }
   list()
 }
 function command(key){
   if(!live())return false;
   switch(key){
     case 'toggle':Collection24.toggle();break;
     case 'stop':Collection24.stop();break;
     case 'back':tuneNeighbor(-1);break;
     case 'next':tuneNeighbor(1);break;
     case 'like':toggleFavorite(live());break;
     default:return false;
   }
   return true;
 }
 document.addEventListener('submit',e=>{
   if(e.target.id==='fmSearch'){
     e.preventDefault();search($('#fmSearch input').value.trim());
   }else if(e.target.id==='fmAdd'){
     e.preventDefault();
     const url=$('#fmURL').value.trim();
     if(!valid({url})){toast('Usa una dirección HTTPS sin credenciales.');$('#fmURL').focus();return}
     const name=$('#fmName').value.trim()||new URL(url).hostname;
     choose('all');focusURL=url;
     Collection24.save([{name,url},...Collection24.favorites().filter(s=>s.url!==url)]);
   }
 });
 document.addEventListener('input',e=>{
   if(e.target.id==='fmVolume')p.update({volume:+e.target.value});
 });
 document.addEventListener('click',e=>{
   const el=e.target.closest('button[data-fm]');if(!el||el.disabled)return;
   const index=Number(el.dataset.row),row=index===-1?channels[selected]:rows[index];
   switch(el.dataset.fm){
     case 'open':navigate('stations24');break;
     case 'resume':Collection24.stop();navigate('radio');p.play();break;
     case 'play':pick(row);break;
     case 'favorite':toggleFavorite(row);break;
     case 'forget':p.recentStations=p.recentStations.filter(s=>s.url!==row.url);p.save();refresh();break;
     case 'all':case 'saved':case 'url':choose(el.dataset.fm);break;
     case 'spain':$('#fmSearch input').value='';search('');break;
     case 'preset':if(!e.detail)tune(channels[+el.dataset.channel]);break;
     case 'back':tuneNeighbor(-1);break;
     case 'next':tuneNeighbor(1);break;
     case 'toggle':pick(channels[selected]);break;
     case 'stop':Collection24.stop();break;
   }
 });
 function preview(e){
   const g=gesture;
   const id=target(g.ids,e.clientX-g.left,g.width,e.clientX-g.x,e.clientY-g.y);
   if(id!==g.index){g.index=id;showFace(id??selected)}
   return id;
 }
 document.addEventListener('pointerdown',e=>{
   const el=e.target.closest('.fmRule');
   if(!el||e.button!==0||!e.isPrimary||gesture)return;
   const {left,width}=el.getBoundingClientRect();
   const ids=[...el.querySelectorAll('button')].map(b=>+b.dataset.channel);
   gesture={ids,x:e.clientX,y:e.clientY,left,width,id:e.pointerId};
   el.setPointerCapture(e.pointerId);preview(e);
 });
 document.addEventListener('pointermove',e=>{if(gesture?.id===e.pointerId)preview(e)});
 document.addEventListener('pointerup',e=>{
   if(gesture?.id!==e.pointerId)return;
   const index=preview(e);gesture=null;showFace(selected);
   if(index!==null&&(index!==selected||!live()))tune(channels[index]);
 });
 const cancel=e=>{
   if(!gesture||e.pointerId!==undefined&&e.pointerId!==gesture.id)return;
   gesture=null;showFace(selected);
 };
 document.addEventListener('pointercancel',cancel);
 document.addEventListener('lostpointercapture',cancel);
 window.addEventListener('blur',cancel);
 window.Tuner={mount,refresh,valid,recent,command};
})();
