'use strict';
const p=player,stage=$('#stage'),modal=$('#modal'),o=()=>p.options;
let page='radio',key='',cfg={},models={},platform='',fullQueue=true,filtered=[],groupBy='all',source='all',currentList='',limit=100,drag=false,volume=.8,searchTimer,toastTimer,scanInfo=null;
const navHistory=[],forward=[],engines={system:'Voces del Mac',studio:'Estudio de voces',piper:'Piper',kokoro:'Kokoro 82M',google:'Gemini · Google Cloud',gemini:'Gemini · API',grok:'Grok · API',openai:'OpenAI Realtime',eleven:'ElevenLabs · Directo',magnific:'ElevenLabs · Magnific',remote:'Servidor de Ondia'};
const sources={demo:'De muestra',local:'Este Mac',remote:'Servidor de Ondia',subsonic:'Subsonic'};
const fold=t=>String(t||'').normalize('NFD').replace(/\p{Diacritic}/gu,'').toLowerCase();
const count=n=>n.toLocaleString('es-ES')+(n===1?' canción':' canciones');
const style=t=>o().overrides[t.id]||t.genre||'Sin género';
const info=(a,b)=>`<span class="info"><b>${esc(a)}</b><small>${esc(b)}</small></span>`;
const listBy=id=>p.lists.find(l=>l.id===id);
const favorite=id=>btn('like','heart',p.favs.includes(id)?'Quitar de favoritas':'Añadir a favoritas',p.favs.includes(id)?'favorite':'',id,20);
function toast(msg){
 const tip=$('#toast');tip.textContent=msg;tip.classList.add('show');clearTimeout(toastTimer);
 toastTimer=setTimeout(()=>tip.classList.remove('show'),String(msg).length>65?5000:2400);
}
window.toast=toast;
function navRow(id,icon,name,quantity){
 const sel=id===page||id==='library'&&['album','artist'].includes(page);
 return `<button ${act('nav',id)} title="${name}" aria-label="${name}" class="navlink ${sel?'active':''}" aria-current="${sel?'page':'false'}">${I(icon,19)}<span class="ell">${name}</span>${quantity?`<span class="counter">${quantity}</span>`:''}</button>`
}
function rail(){
 $('#links').innerHTML=`<div class="group">Emisora</div>${navRow('radio','radio','En el aire')}${navRow('stations24','audio-lines','Radio FM')}${navRow('library','library','Biblioteca')}${navRow('dj','mic','Mi DJ')}
 <div class="group">Tu música</div>${navRow('favs','heart','Favoritas',p.valid(p.favs).length)}${navRow('lyrics','captions','Letras')}${navRow('stats24','chart-no-axes-column','Estadísticas')}${navRow('sources','hard-drive','Fuentes')}`;
 $('#lists').innerHTML=`<button type="button" class="listShelf navlink ${page==='list'?'active':''}" aria-haspopup="dialog" aria-label="Mis listas">${I('list-music',19)}<span>Listas</span></button><div class="listIndex"><div class="group between">Mis listas${btn('create','plus','Nueva lista')}</div>`+(p.lists.map(l=>`<button class="navlink ${page==='list'&&key===l.id?'active':''}" title="${esc(l.name)}" ${act('list',l.id)}>${I('list-music')}<span class="ell">${esc(l.name)}</span></button>`).join('')||`<button class="navlink newlist" ${act('create')}>${I('list-plus')}Crear una lista</button>`)+'</div>';
 $('.listShelf').onclick=()=>popup('Mis listas',rowAction('writerList','mic','Pedir una lista al DJ')+p.lists.map(l=>rowAction('list','list-music',l.name,l.id)).join('')+rowAction('create','list-plus','Crear una lista'));
 $('#railbottom').innerHTML=navRow('settings','settings','Ajustes');
 $('#navbuttons').innerHTML=btn('undo','chevron-left','Volver')+btn('redo','chevron-right','Adelante');
 $('[data-act=undo]').disabled=!navHistory.length;$('[data-act=redo]').disabled=!forward.length;
 $('#find span').innerHTML=I('search',16);
 $('#utilities').innerHTML=`<span id="busy"></span>`+btn('timer','moon','Temporizador',p.timer||p.stopAfter?'active':'')+btn('mini','picture-in-picture-2','Minirreproductor  ⇧⌘M')+btn('queue','panel-right','Cola de reproducción',fullQueue?'selected':'');
 const panel=$('#utilities [data-act=queue]');
 panel.setAttribute('aria-expanded',String(fullQueue));
 panel.setAttribute('aria-controls','upcoming');
 busy()
}
function busy(){
 if(!$('#busy'))return;
 $('#busy').innerHTML=scanInfo?chip('cancelScan','loader-circle','Leyendo '+scanInfo.n+' · Cancelar','spin'):'';
}
function locationState(){
 return {page,key,offset:stage.scrollTop,settingsQuery,limit,groupBy,source,query:$('#query').value}
}
function navigate(id,k='',restore=null){
 if(id==='stats24')return Listening24.show();
 clearTimeout(searchTimer);
 if(id==='search'){$('#query').focus();$('#query').select();return}
 if(id==='home')id='radio';
 if(!restore&&(page!==id||key!==k)){navHistory.push(locationState());forward.length=0}
 if(restore)settingsQuery=restore.settingsQuery;
 else if(id==='settings'&&!k&&(page!=='settings'||!key))settingsQuery='';
 if(id!=='library'||k!=='search')$('#query').value='';
 if(id==='library'){
   groupBy=restore?.groupBy||'all';
   source=restore?.source||k||'all';
   if(!p.library.some(t=>t.src===source))source='all';
   if(restore)$('#query').value=restore.query;
   k='';
 }
 key=k;page=id;limit=restore?.limit||100;stage.scrollTop=0;dismiss();draw();
 if(restore)stage.scrollTop=restore.offset;
}
function jumpHistory(a,b){
 if(!a.length)return;
 b.push(locationState());
 const saved=a.pop();navigate(saved.page,saved.key,saved)
}
// El reproductor emite «queue» durante move(). La nueva fila se identifica
// por su posición, incluso si hay dos copias seguidas de la misma canción.
let queueMoveTarget=null;
function upcoming(){
 const root=$('#upcoming');
 if(!fullQueue){root.innerHTML='';updateBeatUI();return}
 const sc=root.querySelector('.qscroll'),y=sc?.scrollTop||0;
 const focused=document.activeElement,old=focused.closest('#upcoming [data-index]');
 const same=old&&+old.dataset.index>=p.index-51&&+old.dataset.index<=p.index+Math.max(70,limit)+1&&
  old.querySelector('[data-act=menu]')?.dataset.id===p.queue[+old.dataset.index];
 const target=queueMoveTarget??(same?+old.dataset.index:null);
 const open=sc?.querySelector('details')?.open||(target!=null&&target<p.index);
 const historyStart=Math.max(0,Math.min(p.index-50,target??p.index));
 const row=i=>{
  const t=p.tracks.get(p.queue[i]);if(!t)return '';
  const playing=i===p.index;
  const block=p.blocks.find(b=>b.start===i);
  return `${block?`<div class="group ell">${esc(block.label)} · ${block.count}</div>`:''}<div class="srow ${playing?'current':''}" data-index="${i}" ${act('jump',i)} draggable="true">
   <button type="button" class="queuePlay" aria-current="${playing}" aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown" aria-label="${esc(t.title+' · '+t.artist+', posición '+(i+1)+' de '+p.queue.length)}">
    <span class="trackNumber" aria-hidden="true">${two(i+1)}</span>${cover(t)}${info(t.title,t.artist)}
   </button>
   <span class="tail">${playing?`<span class="accent">${I(p.current?'audio-lines':'disc-3',18)}</span>`:fmt(t.duration)}</span>${btn('menu','ellipsis','Opciones de '+t.title,'',t.id)}</div>`
 };
 const before=p.index>0?`<details${open?' open':''}><summary>Ya han sonado · ${p.index}</summary>${Array.from({length:p.index-historyStart},(_,j)=>row(historyStart+j)).join('')}</details>`:'';
 const first=p.index+1,last=Math.min(p.queue.length,Math.max(first+Math.max(70,limit),(target??-1)+1));
 const minutes=Math.ceil(Math.max(0,p.queue.slice(p.index).reduce((n,id)=>n+(p.tracks.get(id)?.duration||0),0)-p.songMs)/60000);
 root.innerHTML=`<div class="qtop between"><div><h2>Cola</h2><small>${count(p.queue.length)} · ${minutes} min restantes</small></div>${btn('queueMenu','ellipsis','Opciones de la cola')}</div><div class="qscroll">${p.sessionMood?Scenes.journeyMap(p.index,p.queue.length,i=>act('jump',i)):''}${before}<div class="group">${p.isPlaying?'Ahora suena':'En pausa'}</div>${row(p.index)}<div class="group">A continuación</div>${p.queue.slice(first,last).map((_,k)=>row(k+first)).join('')||`<p class="endqueue">${p.repeat===1?'Volverá a sonar la primera canción.':'Fin de la cola.'}</p>`}${last<p.queue.length?chip('moreQ','plus','Ver más'):''}</div><div id="mixDock" class="row"><button ${act('beatSettings')} class="grow row" title="Configurar la mezcla al ritmo"><span class="meter">${I('audio-waveform',21)}</span><span class="info"><b>Mezcla al ritmo</b><small class="mixBrief"></small></span></button>${switcher('beatMix',o().beatMix,'Mezcla al ritmo')}</div>
 <div class="qfoot row">${chip('blocks','audio-lines','Tandas del DJ') }${btn('createQueue','list-plus','Guardar la cola como lista')}</div>`;
 const next=root.querySelector('.qscroll');
 next.scrollTop=y;
 if(target!=null){
  const row=next.querySelector('[data-index="'+target+'"]');
  const menu=queueMoveTarget==null&&focused.matches('[data-act=menu]');
  row?.querySelector(menu?'[data-act=menu]':'.queuePlay')?.focus({preventScroll:true});
  if(queueMoveTarget!=null)row?.scrollIntoView({block:'nearest',behavior:'instant'});
 }else if(focused.matches('summary')&&sc?.contains(focused))next.querySelector('summary')?.focus({preventScroll:true});
 updateBeatUI()
}
function transport(){
 if(drag)return;
 const t=p.track,playing=p.isPlaying;
 const title=p.castVoice?info('DJ · '+(o().station||'Ondia'),'Después · '+t.title):info(t.title,t.artist);
 $('#transport').innerHTML=`<div class="row dockArt" ${act('nav','radio')}>${cover(t)}${title}${favorite(t.id)}</div>
 <div class="transportKeys">${Dial.html()}
 <div class="dialKeys">${btn('shuffleQueue','shuffle','Orden aleatorio','mode '+(p.shuffle?'active':''),'',18)}${btn('back','skip-back','Anterior','','',19)}${btn('toggle',playing?'pause':'play',playing?'Pausar':'Reproducir','play','',22)}${btn('next','skip-forward',p.castVoice?'Saltar locución':'Siguiente','','',19)}${btn('repeatMode',p.repeat===2?'repeat-1':'repeat',['Repetición desactivada','Repetir cola','Repetir canción'][p.repeat],'mode '+(p.repeat?'active':''),'',18)}</div></div>
 <div class="row extra">${btn('lyrics','captions','Letra sincronizada',page==='lyrics'?'active':'','',20)}${btn('sound','sliders-horizontal','Ecualizador y sonido') }${btn('mute',!o().volume?'volume-x':o().volume<.45?'volume-1':'volume-2','Silenciar o activar sonido','','',19)}<input type="range" min="0" max="1" step=".01" id="volume" aria-label="Volumen" value="${o().volume}"></div>`;
 $('#transport [data-act=shuffleQueue]').setAttribute('aria-pressed',String(!!p.shuffle));
 paintRange($('#volume'));tick()
}
function tick(){
 if(page==='radio'&&o().skinId==='ipod')ClassicWheel.sync();
 if(ampRadio())window.Amp.sync();
 Scenes.time(p.ms,p.duration);
 if(o().skinId==='cinta')Air.time(p.ms);
 const seek=$('#transport #seek');
 if(seek&&!drag){
   const duration=Number.isFinite(p.duration)&&p.duration>0?Math.round(p.duration):0;
   seek.disabled=!duration;
   if(+seek.max!==(duration||1))seek.max=duration||1;
   seek.value=Math.min(duration,p.ms);
   const end=duration?fmt(duration):'–:––';
   const position=fmt(+seek.value);
   if($('#trackEnd').textContent!==end)$('#trackEnd').textContent=end;
   seek.setAttribute('aria-valuetext',duration?position+' de '+end:'Duración desconocida');Dial.draw()
 }
 if(page==='lyrics')Lyrics.tick(p.songMs);
 if($('#countdown')&&p.timer)$('#countdown').textContent=fmt(Math.max(0,p.timer-Date.now()))
}
function strip(){
 const el=$('#strip');if(!el)return;
 const line=p.castVoice?'Locución del DJ':p.voice?.overlap?'DJ sobre la intro':p.voice?'DJ al micrófono':o().enabled?'Mi DJ':'DJ en pausa';
 const freq=p.blocks.length?'Por tandas':o().mode==='random'?'Aleatorio':o().mode==='fixed'?('Cada '+count(o().interval)):'Automático';
 el.innerHTML=`<span class="tag">${I(p.voice?'audio-lines':'mic',18)}</span><button class="grow openStrip" title="Abrir Mi DJ" ${act('nav','dj')}>${info(line,p.voice?.script||(o().enabled?freq+' · '+({close:'Cercano',fun:'Con humor',night:'Nocturno',music:'Melómano'})[o().style]:'Solo música'))}</button>${p.voice?btn('silence','circle-stop','Saltar locución'):btn('speak','play','Habla ahora','','',15)}${switcher('enabled',o().enabled,'Activar DJ')}`;
}
function ampRadio(){return page==='radio'&&o().skinId==='winamp'&&!!window.Amp}
function radio(){
 if(o().skinId==='ipod')return ClassicWheel.html();
 if(ampRadio())return window.Amp.html();
 const t=p.track;
 return `<div class="hero">${o().skinId==='classic'?'':'<div class="wash">'+cover(t)+'</div>'}
 <div class="heroTop"><button class="editionSwitch" type="button" title="Personalizar Ondia" aria-label="Personalizar Ondia" data-act="setting" data-id="look">${Scenes.name(o().skinId)}${I('chevron-down',15)}</button><span class="eyebrow"><span class="dot"></span>${p.voice?'EN EL AIRE':p.current?'SONANDO AHORA':'EN PAUSA'}</span><span class="sessionMood" hidden></span><span class="ell">${esc(p.details(p.index)?.label||style(t))}</span></div>
 <div class="mainart" role="button" aria-label="Ver letra de ${esc(t.title)}" title="${o().skinId==='surco'?'Mantén pulsado para frenar · Gira para hacer scratch · Clic para ver la letra':'Ver letra · Doble clic en los lados para avanzar o retroceder'}" tabindex="0" ${act('artwork')}>${Ediciones24.art(t,o().skinId)??Air.art(t,o().skinId)}</div>
 ${Air.entry(t,o().skinId)}
 <div class="row htitle"><div class="grow"><h1 class="ell" title="${esc(t.title)}">${esc(t.title)}</h1>
 <div class="credits"><button class="artist ell" ${act('artist',t.artist)}>${esc(t.artist||'Artista desconocido')}</button>
 ${t.album?`<span aria-hidden="true">·</span><button class="albumLink ell" ${act('album',t.album)}>${esc(t.album)}</button>`:''}</div></div>
 ${favorite(t.id)}${btn('menu','ellipsis','Opciones de la canción','',t.id,23)}</div>
 <div class="heroActions actions">${chip('lyrics','captions','Letra')}${chip('beatSettings','audio-waveform','Mezcla al ritmo')}</div>
 <div class="djstrip row" id="strip"></div></div>`
}
const heading=(name,subtitle,actions='')=>`<div class="heading between"><div><h1>${esc(name)}</h1>${subtitle?`<p>${esc(subtitle)}</p>`:''}</div><div class="actions">${actions}</div></div>`;
const empty=(icon,title,sub,extra='')=>`<div class="empty">${I(icon,36)}<h2>${esc(title)}</h2><p>${esc(sub)}</p><div class="actions">${extra}</div></div>`;
function items(){
 let a=p.library;
 if(page==='favs')a=p.valid(p.favs).map(id=>p.tracks.get(id));
 if(page==='list')a=p.valid(listBy(key)?.ids).map(id=>p.tracks.get(id));
 if(page==='artist'||page==='album')a=a.filter(t=>t[page]===key).sort((a,b)=>a.trackNumber-b.trackNumber);
 if(page==='library'){
  if(source!=='all')a=a.filter(t=>t.src===source);
  const words=fold($('#query').value.trim()).split(/\s+/);
  if(words[0]?.startsWith('#'))a=a.filter(t=>WriterPanel.tags(t.id).some(tag=>fold(tag)===fold($('#query').value.trim().slice(1))));
  else if(words[0])a=a.filter(t=>{const s=fold([t.title,t.artist,t.album,style(t),...WriterPanel.tags(t.id)].join(' '));return words.every(w=>s.includes(w))});
 }
 return a
}
function catalogDuration(items){
 const total=items.reduce((n,t)=>n+Math.max(0,Number(t.duration)||0),0);
 if(!total)return '';
 const minutes=Math.floor(total/60000);
 if(minutes<60)return fmt(total);
 return Math.floor(minutes/60)+' h'+(minutes%60?' '+minutes%60+' min':'');
}
function library(){
 filtered=items();
 const isLib=page==='library',list=page==='list',has=!!filtered.length;
 const title=isLib?'Biblioteca':page==='favs'?'Favoritas':list?listBy(key)?.name||'Lista':key;
 const sourceOpts=['all',...new Set(p.library.map(t=>t.src))];
 const span=catalogDuration(filtered);
 const data=count(filtered.length)+(isLib&&p.library[0]?.src==='demo'?' de muestra':'')+(span?' · '+span:'');
 let html=heading(title,data, (has?btn('mixSelection','shuffle','Reproducir en orden aleatorio','ghost')+chip('playAll','play','Reproducir','primary'):'')+(isLib?btn('nav','hard-drive','Gestionar fuentes','ghost','sources')+btn('import','plus','Añadir música','ghost'):list?btn('listOptions','ellipsis','Editar lista','ghost'):''));
 if(isLib){
    html+=`<div class="between tabs"><div class="row">${Object.entries({all:'Canciones',album:'Álbumes',artist:'Artistas',genre:'Estilos',writerTag:'Etiquetas'}).map(([v,n])=>`<button class="tab ${groupBy===v?'active':''}" aria-pressed="${groupBy===v}" ${act('group',v)}>${n}</button>`).join('')}</div><select id="source" aria-label="Fuente">${sourceOpts.map(s=>`<option value="${s}" ${s===source?'selected':''}>${sources[s]||'Todo'}</option>`).join('')}</select></div>`;
 }
 if(!has)html+=empty(page==='favs'?'heart':'music-2',page==='favs'?'Tus favoritas aparecerán aquí':list?'Esta lista está vacía':'Sin resultados',page==='favs'?'Pulsa el corazón de una canción para guardarla.':list?'En el menú de una canción, elige «Añadir a lista».':'Prueba con otro título, artista o estilo.',chip('nav','library','Ir a la biblioteca','', 'library'));
 else if(isLib&&groupBy!=='all'){
    const groups=new Map();
    for(const t of filtered){
      const labels=groupBy==='writerTag'?WriterPanel.tags(t.id):[groupBy==='genre'?style(t):t[groupBy]];
      for(const text of labels){if(!groups.has(text))groups.set(text,[]);groups.get(text).push(t)}
    }
    if(!groups.size&&groupBy==='writerTag')html+=empty('list-music','Sin etiquetas','Abre el menú de una canción y elige «Etiquetas» para crear la primera.',chip('group','music-2','Ver canciones','','all'));
    html+=`<div class="albums">${[...groups].slice(0,limit).map(([name,songs])=>`<button class="album ${groupBy}" ${act(groupBy,name)}>${cover(songs[0])}${info(name||'Sin título',groupBy==='album'?songs[0].artist:count(songs.length))}</button>`).join('')}</div>`;
    if(groups.size>limit)html+=chip('more','plus','Ver más')
 }else{
    html+=`<div class="tracklist">${filtered.slice(0,limit).map((t,i)=>`<div class="srow song ${t.id===p.track.id?'current':''}" ${act('playRow',i)} role="button" aria-current="${t.id===p.track.id}" aria-label="Reproducir ${esc(t.title)} · ${esc(t.artist)}" tabindex="0">${cover(t)}${info(t.title,t.artist)}<span class="albumTitle ell">${esc(t.album||style(t))}</span><small class="catalogDuration">${fmt(t.duration)}</small>${favorite(t.id)}${btn('menu','ellipsis','Opciones','',t.id)}</div>`).join('')}</div>`;
    if(filtered.length>limit)html+=chip('more','plus','Ver más')
 }
 return `<div class="page collection">${html}</div>`
}
function screenPage(keep=false){
 const y=keep?stage.scrollTop:0;
 stage.dataset.page=page;stage.classList.toggle('ed24',page==='radio'&&Ediciones24.has(o().skinId));
 if(!p.ready)return;
 Lyrics.unmount();
 if(!ampRadio())window.Amp?.leave?.();
 if(page==='radio'){stage.innerHTML=radio();strip();updateBeatUI();if(ampRadio())window.Amp.sync()}
 else if(page==='stations24')Tuner.mount(stage);
 else if(page==='lyrics'){
   stage.innerHTML='<div id="lyricView"></div>';Lyrics.mount($('#lyricView'),p.track);Lyrics.tick(p.songMs);
 }else if(['library','list','favs','album','artist'].includes(page))stage.innerHTML=library();
 else if(page==='dj')djPage();
 else if(page==='sources')sourcePage();
 else settingsPage();
 stage.scrollTop=y;$$('#stage input[type=range]').forEach(paintRange)
}
function draw(){
 if(!p.ready)return;
 skin(o());rail();screenPage();upcoming();transport()
}
function redraw(ev){
 if(ev==='tick'){tick();return}
 if((ev==='queue'||ev==='track')&&queueDrag)resetDrop();
 if(ev==='track'){Collection24.advance();drag=false;}
 if(ev==='options')Collection24.volume();
 // El plato, la rueda y las portadas laterales tienen estructuras distintas.
 // Cambiar solo el tema en el árbol anterior deja fundas en el lugar del disco.
 if(ev==='options'&&page==='radio'&&Scenes.id(o().skinId)!==document.documentElement.dataset.skin){
   draw();return
 }
 if(ampRadio())window.Amp.sync();
 if(ev==='studio'){strip();studioStatus();updateMixUI();return}
 if(ev==='options'){skin(o());strip();updateBeatUI();StudioPanel.updateTrial();ElevenPanel.sync();return}
 if(ev==='track'||ev==='queue'||ev==='fav'||ev==='update'){
   updateMixUI();
   if(page==='radio'&&ev==='track'&&!ampRadio())screenPage();
   else if(page==='radio'){
     const e=$('.heroTop .eyebrow');if(e)e.innerHTML='<span class="dot"></span>'+(p.voice?'EN EL AIRE':p.current?'SONANDO AHORA':'EN PAUSA');
     if($('.heroTop .ell'))$('.heroTop .ell').textContent=p.details(p.index)?.label||style(p.track);
     if(ev==='queue'||ev==='update')Air.refresh();
     if($('.htitle [data-act="like"]'))$('.htitle [data-act="like"]').outerHTML=favorite(p.track.id);strip()
   }else if(page==='lyrics'&&ev==='track')screenPage();
   else if(page==='dj')studioStatus();
   else if(['favs','library','album','artist','list'].includes(page)&&ev!=='update')screenPage(true);
   if(ev==='fav'||ev==='track')rail();transport();upcoming();
 }
}
function popup(title,body,wide=false){
 modal.className=wide?'big':'';modal.innerHTML=`<div class="between title"><h2 class="ell">${esc(title)}</h2>${btn('close','x','Cerrar')}</div><div class="modalBody">${body}</div>`;
 if(!modal.open)modal.showModal();modal.scrollTop=0;$$('dialog input[type=range]').forEach(paintRange)
}
function dismiss(){window.WriterPanel?.cancel();modal.close();modal.replaceChildren()}
modal.addEventListener('cancel',dismiss);
modal.addEventListener('click',e=>{if(e.target===modal){const b=modal.getBoundingClientRect();if(e.clientX<b.left||e.clientX>b.right||e.clientY<b.top||e.clientY>b.bottom)dismiss()}});
const rowAction=(action,icon,label,id='',cls='',slot=null)=>`<button class="menurow ${cls}" ${act(action,id)}${slot==null?'':' data-slot="'+esc(slot)+'"'}>${I(icon,17)}${esc(label)}</button>`;
function songMenu(id,pos,amp=false){
 const t=p.tracks.get(id);if(!t)return;
 const bpm=p.tempoFor?.(t)||0;
 const reorder=pos!=null&&p.queue[+pos]===id?
  (+pos>0?rowAction('queueUp','arrow-up','Subir en la cola',id,amp?'ampOrigin':'',pos):'')+
  (+pos+1<p.queue.length?rowAction('queueDown','arrow-down','Bajar en la cola',id,amp?'ampOrigin':'',pos):''):'';
 popup('Canción',`<div class="row modalSong">${cover(t)}${info(t.title,t.artist)}</div><p class="meta">${esc([t.album,style(t),t.year>0?t.year:'',bpm>0?bpm+' BPM':'',sources[t.src]].filter(Boolean).join(' · '))}</p>`+
 reorder+
 rowAction('writerTags','list-music','Etiquetas'+(WriterPanel.tags(id).length?' · '+WriterPanel.tags(id).join(', '):''),id)+
 rowAction('measureTempo','audio-waveform','Medir BPM',id,'',pos)+
 rowAction('like','heart',p.favs.includes(id)?'Quitar de favoritas':'Añadir a favoritas',id)+rowAction('addNext','list-start','Reproducir a continuación',id)+rowAction('addLast','list-end','Añadir al final de la cola',id)+rowAction('toList','list-plus','Añadir a lista',id)+rowAction('genreEdit','sliders-horizontal','Corregir estilo',id)+rowAction('artist','user-round','Ver artista',t.artist)+(t.album?rowAction('album','disc-3','Ver álbum',t.album):'')+
 (pos!==undefined&&Number(pos)!==p.index?rowAction('dequeue','list-x','Quitar de la cola',pos):'')+
 (page==='list'?rowAction('delSong','minus','Quitar de esta lista',id):'')+
 (t.src==='local'?rowAction('forget','trash-2','Quitar de la biblioteca',id,'danger'):''))
}
function newList(ids=[],editing=null){
 currentList=ids;
 popup(editing?'Editar lista':'Nueva lista',`<form id="newlist" data-edit="${esc(editing?.id||'')}"><label>Nombre<input name="name" value="${esc(editing?.name)}" maxlength="80" required placeholder="Mis imprescindibles"></label><button class="chip primary" type="submit">Guardar lista</button></form>`);$('dialog input').focus()
}
function confirmDo(title,detail,cmd,id='',button='Quitar'){
 popup(title,`<p>${esc(detail)}</p><div class="actions end">${chip('close','','Cancelar')}${chip(cmd,'check',button,'primary',id)}</div>`)
}

