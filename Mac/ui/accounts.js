// SPDX-License-Identifier: GPL-3.0-only
'use strict';
const Accounts=(()=>{
 const providers={chatgpt:'ChatGPT',google:'Gemini · Google Cloud',gemini:'Gemini · API',grok:'Grok · API',openai:'OpenAI · API'};
 const descriptions={
  chatgpt:'Escribe con el plan de ChatGPT si tu cuenta tiene acceso. Para locutar, elige un motor en Voz.',
  google:'Requiere un proyecto propio con la API de Gemini activa y un cliente OAuth de escritorio. El consumo se asigna al proyecto de Google Cloud.',
  gemini:'Usa la clave de un proyecto de Google AI Studio. Las peticiones consumen la cuota de ese proyecto.',
  grok:'Necesitas una clave de la consola de xAI. La facturación de la API es independiente de tu suscripción de Grok.',
  openai:'Usa el saldo de la API de OpenAI. La suscripción de ChatGPT se gestiona por separado.'
 };
 const links={openai:'openaiKey',gemini:'studioKey',grok:'grokKey',google:'cloud'};
 const button=(a,title,id='',primary=false)=>`<button type="button" class="chip ${primary?'primary':''}" data-ai="${a}" data-provider="${esc(id)}">${esc(title)}</button>`;
 const groups=body=>`<div class="aiTools">${body}</div>`;
 const fmt=n=>Number(n||0).toLocaleString('es-ES');
 const time=t=>new Date(t).toLocaleString('es-ES',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'});
 let chosen='chatgpt',pending='',seq=0;
 function variety(){
  return pref('scriptVariety','Variedad de guiones',{auto:'Automática',save:'Ahorro',balanced:'Equilibrada',fresh:'Máxima variedad'},
    ({save:'Aprovecha guiones compatibles de esta sesión. Evita repetir el último.',
      balanced:'Deja pasar más canciones antes de recuperar una presentación.',
      fresh:'Pide un guion nuevo en cada turno. Puede consumir más solicitudes.'})[o().scriptVariety]||
     'Ajusta la reutilización al margen de solicitudes conocido. Si se desconoce, usa Equilibrada.');
 }
 function stats(s){
  const d=s.today||{},w=s.week||{};
  const row=(title,k)=>`<tr><th scope="row">${title}</th>${[d,w].map(x=>`<td>${k==='tokens'&&!x.reported?'—':fmt(x[k])}</td>`).join('')}</tr>`;
  const quota=Object.entries(s.limits||{}).map(([k,v])=>`<div>${k==='requests'?'Solicitudes':'Tokens'} disponibles · ${fmt(v.remaining)}${v.limit?' de '+fmt(v.limit):''}${v.reset?' · reinicio '+esc(v.reset):''}</div>`).join('');
  const used=(d.script||0)+(d.voice||0);
  return card('Uso en este Mac',`<table class="aiUsage"><thead><tr><th>Solicitudes</th><th>Hoy</th><th>7 días</th></tr></thead><tbody>
    ${row('Guion y listas','script')}${chosen==='chatgpt'?'':row('Voz','voice')}${row('Fallidas','errors')}${row('Por límite','limited')}${row('Tokens comunicados','tokens')}</tbody></table>
    <p>Incluye pruebas e intervenciones preparadas. Cuenta las solicitudes de esta conexión, incluso si cambias de cuenta.</p>
    <form id="aiCap" class="aiBudget"><label>Tope diario en Ondia<input aria-label="Tope diario" type="number" min="0" max="99999" required name="cap" value="${s.cap||0}"></label>
    <button class="chip">Aplicar</button></form>
    ${s.cap?`<progress max="${s.cap}" value="${Math.min(s.cap,used)}"></progress><p>${fmt(used)} de ${fmt(s.cap)} solicitudes · Se reinicia a medianoche.</p>`:'<p>Sin tope diario. Introduce 0 para quitarlo.</p>'}
    <div class="aiQuota">${quota?'Última respuesta · '+time(s.last)+quota:'El proveedor no ha comunicado la cuota disponible.'}</div>
    ${s.retryAt>Date.now()?`<p>Próximo intento a partir de ${time(s.retryAt)}.</p>`:''}
    ${s.blocked?`<p role="status">${esc(s.blocked)}</p>`+button('resume','Reanudar'):''}
    ${groups(button('link','Consultar uso en el proveedor',chosen)+button('stats','Actualizar'))}`);
 }
 function panel(){
  const id=chosen,s=cfg.ai?.[id]||{},active=!!cfg[id],auth=id==='google'||id==='chatgpt',v=id!=='chatgpt';
  const a=o(),ready=s.checked&&active,writing=a.writerProvider===id&&a.engine!=='remote',speaking=a.engine===id;
  const caption=s.locked?'Llavero bloqueado':s.denied?'Faltan permisos':active?([401,403].includes(s.status)?'Acceso rechazado':ready?'Comprobado · '+time(s.checked):auth?'Sesión iniciada':'Clave guardada'):'Sin conectar';
  let controls='';
  if(auth){
   if(pending)controls=button('cancel','Cancelar inicio de sesión');
   else if(active)controls=button('logout','Cerrar sesión en este Mac');
   else controls=button('start',id==='chatgpt'?'Continuar con ChatGPT':'Conectar con Google','',true);
   if(s.registered&&!pending)controls+=button('confirmForget','Olvidar cuenta');
  }else controls=chip('key','key-round',active?'Cambiar clave':'Guardar clave',active?'':'primary',id)+
   (active?chip('deleteKey','trash-2','Borrar','',id):'');
  if(active)controls+=button('check',id==='chatgpt'?'Consultar modelos':'Comprobar acceso');
  if(links[id]&&!active)controls+=button('link',auth?'Crear cliente OAuth':'Obtener clave',links[id]);
  const model=id==='chatgpt'&&active&&s.models?.length?option('Modelo',`<select aria-label="Modelo de ChatGPT" id="aiModel">${opts(Object.fromEntries(s.models.map(m=>[m.id,m.name])),s.model)}</select>`):'';
  const roles=active?`<div class="aiRoles">
    ${option('Guion',button('writer',writing?'Usar guion local':'Activar guion'),writing?'Activo':a.engine==='remote'?'Cambia primero el motor de voz del servidor.':'Se enviarán los datos de las canciones y tus pautas del DJ.')}
    ${v?option('Voz',button('speaker',speaking?'Elegir voz':'Activar y elegir voz'),speaking?'Activa · '+a.voice:'La síntesis puede generar cargos.'):''}${model}</div>`:'';
  return `<div class="aiPanel">${card('',`<div class="aiService"><select id="aiSelect" aria-label="Proveedor y conexión">${opts(providers,id)}</select>
    <span>${v?'Guion y voz':'Solo guion'}</span></div>
    <p>${descriptions[id]}</p><strong class="aiState" data-ready="${active}">${esc(caption)}${s.email?' · '+esc(s.email):''}${s.project?' · '+esc(s.project):''}</strong>
    ${groups(controls)}${roles}`)}${stats(s)}</div>`;
 }
 async function run(action,data={},id=chosen){
  const order=++seq;
  try{
   if(action==='login'){pending=id;screenPage(true)}
   const res=await api.call('account',{action,id,...data});
   if(!res?.config)return;
   if(action!=='stats'||order===seq)cfg=res.config;
   if(['login','logout','model'].includes(action)){
    p.resetCabin();
    if(action==='logout'){
     if(o().writerProvider===id)Object.assign(o(),{writerProvider:'local',writer:false,research:false});
     if(o().engine===id)Object.assign(o(),{engine:'system',voice:''});
     p.save();
    }
   }
   if(res.warning)toast(res.warning);
   else if(action==='check')toast('Acceso al catálogo comprobado.');
  }catch(e){toast(e.message)}
  finally{
   if(action==='login')pending='';
   if(action!=='link'&&page==='dj'&&key==='accounts')screenPage(true);
  }
 }
 function googleForm(){
  popup('Conectar con Google',`<form id="aiGoogle" autocomplete="off">
   <p>Utiliza un proyecto propio con la API de Gemini habilitada. Google pedirá el permiso amplio de Google Cloud. Ondia solo lo usa para Gemini. El proyecto puede generar cargos.</p>
   <label>ID del proyecto<input required name="project" placeholder="mi-radio-personal"></label>
   <label>Cliente OAuth de escritorio<input required name="client" placeholder="…apps.googleusercontent.com"></label>
   <label>Secreto del cliente, si se requiere<input type="password" name="clientSecret" autocomplete="new-password"></label>
   <div class="actions end">${chip('close','','Cancelar')}<button class="chip primary" type="submit">Continuar en Google</button></div></form>`);
 }
 document.addEventListener('change',e=>{
  if(e.target.id==='aiSelect'){chosen=e.target.value;screenPage(true)}
  if(e.target.id==='aiModel')void run('model',{model:e.target.value});
 });
 document.addEventListener('click',e=>{
  const b=e.target.closest('[data-ai]');if(!b)return;
  const {ai:action,provider}=b.dataset;
  if(action==='link')return void run('link',{},provider);
  if(action==='start'){
   if(chosen==='google'&&!cfg.ai?.google?.registered)return googleForm();
   return void run('login');
  }
  if(action==='confirmForget')return popup('Olvidar cuenta',`<p>Se eliminará el acceso a ${esc(providers[chosen])} de este Mac. Para volver a usarlo tendrás que autorizarlo de nuevo.</p>${groups(chip('close','','Cancelar')+button('forget','Olvidar cuenta',chosen))}`);
  if(action==='forget'){dismiss();return void run('logout',{forget:true},provider)}
  if(action==='writer'){
   if(o().engine==='remote')return navigate('dj','voice');
   return applied('writerProvider',o().writerProvider===chosen?'local':chosen);
  }
  if(action==='speaker')return o().engine===chosen?navigate('dj','voice'):useEngine(chosen);
  if(action==='show'){chosen=provider;return navigate('dj','accounts')}
  void run(action);
 });
 document.addEventListener('submit',e=>{
  if(!['aiCap','aiGoogle'].includes(e.target.id))return;
  e.preventDefault();const data=Object.fromEntries(new FormData(e.target));
  if(e.target.id==='aiCap')return void run('cap',{cap:Number(data.cap)});
  dismiss();void run('login',data,'google');
 });
 function sync(){
  const current=++seq;
  api.call('account',{action:'stats',id:chosen}).then(res=>{
   const el=$('.aiPanel');
   if(current!==seq||!el||!res?.config||JSON.stringify(res.config.ai)===JSON.stringify(cfg.ai))return;
   cfg=res.config;el.outerHTML=panel();
  }).catch(()=>{});
 }
 return {panel,variety,sync,link:id=>button('show','Cuentas y uso',id)};
})();
