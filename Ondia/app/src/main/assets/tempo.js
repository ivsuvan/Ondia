'use strict';
// Esta vista se abre desde cualquier tema, aunque no participe en una mezcla.
window.TempoPanel=(()=>{
 const phone=!!document.getElementById('main');
 const trackFor=id=>phone?lookup.get(id):player.tracks.get(id);
 let active=null,request=0,timeout=0;
 const round=n=>Number(n).toLocaleString('es-ES',{maximumFractionDigits:1});
 function receive(data){
   const el=document.getElementById('tempoResult');
   if(!el||!active||data?.id!==active.id||el.dataset.id!==data.id)return;
   clearTimeout(timeout);
   el.removeAttribute('aria-busy');
   const target=trackFor(data.id);
   if(!target)return;
   const manual=data.manual||data.beatManual,measured=data.detectedBpm||data.bpm;
   const text=manual?'Pulso elegido':data.cached?'Medición guardada':'Pulso detectado';
   const current=phone?state:player;
   const mixing=!!current.mixing;
   const res=data.error||!(data.bpm>0)?'<p role="alert">'+esc(data.error||'No se ha encontrado un pulso estable.')+'</p>':
     '<div class="tempoValue"><small>'+text+'</small><strong>'+round(data.bpm)+' <em>BPM</em></strong></div>'+
     Scenes.beatChoices({...data,beatManual:!!manual,mixing},target,false,'tempoChoice')+
     '<p>'+(mixing?'Espera al final de la mezcla para cambiar el pulso.':manual?
       'Ondia ha medido '+round(measured)+' BPM. Tu elección se guarda para esta canción.':
       'Si el pulso te suena a la mitad o al doble, puedes ajustarlo sin cambiar la velocidad de reproducción.')+'</p>';
   Scenes.replaceBeat(el,res);
   el.parentElement.querySelector('[data-tempo-retry]').disabled=false;
 }
 async function start(id,value,force=false){
   const el=document.getElementById('tempoResult');
   if(!el||el.dataset.id!==id)return;
   const serial=++request;
   const choice=value!==undefined;
   el.setAttribute('aria-busy','true');
   el.parentElement.querySelector('[data-tempo-retry]').disabled=true;
   if(!choice)Scenes.replaceBeat(el,'<p class="tempoPending">Midiendo el pulso en el audio…</p>');
   clearTimeout(timeout);
   timeout=setTimeout(()=>{if(request===serial)receive({id,error:'Se ha agotado el tiempo de lectura. Puedes volver a medir.'})},55000);
   if(phone)return choice?send('tempoChoice',{id,value}):send('measureTempo',{id,force});
   try{
     const result=await (choice?player.tempoChoice(id,value):player.measureTempo(id,force));
     if(request===serial)receive(result);
   }catch{if(request===serial)receive({id,error:'No se ha podido analizar el audio de la canción.'})}
 }
 function open(id,slot){
   const t=trackFor(id);if(!t)return;
   active={id,slot};
   const face=phone?'<div class="row sheetCover">'+cover(t)+details(t)+'</div>':'<div class="row modalSong">'+cover(t)+info(t.title,t.artist)+'</div>';
   const remote=!['local','demo'].includes(t.src);
   const html=face+'<div class="tempoPanel"><div id="tempoResult" aria-live="polite" data-id="'+esc(id)+'"></div>'+
     '<p class="tempoSource">'+(remote?'Ondia analiza el audio en este dispositivo. Si falta en la caché, lo lee de tu servidor.':'El análisis se hace en este dispositivo con el audio de la canción.')+'</p>'+
     '<div class="tempoBar"><button type="button" data-tempo-back>Volver a la canción</button>'+
     '<button type="button" data-tempo-retry>Volver a medir</button></div></div>';
   if(phone)modal('measureTempo','Detector de BPM',html);else popup('Detector de BPM',html);
   start(id);
 }
 document.addEventListener('click',e=>{
   const b=e.target.closest('.tempoBar button');if(!b||!active||b.disabled)return;
   const {id,slot}=active;
   if(b.hasAttribute('data-tempo-retry'))start(id,undefined,true);
   else{clearTimeout(timeout);request++;active=null;if(phone)menu(id);else songMenu(id,slot)}
 });
 return {open,receive,choose:(id,v)=>{if(!(phone?state:player).mixing)start(id,v);else if(phone)toast('Espera al final de la mezcla.');else window.toast?.('Espera al final de la mezcla.')}};
})();
