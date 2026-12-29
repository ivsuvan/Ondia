'use strict';
window.Listening24=(function(){
 const android=!!document.getElementById('sheet');
 let showing='',request='',section='recent',pages=0,data,rows=[];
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
   section=mode;
   if(!page){rows=[];open('c24Stats','Estadísticas','<p role="status">Leyendo el historial…</p>')}
   request=crypto.randomUUID?.()||String(Math.random());
   const payload={mode,page,request,clear};
   if(android)send('listeningStats',payload);else Collection24.query(payload);
 }
 function stats(result){
   if(showing!=='c24Stats'||result.request!==request)return;
   request='';
   if(result.error)return open('c24Stats','Estadísticas',`<p>${esc(result.error)}</p>`);
   if(!result.page)data=result;
   const t=data.totals;
   if(!t?.n)return open('c24Stats','Estadísticas',`<div class="c24"><h3>Tu primera escucha</h3><p>Al escuchar música de tu biblioteca verás aquí tus estadísticas y podrás crear tu Wrapped. Tu historial se guarda en este dispositivo y se conserva al actualizar Ondia.</p></div>`);
   rows.push(...result.rows);pages=result.page;
   const best=data.id[0];
   const nav=[['recent','Historial'],['id','Temas'],['artist','Artistas'],['genre','Géneros']];
   open('c24Stats','Estadísticas',`<div class="c24 log24">
    <div class="sum24"><div><small>Desde el ${esc(date(t.first,true))}</small><strong>${clock(t.ms)}</strong></div>${button('wrapped','Wrapped','cta')}</div>
    <div class="tally24">${[['Escuchas',t.n],['Temas',t.songs],['Artistas',t.artists],['Géneros',t.genres]].map(([k,n])=>`<div><b>${Number(n).toLocaleString('es-ES')}</b>${k}</div>`).join('')}</div>
    <div class="best24"><small>La más escuchada · ${times(best.n)}</small><b>${esc(best.title)}</b>${esc(best.artist)}</div>
    <div class="tabs24">${nav.map(([m,l])=>btn('section',l,m,m===section)).join('')}</div>
    ${rows.map((r,i)=>`<div class="listen24"><small>${section==='recent'?esc(date(r.at)):(i+1).toString().padStart(2,'0')}</small><div><b>${esc(r.title)}</b>${r.artist?'<small>'+esc(r.artist)+'</small>':''}</div><div>${section==='recent'?'':times(r.n)}<small>${clock(r.ms)}</small></div></div>`).join('')}
    ${result.more?button('more','Ver más','alt'):''}
    <p>Tu historial se conserva al actualizar Ondia. Cuenta desde el primer segundo de escucha y excluye las emisoras en directo.</p>
    ${button('erase','Borrar historial','alt')}</div>`,!!result.page);
 }
 let index=0,elapsed=0,start=0,raf=0,paused=false,muted=false;
 const duration=8000,total=5;
 let deck=false,clipRequest='',loading=false,watchdog=0,sequence=0,credit='';
 function cancelClip(){
   clipRequest='';loading=false;clearTimeout(watchdog);
 }
 function stopStory(){
   cancelAnimationFrame(raf);cancelClip();
   if(deck)send('storyAudio',{op:'close'});
   deck=false;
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
   canvas.setAttribute('aria-label',[
     'Tiempo de escucha, '+clock(t.ms),
     'Tu tema más escuchado, '+b.title+' de '+b.artist+', '+times(b.n),
     'Tu artista más escuchado, '+artist.title+', '+times(artist.n),
     'Tu género más escuchado, '+genre.title+', '+times(genre.n),
     'Tus favoritos, '+data.id.map(row=>row.title+' de '+row.artist).join(', ')
   ][index]);
 }
 function trackLine(message){
   const el=$('#storyTrack');
   el.textContent=message;
   el.title=message;
 }
 function audio(reply){
   if(!deck||!clipRequest||reply.request!==clipRequest)return;
   clearTimeout(watchdog);
   if(loading)start=performance.now();
   loading=false;
   if(reply.status==='interrupted'){
     toggle(true);trackLine('Historia en pausa');return;
   }
   if(reply.status==='busy'){
     muted=true;sound();trackLine('Sigue sonando tu sesión');return;
   }
   if(reply.status==='playing'){
     const row=lookup.get(reply.id);
     credit=row?[row.title,row.artist].filter(Boolean).join(' · '):'Música de tu biblioteca';
     trackLine(credit);
   }else if(reply.status==='missing'){
     credit='';trackLine('Fragmento no disponible');
   }
 }
 function sound(){
   if(!deck)return;
   cancelClip();
   const btn=$('#storySound');
   btn.textContent=muted?'Activar sonido':'Silenciar';
   btn.setAttribute('aria-pressed',String(muted));
   if(paused||muted){
     send('storyAudio',{op:'pause'});
     trackLine(muted?'Sin sonido':credit||'Historia en pausa');
     return;
   }
   const ids=data.clips?.[index]||[];
   const request=clipRequest='story-'+(++sequence);
   loading=true;
   trackLine('Cargando fragmento…');
   // Un puente desconectado no debe dejar la historia esperando indefinidamente.
   watchdog=setTimeout(()=>{
     if(clipRequest!==request||!loading)return;
     cancelClip();send('storyAudio',{op:'pause'});
     trackLine('Fragmento no disponible');start=performance.now();
   },5000);
   send('storyAudio',{op:'play',request,part:index,ids,elapsed:Math.floor(elapsed),duration});
 }
 function frame(){
   if(!deck||paused)return;
   if(!$('#story24')){stopStory();return}
   const now=performance.now();
   if(!loading)elapsed+=Math.min(now-start,250);
   start=now;
   const b=$$('.storyBars i')[index];b.style.setProperty('--played',Math.min(100,elapsed/duration*100)+'%');
   if(elapsed>=duration){
     if(index===total-1){toggle(true);return}
     jump(1);
   }
   raf=requestAnimationFrame(frame);
 }
 function controls(){
   const pause=$('#storyPause');
   const label=paused?(elapsed>=duration?'Repetir':'Continuar'):'Pausa';
   pause.setAttribute('aria-label',label);
   pause.innerHTML=I(paused?'play':'pause',paused)+'<span>'+label+'</span>';
 }
 function toggle(value){
   paused=value;cancelAnimationFrame(raf);start=performance.now();
   if(!paused&&elapsed>=duration)jump(1);
   else{controls();sound()}
   if(!paused)raf=requestAnimationFrame(frame);
 }
 function jump(step){
   index=(index+step+total)%total;elapsed=0;credit='';
   draw();controls();sound();start=performance.now()
 }
 function story(){
  open('c24Story','Wrapped',`<div class="storyDeck c24">
    <div class="storyBars">${'<i></i>'.repeat(total)}</div>
    <div class="storyMedia"><canvas id="story24" width="1080" height="1920" role="img" aria-label="Resumen de tus escuchas"></canvas>${button('prev','','','aria-label="Anterior"')}${button('next','','','aria-label="Siguiente"')}</div>
    <div class="storyCredit">${I('lyrics')}<span id="storyTrack" role="status" dir="auto"></span><small id="storyCounter"></small></div>
    <div class="storyControls">${button('pause','','','id="storyPause"')}${button('music','','','id="storySound"')}${button('share','Compartir','cta')}</div>
    ${button('back','Volver a estadísticas','alt')}</div>`);
  deck=true;index=elapsed=0;muted=false;credit='';draw();toggle(false)
 }
 document.addEventListener('visibilitychange',()=>{if(document.hidden&&deck&&!paused)toggle(true)});
 // La radio mantiene su propia búsqueda aunque se abra el historial o el reproductor.
 const favorites=()=>Array.isArray(shelves.stations)?shelves.stations:[];
 // La lista de recientes va por fecha. El dial sigue en orden alfabético
 // con una memoria por URL, incluso si también está en favoritas.
 let recentStations=[],gesture=null;
 const alphabet=new Intl.Collator('es',{numeric:true,sensitivity:'base'});
 const channel=n=>String(n+1).padStart(2,'0');
 function distinct(rows){
  const keep=new Map();
  for(const row of rows)if(row&&row.name&&valid(row.url)&&!keep.has(row.url))keep.set(row.url,row);
  return [...keep.values()]
 }
 function live(){return {name:state.station,url:state.stationUrl,info:state.stationInfo}}
 function dial(){
  const rows=distinct([...favorites(),...recentStations,live()]);
  rows.sort((a,b)=>alphabet.compare(a.name,b.name)||(a.url<b.url?-1:a.url>b.url?1:0));
  return rows
 }
 function history(rows){
  recentStations=distinct(Array.isArray(rows)?rows:[]).slice(0,24);
  if($('#radioRows'))list();
  if($('.odLive')&&!tuning())render();
 }
 function tuning(){return !!gesture?.rail.isConnected}
 function dialMarks(rows,index){
  const start=Math.max(0,Math.min(rows.length-5,index-2));
  return rows.slice(start,start+5).map((row,idx)=>{
   let svg='';
   for(let j=-4;j<=4;j++){
    const major=j===0,h=major?28:Math.abs(j)===2?14:9,t=major?2:1;
    svg+='<rect x="'+(35+j*7.7-t/2)+'" y="'+(42-h)+'" width="'+t+'" height="'+h+'" rx=".6" opacity="'+(major?1:.49)+'" fill="currentColor"/>';
   }
   const i=start+idx;
   return `<span data-slot="${i}" class="${i===index?'lit':''}"><svg viewBox="0 0 70 42">${svg}<path class="odPin" stroke="currentColor" stroke-width="4" d="M35 42V4"/><circle class="odPin" cx="35" cy="4" r="3.5" fill="currentColor"/></svg>${channel(i)}</span>`
  }).join('')
 }
 function receiver(){
  gesture=null;
  const rows=dial(),index=rows.findIndex(s=>s.url===state.stationUrl);
  const title=state.loading?'Conectando…':state.playing?'En directo':'En pausa';
  const single=rows.length<2||index<0,marked=favorites().some(s=>s.url===state.stationUrl);
  const info=state.stationInfo||(index>=0?summary(rows[index]):'');
  return `<section class="odLive stationPage24">
   <div class="odTop"><button data-a="look" aria-label="Personalizar Ondia">${I('autoTheme')}</button><b>Radio FM</b><button data-a="c24Stop" aria-label="Volver a mi música">${I('x')}</button></div>
   <div class="odSpeaker">
    <strong class="odStatus" data-playing="${!!state.playing}">${title}</strong>
    <div class="odPanel" data-digits="${String(rows.length).length}"><div><small>Canal</small><b class="odChannel">${index<0?'—':channel(index)}</b></div>${Dial.grille()}</div>
    <div class="odIdentity"><h1>${esc(state.station)}</h1><p>${esc(info)}</p></div>
   </div>
   <div class="odTuner"><div><b>Mi dial</b><span class="odCount">${index+1} / ${rows.length}</span></div>
   ${single?'<p>Escucha otra emisora o guárdala en favoritas para cambiar de canal aquí.</p>':
    `<div class="odStations" tabindex="0" role="slider" aria-label="Sintonizar emisora" aria-valuemin="1" aria-valuemax="${rows.length}" aria-valuenow="${index+1}" aria-valuetext="${esc(state.station)}">${dialMarks(rows,index)}</div>`}
   </div>
   <div class="odTransport" role="group" aria-label="Controles de radio">
    <button data-ls="storeStation" aria-label="${marked?'Quitar de':'Añadir a'} favoritas" aria-pressed="${marked}" ${index<0?'disabled':''}>${I('star',marked)}</button>
    <button data-ls="previousStation" aria-label="Emisora anterior" ${index<=0?'disabled':''}>${I('prev',true)}</button>
    <button data-a="toggle" class="odPrimary" aria-label="${state.playing?'Pausar':'Sintonizar'}">${I(playIcon(),true)}</button>
    <button data-ls="nextStation" aria-label="Emisora siguiente" ${single||index>=rows.length-1?'disabled':''}>${I('next',true)}</button>
    <button data-a="timer" aria-label="Temporizador" aria-pressed="${!!state.sleep}">${I('moon')}</button>
   </div>
   <button class="odBrowse" data-a="c24Radio">${I('search')}Cambiar de emisora</button>
  </section>`
 }
 function jumpStation(delta){
  const rows=dial(),index=rows.findIndex(s=>s.url===state.stationUrl);
  if(index>=0&&rows[index+delta])play(rows[index+delta])
 }
 function preview(e){
  if(!tuning()||e.pointerId!==gesture.pointer)return;
  const {rail,rows}=gesture;
  const area=rail.getBoundingClientRect(),steps=rail.children;
  const slot=Math.max(0,Math.min(steps.length-1,Math.floor((e.clientX-area.left)*steps.length/area.width)));
  const index=Number(steps[slot].dataset.slot),row=rows[index];
  if(!row||index===gesture.selected)return;
  gesture.selected=index;
  for(const tick of steps)tick.classList.toggle('lit',tick===steps[slot]);
  rail.setAttribute('aria-valuenow',index+1);
  rail.setAttribute('aria-valuetext',row.name);
  $('.odCount').textContent=(index+1)+' / '+rows.length;
  $('.odChannel').textContent=channel(index);
  $('.odIdentity h1').textContent=row.name;
  $('.odIdentity p').textContent=summary(row);
  $('.odStatus').textContent='Suelta para sintonizar'
 }
 function finishTune(e){
  if(!gesture||(e.pointerId!=null&&gesture.pointer!==e.pointerId))return;
  if(e.type==='pointerup')preview(e);
  const {rows,rail,selected}=gesture;
  gesture=null;
  if(!rail.isConnected)return;
  render();
  if(e.type==='pointerup'&&rows[selected]&&rows[selected].url!==state.stationUrl)play(rows[selected])
 }
 document.addEventListener('pointerdown',e=>{
  const rail=e.target.closest('.odStations');
  if(!rail||!e.isPrimary||e.button!==0)return;
  gesture={rail,pointer:e.pointerId,rows:dial(),selected:-1};
  rail.setPointerCapture(e.pointerId);preview(e)
 });
 document.addEventListener('pointermove',preview);
 for(const type of ['pointerup','pointercancel','lostpointercapture'])document.addEventListener(type,finishTune);
 window.addEventListener('blur',finishTune);
 document.addEventListener('keydown',e=>{
  if(!e.target.matches('.odStations')||tuning())return;
  const n=Number(e.target.getAttribute('aria-valuenow'));
  const step={ArrowLeft:-1,ArrowRight:1,ArrowUp:1,ArrowDown:-1,Home:1-n,End:dial().length-n}[e.key];
  if(step!==undefined){e.preventDefault();if(step)jumpStation(step)}
 });
 const genres=[
  ['80s','Años 80'],['90s','Años 90'],['00s','Años 2000'],['ambient','Ambient'],['alternative','Alternativa'],
  ['blues','Blues'],['bolero','Bolero'],['chillout','Chillout'],['classical','Clásica'],['country','Country'],
  ['cumbia','Cumbia'],['dance','Dance'],['sports','Deportes'],['disco','Disco'],['electronic','Electrónica'],
  ['flamenco','Flamenco'],['folk','Folk'],['funk','Funk'],['metal','Heavy metal'],['hip hop','Hip hop'],
  ['house','House'],['indie','Indie'],['jazz','Jazz'],['k-pop','K-pop'],['latin','Latina'],['lounge','Lounge'],
  ['merengue','Merengue'],['news','Noticias'],['oldies','Oldies'],['pop','Pop'],['punk','Punk'],['r&b','R&B'],
  ['rap','Rap'],['reggae','Reggae'],['reggaeton','Reguetón'],['rock','Rock'],['classic rock','Rock clásico'],
  ['salsa','Salsa'],['soul','Soul'],['techno','Techno'],['talk','Tertulias'],['top 40','Top 40'],['trance','Trance']
 ];
 const labels=new Map(genres);
 const filters={history:{country:'',genre:'',query:''},directory:{country:'ES',genre:'',query:''},saved:{country:'',genre:'',query:''}};
 let names={ES:'España'},countryList=[],loadedNames=false,mode='directory',serial=0;
 let directory=[],visible=[],pending=null,next=0,error='',loaded=false,addName='',addURL='',submitted='';
 function valid(url){try{const u=new URL(url);return u.protocol==='https:'&&!u.username&&!u.password&&url.length<2048}catch{return false}}
 function options(rows,selected,all){
  return '<option value="">'+all+'</option>'+rows.map(([key,label])=>
   `<option value="${esc(key)}"${selected===key?' selected':''}>${esc(label)}</option>`).join('')
 }
 function countryOptions(){return options(countryList.length?countryList:Object.entries(names),filters[mode].country,'Todos')}
 function countries(data){
  names={...names,...data};
  const collator=new Intl.Collator('es',{sensitivity:'base'});
  countryList=Object.entries(names).sort((a,b)=>collator.compare(a[1],b[1]));
  if($('#fmCountry')){$('#fmCountry').innerHTML=countryOptions();list()}
 }
 function fmPage(){
  const head=`<div class="fmHead"><h1>Radio FM</h1><p class="fmNotice">${I('wifi')}<span>Las emisoras solo funcionan con conexión a internet.</span></p></div>`;
  if(journey.active())return `<div class="page c24 fmPage">${head}<p>Sal de la sesión sin conexión para escuchar la radio.</p>${flat('tripStop','stop','Salir de la sesión')}</div>`;
  const tabs=[['directory','Explorar'],['saved','Favoritas'],['history','Recientes'],['url','+ URL']].map(([key,title])=>
    button(key,title,'',`aria-pressed="${mode===key}"`)).join('');
  const f=filters[mode];
  const body=mode==='url'?`<div class="fmAdd">
    <label>Nombre<input maxlength="100" id="stationName" value="${esc(addName)}" placeholder="Mi emisora"></label>
    <label>URL directa de la emisión<input inputmode="url" type="url" maxlength="2047" placeholder="https://…" id="stationUrl" value="${esc(addURL)}"></label>
    <p>Usa un enlace HTTPS al audio, por ejemplo MP3 o AAC. Evita las direcciones con claves personales.</p>
    ${button('add','Guardar en favoritas','cta')}</div>`:
   `<div class="fmDeck"><div class="fmControls">
     <div class="entry"><input type="search" maxlength="120" id="radioQuery" placeholder="Buscar emisora" aria-label="Nombre de la emisora" enterkeyhint="search" value="${esc(f.query)}">${button('search','Buscar','cta')}</div>
     <div class="fmFilters" ${mode==='history'?'hidden':''}>
      <label><span>País</span><select id="fmCountry">${countryOptions()}</select></label>
      <label><span>Género</span><select id="fmGenre">${options(genres,f.genre,'Todos')}</select></label>
     </div>
     ${button('clearFM','Limpiar filtros','fmClear')}
    </div><div class="fmResults"><div id="radioRows"></div>
    ${mode==='directory'?'<p class="fmCredit">Directorio de Radio Browser. Al buscar se envían el nombre y los filtros. Al escuchar te conectas a la emisora.</p>':''}</div></div>`;
  return `<div class="page c24 fmPage">${head}<div class="tabs24 fmTabs" role="group" aria-label="Emisoras">${tabs}</div>${body}</div>`
 }
 function mountFM(){
  if(journey.active())return;
  if(mode==='url'){
   $('#stationName').oninput=e=>addName=e.target.value;
   $('#stationUrl').oninput=e=>addURL=e.target.value;
   return;
  }
  if(!loadedNames){loadedNames=true;send('stationCountries')}
  const q=$('#radioQuery'),f=filters[mode];
  q.onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();q.blur();search()}};
  q.oninput=()=>{f.query=q.value;clearState();if(mode!=='directory')list();else if(!q.value)search()};
  $('#fmCountry').onchange=e=>{f.country=e.target.value;search()};
  $('#fmGenre').onchange=e=>{f.genre=e.target.value;search()};
  if(mode==='directory'&&!loaded&&!pending&&!error)search();else list()
 }
 function clearState(){
  const f=filters[mode];
  $('.fmClear').hidden=!(f.country||f.genre||f.query);
 }
 function selectMode(id){
  mode=id;render(true)
 }
 function clearFilters(){
  filters[mode]={country:'',genre:'',query:''};
  if(mode==='directory'){loaded=false;pending=null;error=''}
  render(true);
 }
 function summary(r){
  const cc=names[r.country]||r.country;
  const tags=String(r.tags||'').split(',').map(t=>t.trim().toLowerCase()).filter(Boolean);
  const genre=filters[mode]?.genre;
  const tag=genre&&tags.some(t=>t.includes(genre))?genre:tags[0];
  const fmt=[r.codec,r.bitrate>0?r.bitrate+' kb/s':''].filter(Boolean).join(' ');
  return [cc,labels.get(tag)||tag,fmt].filter(Boolean).join(' · ')||r.info||new URL(r.url).hostname
 }
 function update(){
  const root=$('#radioRows');
  if(!root)return;
  const key=JSON.stringify([state.stationUrl,state.station,!!state.playing]);
  if(root.dataset.tuned===key)return;
  root.dataset.tuned=key;
  for(const row of root.querySelectorAll('.station24')){
   const el=row.querySelector('[data-ls=play]'),item=visible[Number(el.dataset.i)];
   const tuned=state.stationUrl?item.url===state.stationUrl:state.station===item.name;
   const action=tuned&&state.playing?'Pausar':'Escuchar';
   if(row.classList.contains('isTuned')===tuned&&el.dataset.action===action)continue;
   row.classList.toggle('isTuned',tuned);
   el.dataset.action=action;
   el.setAttribute('aria-label',action+' '+item.name);
   el.querySelector('.fmPlay').innerHTML=I(tuned&&state.playing?'pause':'play',true)
  }
 }
 function list(){
  const root=$('#radioRows');if(!root)return;
  clearState();
  const saved=distinct(favorites());
  const liked=new Set(saved.map(s=>s.url)),f=filters[mode];
  const numbers=new Map(dial().map((row,i)=>[row.url,channel(i)]));
  visible=mode!=='directory'?(mode==='saved'?saved:recentStations).filter(r=>(!f.country||r.country===f.country)&&(!f.genre||fold(r.tags||'').includes(fold(f.genre)))&&fold(r.name).includes(fold(f.query.trim()))):directory;
  const rows=visible.map((r,i)=>{
   const marked=liked.has(r.url),memory=numbers.get(r.url);
   return `<div class="station24"><button data-ls="play" data-i="${i}"><span class="fmPlay" aria-hidden="true"></span><div><b>${esc(r.name)}</b><small>${memory?'Canal '+memory+' · ':''}${esc(summary(r))}</small></div></button>
    <button class="star" data-ls="fav" data-i="${i}" aria-label="${marked?'Quitar de':'Añadir a'} favoritas · ${esc(r.name)}" aria-pressed="${marked}">${I('star',marked)}</button>
    ${mode==='history'?`<button data-ls="forget" data-i="${i}" aria-label="Quitar de recientes · ${esc(r.name)}">${I('x')}</button>`:''}</div>`
  }).join('');
  let status='';
  if(mode==='directory'){
   if(pending)status='<p role="status">Buscando emisoras…</p>';
   else if(error)status='<p role="alert">'+esc(error)+'</p>'+button('retryFM','Reintentar','alt');
   else if(next)status=button('moreFM','Ver más emisoras','alt');
  }
  if(!rows&&!status)status='<p role="status">'+(mode==='history'&&!recentStations.length?'Las emisoras que escuches aparecerán aquí.':mode==='saved'&&!saved.length?'Pulsa la estrella de una emisora para guardarla aquí.':'Sin emisoras con estos filtros. Prueba otro país o género.')+'</p>';
  root.innerHTML=rows+status;delete root.dataset.tuned;update()
 }
 function search(offset=0){
  if(mode!=='directory'){list();return}
  const f=filters.directory;
  if(f.query.trim()!==submitted)offset=0;
  if(!offset){directory=[];next=0;submitted=f.query.trim()}
  error='';pending={request:'fm-'+Date.now()+'-'+(++serial),query:f.query.trim(),country:f.country,genre:f.genre,offset};
  list();send('stationSearch',pending)
 }
 function stations(response){
  if(!pending||response.request!==pending.request)return;
  const offset=pending.offset;
  pending=null;loaded=true;error=response.error||'';
  if(!error){
   const seen=new Set(directory.map(r=>r.url));
   for(const r of response.rows||[]){
    if(!r||!r.name||!valid(r.url)||seen.has(r.url))continue;
    seen.add(r.url);directory.push(r)
   }
   next=response.next>0?offset+response.next:0
  }
  if(mode==='directory')list()
 }
 function saveStations(rows){
  shelves.stations=rows;send('shelves',{value:shelves,deletedPlaylist:-1})
 }
 function play(row){
  if(!row||!valid(row.url))return;
  if(state.stationUrl===row.url)return send('toggle');
  send('stationPlay',{name:row.name,url:row.url,info:summary(row)})
 }
 document.addEventListener('click',e=>{
   const el=e.target.closest('button[data-ls]');if(!el)return;
   e.stopPropagation();
   const i=el.dataset.i;
   switch(el.dataset.ls){
    case 'section':show(i);break;
    case 'more':if(!request)show(section,pages+1);break;
    case 'erase':open('c24Stats','¿Borrar todo el historial?',`<div class="c24"><p>Se eliminarán las estadísticas de este dispositivo. Se conservarán la música, las listas y las favoritas.</p>${button('confirmErase','Borrar historial','cta')} ${button('back','Cancelar','alt')}</div>`);break;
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
    case 'directory':case 'history':case 'saved':case 'url':selectMode(el.dataset.ls);break;
    case 'clearFM':clearFilters();break;
    case 'retryFM':case 'moreFM':if(!pending)search(next);break;
    case 'play':play(visible[i]);break;
    case 'previousStation':jumpStation(-1);break;
    case 'nextStation':jumpStation(1);break;
    case 'forget':if(visible[i])send('stationForget',{url:visible[i].url});break;
    case 'storeStation':{
     const item=live(),saved=favorites();
     if(!valid(item.url))break;
     saveStations(saved.some(s=>s.url===item.url)?saved.filter(s=>s.url!==item.url):[item,...saved]);
     render();break
    }
    case 'fav':{
     const saved=favorites(),item=visible[i];
     if(!item)break;
     saveStations(saved.some(s=>s.url===item.url)?saved.filter(s=>s.url!==item.url):[item,...saved]);list();break
    }
    case 'add':{
     const url=$('#stationUrl').value.trim();
     if(!valid(url))return toast('Escribe una dirección HTTPS válida.');
     const name=$('#stationName').value.trim()||new URL(url).hostname;
     const saved=favorites(),old=saved.find(r=>r.url===url);
     saveStations([{...old,name,url},...saved.filter(s=>s.url!==url)]);
     addName=addURL='';mode='saved';clearFilters();break
    }
   }
 },true);
 return {show,stats,audio,close,fmPage,mountFM,countries,stations,update,receiver,history,tuning};
})();
