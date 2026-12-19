'use strict';
const StudioPanel=(()=>{
 const local=()=>o().studioMode!=='server';
 const column=mode=>mode==='server'?'studioServerVoice':'studioLocalVoice';
 const savedVoice=mode=>o()[column(mode)]||'default';
 const conn=()=>cfg.studio||{};
 const label='La primera intervención puede tardar mientras se carga el modelo.';
 const defaultText='Llevaba toda la mañana tarareándola. Y ahora te toca a ti.';
 let serial=0,trial=defaultText,phase='',timer=null,start=0;
 api.on('labProgress',s=>{
   phase=s.foreground?s.speech:'';
   if(p.trialPending)updateTrial();
 });
 function endpoint(){
   const c=conn(),key=c.hasKey?' · Clave guardada':'',pin=c.hasPin?' · PIN guardado':'';
   const title=c.ondia?'VoxCPM2 compartido':c.voiceStudio?'VoiceStudio':c.phone?'VoiceStudio en el móvil':'Servidor de voz';
   return `<div class="studioEndpoint">
     <div class="row"><span class="bubble">${I('server',20)}</span>
       <div class="grow"><b>${c.connected?title:'Conecta VoiceStudio'}</b>
       <p>${c.connected?esc(c.url)+key+pin:'Usa un perfil de VoiceStudio o las voces de otro Mac con Ondia.'}</p></div></div>
     <div class="actions">${chip('soundLabSetup',c.connected?'settings':'link-2',c.connected?'Configurar':'Conectar',c.connected?'':'primary')}
       ${c.connected?chip('soundLabTest','refresh-cw','Comprobar')+btn('soundLabErase','trash-2','Olvidar conexión','danger'):''}</div>
   </div>`
 }
 function panel(){
   const c=conn(),capable=local()||c.ondia||c.voiceStudio;
   const desktop=!local()&&c.voiceStudio&&!c.ondia;
   const foot=local()?'La prueba se genera en este Mac.':'El servidor de voz recibirá este texto.';
   return pref('studioMode','Origen',{local:'VoxCPM2 en este Mac',server:'VoiceStudio u otro servidor'})+
     (local()?'<div id="ondiaLab"></div>':endpoint())+
     (desktop?pref('studioModel','Motor de VoiceStudio',{'tts-1':'Activo en VoiceStudio',voxcpm2:'VoxCPM2',omnivoice:'OmniVoice'},'El motor debe estar instalado en el servidor.'):'')+
     `<div id="studioTools">
     <div class="pref"><div class="grow"><b>Voz</b><p id="voiceInfo" role="status"></p></div>
     <select id="voice" aria-label="Voz" data-opt="voice"><option value="default">Predeterminada</option></select></div>
     ${local()||c.phone?'':`<details class="studioManual"><summary>Usar otro identificador</summary>${field('voice','Nombre o ID del perfil','default',160)}</details>`}
     ${capable?pref('dialect','Acento',{'es-ES':'Castellano de España',sur:'Sur de España',canarias:'Canarias',libre:'Libre'},'El resultado depende del perfil y del motor.')+
       pref('expression','Interpretación',{natural:'Natural',soft:'Íntima',bold:'Enérgica'},'El DJ adapta el tono al guion y a su personalidad.') : ''}
     ${scale('rate','Velocidad de voz',.85,1.15,.05,undefined,'×')}
     <label class="field">Texto de prueba<input id="studioText" maxlength="200" value="${esc(trial)}" placeholder="Escribe una frase para escucharla"></label>
     <div class="row trial">${chip('soundLabPreview','play','Probar voz','subtle')}
       <small>${foot}${o().writer?' El guionista elegido puede consumir créditos.':''}</small></div>
     <p id="trialStatus" role="status" aria-live="polite"></p>
     </div>`
 }
 function updateTrial(){
   const button=$('[data-act=soundLabPreview]');
   if(!p.trialPending||!button){clearInterval(timer);timer=null;start=0}
   if(!button)return;
   const status=$('#trialStatus');
   if(p.trialPending&&!timer){
     start=Date.now();timer=setInterval(updateTrial,1000);
   }
   if(status){
     const line=local()?phase||'Preparando la prueba…':'Esperando al servidor de voz…';
     status.textContent=p.trialPending?line+' · '+Math.floor((Date.now()-start)/1000)+' s':
       p.trialError|| (p.voice?.preview?'Reproduciendo la prueba.':'');
   }
   const text=p.trialPending?'Cancelar prueba':p.voice?.preview?'Detener prueba':'Probar voz';
   if(button.textContent!==text){
     button.innerHTML=I(p.trialPending?'x':p.voice?.preview?'circle-stop':'play',16)+text
   }
 }
 function updateSelect(value){
   const el=$('#voice');
   if(!el||o().engine!=='studio')return;
   el.value=value;
   if(el.selectedIndex<0)el.add(new Option(value,value,true,true));
   const manual=$('#studioTools input[data-opt=voice]');if(manual)manual.value=value;
 }
 function choose(v){
   const id=v.trim()||'default';
   p.update({voice:id,[column(o().studioMode)]:id});
   updateSelect(id)
 }
 function mode(v){
   p.update({studioMode:v,voice:savedVoice(v)});
   screenPage(true)
 }
 async function voices(check=false,known){
   const el=$('#voice'),info=$('#voiceInfo'),tools=$('#studioTools');
   if(!el||!info||!tools)return;
   const token=++serial,mode=o().studioMode,live=()=>token===serial&&el.isConnected&&mode===o().studioMode;
   info.textContent='Consultando las voces…';
   try{
     if(!local()&&!conn().connected){
       tools.hidden=true;return;
     }
     if(local()){
       const state=await api.call('labState');
       if(!live())return;
       if(!state?.installed){tools.hidden=true;return}
     }
     tools.hidden=false;
     const list=known||await api.call('voices',{engine:'studio',studioMode:mode});
     if(!live())return;
     const n=list.filter(v=>v.id!=='default').length;
     el.replaceChildren(...list.map(v=>new Option(v.name+(v.lang?' · '+v.lang:''),v.id)));
     if(local()&&!list.some(v=>v.id===o().voice))choose('default');
     else updateSelect(o().voice||'default');
     info.textContent=local()?label:conn().phone?'Mantén abierta la API de VoiceStudio en el teléfono. Se usará la voz seleccionada allí.':!n?'Puedes elegir un perfil por su ID.':
       n===1?'Un perfil disponible.':n+' perfiles disponibles.';
     if(check)toast('Conexión comprobada. No se ha generado audio.')
   }catch(e){
     if(!live())return;
     updateSelect(o().voice||'default');
     info.textContent=e.message;
     if(check)toast(e.message)
   }
 }
 function profileChange(id){
   const active=o().engine==='studio'&&local();
   const change={studioRevision:Date.now()};
   if(id){
     change.studioLocalVoice=id;
     if(active)change.voice=id
   }
   if(active){
     p.update(change);updateSelect(o().voice);void voices()
   }else{
     Object.assign(o(),change);p.save()
   }
 }
 window.addEventListener('labVoices',e=>profileChange(e.detail?.id));
 document.addEventListener('input',e=>{if(e.target.id==='studioText')trial=e.target.value});
 function connectDialog(){
   const c=conn();
   popup('Conectar el estudio',`<form id="studioForm" autocomplete="off">
    <label>URL base<input required name="url" type="text" spellcheck="false" maxlength="1024" value="${esc(c.url||'http://127.0.0.1:3900')}"></label>
    <p>VoiceStudio suele usar el puerto 3900. Para otro Mac, copia la dirección que aparece al compartir las voces en Ondia.</p>
    <label>Clave de API o código de Ondia · Opcional<input type="password" name="token" autocomplete="new-password" maxlength="2048" placeholder="Clave de este servidor"></label>
    <label>PIN de VoiceStudio · Opcional<input name="pin" inputmode="numeric" pattern="[0-9]{6}" type="password" autocomplete="new-password" placeholder="Seis cifras" maxlength="6"></label>
    <p>Las claves se cifran con el llavero de este Mac. ${c.connected?'Vuelve a escribirlas al guardar. ':''}Usa HTTP solo en redes privadas de confianza. El servidor recibe el guion para crear cada locución.</p>
    <p id="studioValid" role="status" class="accent"></p>
    <div class="actions end">${chip('close','','Cancelar')}<button class="chip primary" type="submit">Probar y guardar</button></div>
   </form>`,true);
   const form=$('#studioForm'),fields=form.elements;
   fields.url.select();
   fields.url.addEventListener('input',()=>{fields.token.value='';fields.pin.value=''});
   form.addEventListener('submit',async e=>{
     e.preventDefault();
     const msg=$('#studioValid'),button=form.querySelector('button[type=submit]');
     const data=Object.fromEntries(new FormData(form));
     msg.textContent='Comprobando sin generar audio…';button.disabled=true;
     for(const field of fields)field.disabled=true;
     try{
       const result=await api.call('studioSave',data);
       if(form.isConnected)dismiss();
       sync(result,false);
     }catch(err){
       for(const field of fields)field.disabled=false;
       msg.textContent=err.message;
       if(!form.isConnected)toast(err.message)
     }
   })
 }
 function sync(result,removed){
   const same=!removed&&!result.config.studio.phone&&conn().url===result.config.studio.url;
   cfg=result.config;
   const changes={studioServerVoice:same?savedVoice('server'):'default',studioModel:same?o().studioModel:'tts-1',studioRevision:Date.now()};
   if(o().engine==='studio'&&!local()){
     p.update({...changes,voice:changes.studioServerVoice});
     if(page==='dj')screenPage(true);
   }else{
     Object.assign(o(),changes);p.save()
   }
   toast(removed?'Se ha olvidado la conexión del estudio.':'Estudio conectado. Prueba la voz antes de empezar.')
 }
 async function action(a){
   if(a==='soundLabSetup')connectDialog();
   if(a==='soundLabTest')await voices(true);
   if(a==='soundLabErase')confirmDo('Olvidar el estudio','Se borran del Mac la conexión y las claves guardadas. Se conservan las voces del servidor.','soundLabRemove','','Olvidar');
   if(a==='soundLabRemove'){
     dismiss();sync(await api.call('studioSave',{remove:true}),true)
   }
   if(a==='soundLabPreview'){
     if(p.trialPending||p.voice?.preview){p.silence();updateTrial();return}
     if(!trial.trim()){toast('Escribe una frase de prueba.');$('#studioText')?.focus();return}
     toast('Preparando la voz…');
     try{await p.speak(true,'',trial)}finally{updateTrial()}
   }
 }
 return {panel,voices,savedVoice,mode,choose,action,updateTrial};
})();

