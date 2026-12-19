'use strict';
// Dos destinos independientes. El servidor elegido a mano nunca recibe la
// credencial que la aplicación crea para el servicio integrado.
const PRIVATE=/^(?:(?:10|127)\.\d+|192\.168|172\.(?:1[6-9]|2\d|3[01])|100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7]))\.\d+\.\d+$/;
function connection({url,token='',pin=''}={}) {
  const raw=typeof url==='string'?url.trim():'';
  const address='Indica la URL base del estudio sin claves, parámetros ni fragmentos.';
  if(!raw||raw.length>1024||/[\s\\?#@\x00-\x1f]/u.test(raw))throw Error(address);
  let u;
  try { u=new URL(raw.includes('://')?raw:'https://'+raw); }
  catch{throw Error(address)}
  if(u.username||u.password||!u.hostname||u.port==='0')throw Error(address);
  const local=['localhost','[::1]'].includes(u.hostname)||PRIVATE.test(u.hostname);
  if(u.protocol!=='https:'&&!(u.protocol==='http:'&&local))
    throw Error('Usa HTTPS. Solo se permite HTTP en este Mac y en direcciones IP privadas.');
  const base=u.href.replace(/\/+$/,'').replace(/\/v1(?:\/audio\/(?:speech|voices))?$/,'');
  if(typeof token!=='string'||!/^[!-~]{0,2048}$/.test(token.trim()))
    throw Error('Revisa la clave del estudio.');
  if(typeof pin!=='string'||!/^(?:\d{6})?$/.test(pin.trim()))
    throw Error('El PIN de VoiceStudio tiene seis cifras.');
  return {url:base,token:token.trim(),pin:pin.trim()};
}
function headers(c){
  return {...c.token?{Authorization:'Bearer '+c.token}:{},...c.pin?{'X-OmniVoice-Pin':c.pin}:{}};
}
function summary(c){
  return {connected:!!c,url:c?.url||'',hasKey:!!c?.token,hasPin:!!c?.pin,ondia:!!c?.ondia,voiceStudio:!!c?.voiceStudio,phone:!!c?.phone};
}
const validID=s=>typeof s==='string'&&s.trim().length>0&&s.length<=160&&!/[\p{C}\/\\<>\[\]{}?#@]/u.test(s);
function profiles(data,safe) {
  const rows=Array.isArray(data)?data:data?.voices||data?.data;
  if(!Array.isArray(rows))throw Error('El servidor no ha devuelto su catálogo de voces.');
  const result=new Map([['default',{id:'default',name:'Predeterminada',lang:''}]]);
  let voiceStudio=!!data?.engines;
  for(const row of rows.slice(0,2000)){
    // Todos los alias de OpenAI seleccionan la misma voz predeterminada.
    if(row?.type==='openai_alias'){voiceStudio=true;continue}
    const id=typeof row==='string'?row:row?.id||row?.voice_id||row?.name;
    if(!validID(id)||!safe(id,160)||result.has(id))continue;
    const name=safe(row?.name,90)||id;
    const lang=safe(row?.language||row?.lang,35);
    result.set(id,{id,name,lang});
  }
  return {voices:[...result.values()],ondia:data?.ondia===true,voiceStudio};
}
// La dirección se compone únicamente a partir de opciones cerradas. Ni los
// títulos de las pistas ni el texto del guion se convierten en instrucciones.
function direction(o,kind){
  const tone=({night:'low and unhurried, near the mic',fun:'lively, with a dry smile',
    music:'thoughtful, quietly curious'})[o.style]||'conversational and warm';
  const expression=({bold:'upbeat with clear contrasts',soft:'understated and intimate'})[o.expression]
    ||'small, natural inflections';
  const dialect=({libre:'Spanish',sur:'Spanish with a light Andalusian accent',
    canarias:'Spanish with a gentle Canary Islands accent'})[o.dialect]||'Castilian Spanish from Spain';
  const delivery=({joke:'brief pause before a deadpan punchline',story:'build suspense, let the last word settle',
    block:'bright opening, then relax',callback:'as if recalling a shared detail',detail:'quiet interest in one detail',
    link:'carry the thought forward lightly',short:'a single quick aside',welcome:'greet one listener'})[kind]||
    'ease into the last phrase';
  return [dialect,'radio host speaking to one person',tone,expression,delivery].join(', ');
}
function speechBody(c,o,script,kind,rate) {
  if(c.phone)return {input:script,voice:'default',response_format:'wav',speed:rate};
  const voice=(typeof o.voice==='string'&&o.voice.trim())||'default';
  if(!validID(voice))throw Error('Comprueba el identificador de la voz.');
  const body={model:'tts-1',input:script,voice,response_format:'wav',speed:rate};
  if(c.ondia||c.voiceStudio){
    body.instructions=direction(o,kind);
    if(!c.ondia){
      body.language='es';
      if(['voxcpm2','omnivoice'].includes(o.studioModel))body.model=o.studioModel;
    }
  }
  return body;
}
module.exports={connection,headers,summary,profiles,speechBody};

