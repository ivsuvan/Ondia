'use strict';
(()=>{
 const trigger=$('#sendAudio'),picker=$('#audioPicker'),close=$('#castClose');
 const message=$('#castMessage'),detail=$('#castDetail'),help=$('#castHelp');
 const results=$('#castResults'),failure=$('#castError'),scan=$('#castScan'),stop=$('#castStop');
 const modes=$('#castModes'),description=$('#castExplanation');
 const ready='Enviar audio con Google Cast';
 let receivers=[],scanning=false,problem='',operation=null,serial=0,scanToken=0;
 const state=()=>window.CastAudio?.status()||{state:'idle'};
 const exception=(e,fallback)=>typeof e?.message==='string'&&e.message.trim()?e.message:fallback;

 function place(){
  if(!picker.open)return;
  const loc=trigger.getBoundingClientRect();
  picker.style.top=Math.round(loc.bottom+9)+'px';
  picker.style.left=Math.max(14,Math.min(innerWidth-picker.offsetWidth-14,Math.round(loc.right-232)))+'px';
 }
 function row(receiver){
  const button=document.createElement('button');
  button.type='button';
  button.innerHTML=I('speaker',21)+'<span dir="auto"></span>'+I('chevron-right',17);
  button.querySelector('span').textContent=receiver.name;
  button.addEventListener('click',()=>connect(receiver));
  return button;
 }
 function render(){
  const current=state(),mode=operation?.mode||current.state;
  const name=operation?.name||current.name||'dispositivo';
  const active=mode==='connected',joining=mode==='connecting',ending=mode==='stopping';
  const running=active||joining||ending;
  const tracks=window.player.options.castMode==='dj';
  modes.hidden=running;
  for(const button of modes.querySelectorAll('button')){
    button.setAttribute('aria-pressed',String((button.dataset.mode==='dj')===tracks))
  }
  description.textContent=tracks?
    'Cada locución y cada canción se envían por separado. Puedes saltar la voz y moverte por la pista. Sin mezclas ni fondos.':
    'El Mac envía la sesión con mezclas, voz y fondos. Los controles pueden tardar unos segundos en responder.';
  const label=active?'Enviando audio a '+name:joining?'Conectando con '+name:ending?'Dejando de enviar audio':ready;
  trigger.title=label;
  trigger.setAttribute('aria-label',label);
  trigger.dataset.cast=picker.dataset.cast=mode;
  if(!picker.open)return;
  const error=problem||(!running&&!scanning&&mode==='error'?current.error:'');
  failure.textContent=error||'';
  failure.hidden=!error;
  scan.hidden=running;
  scan.disabled=scanning;
  scan.innerHTML=I(scanning?'loader-circle':'refresh-cw',17)+(scanning?'Buscando…':'Buscar de nuevo');
  stop.hidden=!running;
  stop.disabled=ending;
  stop.innerHTML=I(joining?'x':'circle-stop',18)+(ending?'Desconectando…':joining?'Cancelar':'Dejar de enviar');
  const count=receivers.length;
  if(running){
    message.textContent=active?name:joining?'Conectando…':'Desconectando…';
    detail.textContent=active?(current.mode==='dj'?'DJ por pistas':'Emisión de radio')+' · Google Cast':name;
  }else{
    message.textContent=scanning?'Buscando dispositivos Google Cast':count?'Dispositivos Google Cast':error?'Google Cast':'No se encontraron dispositivos';
    detail.textContent='';
  }
  results.hidden=running||scanning||!count;
  help.hidden=running||scanning||count>0;
  if(!results.hidden&&!results.childElementCount)results.replaceChildren(...receivers.map(row));
  place();
 }
 async function search(){
  if(scanning||operation)return;
  problem='';receivers=[];results.replaceChildren();
  const token=++scanToken;
  scanning=true;render();
  try{
    if(!window.CastAudio)throw Error('Google Cast no está disponible en esta versión de Ondia.');
    if(state().state==='error')await window.CastAudio.stop();
    if(token!==scanToken)return;
    const found=await window.CastAudio.scan();
    if(token===scanToken)receivers=found.filter(r=>r?.id!=null&&typeof r.name==='string'&&r.name.trim());
  }catch(e){
    if(token===scanToken)problem=exception(e,'No se pudo buscar en la red local.');
  }finally{
    if(token===scanToken){scanning=false;render()}
  }
 }
 async function connect(receiver){
  if(operation)return;
  const token=++serial;
  operation={mode:'connecting',name:receiver.name};
  problem='';render();stop.focus();
  try{await window.CastAudio.start(receiver.id)}
  catch(e){
   if(token===serial)problem=exception(e,'No se pudo conectar con el receptor.');
  }finally{
   if(token===serial){
    operation=null;render();
    if(!picker.open&&problem)toast(problem);
    else if(picker.open&&stop.hidden)scan.focus();
   }
  }
 }
 async function disconnect(){
  if(operation?.mode==='stopping')return;
  ++serial;
  operation={mode:'stopping',name:operation?.name||state().name};
  problem='';render();
  try{await window.CastAudio.stop()}
  catch(e){problem=exception(e,'No se pudo detener el envío de audio.')}
  finally{
   operation=null;
   if(!problem&&state().state==='idle'&&picker.open)picker.close();
   render();
   if(problem&&!picker.open)toast(problem);
   else if(picker.open)close.focus();
  }
 }
 trigger.addEventListener('click',()=>{
  problem='';
  picker.showModal();
  trigger.setAttribute('aria-expanded','true');
  if(operation||['connected','connecting'].includes(state().state))render();
  else search();
 });
 // Las teclas del selector no deben alterar el transporte ni la vista detrás del diálogo.
 trigger.addEventListener('keydown',e=>e.stopPropagation());
 modes.addEventListener('click',e=>{
   const mode=e.target.closest('button')?.dataset.mode;
   if(operation||modes.hidden||!['radio','dj'].includes(mode))return;
   window.player.update({castMode:mode});render()
 });
 picker.addEventListener('keydown',e=>e.stopPropagation());
 picker.addEventListener('click',e=>{
   if(e.target!==picker)return;
   const box=picker.getBoundingClientRect();
   if(e.clientX<box.left||e.clientX>box.right||e.clientY<box.top||e.clientY>box.bottom)picker.close();
 });
 picker.addEventListener('close',()=>{
   ++scanToken;scanning=false;
   trigger.setAttribute('aria-expanded','false');
   trigger.focus({preventScroll:true});
 });
 close.innerHTML=I('x',19);
 close.addEventListener('click',()=>picker.close());
 scan.addEventListener('click',search);
 stop.addEventListener('click',disconnect);
 window.addEventListener('resize',place);
 window.addEventListener('castchange',()=>{
   if(!operation&&state().state==='error'&&!picker.open)toast(state().error||'Se perdió la conexión con Google Cast.');
   render();
 });
 render();
})();
