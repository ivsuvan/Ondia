'use strict';
// Paneles del guionista. Las claves y los metadatos de origen se quedan en el proceso principal.
window.WriterPanel=(()=>{
 let pending='';
 const tags=id=>Array.isArray(p.tags?.[id])?p.tags[id]:[];
 function relink(values,linked){
  const next=Object.create(null);
  for(const [id,labels] of Object.entries(values||{})){
   if(!Array.isArray(labels))continue;
   const key=linked(id);
   next[key]=[...new Set([...(next[key]||[]),...labels])].slice(0,64);
  }
  return next;
 }
 function provider(){
  const cfg=o();
  return cfg.engine!=='remote'&&['openai','gemini','chatgpt','google','grok'].includes(cfg.writerProvider)?cfg.writerProvider:'';
 }
 const providerName=()=>providerNames[provider()]||'';
 function cancel(){
  if(!pending)return;
  const request=pending;pending='';
  api.call('writerCancel',{request}).catch(()=>{});
 }
 function editor(id){
  const t=p.tracks.get(id);if(!t)return;
  const assigned=[...tags(id)],all=new Map();
  for(const item of p.library)for(const tag of tags(item.id))all.set(fold(tag),tag);
  popup('Etiquetas',`<div class="row modalSong">${cover(t)}${info(t.title,t.artist)}</div>
   <form id="songTags">
    <div class="writerTags" aria-label="Etiquetas de esta canción"></div>
    <label>Nueva etiqueta<div class="row"><input name="label" maxlength="40" autocomplete="off" placeholder="Ej. Carretera" list="tagSuggestions">
    <button class="chip" type="button" id="addSongTag">Añadir</button></div></label>
    <datalist id="tagSuggestions">${[...all.values()].sort().map(v=>'<option value="'+esc(v)+'"></option>').join('')}</datalist>
    <p class="writerCounter" aria-live="polite"></p>
    <button type="submit" class="chip primary">Guardar etiquetas</button>
   </form>`);
  const form=$('#songTags'),input=form.elements.label,container=form.querySelector('.writerTags');
  function render(){
   container.innerHTML=assigned.map((label,i)=>`<button type="button" class="chip" data-tag="${i}" aria-label="Quitar ${esc(label)}">${esc(label)}${I('x',14)}</button>`).join('');
   form.querySelector('.writerCounter').textContent=assigned.length+' de 16 etiquetas. Puedes buscarlas en la biblioteca y pedirlas al DJ.';
   form.querySelector('#addSongTag').disabled=assigned.length>=16;
  }
  function add(){
   const value=input.value.normalize('NFC').replace(/[\p{C}\s]+/gu,' ').trim();
   if(!value)return true;
   if(assigned.length>=16){input.setCustomValidity('Puedes añadir 16 etiquetas por canción.');input.reportValidity();return false;}
   if(!assigned.some(v=>fold(value)===fold(v)))assigned.push(all.get(fold(value))||value);
   input.value='';render();input.focus();return true;
  }
  container.onclick=e=>{
   const b=e.target.closest('button[data-tag]');if(!b)return;
   assigned.splice(+b.dataset.tag,1);input.setCustomValidity('');render();input.focus();
  };
  input.oninput=()=>input.setCustomValidity('');
  input.onkeydown=e=>{if(e.key==='Enter'&&!e.isComposing){e.preventDefault();add()}};
  form.querySelector('#addSongTag').onclick=add;
  form.onsubmit=e=>{
   e.preventDefault();if(!add())return;
   if(!p.tracks.has(id)){dismiss();return}
   p.tags={...p.tags};if(assigned.length)p.tags[id]=assigned;else delete p.tags[id];
   p.save();dismiss();if(['library','list','favs','album','artist'].includes(page))screenPage(true);
   toast(assigned.length?'Etiquetas guardadas.':'Se han quitado las etiquetas de esta canción.');
  };
  render();input.focus();
 }
 function ask(prompt='',amount=15){
  const model=provider(),name=providerName();
  if(!name||!cfg[model]){
   popup('Pedir una lista al DJ',`<p>Conecta y elige un guionista en Mi DJ → Cuentas y uso. La voz se configura por separado.</p><div class="actions end">${chip('djSection','text-quote','Elegir guionista','','soul')}${chip('setting','key-round','Claves de API','primary','keys')}</div>`);return;
  }
  popup('Pedir una lista al DJ',`<form id="writerList">
   <label>¿Qué te apetece escuchar?<textarea name="prompt" rows="3" maxlength="500" required placeholder="Rock suave para una tarde de lluvia, con temas de mi etiqueta Carretera">${esc(prompt)}</textarea></label>
   <label class="writerAmount">Canciones<input type="number" value="${amount}" min="1" max="50" name="amount" required></label>
   <p>${name} recibirá tu petición, el momento del día y una selección de hasta 160 títulos con artistas, estilos y etiquetas. La consulta puede tener coste.</p>
   <p role="status" hidden></p>
   <div class="actions end"><button type="button" class="chip" ${act('close')}>Cancelar</button><button type="submit" class="chip primary">Preparar lista</button></div>
  </form>`,true);
  const form=$('#writerList'),fields=form.elements,status=form.querySelector('[role=status]');
  fields.prompt.focus();
  form.onsubmit=async e=>{
   e.preventDefault();if(pending||!fields.prompt.value.trim())return;
   const request=pending=crypto.randomUUID(),prompt=fields.prompt.value.trim(),count=Number(fields.amount.value);
   const disabled=value=>{for(const element of [fields.prompt,fields.amount,form.querySelector('[type=submit]')])element.disabled=value};
   disabled(true);status.hidden=false;status.textContent='El DJ está eligiendo las canciones…';
   try{
    const reply=await api.call('writer',{kind:'djList',request,provider:model,prompt,count});
    if(!form.isConnected||request!==pending)return;
    const ids=p.valid(reply?.ids);
    if(reply?.request!==request||!ids.length||ids.length!==reply.ids.length)throw Error('La biblioteca ha cambiado. Pide otra lista.');
    preview(ids,reply.title,prompt,count);
   }catch(error){
    if(form.isConnected&&request===pending){status.textContent=error.message;disabled(false)}
   }finally{if(request===pending)pending=''}
  };
 }
 function preview(ids,title,prompt,amount){
  const tracks=ids.map(id=>p.tracks.get(id));
  popup('Propuesta del DJ',`<form id="writerPreview">
    <label>Nombre de la lista<input name="title" value="${esc(title)}" maxlength="80" required></label>
    <p>${count(ids.length)} · ${esc(catalogDuration(tracks))}</p>
    <ol class="writerTracks">${tracks.map(t=>`<li>${cover(t)}${info(t.title,t.artist)}<small>${fmt(t.duration)}</small></li>`).join('')}</ol>
    <div class="actions end"><button type="button" class="chip" id="writerAgain">Editar petición</button><button type="button" class="chip" id="writerPlay">Reproducir</button><button class="chip primary" type="submit">Guardar lista</button></div>
   </form>`,true);
  const form=$('#writerPreview');
  const current=()=>{
   if(p.valid(ids).length===ids.length)return true;
   dismiss();toast('La biblioteca ha cambiado. Pide otra lista.');return false;
  };
  $('#writerAgain').onclick=()=>ask(prompt,amount);
  $('#writerPlay').onclick=()=>{if(current()){dismiss();p.start(ids,0,false)}};
  form.onsubmit=e=>{
   e.preventDefault();const name=form.elements.title.value.trim();if(!name||!current())return;
   const id=crypto.randomUUID();
   p.lists.push({id,name,ids:ids.slice()});p.save();navigate('list',id);
  };
 }
 function action(name,id){
  if(name==='writerTags')return editor(id);
  if(name==='writerList')return ask();
  if(name==='writerTag'){navigate('library');$('#query').value='#'+id;screenPage()}
 }
 return {action,tags,relink,provider,providerName,cancel};
})();
