'use strict';
const ElevenPanel=(()=>{
 const models={eleven_multilingual_v2:'Multilingual v2',eleven_v4:'Eleven v4',eleven_v3:'Eleven v3',eleven_flash_v2_5:'Flash v2.5'};
 let trial='Venga, sube el volumen. Esta te la sabes.',request=0;
 const valid=id=>/^[a-zA-Z0-9_-]{1,128}$/.test(id)&&!/^(sk[_-]|AIza|mgf_|fp_)/i.test(id);
 function panel(){
  return `<div id="elevenTools">
    ${keyLine('eleven')}
    <div class="elevenNote">
      <b>ElevenLabs · Cuenta propia</b>
      <p>ElevenLabs recibe el texto final. Al elegir una voz, el DJ puede preparar locuciones en segundo plano. Las pruebas y las locuciones consumen créditos, incluso si saltas la canción.</p>
    </div>
    ${pref('elevenModel','Modelo de voz',models,'Elige Flash para reducir la espera.')}
    <div class="pref">
      <div class="grow"><b>Voces de mi cuenta</b></div>
      ${chip('elevenRefresh','refresh-cw','Actualizar')}
    </div>
    <select id="voice" data-opt="voice" aria-label="Voz de ElevenLabs"><option value="">Elige una voz</option></select>
    <p id="elevenInfo" role="status"></p>
    <details class="studioManual"><summary>Usar un ID de voz</summary>
      <label class="field">ID de ElevenLabs<input id="elevenId" maxlength="128" type="text" autocomplete="off" spellcheck="false" placeholder="ID de voz de tu cuenta" value="${esc(o().elevenVoice)}"></label>
      ${chip('elevenManual','check','Usar esta voz')}
    </details>
    <label class="field">Texto de prueba<input id="elevenText" maxlength="200" value="${esc(trial)}" placeholder="Escribe una frase para escucharla"></label>
    <div class="row trial">${chip('elevenPreview','play','Probar voz','primary')}<small>Solo voz · Sin generar guion</small></div>
    <p id="elevenStatus" role="status"></p>
  </div>`;
 }
 function sync(){
  const b=$('[data-act=elevenPreview]');if(!b)return;
  const label=p.trialPending?'Cancelar prueba':p.voice?.preview?'Detener prueba':'Probar voz';
  if(b.textContent!==label)b.innerHTML=I(p.trialPending?'x':p.voice?.preview?'circle-stop':'play',16)+label;
  b.disabled=!(p.trialPending||p.voice?.preview||cfg.eleven&&valid(o().voice));
  $('#elevenStatus').textContent=p.trialPending?'ElevenLabs está preparando la voz…':p.trialError||(p.voice?.preview?'Reproduciendo la prueba.':'');
 }
 function select(id){
  const el=$('#voice');if(!el)return;
  el.value=id;
  if(el.selectedIndex<0)el.add(new Option('ID · '+id,id,true,true));
  $('#elevenId').value=id;sync();
 }
 function choose(id){
  if(!cfg.eleven){toast('Guarda tu clave de ElevenLabs.');return}
  if(!valid(id)){toast('Comprueba el ID de la voz. La clave de API se guarda por separado.');return}
  if(o().voice!==id)p.update({voice:id,elevenVoice:id});
  select(id)
 }
 async function voices(){
  const el=$('#voice'),info=$('#elevenInfo'),n=++request;
  if(!el||!info)return;
  const fresh=()=>n===request&&el.isConnected&&o().engine==='eleven';
  const refresh=$('[data-act=elevenRefresh]');
  const manual=$('[data-act=elevenManual]');
  select(o().voice||'');refresh.disabled=el.disabled=true;manual.disabled=!cfg.eleven;
  if(!cfg.eleven){info.textContent='Guarda la clave directa de ElevenLabs para consultar tus voces.';return}
  info.textContent='Consultando tus voces…';
  try{
   const list=await api.call('voices',{engine:'eleven'});
   if(!fresh())return;
   const blank=new Option('Elige una voz','');blank.disabled=true;
   el.replaceChildren(blank,...list.map(v=>new Option(v.name+(v.lang?' · '+v.lang:''),v.id)));
   select(o().voice||'');
   info.textContent=list.length?(list.length===1?'Una voz disponible.':list.length+' voces. Tus voces propias y las de España aparecen primero.'):'No hay voces disponibles. Puedes introducir un ID.';
  }catch(e){if(fresh())info.textContent=e.message+' También puedes usar un ID de voz.'}
  finally{if(fresh()){refresh.disabled=false;el.disabled=el.options.length<2;sync()}}
 }
 async function action(a){
  if(a==='elevenRefresh')return voices();
  if(a==='elevenManual'){choose($('#elevenId').value.trim());return}
  if(a==='elevenPreview'){
   if(p.trialPending||p.voice?.preview){p.silence();sync();return}
   if(!trial.trim()){toast('Escribe una frase de prueba.');$('#elevenText')?.focus();return}
   try{await p.speak(true,'',trial)}finally{sync()}
  }
 }
 document.addEventListener('input',e=>{if(e.target.id==='elevenText')trial=e.target.value});
 return {panel,voices,choose,sync,action};
})();
