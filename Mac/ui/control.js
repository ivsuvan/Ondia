'use strict';
const opts=(entries,val)=>Object.entries(entries).map(([v,n])=>`<option value="${esc(v)}" ${String(val)===v?'selected':''}>${esc(n)}</option>`).join('');
const select=(key,choices,desc)=>`<select aria-label="${esc(desc)}" data-opt="${key}">${opts(choices,o()[key])}</select>`;
const option=(title,right,hint='')=>`<div class="pref"><div class="grow"><b>${esc(title)}</b>${hint?`<p>${esc(hint)}</p>`:''}</div>${right}</div>`;
const pref=(key,title,choices,hint='')=>option(title,select(key,choices,title),hint);
const field=(key,title,desc,max=50)=>`<label class="field">${title}<input data-opt="${key}" type="text" value="${esc(o()[key])}" placeholder="${esc(desc)}" maxlength="${max}"></label>`;
const card=(title,body,ico='')=>`<section class="card">${title?`<h3>${ico?I(ico):''}${esc(title)}</h3>`:''}${body}</section>`;
const scale=(k,title,min,max,step,v=o()[k],unit='')=>`<label class="scale"><span>${esc(title)}</span><input type="range" min="${min}" max="${max}" step="${step}" value="${v}" data-tune="${k}" data-unit="${esc(unit)}"><output>${k==='djGain'?(o().djMuted?'Silencio':gainText(+v)):Number(v)+unit}</output></label>`;
const numChoices=(a,b)=>Object.fromEntries(Array.from({length:b-a+1},(_,i)=>[a+i,a+i]));
function modelCard(engine){
 const m=models[engine];if(!m)return '';
 const size=(m.bytes/1e6).toLocaleString('es-ES',{maximumFractionDigits:1})+' MB';
 const text=m.busy?({download:'Descargando',import:'Importando',extract:'Extrayendo',verify:'Comprobando',remove:'Eliminando'}[m.phase]||'Preparando')+' · '+Math.max(m.percent,0)+' %':m.error||(m.installed?'Instalado · ':'')+size+' · '+m.voices.map(t=>t.name).join(', ');
 let actions=m.busy?chip('modelCancel','x','Cancelar','',engine):m.installed?chip('useEngine','check','Usar','',engine)+btn('deleteModel','trash-2','Eliminar paquete','',engine):chip('modelInstall','download','Descargar','',engine)+btn('modelImport','folder','Importar paquete','',engine);
 return option(engines[engine],`<span class="actions">${actions}</span>`,text)+(m.busy?`<progress value="${Math.max(m.percent,0)}" max="100"></progress>`:'')
}
function modelsPanel(){
 return modelCard('kokoro')+modelCard('piper')+`<div class="samples"><small>Prueba Kokoro sin instalarlo</small><span class="actions">${['alex','dora','santa'].map((v,i)=>chip('sample','play',['Álex','Dora','Santa'][i],'',v)).join('')}</span></div>`
}
const warning=()=>o().engine==='remote'||['gemini','google','grok','magnific','openai'].includes(o().engine)||o().writer;
function rateBox(){
 const e=o().engine;
 let text=option('Motor de voz',select('engine',engines,'Motor de voz'));
 if(e==='studio')return text+StudioPanel.panel();
 if(e==='eleven')return text+ElevenPanel.panel();
 text+=option('Voz',`<select id="voice" aria-label="Voz" data-opt="voice"><option>Cargando…</option></select>`);
 if(e==='magnific')text+=field('voice','ID de ElevenLabs','Opcional para otra voz',160)+pref('magModel','Modelo',{v4:'Eleven v4',v3:'Eleven v3',turbo:'Turbo v2.5'})+scale('magStability','Estabilidad',0,100,1)+(o().magModel==='turbo'?scale('magSpeed','Velocidad',70,120,1,undefined,'%'):'');
 if(e==='openai')text+=pref('voiceModel','Modelo',{mini:'Realtime Mini',full:'Realtime'})+pref('dialect','Acento',{ 'es-ES':'Castellano de España',sur:'Sur de España',canarias:'Canarias',libre:'Libre'})+pref('expression','Interpretación',{natural:'Natural',soft:'Íntima',bold:'Enérgica'});
 if(!['magnific','remote','google','gemini'].includes(e))text+=scale('rate','Velocidad de voz',.85,1.15,.05,undefined,'×');
 if(models[e]&&!models[e].installed)text+=`<p>Descarga el modelo para escuchar las intervenciones completas. Requiere macOS 14 o posterior.</p>`+modelCard(e);
 if(e==='system')text+='<p>Ondia prioriza las voces españolas del Mac. Puedes instalar más voces en Accesibilidad, en los ajustes de macOS.</p>';
 if(e==='remote'&&!cfg.remote.ai)text+=option('Conecta un servidor de Ondia con voz',chip('nav','server','Fuentes','','sources'));
 if(['magnific','openai','gemini','grok'].includes(e))text+=keyLine(e);
 if(['google','gemini','grok','openai'].includes(e))text+=Accounts.link(e);
 text+=`<div class="row trial">${chip('preview','play','Probar voz','subtle') }<small>Voz sintética${warning()?' · La prueba y la preparación anticipada pueden consumir créditos.':''}</small></div>`;
 return text
}
async function voiceList(){
 const engine=o().engine,el=$('#voice');if(!el)return;
 if(engine==='studio')return StudioPanel.voices();
 if(engine==='eleven')return ElevenPanel.voices();
 try{
  const voices=models[engine]?.voices||await api.call('voices',{engine});
  if(!el.isConnected||o().engine!==engine)return;
  el.innerHTML=(engine==='system'?'<option value="">Automática · España</option>':'')+voices.map(v=>`<option value="${esc(v.id)}">${esc(v.name)}${v.lang?' · '+esc(v.lang):''}</option>`).join('');
  el.value=o().voice;
  if(el.selectedIndex<0)el.add(new Option(o().voice||'Automática',o().voice,true,true))
 }catch(e){if(el.isConnected){el.innerHTML='<option value="">Automática · España</option>';el.title=e.message;if(engine!=='system')toast(e.message)}}
}
const providerNames={openai:'OpenAI',gemini:'Gemini',google:'Gemini · Google Cloud',chatgpt:'ChatGPT',grok:'Grok',magnific:'Magnific',eleven:'ElevenLabs'};
function keyLine(k){
 return option(providerNames[k],`<div class="actions">${chip('key','key-round',cfg[k]?'Cambiar':'Guardar clave','',k)}${cfg[k]?btn('deleteKey','trash-2','Borrar clave','',k):''}</div>`,cfg[k]?'Guardada en este Mac':'Sin configurar')
}
function studioStatus(){
 StudioPanel.updateTrial();ElevenPanel.sync();
 const el=$('#studio');if(!el)return;
 const e=p.voice||p.history.at(-1);
 el.dataset.live=p.voice?"speaking":o().enabled?"ready":"off";
 el.innerHTML=`<div class="between"><div class="row"><span class="bubble">${I('audio-lines',22)}</span><div class="grow"><h3>${p.voice?.overlap?'DJ sobre la intro':p.voice?'En el aire':o().enabled?'DJ activado':'DJ en modo manual'}</h3><p role="status">${esc(p.studio||(!o().enabled?'Solo hablará cuando se lo pidas.':p.current?'Preparando tu sesión':'El DJ se prepara al iniciar la música.'))}</p></div></div>${switcher('enabled',o().enabled,'Activar DJ')}</div>
 <div class="actions">${p.voice?chip('silence','circle-stop','Saltar locución'):p.manualPending?chip('silence','circle-stop',p.trialPending?'Cancelar prueba':'Cancelar locución'):chip('speak','mic','Habla ahora','primary')}${chip('blocks','audio-lines','Crear tandas') }${p.blocks.length?chip('leaveBands','list-music','Salir de las tandas'):''}${e?.sourceUrl?chip('credit','external-link','Fuente','',e.sourceUrl):''}</div>
 ${e?.script?`<blockquote><small>${p.voice?'En el aire':'Última intervención'}</small>${esc(e.script)}</blockquote>`:''}`
}
function gainText(n){
 return (n>0?'+':'')+n.toLocaleString('es-ES',{maximumFractionDigits:1})+' dB'
}
function mixText(){
 const t=p.track;if(!t)return '';
 if(!o().talkIntro)return 'El DJ presentará cada tema antes de que suene.';
 if(p.voice?.overlap)return 'En directo sobre la intro · Música atenuada';
 const time=p.introMs();
 if(time<0)return 'Sin una entrada vocal clara, el DJ habla entre canciones.';
 return time<1500+2000*o().speed?'La voz entra pronto. El DJ deja libre el comienzo.':'Entrada vocal estimada a los '+(time/1000).toLocaleString('es-ES',{maximumFractionDigits:1})+' s · Margen de 1,5 s';
}
function levelText(){
 if(!o().levelMusic)return 'Se conserva el volumen de cada grabación.';
 const t=p.track,val=p.analysis[t?.id]?.gainDb??t?.gainDb;
 if(!Number.isFinite(val))return 'El Mac analiza tu música local en segundo plano.';
 return 'Ajuste de esta canción · '+gainText(val);
}
function updateMixUI(){
 for(const n of $$('.introSummary'))n.textContent=mixText();
 for(const n of $$('.gainSummary'))n.textContent=levelText()
}
function mixCard(){
 return card('Voz sobre la música',scale('djGain','Volumen del DJ',-12,12,1,undefined,' dB')+
 option('Hablar sobre la intro',switcher('talkIntro',o().talkIntro,'Hablar sobre la intro'),'El DJ baja la música y termina antes de la voz estimada. Si su intervención es larga, solo mezcla la parte final.')+
 '<div class="mixNote introSummary">'+esc(mixText())+'</div>','audio-lines')
}
function writerBox(){
 const a=o(),current=a.writerProvider;
 if(a.engine==='remote')return '<p>El servidor de Ondia prepara el guion y la voz. Elige otro motor de voz para configurar el guion por separado.</p>';
 const remote=['openai','gemini','google','chatgpt','grok'].includes(current);
 const hint=remote?providerNames[current]+' recibe los datos de las canciones cercanas, tus preferencias y el historial reciente del DJ. '+(current==='chatgpt'?'Consume el cupo de tu plan.':'Su API puede generar cargos.'):
   'El DJ escribe en el Mac. Solo el texto final se envía al motor de voz elegido.';
 return pref('writerProvider','Quién escribe',{local:'DJ local',chatgpt:'ChatGPT · plan',google:'Gemini · Google Cloud',gemini:'Gemini · API',grok:'Grok · API',openai:'OpenAI · API'},hint)+
   (remote?Accounts.link(current)+(cfg[current]?'':'<p class="writerMissing">Hasta que conectes el servicio se usará el guion local.</p>'):'')+
   Accounts.variety()+
   (current==='openai'?option('Historias con fuentes',switcher('research',a.research,'Historias con fuentes'),'Permite a OpenAI buscar datos en la web al preparar alguna intervención.'):'');
}
// Secciones independientes. Los controles que leen el catálogo de voces solo
// se montan al abrir «Voz», nunca al buscar un ajuste o editar la emisora.
const djSections={air:'Intervenciones',soul:'Personalidad',voice:'Voz',accounts:'Cuentas y uso',station:'Emisora'};
function djPage(){
 const a=o(),part=Object.hasOwn(djSections,key)?key:'air';
 const tabs=Object.entries(djSections).map(([id,title])=>
   `<button ${act('djSection',id)} aria-current="${part===id?'page':'false'}">${title}</button>`).join('');
 let body='';
 if(part==='air'){
   let time=pref('mode','Frecuencia',{auto:'Que decida el DJ',fixed:'Intervalo fijo',random:'Aleatoria'});
   if(a.mode==='random')time+=pref('min','Mínimo de canciones',numChoices(1,12))+pref('max','Máximo de canciones',numChoices(a.min,12));
   if(a.mode==='fixed')time+=pref('interval','Cada cuántas canciones',numChoices(1,12));
   body='<div id="studio" class="card"></div>'+
    card('Cuándo interviene',time+pref('length','Duración',{auto:'Natural',short:'Breve',long:'Extendida'})+
     pref('bias','Qué te cuenta',{auto:'Que decida el DJ',stories:'Historias',jokes:'Humor',music:'Detalles de la música'}),'radio')+mixCard()+
     jumpRow('beat','audio-waveform','Mezcla al ritmo','Transiciones musicales entre canciones');
 }else if(part==='accounts'){
   body=Accounts.panel();
 }else if(part==='soul'){
   body=SoulPanel.panel()+card('Guion del DJ',writerBox(),'text-quote');
 }else if(part==='voice'){
   body=card('Voz del DJ',rateBox(),'mic')+downloadsCard()+
    jumpRow('keys','key-round','Claves de API','Administrar las cuentas de voz y guion');
 }else{
   body=card('Mi emisora',field('station','Nombre de la emisora','Ondia',40)+field('listener','Cómo quieres que te llame','Tu nombre',36)+
     field('dedication','Dedicatoria','Una frase para la próxima sesión',160),'radio-tower')+
     card('Fondo de las locuciones',pref('backing','Música',{auto:'Según la canción',groove:'Groove',rock:'Guitarras',night:'Nocturno',off:'Sin fondo'})+
     scale('bed','Volumen del fondo',0,.6,.01),'headphones');
 }
 stage.innerHTML=`<div class="page deskPage djPage" data-section="${part}">
   ${heading('Mi DJ',part==='station'?'':a.station,chip('writerList','list-music','Pedir lista')+(part==='voice'?chip('djSection','text-quote','Guion y personalidad','','soul'):chip('voiceTools','mic',engines[a.engine]||'Voz del DJ')))}
   <div class="deskLayout">
    <nav class="sectionNav" aria-label="Secciones del DJ">${tabs}</nav>
    <div class="deskBody">${body}</div>
   </div></div>`;
 if(part==='accounts')Accounts.sync();
 studioStatus();voiceList();SoulPanel.sync();StudioPanel.updateTrial();ElevenPanel.sync();
}
function downloadsCard(){
 return card('Voces sin conexión','<p>Los modelos descargables necesitan macOS 14 o posterior.</p><div id="models">'+modelsPanel()+'</div>','download');
}
function soundPanel(){
 return option('Nivelar volumen',switcher('levelMusic',o().levelMusic,'Nivelar volumen'),'Equilibra el volumen de las canciones guardadas en el Mac sin modificar los archivos.')+
  '<div class="mixNote gainSummary">'+esc(levelText())+'</div>'+
  scale('speed','Velocidad',.8,1.25,.05,undefined,'×')+scale('fade','Fundido de entrada',0,5,.25,undefined,' s')+
  pref('skip','Doble clic en la portada',{5:'5 segundos',10:'10 segundos',15:'15 segundos',30:'30 segundos'})+
  option('Recordar posición',switcher('resume',o().resume,'Recordar posición'))+
  option('Salida de audio','<select id="sink" aria-label="Salida de audio"><option value="">Sistema</option></select>')+
  '<div class="pref"><b>Ecualizador</b>'+chip('eqReset','refresh-cw','Restablecer')+'</div>'+
  (o().skinId==='winamp'?
    option('Ecualizador de Winamp',switcher('ampOn',o().ampOn,'Usar el ecualizador de Winamp'))+
    scale('ampBalance','Balance de canales',-100,100,1,undefined,'%')+
    scale('ampPre','Preamplificador',-12,12,1,undefined,' dB')+
    ['60 Hz','170 Hz','310 Hz','600 Hz','1 kHz','3 kHz','6 kHz','12 kHz','14 kHz','16 kHz'].map((hz,i)=>scale('ampBand'+i,hz,-12,12,1,Number(o().ampBands[i])||0,' dB')).join('')
    :o().eq.map((v,i)=>scale('eq'+i,['80 Hz','250 Hz','1 kHz','4 kHz','12 kHz'][i],-10,10,1,v,' dB')).join(''))+
  jumpRow('beat','audio-waveform','Mezcla al ritmo',o().beatMix?'Activada · '+o().mixSeconds+' s':'Transiciones musicales entre canciones');
}
function beatPanel(){
 const a=o();
 return card('Transiciones',option('Mezcla al ritmo',switcher('beatMix',a.beatMix,'Mezcla al ritmo'),
  'Ondia iguala el tempo de la canción entrante al de la que termina y recupera su velocidad poco a poco, sin cambiar el tono.')+
  option('Mezclar BPM muy distintos',switcher('wideMix',a.wideMix,'Mezclar BPM muy distintos'),
   'Con la mezcla activa, busca pulsos comunes, como tres golpes por cada dos. Si los tempos están muy lejos, cambia de tema en un golpe marcado.')+
  pref('mixSeconds','Duración del cruce',{4:'4 segundos',8:'8 segundos',12:'12 segundos',16:'16 segundos'})+
  pref('mixLimit','Ajuste máximo de tempo',{4:'±4 %',8:'±8 %',12:'±12 %'},'Sin un pulso claro, las canciones se funden a su velocidad habitual.'),'audio-waveform')+
  card('Orden de la cola',option('Aleatorio DJ',switcher('djShuffle',a.djShuffle,'Aleatorio DJ'),
  'Al activar el aleatorio, Ondia alterna subidas y descansos. Si saltas a otro tema, adapta los siguientes. Desactívalo para barajar al azar.'),'shuffle')+
  `<section class="card mixMonitor">
   <h3>${I('headphones')}En la cola</h3>
   <div class="tempoPair"><div id="outgoingBpm"></div>${I('arrow-right',20)}
    <div id="incomingBpm"></div></div>
   <p role="status" id="beatStatus"></p><p id="beatGuide"></p></section>`+
  '<p class="footnote">Si interviene el DJ o la siguiente pista aún no está lista, sonará cada tema por separado. Con música en streaming, preparar la mezcla puede consumir más datos.</p>';
}
function tempoItem(el,song,bpm,fallback,incoming=false){
 const enabled=!!o().beatMix;
 const manual=enabled&&(incoming?p.nextBeatManual:p.beatManual);
 Scenes.replaceBeat(el,(song?cover(song):'')+`<span class="info"><small>${esc(song?.title||fallback)}</small>
   <b>${esc(bpm)}</b>${manual?'<small>Manual</small>':''}</span>`+
   (enabled?Scenes.beatChoices(p,song,incoming):''));
}
function nextForMix(){
 const b=p.details(p.index);
 if(p.stopAfter==='track'||p.stopAfter==='block'&&(!b||p.index+1>=b.start+b.count)||p.repeat===2||p.queue.length<2)return null;
 return p.tracks.get(p.queue[p.index+1]||(p.repeat===1?p.queue[0]:null));
}
let cacheState={};
function updateCacheUI(){
 const el=$('#cacheProgress');if(el)el.textContent=Scenes.cacheText(o().streamCache,cacheState.ready,cacheState.total,cacheState.failed);
}
api.on('streamCache',v=>{cacheState=v||{};updateCacheUI()});
function updateBeatUI(){
 Scenes.live(p.isPlaying,p.bpm,p.shuffle&&o().djShuffle?p.sessionMood:'');
 updateCacheUI();
 const a=o(),enabled=!!a.beatMix;
 const bpm=n=>enabled&&n>0?Math.round(n):0;
 const x=bpm(p.bpm),y=bpm(p.nextBpm);
 const text=n=>n?n+' BPM':'—';
 const brief=!enabled?'Desactivada':x&&y?x+' → '+y+' BPM':x?text(x):'Activada · '+(a.mixSeconds||8)+' s';
 const detail=!enabled?'Activa la mezcla para preparar la siguiente transición.':
   !p.current&&!p.mixing?'Se prepara al reproducir música.':p.mixStatus||'Preparando la próxima transición…';
 for(const el of $$('button[data-id="beatMix"][role=switch]'))el.setAttribute('aria-checked',String(enabled));
 const dock=$('#mixDock');
 if(dock){
   dock.classList.toggle('connected',enabled);dock.classList.toggle('mixing',!!(enabled&&p.mixing));
   dock.querySelector('.mixBrief').textContent=enabled&&p.mixing?p.mixStatus:brief;
   dock.querySelector('button').title='Configurar la mezcla al ritmo · '+detail;
 }
 if($('#beatStatus')){
   tempoItem($('#outgoingBpm'),p.track,text(x),'Ahora');
   const next=p.nextBeatId?p.tracks.get(p.nextBeatId):nextForMix();
   tempoItem($('#incomingBpm'),next?.id===p.track?.id?null:next,text(y),'Sin siguiente tema',true);
   $('#beatStatus').textContent=detail;
   const guide=$('#beatGuide');
   guide.hidden=!enabled;
   guide.textContent=p.mixing?'Podrás ajustar el pulso cuando termine la mezcla.':'Si oyes el pulso a la mitad o al doble, elige el valor que encaja. Ondia lo guarda para esa canción.';
 }
 if($('#beatBadge'))$('#beatBadge').textContent=brief;
 const action=$('.heroActions [data-act="beatSettings"]');
 if(action){
   action.classList.toggle('subtle',enabled);
   action.title=detail;
   action.innerHTML=I('audio-waveform',16)+esc(enabled&&x?brief:'Mezcla al ritmo');
 }
}
window.addEventListener('mix',updateBeatUI);

let sink='';
async function outputs(){
 const el=$('#sink');if(!el)return;
 try{
  const devices=(await navigator.mediaDevices.enumerateDevices()).filter(d=>d.kind==='audiooutput'&&d.deviceId&&d.deviceId!=='default');
  devices.forEach((v,i)=>el.add(new Option(v.label||'Dispositivo '+(i+1),v.deviceId)));el.value=sink;
 }catch{}
}
let settingsQuery='';
const settingGroups=[
  ['Escucha',[
    ['beat','audio-waveform','Mezcla al ritmo','Transiciones, BPM y duración del cruce','aleatorio ambientes sesión mezcla entre bpm diferentes fundir fundido salida entrada sincronizar ritmo tempo automático bpm velocidad transición crossfade beatmix dj ajustar límite'],
    ['play','sliders-horizontal','Sonido y reproducción','Nivelador, velocidad, ecualizador y salida','nivelar volumen normalización normalizar fundido entrada doble clic portada carátula recordar posición audio saltar salto ecualización altavoces graves agudos'],
    ['lyrics','captions','Letras','Descarga automática y sincronización','wifi al ritmo canciones letra sin conexión offline texto'],
    ['timer','moon','Temporizador','Pausar al terminar un tema o una tanda','pausa sueño apagar dormir reloj temporizador minutos noche']
  ]],
  ['Biblioteca',[
    ['connection','cloud','Conexión','Precarga de canciones en streaming','descarga datos caché servidor red buffer anticipar precargar memoria subsonic'],
    ['sources','hard-drive','Fuentes de música','Este Mac, Subsonic y servidor de Ondia','archivos carpetas importar local añadir carpeta conexión actualizar nextcloud biblioteca sincronizar cargar puerto url streaming servidor'],
    ['analysis','audio-lines','Análisis musical','Ritmo, niveles e intros','analizar energía audio intro voz cantante tonos bpm'],
  ]],
  ['Mi DJ',[
    ['air','radio','Intervenciones del DJ','Frecuencia, volumen de voz e intros','hablar modo automático manual aleatoria aleatorio duración cantidad historias humor qué cuenta micrófono tandas presentación canciones voz nivel dj'],
    ['soul','text-quote','Personalidad y guion','Tono, pautas y quién escribe','soul.md guionista escritor escritura local openai gemini grok chatgpt variedad ahorro historias fuentes modelo textos personalidad dj'],
    ['voice','mic','Voz del DJ','Motor, perfiles y prueba de voz','probar voz voces audio estudio voxcpm2 elevenlabs openai magnific sistema tts kokoro piper voicestudio omnivoice local acento español estilo velocidad dj crear subir importar'],
    ['station','radio-tower','Mi emisora','Nombre, dedicatoria y fondo musical','oyente volumen llamarme presentación acompañamiento dj']
  ]],
  ['Aplicación',[
    ['look','palette','Personalizar','Diseño, tema y colores','scratch vinilo giro rpm apariencia interfaz original surco cinta pulso prisma cyberpunk ciberpunk brisa ghibli pixel 8 bits 8bits linde tolkien winamp clásico retro skins transición visual carátula barra menú claro oscuro sistema modo nocturno disco formas cuadrada menús'],
    ['accounts','key-round','Cuentas y uso','Guion, voz y límites diarios','cuota uso sesión chatgpt google gemini grok consumo tope diario'],
    ['keys','key-round','Claves de API','ChatGPT, OpenAI, Gemini, Grok, ElevenLabs y Magnific','claves api key contraseña conexión credenciales token llavero'],
    ['backup','hard-drive-download','Copia de seguridad','Exportar o importar un archivo cifrado','guardar restaurar recuperar listas favoritos fuentes claves API contraseña trasladar migrar android mac ondia'],
    ['models','download','Voces sin conexión','Modelos descargables de Piper y Kokoro','instalar descargar voces importar paquetes offline local'],
    ['about','info','Acerca de Ondia','Versión y créditos','app licencias mac información']
  ]]
];
function jumpRow(id,icon,title,sub){
 return `<button class="jumpRow" ${act('setting',id)}><span class="jumpIcon">${I(icon,19)}</span>
 ${info(title,sub)}${id==='beat'&&page==='settings'&&!key?'<small id="beatBadge"></small>':''}${I('chevron-right',16)}</button>`;
}
function settingsRows(){
 const list=$('#settingRows');if(!list)return;
 const q=fold(settingsQuery).trim(),terms=q.split(/\s+/);
 const a=o(),hints={
   beat:a.beatMix?`Ajustar el tempo hasta un ${a.mixLimit} %`:'Transiciones, BPM y fundido',
   connection:a.streamCache?'Precargar '+a.streamCache+' canciones':'Sin precarga',
   look:Scenes.name(a.skinId)+' · '+({light:'Claro',dark:'Oscuro'}[a.theme]||'Según el sistema'),
   accounts:providerNames[a.writerProvider]||'Guion local',
   voice:engines[a.engine],
   station:a.station||'Nombre, dedicatoria y música',
   air:!a.enabled?'Solo a petición':a.mode==='random'?`Entre ${a.min} y ${a.max} canciones`:a.mode==='fixed'?(a.interval===1?'Cada canción':`Cada ${a.interval} canciones`):'Frecuencia automática'
 };
 let total=0;
 const result=settingGroups.map(([title,items])=>{
   const matched=items.filter(([id,icon,name,hint,tags])=>{
     const text=fold([title,name,hint,tags,hints[id]].join(' '));
     return terms.every(w=>text.includes(w));
   });
   total+=matched.length;
   return matched.length?`<section class="jumpGroup"><h2 class="group">${title}</h2><div>${matched.map(([id,icon,name,hint])=>jumpRow(id,icon,name,hints[id]||hint)).join('')}</div></section>`:'';
 }).join('');
 list.dataset.filtered=String(Boolean(q));
 $('#settingCount').textContent=q&&total?total===1?'1 resultado':total+' resultados':'';
 list.innerHTML=result||empty('search','Sin resultados','Prueba con «ritmo», «letras» o «voz».',chip('clearSetting','x','Borrar búsqueda'));
 updateBeatUI();
}
function openSetting(id){
 if(Object.hasOwn(djSections,id))return navigate('dj',id);
 if(id==='sources')return navigate('sources');
 if(id==='timer')return timerDialog();
 navigate('settings',id)
}
function settingsPage(){
 const item=settingGroups.flatMap(([,items])=>items).find(([id])=>id===key);
 if(!item){
   stage.innerHTML=`<div class="page deskPage settingsIndex">
     <div class="deskHead"><h1>Ajustes</h1>
     <label class="prefSearch">${I('search',18)}
      <input type="search" id="searchSetting" autocomplete="off" spellcheck="false" aria-label="Buscar en ajustes" aria-controls="settingRows" placeholder="Buscar en ajustes" value="${esc(settingsQuery)}">
     </label></div>
     <div id="settingCount" role="status"></div>
     <div id="settingRows"></div></div>`;
   settingsRows();return;
 }
 const views={
   connection:()=>card('Reproducción en streaming',pref('streamCache','Precargar las próximas canciones',{0:'Desactivado',3:'3 canciones',4:'4 canciones'})+
    '<p>Ondia guarda temporalmente los próximos temas de Subsonic y del servidor de Ondia. Si cambias la cola, prepara el nuevo orden. La precarga puede consumir más datos.</p><div class="mixNote" role="status" id="cacheProgress">'+esc(Scenes.cacheText(o().streamCache,cacheState.ready,cacheState.total,cacheState.failed))+'</div>','cloud'),
   look:()=>Scenes.picker(o().skinId,p.track,cover,id=>act('skin',id)+' aria-pressed="'+(Scenes.id(o().skinId)===id)+'"')+chip('nav','radio','Ver en el aire','subtle','radio')+card('Apariencia',pref('theme','Tema',{dark:'Oscuro',light:'Claro',system:'Sistema'})+
    option('Color',`<div class="actions">${o().skinId==='classic'?'':`<button class="swatch" title="Color del diseño" aria-label="Color del diseño" aria-pressed="${o().accent==='auto'}" ${act('accent','auto')} style="background:${Scenes.accent(o().skinId)}">${o().accent==='auto'?I('check',16):I('palette',16)}</button>`}${Object.keys(accents).map((k,i)=>`<button class="swatch" aria-label="${['Coral','Agua','Lila','Rosa','Ámbar'][i]}" aria-pressed="${o().accent===k}" ${act('accent',k)} style="background:${accents[k][0]}">${o().accent===k?I('check',16):''}</button>`).join('')}</div>`)+
    (o().skinId==='surco'?pref('platterSpeed','Giro del plato',{33:'33⅓ rpm · 1,8 s por vuelta',45:'45 rpm · 1,33 s por vuelta'},'Mantén pulsado el disco para frenarlo. Arrastra en ambos sentidos para hacer scratch y suéltalo con impulso para acelerar.'):'')+
    pref('shape','Carátula en Original',{round:'Redondeada',square:'Cuadrada',disc:'Disco'})+
    option('Barra de menús',switcher('tray',o().tray,'Barra de menús'),'Al cerrar la ventana, Ondia sigue sonando. Usa ⌘ Q para salir.'),'palette'),
   play:()=>card('',soundPanel()),
   beat:()=>beatPanel(),
   lyrics:()=>'<section id="lyricSettings" class="card"></section>',
   analysis:()=>card('',option('Analizar el ritmo',switcher('autoAnalyse',o().autoAnalyse,'Analizar el ritmo'),
    'El análisis local sigue activo mientras uses el nivelador o las intros. El audio permanece en tu Mac.')+'<div id="analysis"></div>'),
   keys:()=>card('',Accounts.link('chatgpt')+keyLine('openai')+keyLine('gemini')+keyLine('grok')+keyLine('eleven')+keyLine('magnific')+
    '<p>Las claves se cifran con el llavero del Mac. Borrarlas de Ondia conserva la cuenta del proveedor.</p>'),
   backup:()=>card('Guardar tu emisora',
    '<p>La copia incluye ajustes, personalidad del DJ, favoritos, listas, cola, posición, fuentes, claves de API y referencias de la biblioteca.</p>'+
    '<p>La música, las cachés, las muestras de voz y los modelos descargados se quedan en el dispositivo.</p>'+
    chip('backupExport','download','Exportar copia','primary'),'hard-drive-download')+
    card('Recuperar una copia','<p>Abre un archivo .ondia de Mac o Android con su contraseña. Podrás revisar un resumen y volver a vincular las carpetas de música antes de confirmar.</p>'+
    chip('backupImport','folder-open','Importar copia'),'folder-open'),
   models:()=>downloadsCard(),
   about:()=>card('Ondia para Mac · 2.0.1','<p>Motor de audio · '+(globalThis.OndiaEngine?'Rust 2.0':'Compatibilidad')+'</p><p>Emisora personal para Mac. Música local, Subsonic y servidor de Ondia. Las voces del DJ son sintéticas.</p><p>DM Sans · Lucide · sherpa-onnx · Kokoro · Piper. Archivos de licencia incluidos en la aplicación.</p><p>Audio de Cast · @breezystack/lamejs 1.2.7 (LGPL-3.0), basado en LAME. https://lame.sourceforge.net/ · https://github.com/shijinyu/lamejs</p>','info')
 };
 stage.innerHTML=`<div class="page deskPage settingsDetail">
   <button class="backTo" ${act('nav','settings')}>${I('chevron-left',16)}Ajustes</button>
   ${heading(item[2],'')}${views[key]()}</div>`;
 if(key==='lyrics')Lyrics.settings($('#lyricSettings'));
 if(key==='analysis')analysisPanel();
 if(key==='play')outputs();
 if(key==='beat')updateBeatUI()
}
document.addEventListener('input',e=>{
 if(e.target.id!=='searchSetting')return;
 settingsQuery=e.target.value;settingsRows();
});
document.addEventListener('keydown',e=>{
 if(e.isComposing||e.altKey||e.ctrlKey||e.metaKey)return;
 const fromSearch=e.target.id==='searchSetting';
 if(!fromSearch&&!e.target.closest('#settingRows .jumpRow'))return;
 if(fromSearch&&e.key==='Enter'){
   e.preventDefault();$('#settingRows button')?.click();return;
 }
 if(!['ArrowDown','ArrowUp','Home','End'].includes(e.key)||fromSearch&&e.key!=='ArrowDown')return;
 const items=[$('#searchSetting'),...document.querySelectorAll('#settingRows .jumpRow')];
 const i=items.indexOf(e.target);
 const next=e.key==='Home'?1:e.key==='End'?items.length-1:i+(e.key==='ArrowDown'?1:-1);
 if(items[next]){e.preventDefault();items[next].focus()}
});

function analysisPanel(){
 const el=$('#analysis');if(!el)return;
 const {leveled,intros,total}=Analyze.summary();
 el.innerHTML=option('Música local',Analyze.running?chip('stopAnalysis','x','Cancelar'):chip('analyse','audio-waveform',Object.keys(p.analysis).length?'Repetir análisis':'Analizar'),Analyze.status())+(total?'<p>'+leveled+' con nivel medido · '+intros+' con intro detectada</p>':'')
}
function sourcePage(){
 const n=k=>p.library.filter(t=>t.src===k).length;
 const section=(name,kind,ico)=>{
   const local=kind==='local',c=cfg[kind],linked=local?!!n('local'):c.connected;
   const desc=local?(cfg.roots.join(' · ')||'Importa archivos o carpetas desde Finder.'):kind==='subsonic'?
     (c.url?c.url+' · Puerto '+(c.port||(c.url.startsWith('http:')?80:443)):'Conecta tu biblioteca de Music o de otro servidor compatible con Subsonic.'):
     c.url||'Tu música y el DJ desde el servidor de escritorio.';
   return `<section class="card sourcecard"><div class="row"><div class="bubble">${I(ico,23)}</div><div class="grow"><h2>${name}</h2><p>${linked?count(n(kind))+' · ':''}${esc(desc)}</p></div>${linked&&!local?btn('server','settings','Configurar','',kind):''}</div>
   <div class="actions">${local?chip('folder','folder-plus','Añadir carpeta','primary')+chip('files','file-music','Elegir archivos'):!linked?chip('server','link-2','Conectar '+(kind==='subsonic'?'Subsonic':'servidor'),'primary',kind):''}
   ${linked?chip('navSource','library','Ver canciones','',kind)+chip('refresh','refresh-cw','Actualizar','',kind)+btn('disconnect','trash-2',local?'Quitar del catálogo':'Desconectar','danger',kind):''}</div></section>`
 };
 stage.innerHTML=`<div class="page">${heading('Fuentes','Elige la música que sonará en tu emisora.')}
 ${cfg.locked.length?'<div class="notice">No se han podido leer algunas claves. Comprueba el llavero y vuelve a configurarlas.</div>':''}
 ${section('En este Mac','local','folder-open') }${section('Subsonic','subsonic','cloud')}${section('Servidor de Ondia','remote','server')}
 <p class="footnote">Los archivos se mantienen en su ubicación original. Puedes combinar las tres fuentes en una misma lista.</p></div>`
}
function serverForm(kind){
 const s=cfg[kind],sub=kind==='subsonic';
 popup(sub?'Conectar Subsonic':'Servidor de Ondia',`<form id="server" data-kind="${kind}" autocomplete="off">
 <div class="row"><label class="grow">URL del servidor<input required name="url" spellcheck="false" value="${esc(s.url)}" placeholder="https://music.example.org"></label>
 ${sub?`<label class="port">Puerto<input name="port" inputmode="numeric" pattern="[0-9]{1,5}" placeholder="443" value="${esc(s.port)}"></label>`:''}</div>
 ${sub?`<label>Acceso<select name="mode">${opts({key:'Clave API de Music',music:'Usuario y clave de Music',token:'Subsonic estándar'},s.mode)}</select></label>
 <label id="user">Usuario<input name="user" value="${esc(s.user)}" autocomplete="off"></label>`:''}
 <label><span id="secretTitle">${sub?'Clave API de Music':'Código de enlace'}</span><input type="password" name="${sub?'secret':'token'}" autocomplete="new-password" placeholder="Pega la clave" required></label>
 ${sub?`<div id="helper"><p>En los ajustes de Music, busca Ampache o Subsonic y pulsa «Generar contraseña para la API».</p>${chip('openMusic','external-link','Abrir Music en tu servidor','subtle')}</div>`:''}
 <p>La conexión se cifra al leer el catálogo. La búsqueda de letras usa el título y el artista. Puedes desactivarla en Ajustes.</p>
 <div class="actions end">${chip('close','','Cancelar')}<button class="chip primary" type="submit">Conectar</button></div></form>`,true);
 if(sub){
  const form=$('#server');
  const update=()=>{
    const mode=form.elements.mode.value;
    $('#user').hidden=mode==='key';form.elements.user.required=mode!=='key';$('#helper').hidden=mode==='token';
    $('#secretTitle').textContent=mode==='token'?'Contraseña':'Clave API de Music';
    const raw=form.elements.url.value.trim(),link=$('#helper button');
    link.hidden=true;
    form.elements.port.placeholder='443';
    try{
      const u=new URL(raw.includes('://')?raw:'https://'+raw);
      form.elements.port.placeholder=u.port||(u.protocol==='http:'?'80':'443');
      link.hidden=!(u.protocol==='https:'&&!u.username&&!u.password&&!u.search&&!u.hash&&/\/apps\/music\/subsonic\/*$/i.test(u.pathname));
    }catch{}
  };
  form.addEventListener('input',update);update();(s.url?form.elements.secret:form.elements.url).focus()
 }
}
function bandsForm(){
 const tracks=['library','album','artist','favs','list'].includes(page)?filtered:p.library;
 if(!tracks.length)return toast('Selecciona música primero.');
 window.bandTracks=tracks;
 popup('Tandas del DJ',`<p>El DJ agrupa ${count(tracks.length)} por afinidad, alterna artistas y presenta cada tanda al empezar.</p>
 ${pref('blockMode','Agrupar por',{style:'Estilos',mix:'Estilo y energía',energy:'Energía'})}
 ${pref('blockSize','Temas por tanda',{0:'Automático',...numChoices(2,8)})}
 ${option('Empezar por','<select id="preferred" aria-label="Estilo inicial"></select>')}
 <div class="actions end">${chip('startBands','play','Empezar sesión','primary')}</div>`);
 preferred()
}
function preferred(){
 const sel=$('#preferred');if(!sel)return;
 sel.innerHTML='<option value="">Sorpréndeme</option>'+DJ.choices(window.bandTracks,p.optionsForDJ()).map(v=>`<option value="${esc(v.label)}">${esc(v.label)} · ${v.count}</option>`).join('')
}

