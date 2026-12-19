'use strict';
(()=>{
 const css=document.createElement('style');css.textContent=`
 #ondiaLab{border-radius:14px;background:var(--fog);padding:14px 16px;margin:2px 0 8px;overflow-wrap:anywhere}
 #ondiaLab .labHeader{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
 #ondiaLab .labHeader .grow{min-width:145px}#ondiaLab p{margin:4px 0;line-height:1.45;font-size:12.5px}
 #ondiaLab summary{cursor:pointer;font-size:13px;font-weight:600;list-style-position:inside;padding:10px 0}
 #ondiaLab details{border-top:1px solid var(--line);margin-top:7px}
 #ondiaLab details+details{margin-top:0}#ondiaLab .field{font-size:12px;margin:9px 0}
 #ondiaLab .field input,#ondiaLab .field select{background:var(--panel);font-size:13px;min-width:0}
 #ondiaLab .trio{display:grid;grid-template-columns:repeat(auto-fit,minmax(125px,1fr));gap:7px}
 #ondiaLab .trio .field{margin-bottom:0}#ondiaLab label{cursor:pointer}
 #ondiaLab .consent{font-size:12px;display:block;margin:10px 0}
 #ondiaLab .actions{margin:9px 0;gap:6px}#ondiaLab .chip{font-size:12px;padding:7px 10px}
 #ondiaLab .listProfile{display:flex;align-items:center;gap:10px;border-top:1px solid var(--line);padding:7px 0;font-size:13px}
 #ondiaLab audio{width:100%;margin-top:8px;height:40px}
 #labSample{background:var(--panel);padding:11px 12px;border-radius:12px}
 #labSample .cut{background:var(--line);margin:9px 0 6px;height:5px;border-radius:4px;overflow:hidden}
 #labSample .cut i{display:block;background:var(--accent);height:100%;border-radius:4px;min-width:2px}
 #labLength{font-variant-numeric:tabular-nums;font-size:12px;line-height:1.55}
 #labSample .actions{margin:0;justify-content:space-between}
 #ondiaLab .copy{display:block;color:var(--text);user-select:all;cursor:text;background:var(--panel);font:13px ui-monospace,monospace;border-radius:8px;padding:9px}
 #ondiaLab .progress{display:block;min-height:0}#ondiaLab .progress:empty{display:none}
 #ondiaLab .progress:not(:empty){margin-top:7px}#ondiaLab .hint{font-size:12px;color:var(--accent)}
 #ondiaLab .progress[hidden],#ondiaLab [hidden]{display:none}
 #ondiaLab .labHeader .bubble{width:37px;height:37px;border-radius:12px}
 `;document.head.append(css);
 let card=null,latest=null,blob='',codeTimer,nonce='',previewing=false,sample='';
 const q=s=>card?.querySelector(s);
 const button=(action,label,primary=false)=>`<button type="button" class="chip ${primary?'primary':''}" data-lab="${action}">${esc(label)}</button>`;
 const selector=(id,title,options)=>`<label class="field">${title}<select id="lab${id}">${Object.entries(options).map(([v,n])=>`<option value="${esc(v)}">${esc(n)}</option>`).join('')}</select></label>`;
 const notify=id=>window.dispatchEvent(new CustomEvent('labVoices',{detail:{id}}));
 function resetSample(){
  if(sample){q('#labSample audio')?.pause();URL.revokeObjectURL(sample);sample=''}
  if(q('#labSample')){q('#labSample').hidden=true;q('#labSample').replaceChildren()}
 }
 function displaySample(a){
  clear();resetSample();
  const el=q('#labSample'),time=s=>{
   const t=Math.round(s*10);
   return Math.floor(t/600)+':'+String(Math.floor(t/10)%60).padStart(2,'0')+','+t%10;
  };
  const full=a.duration===a.sourceDuration;
  el.innerHTML=`<div class="actions"><b>${full?'Grabación completa':'Fragmento elegido'}</b>
   ${a.count>1?button('another','Otro fragmento'):''}</div>
   <div class="cut" aria-hidden="true"><i></i></div><div id="labLength" role="status"></div>
   <audio controls preload="metadata" aria-label="Escuchar la referencia de voz"></audio>`;
  el.hidden=false;
  const fill=q('.cut i');
  fill.style.marginLeft=100*a.start/a.sourceDuration+'%';
  fill.style.width=100*a.duration/a.sourceDuration+'%';
  q('#labLength').textContent=(a.count>1?'Opción '+a.number+' de '+a.count+' · ':'')+
   (full?'':time(a.start)+' – '+time(a.start+a.duration)+' de '+time(a.sourceDuration)+' · ')+
   a.duration.toFixed(1).replace('.',',')+' s';
  sample=URL.createObjectURL(new Blob([a.data],{type:'audio/wav'}));
  q('#labSample audio').src=sample;
 }
 function clear(){
  nonce='';clearTimeout(codeTimer);
  const button=q('[data-lab=preview]');if(button)button.textContent='Generar prueba';
  const code=q('#labCode');if(code){code.textContent='';code.hidden=true;const show=q('[data-lab=show]');if(show)show.textContent='Ver clave'}
  if(blob){q('#labListen audio')?.pause();URL.revokeObjectURL(blob);blob=''}
  if(q('#labListen'))q('#labListen').replaceChildren();
 }
 function draw(s){
  if(!card?.isConnected)return;
  const previous=latest;latest=s;
  const changed=previous&&previous.installed!==s.installed;
  const top=`<div class="labHeader"><span class="bubble">${I('mic',19)}</span><div class="grow"><b>VoxCPM2</b>
   <p>${s.installed?'Modelo instalado · Audio local a 48 kHz':'4,96 GB de modelo · Apple Silicon · macOS 14 o posterior'}</p></div>
   ${s.installed?'':s.busy?button('cancel','Detener'):s.canInstall?button('install','Instalar en este Mac',true):''}</div>
   <p class="progress" role="status">${esc(s.message)}</p>
   ${s.busy?`<progress value="${s.progress}" max="1" aria-label="Instalación"></progress>`:''}
   ${!s.installed&&!s.busy?`<p>Reserva 9 GB de disco. Recomendamos 16 GB de memoria. El motor y Python quedan dentro de los datos de Ondia.</p>`:''}
   ${!s.installed&&!s.busy&&s.partial?`<div class="actions">${button('remove','Borrar descarga')}</div>`:''}
   <p class="progress hint" role="status">${s.speech&&!s.foreground?'DJ en segundo plano · ':''}${esc(s.speech)}</p>`;
  if(!q('.labTop')||changed){
   clear();resetSample();card.innerHTML=`<div class="labTop"></div>${s.installed?designer():'<details><summary>Escuchar a Luna antes de descargar</summary><audio controls preload="none" aria-label="Muestra sintética de Luna" src="voces/luna.wav"></audio><p>Esta es la referencia que utiliza el motor para crear las frases de Luna.</p></details>'}<p id="labMsg" role="status" class="progress hint"></p>`;
  }
  q('.labTop').innerHTML=top;
  if(s.installed){
   if(!previous||changed||previous.sharing!==s.sharing||!q('#labLink').children.length)sharing(s);
   if(!previous||changed||JSON.stringify(previous.profiles)!==JSON.stringify(s.profiles)||!q('#labOwn').children.length)
    q('#labOwn').innerHTML=s.profiles.map(v=>`<div class="listProfile"><span class="grow">${esc(v.name)}</span><button type="button" class="chip" data-lab="export" data-profile="${esc(v.id)}">Exportar</button><button type="button" class="chip" data-lab="delete" data-profile="${esc(v.id)}">Eliminar</button></div>`).join('');
  }
  if(changed)notify('');
 }
 function designer(){
  return `<details id="labCreate"><summary>Crear una voz propia</summary>
   <label class="field">Nombre del perfil<input id="labName" maxlength="38" placeholder="Mi voz de radio" autocomplete="off"></label>
   ${selector('Type','Punto de partida',{design:'Diseñar una voz',clip:'Usar una grabación con permiso'})}
   <div id="labDesign"><div class="trio">
   ${selector('Tone','Voz',{'woman':'Femenina','man':'Masculina','person':'Neutra'})}
   ${selector('Age','Edad aparente',{'adult':'Adulta','young adult':'Joven adulta','mature':'Madura','older':'Mayor'})}
   ${selector('Color','Timbre',{'warm and clear':'Cálido','deep velvety':'Grave','bright and crisp':'Luminoso','slightly raspy':'Rasgado suave'})}</div>
   ${selector('Accent','Acento de referencia',{'Castilian Spanish from Spain':'Castellano de España','southern Spanish from Andalusia':'Andaluz','Spanish from the Canary Islands':'Canario','Spanish':'Libre'})}
   <label class="field">Matices de la voz · Opcional<input id="labNotes" maxlength="155" placeholder="Con una ligera sonrisa, como si compartiera un secreto"></label>
   <p>El acento es orientativo. Si buscas uno muy concreto, prueba con tu propia grabación.</p></div>
   <div id="labClip" hidden><p>Elige una grabación de hasta <b>2 minutos</b> con una sola voz y sin música. Ondia busca un fragmento claro en este Mac y conserva el original intacto.</p>
   <label class="consent"><input type="checkbox" id="labConsent"> Es mi voz o tengo permiso para reproducirla.</label>
   <div class="actions">${button('choose','Elegir audio')}<small>WAV, M4A, MP3, AIFF, CAF, FLAC o AAC</small></div>
   <div id="labSample" hidden></div></div>
   <div class="actions">${button('preview','Generar prueba',true)}<button type="button" class="chip" data-lab="stopPreview" hidden>Cancelar prueba</button><small>La primera vez puede tardar varios minutos.</small></div>
   <div id="labListen"></div><p class="hint" id="labEditMsg" role="status"></p></details>
   <details id="labShare"><summary>Compartir con Android</summary><div id="labLink"></div></details>
   <details><summary>Gestionar el modelo y mis perfiles</summary><div id="labOwn"></div>
   <div class="actions">${button('release','Liberar memoria')+button('remove','Retirar modelo')}</div>
   <p>Al liberar el motor se cierra la conexión del móvil. El DJ lo cargará de nuevo cuando necesite preparar una voz.</p></details>`;
 }
 function sharing(s){
  q('#labLink').innerHTML=s.sharing?`<p>En el móvil abre Mi DJ → Estudio de voces. Usa esta dirección y la clave de esta sesión.</p>
    <code class="copy">${esc(s.sharing)}</code><div class="actions">${button('show','Ver clave')+button('unshare','Dejar de compartir')}</div>
    <code class="copy" id="labCode" hidden></code><p>Mantén el Mac activo y Ondia abierta. Al dejar de compartir la clave caduca.</p>`:
    s.addresses.length?`<p>Genera la voz del móvil en este Mac. Conecta los dos dispositivos a una red privada de confianza o a tu VPN. La conexión HTTP local viaja sin cifrar.</p>
    ${selector('Address','Dirección de este Mac',Object.fromEntries(s.addresses.map(a=>[a,a])))}
    <div class="actions">${button('share','Compartir en esta red',true)+button('refresh','Actualizar')}</div>`:
    `<p>Conecta el Mac a una red privada para compartir la voz.</p>${button('refresh','Actualizar')}`;
  q('#labShare summary').textContent=s.sharing?'Compartiendo con Android · Activo':'Compartir con Android';
 }
 const clip=()=>q('#labType')?.value==='clip';
 const value=id=>q('#lab'+id)?.value.trim()||'';
 async function perform(b){
  const job=b.dataset.lab,owner=card;
  if(job==='stopPreview'){
   b.disabled=true;
   try{await api.call('labStopPreview')}catch(e){if(owner===card)q('#labEditMsg').textContent=e.message}
   finally{b.disabled=false}
   return;
  }
  const target=()=>q(b.closest('#labCreate')?'#labEditMsg':'#labMsg');
  if(target())target().textContent='';
  const editing=!!b.closest('#labCreate');
  if(editing&&owner.dataset.busy)return;
  if(editing){
   owner.dataset.busy='1';
   for(const el of owner.querySelectorAll('#labCreate button,#labType'))el.disabled=true;
  }
  b.disabled=true;
  try{
   if(job==='choose'||job==='another'){
    if(!q('#labConsent').checked)throw Error('Confirma que es tu voz o que tienes permiso para utilizarla.');
    const version=owner.dataset.version;
    target().textContent=job==='choose'?'Buscando un fragmento con voz…':'Cambiando de fragmento…';
    const a=await api.call(job==='choose'?'labChoose':'labAnother',{consent:true});
    if(owner!==card||version!==owner.dataset.version)return;
    target().textContent='';
    if(a)displaySample(a);
   }else if(job==='preview'){
    if(previewing)return;
    if(clip()&&(!q('#labConsent').checked||!sample))throw Error('Elige primero un audio con permiso.');
    q('#labSample audio')?.pause();clear();const description=[value('Accent'),value('Age')+' '+value('Tone'),value('Color'),value('Notes')].filter(Boolean).join(', ');
    previewing=true;b.textContent='Generando…';
    const cancel=q('[data-lab=stopPreview]');cancel.hidden=false;cancel.disabled=false;
    const version=card.dataset.version;
    let r;
    try{r=await api.call('labPreview',{fromClip:clip(),description,instructions:'Warm and conversational, close to the microphone'})}
    finally{previewing=false;b.textContent='Generar prueba';cancel.hidden=true}
    if(owner!==card||version!==card.dataset.version||!q('#labListen'))return;
    b.textContent='Generar otra prueba';
    nonce=r.nonce;blob=URL.createObjectURL(new Blob([r.data],{type:'audio/wav'}));
    q('#labListen').innerHTML=`<audio controls aria-label="Escuchar la prueba"></audio><div class="actions">${button('save','Guardar y elegir',true)+button('discard','Descartar')}</div>`;
    q('#labListen audio').src=blob;
   }else if(job==='save'){
    const r=await api.call('labSave',{nonce,name:value('Name')});
    clear();resetSample();notify(r.id);if(owner===card){q('#labName').value='';q('#labConsent').checked=false;q('#labCreate').open=false;q('#labMsg').textContent='Perfil guardado y seleccionado.'}
   }else if(job==='discard'){clear();resetSample();await api.call('labDiscard')}
   else if(job==='export'){
    const r=await api.call('labExport',{id:b.dataset.profile});
    if(r&&card===owner){
     const m=q('#labMsg');m.style.userSelect='text';
     m.textContent=r.duration<3?'WAV guardado. OmniVoice en Android necesita al menos 3 segundos de voz.':
       'WAV guardado. Impórtalo en OmniVoice en Android y transcribe solo el fragmento que escuches.'+
       (r.text&&r.duration<=10?' El texto original es «'+r.text+'»':'');
    }
   }
   else if(job==='delete'){if(await api.call('labDelete',{id:b.dataset.profile}))notify(o().voice===b.dataset.profile?'default':'')}
   else if(job==='show'){
    const code=q('#labCode');clearTimeout(codeTimer);
    const hide=()=>{code.hidden=true;code.textContent='';b.textContent='Ver clave'};
    if(!code.hidden)return hide();
    code.textContent=await api.call('labPairCode');code.hidden=false;b.textContent='Ocultar clave';codeTimer=setTimeout(hide,60000);
   }else if(job==='refresh'){
    const s=await api.call('labState');if(owner===card){draw(s);sharing(s)}
   }else{
    const action={install:'labInstall',remove:'labRemove',release:'labRelease',cancel:'labCancel',share:'labShare',unshare:'labShare'}[job];
    if(!action)return;
    const s=await api.call(action,{host:job==='share'?value('Address'):''});if(s&&owner===card){if(job==='release'){clear();resetSample()}draw(s)}
   }
  }catch(e){if(owner===card&&target())target().textContent=e.message}
  finally{
   b.disabled=false;
   if(editing){
    delete owner.dataset.busy;
    for(const el of owner.querySelectorAll('#labCreate button,#labType'))el.disabled=false;
   }
  }
 }
 function mount(){
  const target=document.getElementById('ondiaLab');if(target===card)return;
  if(card){clear();resetSample();api.call('labDiscard').catch(()=>{})}
  card=target;latest=null;if(!card)return;
  card.addEventListener('click',e=>{const b=e.target.closest('button[data-lab]');if(b)void perform(b)});
  card.addEventListener('play',e=>{
   for(const a of card.querySelectorAll('audio'))if(a!==e.target)a.pause();
  },true);
  card.addEventListener('input',e=>{
   if(!e.target.closest('#labCreate')||e.target.id==='labName')return;
   card.dataset.version=String(Number(card.dataset.version||0)+1);clear();
   if(e.target.id==='labType'||(e.target.id==='labConsent'&&!e.target.checked)){
    resetSample();api.call('labDiscard').catch(()=>{});
   }
   q('#labDesign').hidden=clip();q('#labClip').hidden=!clip();
   q('#labEditMsg').textContent='';
  });
  api.call('labState').then(s=>{if(card===target&&!latest)draw(s)}).catch(e=>{if(card===target)card.textContent=e.message});
 }
 api.on('labProgress',draw);
 new MutationObserver(mount).observe(document.querySelector('#stage'),{childList:true,subtree:true});mount();
})();
