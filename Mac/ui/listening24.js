'use strict';
window.Listening24=(function(){
 const android=!!document.getElementById('sheet');
 let showing='',request='',section='recent',pages=0,data,rows=[],radioRows=[],radioQuery='',favMode=false;
 const host=()=>document.querySelector(android?'#sheet':'#modal');
 function open(id,title,html,keep=false){
  if(android)modal(id,title,html,keep);
  else{
   const prev=host().scrollTop;
   popup(title,html);
   if(keep)host().scrollTop=prev;
  }
  showing=id;
 }
 function close(){showing='';request='';stopStory()}
 document.addEventListener('DOMContentLoaded',()=>{
  if(!android)host().addEventListener('close',close);
 });
 const button=(act,txt,cls='',attrs='')=>`<button type="button" class="${cls}" data-ls="${act}" ${attrs}>${esc(txt)}</button>`;
 const btn=(act,txt,i,active=false)=>button(act,txt,'',`data-i="${esc(i)}" aria-pressed="${active}"`);
 const date=(at,short=false)=>new Date(at).toLocaleString('es-ES',short?{day:'numeric',month:'short',year:'numeric'}:{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'});
 function clock(ms){
   const seconds=Math.floor(ms/1000),m=Math.floor(seconds/60);
   if(!m)return seconds+' s';
   if(m<60)return m+' min '+seconds%60+' s';
   return Math.floor(m/60)+' h '+m%60+' min';
 }
 const times=n=>n===1?'1 escucha':n.toLocaleString('es-ES')+' escuchas';
 function show(mode='recent',page=0,clear=false){
   section=mode;request=crypto.randomUUID?.()||String(Math.random());
   if(!page){rows=[];open('c24Stats','Estadísticas','<p role="status">Leyendo el historial…</p>')}
   const payload={mode,page,request,clear};
   if(android)send('listeningStats',payload);else Collection24.query(payload);
 }
 function syncLine(){
   if(android)return '';
   const info=data.sync||{};
   const warning=data.warning||info.issue;
   return `<div class="historyLine">${button('sync','Sincronizar y recuperar','alt')}<small>${esc(info.enabled?(info.busy?'Sincronizando…':'Carpeta · '+info.name):'Solo en este Mac')}</small></div>`+
     (warning?`<p role="alert">${esc(warning)}</p>`:'');
 }
 function syncPanel(info,note=''){
  const last=info.last?'Última sincronización el '+date(info.last):'La sincronización se actualiza al abrir Ondia y cada dos minutos.';
  const password=(id,name)=>`<label>${name}<input type="password" id="${id}" maxlength="1024" autocomplete="off"></label>`;
  open('c24Sync','Sincronizar y recuperar',`<div class="c24 sync24">
   ${button('back','‹ Estadísticas','toStats')}
   <p role="status">${esc(note||info.issue||'')}</p>
   <h3>${info.enabled?'Carpeta · '+esc(info.name):'Compartir escuchas'}</h3>
   ${info.enabled?`<p>${esc(last)} Al desconectar se conservan los datos en ambos sitios.</p>
     ${button('runSync',info.busy?'Sincronizando…':'Sincronizar ahora','cta',info.busy?'disabled':'')}
     ${button('disconnect','Desconectar','alt')}`:`
     <p>Elige la misma carpeta de iCloud Drive y la misma contraseña en el Mac y el iPhone. Solo se comparten las escuchas cifradas. Ondia guarda la contraseña en el llavero.</p>
     ${password('syncPassword','Contraseña de 8 caracteres o más')}${password('syncAgain','Repite la contraseña')}
     ${button('connect','Elegir carpeta…','cta')}
     ${info.configured?button('disconnect','Olvidar conexión','alt'):''}`}
   <section><h3>Recuperar escuchas</h3>
    <p>Si usabas una versión anterior, selecciona una copia de la carpeta Ondia de Application Support, por ejemplo de Time Machine. Se añadirán solo las escuchas que falten.</p>
    ${button('fromProfile','Buscar en un perfil anterior…','alt')}
    <p>También puedes abrir un archivo historial.json o una copia .ondia que incluya escuchas. Tu biblioteca y tus listas se mantendrán intactas.</p>
    ${password('restorePassword','Contraseña (solo para archivos .ondia)')}
    ${button('fromFile','Abrir una copia…','alt')}
   </section>
  </div>`);
 }
 async function syncAction(action){
   const view=host().querySelector('.sync24');
   if(!view||view.ariaBusy==='true')return;
   const field=id=>view.querySelector('#'+id)?.value;
   const status=view.querySelector('[role=status]');
   const password=field(action==='connect'?'syncPassword':'restorePassword');
   if(action==='connect'&&(password.length<8||password!==field('syncAgain'))){
     status.textContent=password.length<8?'Usa al menos ocho caracteres.':'Las contraseñas no coinciden.';
     return;
   }
   view.ariaBusy='true';
   view.querySelectorAll('button').forEach(b=>b.disabled=true);
   status.textContent='Comprobando el historial…';
   try{
     await Collection24.saveHistory();
     if(!view.isConnected)return;
     const name={connect:'historySetup',runSync:'historyRun',disconnect:'historyDisconnect',fromProfile:'historyProfile',fromFile:'historyRestore'}[action];
     const result=await api.call(name,action==='connect'||action==='fromFile'?{password}:{});
     const info=await api.call('historyStatus');
     if(view.isConnected)syncPanel(info,action==='disconnect'?'Carpeta desconectada.':
       result?result.added?'Se han añadido '+times(result.added)+'.':'Historial al día.':'');
   }catch(e){status.textContent=e.message;status.scrollIntoView({block:'nearest'})}
   finally{view.ariaBusy='false';view.querySelectorAll('button').forEach(b=>b.disabled=false)}
 }
 function stats(result){
   if(showing!=='c24Stats'||result.request!==request)return;
   request='';
   if(result.error)return open('c24Stats','Estadísticas',`<p>${esc(result.error)}</p>`);
   if(!result.page)data=result;
   const t=data.totals;
   if(!t?.n)return open('c24Stats','Estadísticas',`<div class="c24"><h3>Tu primera escucha</h3><p>Al reproducir música verás aquí tu historial y podrás crear tu Wrapped.</p>${syncLine()}</div>`);
   rows.push(...result.rows);pages=result.page;
   const best=data.id[0];
   const nav=[['recent','Historial'],['id','Temas'],['artist','Artistas'],['genre','Géneros']];
   open('c24Stats','Estadísticas',`<div class="c24 log24">
    <div class="sum24"><div><small>Desde el ${esc(date(t.first,true))}</small><strong>${clock(t.ms)}</strong></div>${button('wrapped','Wrapped','cta')}</div>
    <div class="tally24">${[['Escuchas',t.n],['Temas',t.songs],['Artistas',t.artists],['Géneros',t.genres]].map(([k,n])=>`<div><b>${Number(n).toLocaleString('es-ES')}</b>${k}</div>`).join('')}</div>
    ${syncLine()}
    <div class="best24"><small>La más escuchada · ${times(best.n)}</small><b>${esc(best.title)}</b>${esc(best.artist)}</div>
    <div class="tabs24">${nav.map(([m,l])=>btn('section',l,m,m===section)).join('')}</div>
    ${rows.map((r,i)=>`<div class="listen24"><small>${section==='recent'?esc(date(r.at)):(i+1).toString().padStart(2,'0')}</small><div><b>${esc(r.title)}</b>${r.artist?'<small>'+esc(r.artist)+'</small>':''}</div><div>${section==='recent'?'':times(r.n)}<small>${clock(r.ms)}</small></div></div>`).join('')}
    ${result.more?button('more','Ver más','alt'):''}
    <p>Las escuchas empiezan a contar al superar un segundo de música. Las emisoras en directo quedan fuera.</p>
    ${button('erase','Borrar historial','alt')}</div>`,!!result.page);
 }
 let index=0,elapsed=0,start=0,raf=0,paused=false,bed,muted=false;
 const duration=6000,total=5;
 function stopStory(){
   cancelAnimationFrame(raf);
   if(bed){bed.pause();bed.removeAttribute('src');bed=null}
 }
 function draw(){
   const canvas=$('#story24');if(!canvas)return;
   const c=canvas.getContext('2d'),t=data.totals,b=data.id[0],artist=data.artist[0],genre=data.genre[0];
   const [bg,ink,pop]=[['#fa6035','#21101a','#ffd0df'],['#211332','#ecf579','#f83170'],['#c8dcf5','#172b5b','#fc6036'],['#eec7f8','#37225d','#5966ff'],['#1b312e','#f8f6d5','#c1f67c']][index];
   const rect=(x,y,w,h,fill)=>{c.fillStyle=fill;c.fillRect(x,y,w,h)};
   const circle=(x,y,r,fill)=>{c.fillStyle=fill;c.beginPath();c.arc(x,y,r,0,Math.PI*2);c.fill()};
   const text=(s,y,size,color=ink,weight=750,x=78,width=924)=>{
     c.font=weight+' '+size+'px DM, sans-serif';c.fillStyle=color;c.fillText(s,x,y,width);
   };
   function headline(str,y,size,depth){
    const words=Array.from(String(str));let line='',lines=[];
    c.font='900 '+size+'px DM, sans-serif';
    for(const ch of words){
      if(c.measureText(line+ch).width>932){
        const sp=line.lastIndexOf(' ');
        if(sp>line.length*.5){lines.push(line.slice(0,sp));line=line.slice(sp+1)}
        else{lines.push(line);line=''}
      }
      line+=ch;
    }
    if(line)lines.push(line);
    if(lines.length>depth&&size>76)return headline(str,y,size-12,depth);
    if(lines.length>depth){lines=lines.slice(0,depth);lines[depth-1]+='…'}
    lines.forEach((s,i)=>text(s,y+i*size,size,ink,900));
   }
   rect(0,0,1080,1920,bg);
   if(index===0){
    for(let i=0;i<31;i++){
     const n=145+486*(.5+.5*Math.sin(i*.42))*Math.abs(Math.cos(i*.12));
     rect(78+i*30,573-n/2,20,n,i%6===0?ink:pop)
    }
   }else if(index===1){
    for(let k=0;k<6;k++){circle(158+k*151,515,291,ink);circle(158+k*151,515,134,pop);circle(158+k*151,515,17,bg)}
   }else if(index===2){
    c.save();c.translate(545,555);
    for(let i=0;i<24;i++){c.rotate(Math.PI/12);rect(-32,-370,64,320,i%2?pop:ink)}
    circle(0,0,147,bg);circle(0,0,90,pop);c.restore();
   }else if(index===3){
    for(let i=0;i<5;i++){const n=data.genre[i]?.n||0;rect(78,265+i*133,Math.max(20,924*n/genre.n),87,i===0?ink:pop)}
   }else{
    for(let k=6;k>0;k--)circle(1040,170,175*k,k%2?bg:pop);
   }
   text('ondia',127,68,ink,900);text('WRAPPED   /   0'+(index+1),119,34,ink,700,682,315);
   if(index===4){
     rect(0,540,1080,1380,bg);
     text('Tu top '+data.id.length,708,130);
     data.id.forEach((x,i)=>{text('0'+(i+1),861+i*165,47,pop);text(x.title,863+i*165,60,ink,800,189,806);text(x.artist,922+i*165,40,ink,500,189,806)});
   }else{
    const [label,hero,sub]=[
     ['Has escuchado música durante',clock(t.ms),t.songs+(t.songs===1?' tema distinto':' temas distintos')],
     ['La que más has repetido',b.title,b.artist+'  ·  '+times(b.n)],
     ['Tu artista más escuchado',artist.title,times(artist.n)+'  ·  '+clock(artist.ms)],
     [genre.title==='Sin género'?'Tu categoría más frecuente':'Tu sonido más repetido',genre.title,times(genre.n)+'  ·  '+clock(genre.ms)]
    ][index];
    text(label,1060,55,ink,550);headline(hero,1250,154,3);text(sub,1672,54,ink,600)
   }
   rect(78,1755,924,4,ink);text('Desde el '+date(t.first,true),1833,39,ink,600);text('Mi música',1833,39,ink,600,805,190);
   $$('.storyBars i').forEach((el,i)=>el.style.setProperty('--played',(i<index?100:0)+'%'));
   $('#storyCounter').textContent=(index+1)+' / '+total;
 }
 const musicActive=()=>android?state.playing:p.isPlaying||Collection24.isRadio();
 function sound(){
   const btn=$('#storySound');if(!btn)return;
   const current=musicActive();
   btn.disabled=current;btn.textContent=current?'Tu música':muted?'Activar música':'Silenciar';
   if(current||muted||paused){bed?.pause();return}
   if(!bed){bed=new Audio('booth/groove.mp3');bed.loop=true;bed.volume=.3}
   if(bed.paused)bed.play().catch(()=>{if(bed)btn.textContent='Audio no disponible'});
 }
 function frame(){
   if(paused||!$('#story24'))return;
   const now=performance.now();elapsed+=Math.min(now-start,250);start=now;
   const b=$$('.storyBars i')[index];b.style.setProperty('--played',Math.min(100,elapsed/duration*100)+'%');
   if(elapsed>=duration){
     if(index===total-1){toggle(true);return}
     jump(1);
   }
   if((!!bed&&!bed.paused)&&musicActive())sound();
   raf=requestAnimationFrame(frame);
 }
 function toggle(value){
   paused=value;cancelAnimationFrame(raf);start=performance.now();
   $('#storyPause').textContent=paused?'Continuar':'Pausa';sound();
   if(!paused){if(elapsed>=duration&&index===total-1)jump(1);raf=requestAnimationFrame(frame)}
 }
 function jump(step){index=(index+step+total)%total;elapsed=0;draw()}
 function story(){
  open('c24Story','Wrapped',`<div class="storyDeck c24">
    <div class="storyBars">${'<i></i>'.repeat(total)}</div>
    <div class="storyMedia"><canvas id="story24" width="1080" height="1920" role="img" aria-label="Resumen de tus escuchas"></canvas>${button('prev','','','aria-label="Anterior"')}${button('next','','','aria-label="Siguiente"')}</div>
    <div class="storyControls"><small id="storyCounter"></small>${button('pause','','','id="storyPause"')}${button('music','','','id="storySound"')}${button('share','Compartir','cta')}</div>
    ${button('back','Volver a estadísticas','alt')}</div>`);
  index=elapsed=0;muted=false;draw();toggle(false)
 }
 document.addEventListener('visibilitychange',()=>{if(document.hidden&&$('#story24'))toggle(true)});
 const favorites=()=>android?shelves.stations||[]:Collection24.favorites();
 function valid(url){try{let u=new URL(url);return u.protocol==='https:'&&!u.username&&!u.password&&url.length<2048}catch{return false}}
 function radio(){
   if(!android&&window.Tuner)return navigate('stations24');
   request='';favMode=!!favorites().length;radioRows=[];radioQuery='';
   open('c24Radio','Emisoras en directo',`<div class="c24"><div id="onAir24"></div>
    <div class="entry"><input type="search" maxlength="120" id="radioQuery" placeholder="Buscar emisora por nombre" aria-label="Nombre de la emisora" enterkeyhint="search">${button('search','Buscar','cta')}</div>
    <div class="tabs24">${button('popular','España')}${button('saved','Favoritas')}${button('url','Añadir URL')}</div>
    <div id="radioRows"></div><p>Directorio de Radio Browser. La búsqueda se envía al directorio. La emisora recibe tu conexión al reproducirla.</p></div>`);
   $('#radioQuery').onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();search()}};
   update();
   if(favMode)list();else $('#radioRows').innerHTML='<p>Busca una emisora, elige España para explorar o añade un enlace HTTPS a la emisión.</p>';
 }
 function update(){
   if(!$('#onAir24'))return;
   const station=android?state.station:Collection24.isRadio();
   $('#onAir24').innerHTML=station?`<div class="entry"><b>${esc(station)}</b>${button('stop','Detener','alt')}</div>`:''
 }
 function list(){
  const saved=favorites();
  const output=favMode?saved:radioRows;
  $('#radioRows').innerHTML=output.map((r,i)=>{
    const liked=saved.some(x=>x.url===r.url);
    return `<div class="station24"><button data-ls="play" data-i="${i}"><span>▶</span><div><b>${esc(r.name)}</b><small>${esc(r.info||new URL(r.url).hostname)}</small></div></button>${button('fav',liked?'★':'☆','star',`data-i="${i}" aria-label="${liked?'Quitar de':'Añadir a'} favoritas" aria-pressed="${liked}"`)}</div>`
  }).join('')||`<p>${favMode?'Pulsa la estrella para guardar una emisora.':'Sin emisiones HTTPS disponibles para esa búsqueda.'}</p>`;
 }
 function search(){
   radioQuery=$('#radioQuery').value.trim();favMode=false;
   request='radio-'+Date.now();$('#radioRows').innerHTML='<p role="status">Buscando emisoras…</p>';
   const o={request,query:radioQuery};
   if(android)send('stationSearch',o);else Collection24.search(o)
 }
 function stations(response){
  if(showing!=='c24Radio'||!request||response.request!==request)return;
  request='';
  if(response.error){$('#radioRows').innerHTML='<p>'+esc(response.error)+'</p>';return}
  radioRows=(response.rows||[]).filter(r=>valid(r.url));list()
 }
 function saveStations(rows){
  if(android){shelves.stations=rows;send('shelves',{value:shelves,deletedPlaylist:-1})}
  else Collection24.save(rows);
 }
 function play(row){
   if(!row||!valid(row.url))return;
   if(android)send('stationPlay',row);else Collection24.play(row)
 }
 document.addEventListener('click',e=>{
   const el=e.target.closest('button[data-ls]');if(!el)return;
   e.stopPropagation();
   const i=el.dataset.i;
   switch(el.dataset.ls){
    case 'sync':syncPanel(data.sync||{});break;
    case 'connect':case 'runSync':case 'disconnect':case 'fromProfile':case 'fromFile':syncAction(el.dataset.ls);break;
    case 'section':show(i);break;
    case 'more':if(!request)show(section,pages+1);break;
    case 'erase':open('c24Stats','¿Borrar todo el historial?',`<div class="c24"><p>Se eliminarán las estadísticas y la copia local de este dispositivo. Se desconectará la sincronización. Las copias externas seguirán disponibles y pueden reponer las escuchas si vuelves a conectar la carpeta. Se conservarán la música, las listas y las favoritas.</p>${button('confirmErase','Borrar historial','cta')} ${button('back','Cancelar','alt')}</div>`);break;
    case 'confirmErase':show('recent',0,true);break;
    case 'wrapped':story();break;
    case 'prev':jump(-1);break;
    case 'next':jump(1);break;
    case 'back':stopStory();show(section);break;
    case 'pause':toggle(!paused);break;
    case 'music':muted=!muted;sound();break;
    case 'share':{
     toggle(true);
     const png=$('#story24').toDataURL('image/png').split(',')[1];
     if(android)send('shareStory',{png});else api.call('shareStory',{png}).catch(e=>toast(e.message));break;
    }
    case 'search':search();break;
    case 'popular':$('#radioQuery').value='';search();break;
    case 'saved':request='';favMode=true;list();break;
    case 'stop':if(android)send('stationStop');else Collection24.stop();break;
    case 'play':play((favMode?favorites():radioRows)[i]);break;
    case 'fav':{
     let saved=favorites(),item=(favMode?saved:radioRows)[i];
     saveStations(saved.some(s=>s.url===item.url)?saved.filter(s=>s.url!==item.url):[item,...saved]);list();break
    }
    case 'url':
     request='';$('#radioRows').innerHTML=`<label>Nombre<input maxlength="100" id="stationName"></label><label>URL directa de la emisión<input inputmode="url" type="url" maxlength="2047" placeholder="https://…" id="stationUrl"></label><p>Usa una emisión de audio, como MP3 o AAC. Evita las direcciones con claves personales.</p>${button('add','Guardar en favoritas','cta')}`;break;
    case 'add':{
     const url=$('#stationUrl').value.trim();
     if(!valid(url))return toast('Escribe una dirección HTTPS válida.');
     const name=$('#stationName').value.trim()||new URL(url).hostname;
     saveStations([{name,url},...favorites().filter(s=>s.url!==url)]);favMode=true;list();break
    }
   }
 },true);
 return {show,stats,close,radio,stations,update};
})();
