'use strict';
function useEngine(engine){
 let voice=({google:o().geminiVoice||'Kore',gemini:o().geminiVoice||'Kore',grok:o().grokVoice||'eve',openai:o().openaiVoice||'marin',remote:'marin',piper:'1',kokoro:'alex',magnific:'KHCvMklQZZo0O30ERnVn'})[engine]||'';
 if(engine==='studio')voice=StudioPanel.savedVoice(o().studioMode);
 if(engine==='eleven')voice=o().elevenVoice||'';
 p.update({engine,voice,writer:engine!=='remote'&&o().writerProvider!=='local'});
 if(page==='dj'&&key==='voice')screenPage(true);else navigate('dj','voice')
}
const scanAudio=()=>o().autoAnalyse||o().levelMusic||o().talkIntro;
function applied(k,v){
 if(k==='engine'){useEngine(v);return}
 if(k==='studioMode'){StudioPanel.mode(v);return}
 if(k==='voice'&&o().engine==='studio'){StudioPanel.choose(v);return}
 if(k==='voice'&&o().engine==='eleven'){ElevenPanel.choose(v);return}
 const a={[k]:v};
 if(k==='voice'&&['google','gemini','openai','grok'].includes(o().engine))a[(o().engine==='google'?'gemini':o().engine)+'Voice']=v;
 if(k==='skinId'&&o().accent==='coral'&&o().skinId==='classic')a.accent='auto';
 if(k==='skinId'&&v==='classic'&&o().accent==='auto')a.accent='coral';
 if(k==='writerProvider'){a.writer=v!=='local';if(v!=='openai')a.research=false}
 if(k==='mode')a.interval=v==='fixed'?(o().interval||3):0;
 if(k==='min'&&o().max<v)a.max=v;
 if(k==='tray')api.call('trayVisible',{visible:v});
 p.update(a);
 if(typeof v==='boolean')for(const el of $$('button[data-id="'+k+'"][role=switch]'))el.setAttribute('aria-checked',String(v));
 if(['autoAnalyse','levelMusic','talkIntro'].includes(k)){
   if(scanAudio())Analyze.run();else Analyze.cancel();
   updateMixUI()
 }
 if(['beatMix','mixLimit','mixSeconds','wideMix','djShuffle','streamCache'].includes(k))updateBeatUI();
 if(k==='blockMode'||k==='blockSize')preferred();
 else if(['mode','min','scriptVariety','writer','writerProvider','magModel','theme','accent','skinId','tray','autoAnalyse','research','enabled','resume'].includes(k)){
   if(page==='settings'||page==='dj')screenPage(true);else strip()
 }
}
function importPicker(){
 popup('Añadir música',rowAction('folder','folder-plus','Añadir carpeta')+rowAction('files','file-music','Elegir archivos')+rowAction('server','cloud','Conectar Subsonic','subsonic')+rowAction('server','server','Conectar servidor de Ondia','remote')+'<p>También puedes arrastrar archivos y carpetas desde Finder.</p>')
}
function timerDialog(){
 popup('Temporizador',`<p id="countdown">${p.timer?'Quedan '+fmt(p.timer-Date.now()):p.stopAfter==='track'?'Pausa al terminar la canción.':p.stopAfter==='block'?'Pausa al terminar la tanda.':'Elige cuándo se detendrá la música.'}</p><div class="actions times">${[10,15,30,45,60,90].map(t=>chip('setTimer','',t+' min','',t)).join('')}</div>`+rowAction('setTimer','music-2','Al acabar esta canción','track')+(p.blocks.length?rowAction('setTimer','list-music','Al acabar esta tanda','block'):'')+rowAction('setTimer','x','Desactivar','0'))
}
function run(action,id,e){
 if(action.startsWith('writer'))return WriterPanel.action(action,id);
 if(action.startsWith('soundLab'))return StudioPanel.action(action);
 if(action.startsWith('eleven'))return ElevenPanel.action(action);
 if(action.startsWith('soul'))return SoulPanel.action(action);
 const at=e?.closest?.('[data-index]')?.dataset.index;
 const sourceList=page==='list'?key:page==='favs'?':favs':'';
 switch(action){
  case 'nav':navigate(id);return;
  case 'dialClock':Dial.clock();return;
  case 'setting':openSetting(id);return;
  case 'beatSettings':openSetting('beat');return;
  case 'measureTempo':return TempoPanel.open(id,e.dataset.slot||undefined);
  case 'tempoChoice':return TempoPanel.choose(id,Number(e.dataset.value));
  case 'beatScale':
    if(o().beatMix&&!p.mixing&&!e.disabled&&!p.setBeatScale(id,Number(e.dataset.value)))toast('Espera a que se mida el pulso de la pista.');
    return;
  case 'djSection':navigate('dj',id);return;
  case 'clearSetting':settingsQuery='';$('#searchSetting').value='';settingsRows();$('#searchSetting').focus();return;
  case 'undo':jumpHistory(navHistory,forward);return;
  case 'redo':jumpHistory(forward,navHistory);return;
  case 'navSource':case 'lyrics':navigate(action==='lyrics'?'lyrics':'library',id);return;
  case 'artist':case 'album':case 'list':navigate(action,id);return;
  case 'genre':navigate('library');$('#query').value=id;screenPage();return;
  case 'close':dismiss();return;
  case 'voiceTools':{
    if(page!=='dj'||key!=='voice')navigate('dj','voice');
    const el=$('select[data-opt=engine]');
    el?.closest('.card')?.scrollIntoView({block:'start'});el?.focus({preventScroll:true});return
  }
  case 'artwork':return;
  case 'mini':return api.call('mini');
  case 'queue':fullQueue=!fullQueue;$('#shell').classList.toggle('wide',!fullQueue);upcoming();rail();return;
  case 'queueMenu':popup('Cola de reproducción',rowAction('createQueue','list-plus','Guardar como lista')+rowAction('blocks','audio-lines','Crear tandas de canciones')+rowAction('clearQueue','list-x','Dejar solo la canción actual'));return;
  case 'clearQueue':dismiss();p.clearQueue();return;
  case 'jump':p.jump(+id);return;
  case 'playRow':p.start(filtered.map(t=>t.id),+id,false,[],sourceList);return;
  case 'playAll':case 'mixSelection':p.start(filtered.map(t=>t.id),0,action==='mixSelection',[],sourceList);return;
  case 'group':groupBy=id;limit=100;screenPage();return;
  case 'more':limit+=150;screenPage(true);return;
  case 'moreQ':limit+=150;upcoming();return;
  case 'like':if(modal.open)dismiss();p.like(id||p.track.id);return;
  case 'toggle':case 'next':case 'back':case 'shuffleQueue':case 'repeatMode':case 'silence':p[action]();return;
  case 'mute':if(o().volume>0){volume=o().volume;p.update({volume:0})}else p.update({volume});transport();return;
  case 'timer':timerDialog();return;
  case 'setTimer':p.setTimer(+id||0,/track|block/.test(id)?id:'');dismiss();rail();toast(p.timer||p.stopAfter?'Temporizador activado.':'Temporizador desactivado.');return;
  case 'sound':if(page==='settings'&&key==='play'){stage.scrollTop=0;return}popup('Sonido y reproducción',soundPanel(),true);outputs();$$('dialog input[type=range]').forEach(paintRange);return;
  case 'eqReset':p.update(o().skinId==='winamp'?{ampBands:Array(10).fill(0),ampPre:0,ampBalance:0}:{eq:[0,0,0,0,0]});if(modal.open)run('sound');else screenPage(true);return;
  case 'menu':songMenu(id,at);return;
  case 'queueUp':
  case 'queueDown':{
   const from=+e.dataset.slot,amp=e.classList.contains('ampOrigin');
   dismiss();moveInQueue(from,from+(action==='queueUp'?-1:1),id,amp);return
  }
  case 'addNext':case 'addLast':dismiss();p.add(id,action==='addNext');return;
  case 'dequeue':dismiss();p.remove(+id);return;
  case 'toList':popup('Añadir a lista',p.lists.map(l=>rowAction('putSong','list-music',l.name,l.id)).join('')+rowAction('listFromSong','plus','Nueva lista',id));modal.dataset.song=id;return;
  case 'putSong':{const l=listBy(id);if(!l.ids.includes(modal.dataset.song)){l.ids.push(modal.dataset.song);p.syncList(id,modal.dataset.song,true)}dismiss();p.save();toast('Guardada en «'+l.name+'».');if(page==='list')screenPage(true);return}
  case 'create':newList();return;
  case 'createQueue':newList([...p.queue]);return;
  case 'listFromSong':newList([id]);return;
  case 'listOptions':popup(listBy(key)?.name||'Lista',rowAction('rename','pencil','Cambiar nombre')+rowAction('delList','trash-2','Eliminar lista',key,'danger'));return;
  case 'rename':newList([],listBy(key));return;
  case 'delList':confirmDo('Eliminar lista','Se quitará esta lista. Las canciones seguirán en la biblioteca.','delListNow',id,'Eliminar');return;
  case 'delListNow':p.lists=p.lists.filter(l=>l.id!==id);p.syncList(id);p.save();navigate('library');return;
  case 'delSong':{const l=listBy(key);l.ids=l.ids.filter(s=>s!==id);p.syncList(l.id,id,false);dismiss();p.save();screenPage(true);return}
  case 'genreEdit':popup('Estilo de la canción',`<form id="genreForm" data-song="${id}"><label>Estilo para las tandas del DJ<input name="genre" maxlength="60" placeholder="${esc(p.tracks.get(id).genre||'Rock, jazz, pop…')}" value="${esc(o().overrides[id])}"></label>${p.tracks.get(id).artist?'<label>Aplicar a<select name="scope"><option value="one">Esta canción</option><option value="artist">Todas las de '+esc(p.tracks.get(id).artist)+'</option></select></label>':''}<p>Deja el campo en blanco para recuperar el género original. El cambio se aplicará a las próximas tandas.</p><button class="chip primary" type="submit">Guardar</button></form>`);return;
  case 'forget':confirmDo('Quitar canción','El archivo seguirá en el Mac. Puede volver a aparecer si actualizas la carpeta.','forgetNow',id);return;
  case 'forgetNow':dismiss();return api.call('remove',{kind:'local',id});
  case 'blocks':bandsForm();return;
  case 'leaveBands':p.leaveBlocks();toast('Fin de las tandas. Se conserva la cola.');return;
  case 'startBands':{
    const plan=DJ.plan(window.bandTracks,{...p.optionsForDJ(),preferred:$('#preferred').value});
    if(!plan.ids.length){toast('No hay canciones disponibles.');return}
    p.start(plan.ids,0,false,plan.blocks);navigate('radio');return;
  }
  case 'switch':applied(id,!o()[id]);return;
  case 'skin':applied('skinId',Scenes.id(id));return;
  case 'accent':applied('accent',id);return;
  case 'speak':case 'preview':case 'sample':void p.speak(action!=='speak',action==='sample'?id:'');if(action!=='sample')toast('Preparando la voz…');return;
  case 'credit':return api.call('credit',{url:id});
  case 'useEngine':return useEngine(id);
  case 'modelInstall':case 'modelCancel':case 'modelImport':case 'modelRemove':
    dismiss();if(action==='modelRemove'&&o().engine===id)p.update({engine:'system',voice:''});return api.call(action,{engine:id});
  case 'deleteModel':confirmDo('Eliminar voces','Podrás volver a descargar el modelo cuando lo necesites.','modelRemove',id,'Eliminar');return;
  case 'analyse':void Analyze.run(true);analysisPanel();return;
  case 'stopAnalysis':Analyze.cancel();analysisPanel();return;
  case 'import':importPicker();return;
  case 'files':case 'folder':dismiss();return api.call('scan',{kind:'local',folder:action==='folder'});
  case 'cancelScan':return api.call('abortScan');
  case 'refresh':return api.call('scan',{kind:id,rescan:true});
  case 'server':serverForm(id);return;
  case 'openMusic':{
    const form=$('#server');
    if(form?.dataset.kind==='subsonic')return api.call('music',{url:form.elements.url.value,port:form.elements.port.value});
    return;
  }
  case 'disconnect':confirmDo(id==='local'?'Quitar música local':'Desconectar servidor',id==='local'?'Se retirarán las pistas locales de Ondia. Tus archivos seguirán en el Mac.':'Se eliminará esta conexión del Mac y se retirarán sus canciones de la biblioteca. No se modificarán los archivos del servidor.','disconnectNow',id,id==='local'?'Quitar':'Desconectar');return;
  case 'disconnectNow':dismiss();return api.call('remove',{kind:id});
  case 'backupExport':case 'backupImport':{
    const exporting=action==='backupExport';
    popup(exporting?'Exportar copia':'Importar copia',`<form id="backupForm" data-operation="${action}" autocomplete="off">
      <p>${exporting?'Usa al menos ocho caracteres. Guarda la contraseña en un lugar seguro. Ondia no puede recuperarla.':'Introduce la contraseña de la copia. A continuación podrás elegir el archivo en Finder.'}</p>
      <label>Contraseña<input type="password" name="password" required minlength="8" maxlength="1024" autocomplete="${exporting?'new-password':'off'}"></label>
      ${exporting?'<label>Repetir contraseña<input type="password" name="confirmation" required minlength="8" maxlength="1024" autocomplete="new-password"></label>':''}
      <p role="alert"></p>
      <div class="actions end">${chip('close','','Cancelar')}<button class="chip primary" type="submit">${exporting?'Guardar como…':'Elegir copia…'}</button></div>
    </form>`);
    $('dialog input').focus();return;
  }
  case 'key':popup('Clave de '+providerNames[id],`<form id="apiForm" data-key="${id}"><label>Clave de API<input type="password" name="value" autocomplete="new-password" placeholder="Pega tu clave" required maxlength="4096"></label><p>${id==='eleven'?'Usa la clave de tu cuenta de ElevenLabs con permiso de síntesis. Para ver el catálogo activa también la lectura de voces. ':id==='gemini'?'Usa una clave de la API de Gemini. ':''}Se guardará cifrada con el llavero del Mac. Las pruebas y las locuciones en segundo plano pueden generar cargos.</p><button type="submit" class="chip primary">Guardar clave</button></form>`);$('dialog input').focus();return;
  case 'deleteKey':confirmDo('Borrar clave','Se borrará del Mac. La clave seguirá vigente en el proveedor.','deleteKeyNow',id,'Borrar');return;
  case 'deleteKeyNow':return setKey(id,'');
 }
}
async function setKey(name,value){
 cfg=await api.call('key',{name,value});dismiss();
 const changes={};
 if(!value&&o().writerProvider===name)Object.assign(changes,{writer:false,writerProvider:'local',research:false});
 if(name==='eleven'){
  changes.elevenVoice='';
  if(o().engine==='eleven')changes.voice='';
 }
 if(!value&&o().engine===name)Object.assign(changes,{engine:'system',voice:''});
 // Invalida el audio asociado a las claves anteriores. Guardar credenciales
 // por sí solo no solicita una nueva locución de pago.
 p.resetCabin();Object.assign(o(),changes);p.save();screenPage(true);
 toast(value?'Clave guardada.':'Clave borrada del Mac.')
}
let artTimer;
window.addEventListener('vinyl-grab',()=>clearTimeout(artTimer));
document.addEventListener('click',e=>{
 const el=e.target.closest('[data-act]');if(!el)return;
 const {act:a,id}=el.dataset;
 if(a==='artwork'){
  clearTimeout(artTimer);
  if(e.detail>1){let r=el.getBoundingClientRect();p.seek(p.ms+(e.clientX-r.left>r.width/2?1:-1)*o().skip*1000)}
  else artTimer=setTimeout(()=>navigate('lyrics'),250);
  return
 }
 Promise.resolve().then(()=>run(a,id,el)).catch(err=>toast(err.message))
});
document.addEventListener('submit',async e=>{
 const form=e.target;if(!['newlist','server','apiForm','genreForm','backupForm'].includes(form.id))return;
 e.preventDefault();const fields=Object.fromEntries(new FormData(form));
 try{
  if(form.id==='backupForm'){
    const action=form.dataset.operation,exporting=action==='backupExport';
    if(exporting&&fields.password!==fields.confirmation){
      form.querySelector('[role=alert]').textContent='Las contraseñas no coinciden.';
      form.elements.confirmation.select();return;
    }
    form.reset();dismiss();await p.saveNow();await Collection24.saveHistory();
    const done=await api.call(action,{password:fields.password});
    if(done&&exporting)toast('Copia cifrada guardada.');
  }else if(form.id==='newlist'){
    if(!fields.name.trim())return;
    const editing=listBy(form.dataset.edit),id=editing?.id||crypto.randomUUID();
    if(editing)editing.name=fields.name.trim();else p.lists.push({id,name:fields.name.trim(),ids:[...new Set(currentList)]});
    p.save();navigate('list',id)
  }else if(form.id==='server'){
    const kind=form.dataset.kind;dismiss();if(page!=='sources')navigate('sources');await api.call('scan',{kind,config:fields})
  }else if(form.id==='apiForm'){
    if(fields.value.trim())await setKey(form.dataset.key,fields.value)
  }else{
    const overrides={...o().overrides},song=p.tracks.get(form.dataset.song);if(!song){dismiss();return}
    const songs=fields.scope==='artist'&&song.artist?p.library.filter(t=>fold(t.artist)===fold(song.artist)):[song];
    for(const t of songs){if(fields.genre.trim())overrides[t.id]=fields.genre.trim();else delete overrides[t.id]}
    p.update({overrides});dismiss();screenPage(true);toast(songs.length===1?"Estilo actualizado.":"Estilo actualizado en "+count(songs.length)+".")
  }
 }catch(err){if(modal.open)dismiss();toast(err.message)}
});
document.addEventListener('change',async e=>{
 const el=e.target;
 if(el.id==='source'){source=el.value;limit=100;screenPage();return}
 if(el.id==='seek'){
   const focused=document.activeElement===el;
   drag=false;
   if(!el.disabled&&el.isConnected&&p.duration>0)p.seek(+el.value);
   transport();if(focused)$('#seek')?.focus({preventScroll:true});return
 }
 if(el.id==='sink'){try{await p.output(el.value);sink=el.value}catch{el.value=sink;toast('Puedes seleccionar la salida desde el Centro de control del Mac.')}return}
 const k=el.dataset.opt;if(!k)return;
 if(k==='voice'&&o().engine==='magnific'){
   if(el.tagName==='SELECT')$('input[data-opt=voice]').value=el.value;
   else if(el.value.trim()){$('#voice').value=el.value.trim();el.value=el.value.trim()}
 }
 const v=['min','max','interval','skip','blockSize','mixSeconds','mixLimit','streamCache'].includes(k)?Number(el.value):el.value;
 applied(k,v)
});
document.addEventListener('input',e=>{
 const el=e.target;
 if(el.id==='query'){
   clearTimeout(searchTimer);
   searchTimer=setTimeout(()=>{
     if(page!=='library'){navHistory.push(locationState());forward.length=0;page='library';key='';rail();transport()}
     groupBy='all';source='all';limit=100;screenPage()
   },100);return
 }
 if(el.type!=='range')return;
 paintRange(el);
 if(el.id==='seek'){drag=true;Dial.draw();el.setAttribute('aria-valuetext',fmt(el.value)+' de '+fmt(p.duration));return}
 if(el.id==='volume'){p.update({volume:+el.value});$('#transport [data-act="mute"]').innerHTML=I(el.value==0?'volume-x':el.value<.45?'volume-1':'volume-2',19);return}
 const k=el.dataset.tune;if(!k)return;
 el.nextElementSibling.textContent=k==='djGain'?gainText(+el.value):el.value+el.dataset.unit;
 if(k.startsWith('ampBand')||k==='ampPre'){
   if(k==='ampPre')p.update({ampPre:+el.value,ampOn:true});
   else{
     const ampBands=[...o().ampBands];ampBands[+k.slice(7)]=+el.value;p.update({ampBands,ampOn:true})
   }
   $$('button[data-id="ampOn"][role=switch]').forEach(x=>x.setAttribute('aria-checked','true'))
 }
 else if(k.startsWith('eq')){const eq=[...o().eq];eq[+k[2]]=+el.value;p.update({eq})}
 else p.update({[k]:+el.value})
});
function releaseSeek(){if(drag){drag=false;tick()}}
window.addEventListener('blur',releaseSeek);
document.addEventListener('pointercancel',releaseSeek);
document.addEventListener('lostpointercapture',event=>{if(event.target.id==='seek')releaseSeek()});
document.addEventListener('keydown',e=>{
 if(e.target.closest('input,textarea,select,[contenteditable=true]'))return;
 const row=e.target.closest('[data-index]');
 if(!modal.open&&row&&e.altKey&&!e.ctrlKey&&!e.metaKey&&!e.shiftKey&&['ArrowUp','ArrowDown'].includes(e.key)){
   e.preventDefault();
   const i=+row.dataset.index;
   moveInQueue(i,i+(e.key==='ArrowUp'?-1:1),p.queue[i],row.matches('.wa-row'));return
 }
 if(e.key==='Enter'&&e.target.matches('[role="button"]')){e.preventDefault();e.target.click();return}
 if(modal.open||e.altKey||e.metaKey||e.ctrlKey)return;
 if(e.code==='Space'){if(e.target.closest('[role=switch],.jumpRow,button'))return;e.preventDefault();if(!e.repeat&&!Tuner.command('toggle'))p.toggle()}
 else if(['ArrowRight','ArrowLeft'].includes(e.key)){e.preventDefault();if(!Tuner.command(e.key==='ArrowRight'?'next':'back'))p.seek(p.ms+(e.key==='ArrowRight'?1:-1)*o().skip*1000)}
 else if(e.key==='Escape'&&page!=='radio')navigate('radio')
});
// Todas las vías pasan por el mismo cambio de cola. No se toca el motor
// hasta confirmar el destino, ni se evalúan posiciones durante la reproducción.
function moveInQueue(from,to,id,amp){
 if(p.queue[from]!==id||!id){toast('La cola ha cambiado. Vuelve a elegir la canción.');return}
 if(from===to||to<0||to>=p.queue.length)return;
 const viewport=()=>$(amp?'.amp .wa-scroll':'#upcoming .qscroll');
 const before=viewport();
 const rowAt=sc=>i=>sc.querySelector('[data-index="'+i+'"]');
 const fx=window.QueueMotion;
 const snapshot=before&&fx?.capture(before,from,to,rowAt(before));
 queueMoveTarget=amp?null:to;
 try{p.move(from,to)}finally{queueMoveTarget=null}
 if(amp)window.Amp?.focusRow(to);
 const after=viewport();
 if(snapshot&&after)fx.play(snapshot,after,rowAt(after));
 toast((p.tracks.get(id)?.title||'Canción')+' · posición '+(to+1)+' de '+p.queue.length);
}
document.addEventListener('contextmenu',e=>{
 const row=e.target.closest('[data-index]');
 if(!row||modal.open)return;
 e.preventDefault();
 const i=+row.dataset.index;
 songMenu(p.queue[i],i,row.matches('.wa-row'))
});
let queueDrag=null,dropRow=null;
function markDrop(row){
 if(dropRow===row)return;
 dropRow?.classList.remove('drop','dropAfter');
 dropRow=row;
 if(row){
   row.classList.add('drop');
   row.classList.toggle('dropAfter',queueDrag.from<+row.dataset.index)
 }
}
function resetDrop(){
 $('#dropzone').classList.remove('show');
 markDrop(null);queueDrag=null
}
document.addEventListener('pointerdown',e=>{
 if(e.target.closest('[data-index]'))window.QueueMotion?.stop()
});
document.addEventListener('dragstart',e=>{
 const el=e.target.closest('[data-index]');
 if(!el||modal.open)return;
 if(e.target.closest('[data-act=menu]')){e.preventDefault();return}
 const from=+el.dataset.index;
 window.QueueMotion?.stop();
 queueDrag={from,id:p.queue[from]};
 e.dataTransfer.effectAllowed='move';
 e.dataTransfer.setData('text/plain',el.dataset.index)
});
document.addEventListener('dragover',e=>{
 if(e.dataTransfer.types.includes('Files')){
   $('#dropzone').classList.add('show');return
 }
 if(!queueDrag)return;
 const el=e.target.closest('[data-index]');
 if(!el||+el.dataset.index===queueDrag.from){markDrop(null);return}
 e.preventDefault();e.dataTransfer.dropEffect='move';markDrop(el)
});
document.addEventListener('dragleave',e=>{
 if(!e.relatedTarget){$('#dropzone').classList.remove('show');markDrop(null)}
});
document.addEventListener('dragend',resetDrop);
window.addEventListener('blur',resetDrop);
document.addEventListener('drop',e=>{
 const source=queueDrag,el=e.target.closest('[data-index]');
 resetDrop();
 if(!source||!el||e.dataTransfer.types.includes('Files'))return;
 e.preventDefault();moveInQueue(source.from,+el.dataset.index,source.id,el.matches('.wa-row'))
});
api.on('control',({action:a,v})=>{
 if(Tuner.command(a))return;
 if(['search','library','settings','dj','radio'].includes(a))navigate(a);
 else if(a==='shuffle')p.shuffleQueue();else if(a==='seek')p.seek(v);else if(a==='stop'){p.pause();p.seek(0)}
 else if(['toggle','next','back','like','speak'].includes(a))p[a]()
});
api.on('reading',v=>{scanInfo=v;busy()});
api.on('note',toast);
api.on('library',d=>{
 if(d.aliases?.length){
   const aliases=new Map(d.aliases),linked=id=>aliases.get(id)||id;
   p.favs=[...new Set(p.favs.map(linked))];
   for(const list of p.lists)list.ids=list.ids.map(linked);
   p.tags=WriterPanel.relink(p.tags,linked);
   p.options.overrides=Object.fromEntries(Object.entries(p.options.overrides).map(([k,v])=>[linked(k),v]));
 }
 cfg=d.config;p.reload(d.tracks,d.first);if(d.kind==='local')navigate('library','local');else if(d.kind==='removed'&&page==='library'&&!p.library.some(t=>t.src===source))navigate('library');else draw();
 toast(d.kind==='removed'?'Biblioteca actualizada.':count(d.number)+' en esta fuente.');Analyze.cancel();if(scanAudio())Analyze.run()
});
api.on('models',v=>{
 const changed=Object.keys(v).some(k=>v[k].installed!==models[k]?.installed||v[k].busy!==models[k]?.busy);models=v;
 if(changed&&page==='dj')screenPage(true);
 else if($('#models'))$('#models').innerHTML=modelsPanel()
});
window.addEventListener('analysis',()=>{analysisPanel();updateMixUI()});
window.addEventListener('lyricIntro',updateMixUI);
matchMedia('(prefers-color-scheme:light)').addEventListener('change',()=>skin(o()));
window.addEventListener('beforeunload',()=>{if(p.ready)void p.saveNow()});
api.call('boot').then(data=>{
 cfg=data.config;models=data.models;platform=data.platform;
 p.setup(data.tracks,data.state);window.onPlayer=redraw;draw();
 if(scanAudio())Analyze.run();api.call('ready');
 if(data.restored)toast('Copia restaurada.');
 if(cfg.locked.length)toast('Desbloquea el llavero del Mac para recuperar las conexiones.');
}).catch(e=>{stage.textContent='Ondia no se ha podido iniciar. '+e.message;console.error(e)});

