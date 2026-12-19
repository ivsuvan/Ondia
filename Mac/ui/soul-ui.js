'use strict';
// El borrador sobrevive al cambio de página y de proveedor. Solo el texto
// validado pasa al reproductor y a la cola de guiones al pulsar Guardar.
const SoulPanel=(()=>{
 const example='Háblame como ese amigo que te graba una cinta para el viaje. Usa humor seco y ve al grano.\nSi conoces una anécdota del grupo, cuéntamela. Evita las frases de anuncio.';
 const tones={close:'Cercano',fun:'Con humor',night:'Nocturno',music:'Melómano'};
 let draft=null,saving=false,problem='';
 const current=()=>o().soul||'';
 function panel(){
  const profile=draft??current();
  const writer=o().engine==='remote'?'El servidor de Ondia':providerNames[o().writerProvider];
  const note=writer?writer+' recibirá estas pautas para escribir el guion. Evita datos privados.':
    'Con OpenAI, Gemini o el servidor de Ondia, el guionista recibirá el texto completo. Evita datos privados.';
  return card('Personalidad del DJ',pref('style','Tono de partida',tones)+
   `<div id="soulPanel">
    <div class="between"><label for="djSoul">Cómo quieres que te hable</label>
      <small id="soulCount"></small></div>
    <textarea id="djSoul" name="soul" maxlength="1200" rows="5" spellcheck="false" aria-describedby="soulNote soulSummary" placeholder="${esc(example)}">${esc(profile)}</textarea>
    <div id="soulSummary"></div>
    <p id="soulNote">${esc(note)}</p>
    <div class="soulActions">
     ${chip('soulExample','sparkles','Usar ejemplo')}
     ${chip('soulClear','trash-2','Borrar')}
     ${chip('soulUndo','','Deshacer')}
     ${chip('soulSave','check','Guardar','primary')}
    </div>
    <div id="soulStatus" role="status"></div>
   </div>`,'pencil');
 }
 function sync(){
  const field=$('#djSoul');if(!field)return;
  const text=field.value,dirty=text.trim()!==current();
  const traits=DJ.soulTraits(text);
  $('#soulCount').textContent=text.length+' / 1200';
  $('#soulSummary').replaceChildren();
  const count=DJ.vetoes(text).length;
  const tags=[tones[traits.style],traits.noJokes&&'Sin bromas',traits.noQuestions&&'Sin preguntas',
    count&&(count===1?'Una expresión excluida':count+' expresiones excluidas'),
    traits.energy&&'Con energía',traits.noStories&&'Sin anécdotas',traits.bias==='stories'&&'Anécdotas',traits.bias==='music'&&'Detalles musicales',
    traits.length==='short'&&'Breve',traits.length==='long'&&'Extendido'].filter(Boolean);
  if(tags.length){
   $('#soulSummary').textContent='DJ local';
   for(const tag of tags){
    const el=document.createElement('span');el.textContent=tag;$('#soulSummary').append(el);
   }
  }else if(!text.trim())$('#soulSummary').textContent='Prueba con «cercano», «humor seco», «al grano» o «sin bromas».';
  else $('#soulSummary').textContent='El DJ local mantendrá el tono de partida. Para interpretar estas pautas elige un guionista en la nube.';
  const find=name=>document.querySelector('[data-act="soul'+name+'"]');
  field.readOnly=saving;
  find('Save').disabled=saving||!dirty;
  find('Example').hidden=!!text.trim()||!!current();
  find('Clear').hidden=!current()||dirty;
  find('Undo').hidden=!dirty;
  for(const name of ['Example','Clear','Undo'])find(name).disabled=saving;
  $('#soulStatus').classList.toggle('issue',!!problem);
  $('#soulStatus').textContent=problem||(saving?'Guardando…':dirty?'Cambios sin guardar':current()?'Personalidad guardada':'');
 }
 function edit(value){
  draft=value;problem='';
  $('#djSoul').value=value??current();sync();
  $('#djSoul').focus({preventScroll:true});
 }
 async function action(a){
  if(saving||!$('#djSoul'))return;
  if(a==='soulExample')return edit(example);
  if(a==='soulUndo')return edit(null);
  if(a==='soulClear')return confirmDo('Borrar personalidad','El DJ volverá al tono de partida y a tus ajustes de duración y contenido.','soulDelete','','Borrar');
  if(a==='soulDelete')dismiss();
  if(!['soulSave','soulDelete'].includes(a))return;
  const value=a==='soulDelete'?'':$('#djSoul').value;
  saving=true;problem='';sync();
  try{
   const soul=await api.call('validateSoul',{value});
   draft=null;
   if(soul!==current())p.update({soul});
   if($('#djSoul'))$('#djSoul').value=soul;
   await p.saveNow();
   toast(soul?'Personalidad guardada para las próximas intervenciones.':'Personalidad borrada.');
  }catch(e){problem=e.message}
  finally{saving=false;sync()}
 }
 document.addEventListener('input',e=>{
  if(e.target.id==='djSoul'){draft=e.target.value;problem='';sync()}
 });
 document.addEventListener('keydown',e=>{
  if(e.target.id==='djSoul'&&e.key==='Enter'&&e.shiftKey&&(e.metaKey||e.ctrlKey)){
   e.preventDefault();if(!$('[data-act=soulSave]').disabled)void action('soulSave');
  }
 });
 return {panel,sync,action};
})();
