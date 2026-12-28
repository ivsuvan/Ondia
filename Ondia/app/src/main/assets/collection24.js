'use strict';
window.Collection24=(function(){
 const labels=id=>shelves.tags?.[id]||[];
 const matches=(id,tag)=>labels(id).some(x=>fold(x)===fold(tag));
 function index(){
   const map=new Map();
   for(const [id,tags] of Object.entries(shelves.tags||{})){
    if(!lookup.has(id))continue;
    for(const label of tags){
     const key=fold(label);
     if(!map.has(key))map.set(key,{name:label,total:0});
     map.get(key).total++;
    }
   }
   return [...map.values()].sort((a,b)=>b.total-a.total||a.name.localeCompare(b.name,'es'));
 }
 function tags(){
  return index().filter(t=>fold(t.name).includes(fold(query))).map(t=>rowbtn('group','tag',t.name+' · '+t.total,`data-value="${esc(t.name)}"`)).join('')||
    `<div class="empty"><p>${query?'Sin coincidencias.':'Abre el menú de una canción y elige «Etiquetas» para agrupar tu música.'}</p></div>`;
 }
 let target='',draft=[],pending='',last='',size=15,proposal,offered='';
 function writerInfo(){
   const s=settings;
   let name='';
   if(s.engine==='eleven'&&s.elevenWriter==='gemini')name='Gemini';
   else if(s.engine==='direct'||s.engine==='eleven'&&s.elevenWriter==='openai'||
           s.engine==='studio'&&s.studioWriter||s.engine==='magnific'&&s.magWriter)name='OpenAI';
   const ready=!!name&&!!keys[name.toLowerCase()];
   const detail=name?'Guarda tu clave de '+name+' en el móvil para usar este guionista.':
     'En Mi DJ, abre Voz y elige OpenAI directo o un proveedor con guionista externo. Con ElevenLabs puedes elegir OpenAI o Gemini sin cambiar de voz.';
   return {name,ready,detail,button:name?'Gestionar claves':'Configurar guionista'};
 }
 function configureWriter(){
   if(writerInfo().name)keyPanel();
   else{hide();showDJ('voice')}
 }
 function showTags(){
  const suggestions=index().filter(x=>!draft.some(t=>fold(t)===fold(x.name))).slice(0,20);
  modal('c24Tag','Etiquetas',`<div class="row sheetCover">${cover(lookup.get(target))}${details(lookup.get(target))}</div>
   <div class="c24"><div class="tagSet">${draft.map((t,i)=>flat('c24Drop','x',t,'lab',`data-i="${i}" aria-label="Quitar ${esc(t)}"`)).join('')}</div>
    <div class="entry"><input id="tagEntry" maxlength="40" placeholder="Ej. Carretera" aria-label="Nueva etiqueta" enterkeyhint="done">${button('c24Add','plus','Añadir etiqueta')}</div>
    ${suggestions.length?'<p>Ya en tu biblioteca</p><div class="tagSet">'+suggestions.map(x=>flat('c24Add','plus',x.name,'lab opt',`data-value="${esc(x.name)}"`)).join('')+'</div>':''}
    ${flat('c24Save','check','Guardar etiquetas','primary')}</div>`);
  $('#tagEntry').onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();addTag()}};
 }
 function addTag(name){
  const value=String(name||$('#tagEntry').value).normalize('NFC').replace(/[\s\u0000-\u001f\u007f]+/g,' ').trim();
  if(!value)return false;
  if(value.length>40){toast('Cada etiqueta admite hasta 40 caracteres.');return false}
  if(draft.some(t=>fold(t)===fold(value))){toast('Ya tiene esa etiqueta.');return false}
  if(draft.length>=16){toast('Puedes añadir hasta 16 etiquetas.');return false}
  draft.push(value);showTags();return true;
 }
 function ask(error=''){
   const writer=writerInfo();offered=writer.name;
   if(!writer.ready)return modal('c24Ask','Una lista del DJ',`<div class="c24"><p>${esc(writer.detail)}</p>
    ${flat('c24Configure',writer.name?'key':'mic',writer.button,'primary')}</div>`);
   modal('c24Ask','Una lista del DJ',`<div class="c24">
    <label for="musicWish">¿Qué te apetece escuchar?</label>
    <textarea id="musicWish" rows="3" maxlength="500" placeholder="Rock para conducir de noche, con algo de soul al final">${esc(last)}</textarea>
    <div class="tagSet">${['Para esta hora','Parecidas a '+(track()?.artist||'mi artista favorito'),'Electrónica para correr'].map(t=>`<button class="lab opt" data-a="c24Example">${esc(t)}</button>`).join('')}</div>
    <label class="between">Canciones<input type="number" min="1" max="50" id="wishSize" value="${size}"></label>
    ${error?`<p role="alert">${esc(error)}</p>`:''}
    <p>${writer.name} recibirá tu petición, el momento del día y hasta 160 temas de tu biblioteca con título, artista, género y etiquetas. La consulta puede tener coste.</p>
    ${flat('c24Send','mic','Preparar lista','primary')}</div>`);
 }
 function result(data){
   if(!pending||pending!==data.request||sheet!=='c24Ask')return;
   pending='';
   if(data.error)return ask(data.error);
   const ids=[...new Set(data.ids||[])].filter(x=>lookup.has(x));
   if(!ids.length)return ask('Ninguno de los temas está ya en la biblioteca.');
   proposal={ids,name:data.title||'Selección del DJ'};
   modal('c24Ask','Selección del DJ',`<div class="c24"><label>Nombre de la lista<input id="proposalName" maxlength="90" value="${esc(proposal.name)}"></label>
    <p>${ids.length} de ${size} solicitadas · ${esc(data.provider)}</p>
    <div class="tagSet">${flat('c24Play','play','Guardar y escuchar','primary')}${flat('c24Keep','check','Guardar','secondary')}${flat('c24Change','pen','Ajustar','tiny')}</div></div>`+
    ids.map(id=>`<div class="row sheetCover">${cover(lookup.get(id))}${details(lookup.get(id))}</div>`).join(''));
 }
 function close(id){
   if(id==='c24Ask'&&pending){send('writerCancel',{request:pending});pending=''}
   if(id==='c24Story'||id==='c24Stats')Listening24.close();
 }
 function action(a,btn){
  switch(a){
   case 'c24Tag': target=btn.dataset.id;if(!lookup.has(target))return;draft=[...labels(target)];showTags();break;
   case 'c24Drop':draft.splice(Number(btn.dataset.i),1);showTags();break;
   case 'c24Add':if(addTag(btn.dataset.value)&&!btn.dataset.value)$('#tagEntry').focus();break;
   case 'c24Save':
    if($('#tagEntry').value.trim()&&!addTag())return;
    if(!shelves.tags)shelves.tags={};
    if(draft.length)shelves.tags[target]=draft;else delete shelves.tags[target];
    if(filter==='tags'&&!index().some(x=>fold(x.name)===fold(groupKey)))groupKey='';
    hide();saveShelves();toast('Etiquetas guardadas.');break;
   case 'c24Ask':case 'c24Change':ask();break;
   case 'c24Configure':configureWriter();break;
   case 'c24Example':$('#musicWish').value=btn.textContent;$('#musicWish').focus();break;
   case 'c24Send':
    last=$('#musicWish').value.trim();size=Number($('#wishSize').value);
    if(!last||!Number.isInteger(size)||size<1||size>50)return toast('Escribe tu petición y elige de 1 a 50 temas.');
    if(!writerInfo().ready||offered!==writerInfo().name)return ask('Ha cambiado el guionista. Revisa la petición.');
    pending='list-'+Date.now();
    modal('c24Ask','Una lista del DJ',`<p role="status">El DJ está eligiendo las canciones…</p>${flat('close','x','Cancelar')}`);
    send('djList',{request:pending,prompt:last,count:size,provider:offered});break;
   case 'c24Play':case 'c24Keep':{
    proposal.name=$('#proposalName').value.trim()||proposal.name;
    proposal.ids=proposal.ids.filter(id=>lookup.has(id));
    if(!proposal.ids.length)return ask('La biblioteca ha cambiado. Pide otra selección.');
    const n=shelves.lists.push(proposal)-1;
    hide();saveShelves();
    if(a==='c24Play'){send('play',{ids:proposal.ids,id:proposal.ids[0],mix:false,playlist:'list-'+n});changePage('radio')}
    else{loadFilter('lists');listIndex=n;render(true)}break;
   }
   case 'c24Stats':Listening24.show();break;
   case 'c24Radio':changePage('fm');break;
   case 'c24Stop':send('stationStop');break;
  }
 }
 return {action,tags,matches,result,close,writerInfo,configureWriter};
})();
