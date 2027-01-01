'use strict';
const $=s=>document.querySelector(s), $$=s=>Array.from(document.querySelectorAll(s));
const icons={
 stats:'<path d="M4 20v-6m5 6V7m6 13V4m5 16v-9" stroke-width="3"/>',
 tag:'<path d="M3 4h9l10 10-8 8L3 11Z"/><circle cx="8" cy="8" r="1"/>',
backup:'<rect x="4" y="10" width="16" height="11" rx="3"/><path d="M7 10V7a5 5 0 0 1 10 0v3M12 14v3"/>',
upload:'<path d="M12 15V3m-5 5 5-5 5 5M4 16v4h16v-4"/>',
storage:'<ellipse cx="12" cy="5" rx="8.5" ry="3"/><path d="M3.5 5v14a8.5 3 0 0 0 17 0V5M3.5 12a8.5 3 0 0 0 17 0"/>',
castScreen:'<path d="M2 7V5.5A1.5 1.5 0 0 1 3.5 4h17A1.5 1.5 0 0 1 22 5.5v13a1.5 1.5 0 0 1-1.5 1.5H15M2 10a10 10 0 0 1 10 10M2 14a6 6 0 0 1 6 6"/><path fill="currentColor" stroke="none" d="M1 17a4 4 0 0 1 4 4H1Z"/><path class="castFill" fill="currentColor" stroke="none" d="M5 7h14v10h-4.3A13 13 0 0 0 5 7.3Z"/>',
handset:'<rect x="5.5" y="2" width="13" height="20" rx="2.5"/><path d="M10 18.5h4"/>',
bluetooth:'<path d="M5.5 6.5 18 16l-6 6V2l6 6-12.5 9.5"/>',
blend:'<path d="M2 5h3c6 0 8 14 14 14h3M2 19h3c6 0 8-14 14-14h3"/><circle cx="12" cy="12" r="2" fill="currentColor"/>', 
pen:'<path d="M12 20H4v-4L16.6 3.4a2 2 0 0 1 2.8 0l1.2 1.2a2 2 0 0 1 0 2.8L8 20M14 6l4 4"/>',
tape:'<rect x="2" y="5" width="20" height="14" rx="3"/><path d="m6 19 1.5-3h9l1.5 3M8 13h8"/><circle cx="8" cy="11" r="2"/><circle cx="16" cy="11" r="2"/>',
trash:'<path d="M3 6h18M10 10v7m4-7v7M8 6V3h8v3M5 6l1 14q0 1 1 1h10q1 0 1-1l1-14"/>',
minus:'<path d="M4 12h16"/>',
lyrics:'<path d="M4 5h16M4 10h10M4 15h6M4 20h5M18 18V11l3 1"/><ellipse cx="15.5" cy="18.5" rx="2.5" ry="2"/>',
sun:'<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M4.9 4.9l1.5 1.5m11.2 11.2 1.5 1.5m0-14.2-1.5 1.5M6.4 17.6l-1.5 1.5"/>',
autoTheme:'<circle cx="12" cy="12" r="9"/><path fill="currentColor" d="M12 3a9 9 0 0 0 0 18z"/>',
left:'<path d="M14.5 5l-7 7 7 7"/>',
settings:'<path d="M9 3.8 9.7 2h4.6l.7 1.8 2.2 1.3 2-.3 2.3 4-1.3 1.6v3.2l1.3 1.6-2.3 4-2-.3-2.2 1.3-.7 1.8H9.7L9 20.2l-2.2-1.3-2 .3-2.3-4 1.3-1.6v-3.2L2.5 8.8l2.3-4 2 .3z"/><circle cx="12" cy="12" r="3.5"/>',
sliders:'<path d="M5 3v9m0 5v4M12 3v4m0 5v9M19 3v11m0 5v2"/><circle cx="5" cy="14.5" r="2.3"/><circle cx="12" cy="9.5" r="2.3"/><circle cx="19" cy="16.5" r="2.3"/>',
pill:'<rect x="2" y="6" width="20" height="12" rx="6"/><path d="M7 11v2m3-4v6m3-5v4m4-2h.1"/>',
output:'<path d="M5.2 17.9a9.5 9.5 0 1 1 13.6 0M8.2 15a5.5 5.5 0 1 1 7.6 0"/><circle cx="12" cy="11.5" r="1" fill="currentColor"/><path d="m12 16 4.8 5H7.2Z" fill="currentColor"/>',
thumb:'<path d="M8.3 10.1 11.6 3a1.6 1.6 0 0 1 2.9.4l.2.9c.4 1.7-.2 3.2-.6 4.6h4.8c1.9 0 3 1.5 2.6 3.2l-1.6 6.3a3 3 0 0 1-3 2.3h-5.3c-1.6 0-3.1-1.2-4.9-1.2H3.9a1.4 1.4 0 0 1-1.4-1.4v-6.5a1.4 1.4 0 0 1 1.4-1.4Z"/>',
download:'<path d="M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4"/>',
wave:'<path stroke-width="3.1" d="M2 10v4m5-7v10M12 3v18m5-13v8m5-6v4"/>',
fm:'<path d="M4 8l15-6"/><rect x="2" y="8" width="20" height="13" rx="3"/><circle cx="8.5" cy="14.5" r="3.1"/><path d="M15 13h3.5M15 16.5h2"/>',
wifi:'<path d="M2 8a16 16 0 0 1 20 0M5.5 12a10 10 0 0 1 13 0M9 16a5 5 0 0 1 6 0"/><circle cx="12" cy="20" r=".65" fill="currentColor"/>',
star:'<path d="m12 2.4 3.05 6.12 6.75.98-4.9 4.77 1.16 6.73L12 17.82 5.94 21l1.16-6.73L2.2 9.5l6.75-.98Z"/>',
radio:'<circle cx="12" cy="12" r="2" fill="currentColor"/><path d="M7.8 7.8a6 6 0 0 0 0 8.4m8.4 0a6 6 0 0 0 0-8.4M5 5a10 10 0 0 0 0 14m14 0a10 10 0 0 0 0-14"/>',
library:'<path d="M4 3v18M9 3v18M14 4l5 16" stroke-width="2.4"/>',
mic:'<rect x="8" y="2" width="8" height="13" rx="4"/><path d="M5 11a7 7 0 0 0 14 0m-7 7v4m-3 0h6"/>',
source:'<path d="M4 7h16M4 17h16"/><circle cx="9" cy="7" r="3" fill="var(--bg)"/><circle cx="15" cy="17" r="3" fill="var(--bg)"/>',
moon:'<path d="M20.9 13A9 9 0 0 1 11 3a9 9 0 1 0 9.9 10Z"/><path d="M17 3v5m-2.5-2.5h5"/>',
queue:'<path d="M3 5h18M3 11h11M3 17h7"/><path d="M16 14l5 3.5-5 3.5z" fill="currentColor"/>',
heart:'<path d="M20.4 5.7a5.5 5.5 0 0 0-7.8 0l-.6.7-.7-.7a5.5 5.5 0 0 0-7.8 7.8l.7.7L12 21l7.8-6.8.6-.7a5.5 5.5 0 0 0 0-7.8Z"/>',
more:'<path d="M5 12h.01m7 0h.01m7 0h.01" stroke-width="3.6"/>',
shuffle:'<path d="M3 5h2.5c5.5 0 7.5 14 13 14H21m-3-3 3 3-3 3M3 19h2.5c2.3 0 3.5-2.4 4.4-4M14 9c1.8-3.1 2.9-4 4.5-4H21m-3-3 3 3-3 3"/>',
repeat:'<path d="m16 2 3 3-3 3m3-3H7a4 4 0 0 0-4 4v3m5 10-3-3 3-3m-3 3h12a4 4 0 0 0 4-4v-3"/>',
one:'<path d="m16 2 3 3-3 3m3-3H7a4 4 0 0 0-4 4v3m5 10-3-3 3-3m-3 3h12a4 4 0 0 0 4-4v-3m-10-2 1.5-1.3V15"/>',
prev:'<path fill="currentColor" d="M5 5v14H3.7V5zM20 5l-11 7 11 7z"/>',
next:'<path fill="currentColor" d="M19 5v14h1.3V5zM4 5l11 7-11 7z"/>',
play:'<path fill="currentColor" d="M6 4.9a1 1 0 0 1 1.5-1L20 11.1a1 1 0 0 1 0 1.8L7.5 20.1A1 1 0 0 1 6 19.2Z"/>',
pause:'<path d="M8 5v14M16 5v14" stroke-width="4.4"/>',
spin:'<path d="M20 12a8 8 0 1 1-8-8"/>',
right:'<path d="m9 6 6 6-6 6"/>',back:'<path d="m15 6-6 6 6 6"/>',
up:'<path d="m6 15 6-6 6 6"/>',down:'<path d="m6 9 6 6 6-6"/>',
x:'<path d="M6 6l12 12M6 18 18 6"/>',check:'<path d="m4 12 5 5L20 6"/>',
plus:'<path d="M4 12h16M12 4v16"/>',
search:'<circle cx="10.5" cy="10.5" r="7"/><path d="m16 16 5 5"/>',
folder:'<path d="M2 7V5a1 1 0 0 1 1-1h6l2 3h10a1 1 0 0 1 1 1v10q0 2-2 2H4q-2 0-2-2z"/>',
subsonic:'<path d="M6 17.8a4.8 4.8 0 0 1-.2-9.4 6.7 6.7 0 0 1 12.9 1.2A4.1 4.1 0 0 1 19 17.8M9 14v4m3-7v10m3-7v4"/>',
server:'<rect x="2" y="3" width="20" height="8" rx="2"/><rect x="2" y="13" width="20" height="8" rx="2"/><path d="M6 7h.5M6 17h.5M16 7h2M16 17h2"/>',
music:'<path d="M9 17V5l12-2v12"/><ellipse cx="6" cy="17.5" rx="3" ry="2.5"/><ellipse cx="18" cy="15.5" rx="3" ry="2.5"/>',
list:'<path d="M3 5h17M3 11h10M3 17h7M18 13v8m-4-4h8"/>',
refresh:'<path d="M20 4v6h-6m6 0a8 8 0 1 0-1 6"/>',
key:'<circle cx="7.5" cy="15.5" r="4.5"/><path d="M11 12L20 3m-4 4 3 3m-1-5 3 3"/>',
clock:'<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
stop:'<rect x="5" y="5" width="14" height="14" rx="2" fill="currentColor"/>'
};
const I=(k,fill=false)=>`<svg viewBox="0 0 24 24" fill="${fill?'currentColor':'none'}" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" class="${k==='spin'?'wait':''}">${icons[k]||''}</svg>`;
const esc=s=>String(s==null?'':s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const send=(action,data={})=>window.Ondia.send(JSON.stringify({action,...data}));
const fmt=ms=>{let s=Math.floor(Math.max(0,ms||0)/1000);return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')};
const button=(a,k,title,cls='',extra='',fill=false)=>`<button class="icon ${cls}" data-a="${a}" aria-label="${esc(title)}" ${extra}>${I(k,fill)}</button>`;
const flat=(a,k,text,cls='secondary',extra='')=>`<button class="${cls}" data-a="${a}" ${extra}>${I(k)}${esc(text)}</button>`;
const rowbtn=(a,k,text,extra='',cls='')=>flat(a,k,text,'linebtn '+cls,extra);
const soundDefaults={wideMix:true,djShuffle:true,beatMix:false,mixSeconds:8,mixLimit:8,levelMusic:true,speed:100,eq:'flat',fadeIn:0,jumpSeconds:10,swipe:true,resumePosition:true};
const defaults={...soundDefaults,djWriter:'auto',scriptVariety:'auto',streamCache:4,keepStreams:false,cacheGb:5,skinId:'classic',platterSpeed:'33',soul:'',studioModel:'tts-1',studioVoice:'default',studioName:'',studioWriter:false,studioDirect:true,djGain:6,talkIntro:true,universalCuesOnline:true,elevenVoice:'',elevenName:'',elevenModel:'eleven_multilingual_v2',elevenWriter:'local',magModel:'v4',magVoice:'KHCvMklQZZo0O30ERnVn',magStability:50,magSpeed:100,magWriter:false,theme:'dark',accent:'coral',artShape:'soft',dialect:'es-ES',voiceModel:'mini',expression:'natural',voicePace:100,autoEnergy:true,chip:false,length:'auto',persona:'complice',neuralSpeed:100,grouping:'blend',enabled:true,research:false,bias:'mix',tanda:0,mode:'smart',interval:3,min:2,max:5,engine:'android',voice:'',style:'Cercano',station:'Ondia',listener:'',bed:18};
const tabs=[['radio','En el aire'],['mic','Mi DJ'],['library','Biblioteca'],['fm','Radio FM'],['settings','Ajustes']];
let tracks=[],lookup=new Map(),settings={...defaults},shelves={fav:[],lists:[],tags:{}},page='radio',filter='own',listIndex=-1,query='',limit=65,shown=[];
let queue={ids:[],index:0,shuffle:false,repeat:1},state={},url='',ai=false,voices=[],busy='',sheet='',focusId='',toastID,dragging=false,started=false,deadline=0,qstart=0,qlimit=45;
let subsonic={host:'',port:'',url:'',connected:false,running:false,count:0};
const track=()=>lookup.get(state.id)||tracks[0];
// La locución tiene reloj y rótulo propios. La cola, la portada, las letras
// y los favoritos siguen perteneciendo a la canción que se presenta.
function playingItem(){
 const t=track();
 if(!state.djTrack||!t)return t;
 return {...t,title:state.djTitle||'DJ · '+t.title,artist:state.djArtist||'DJ de Ondia',duration:state.duration||0};
}
const skipLabel=()=>state.djTrack?'Saltar la intervención y escuchar la canción':'Siguiente';
const fav=id=>shelves.fav.includes(id);
const playIcon=()=>state.loading?'spin':state.playing?'pause':'play';
const tab=(id)=>`data-a="tab" data-page="${id}"`;
function cover(t,cls=''){
 if(t.src==='demo')return `<div data-sleeve="${esc(t.id)}" class="cover demo ${cls}" style="background-position:${(Number(t.id[1])-1)*50}% 0"></div>`;
 let seed=0;for(let c of t.artist+t.album)seed=(seed*31+c.charCodeAt(0))%360;
 return `<div data-sleeve="${esc(t.id)}" class="cover ${cls}"><span class="fallback" style="--a:hsl(${seed},75%,66%);--b:hsl(${(seed+60)%360},54%,25%)"></span>${t.art!==false?`<img loading="lazy" alt="" src="art/${esc(t.id)}">`:''}</div>`;
}
document.addEventListener('error',e=>{if(e.target.tagName==='IMG')e.target.remove()},true);
let styles={},picked=[],refreshQueue=false;
const hasBlocks=()=>!!(queue.blocks&&Object.keys(queue.blocks).length);
const styleOf=t=>styles[t.id]||t.genre||'';
const sentenceCase=s=>s?s[0].toUpperCase()+s.slice(1):'';
function blockAt(i){
 if(!queue.blocks)return null;
 for(let j=i;j>=0&&j>i-7;j--){
   let b=queue.blocks[j];
   if(b&&j+b.count>i)return {...b,start:j};
 }
 return null;
}
function blockName(b){
 return (b.reason==='album'?'Disco · ':b.reason==='artist'?'Artista · ':'')+sentenceCase(b.label);
}
function blockTitle(i){
 let b=blockAt(i);
 if(!b||(i!==b.start&&i!==qstart))return '';
 return '<div class="blocktitle">'+I('wave')+'<b class="grow ellipsis">'+esc(blockName(b))+'</b><span>'+b.count+(b.count===1?' tema':' temas')+'</span></div>';
}
const citation=()=>!journey.active()&&state.source?flat('sourceLink','right','Fuente · '+state.source,'citation'):'';
const transcript=()=>state.speech?'<h3>Última intervención</h3><p>'+esc(state.speech)+'</p>'+citation():'';
function quote(){
 modal('speech',state.live?'DJ al micrófono':'Última intervención','<div class="quote">«'+esc(state.speech)+'»</div>'+citation()+flat('tab','mic','Ajustes del DJ','primary','data-page="mic"'));
}
let pack={installed:false,percent:-1},energy={},chip={},lastLookup=0;
const gear='settings';
const isPaid=()=>['eleven','magnific','openai','direct','gemini','grok'].includes(settings.engine);
const engines={gemini:'Gemini',grok:'Grok',studio:'Estudio',omni:'OmniVoice',magnific:'Magnific',eleven:'ElevenLabs',android:'Android',direct:'OpenAI',openai:'OpenAI',piper:'Piper',kokoro:'Kokoro'};
const personas={
 complice:['Cómplice','Una conversación de tú a tú, con guiños a lo que acaba de sonar.'],
 canalla:['Canalla','Humor seco, ironía y algún remate inesperado.'],
 melomano:['Melómano','Se fija en la canción, las versiones y las historias detrás del disco.'],
 sereno:['Sereno','Pocas palabras y tiempo para dejar respirar a la música.']
};
const lengths={
 auto:'A veces basta un guiño. Otras, el DJ se toma su tiempo para contarte una historia.',
 short:'Presentaciones cortas y más tiempo para la música.',
 long:'Más espacio para historias y comentarios, con intervenciones cortas entre medias.'
};
const eqNames={flat:'Natural',warm:'Cálido',bass:'Graves',clear:'Voces',bright:'Brillante',rock:'Rock'};
const chipReasons={
 unsupported:'Requiere Android 16 o posterior. Puedes seguir usando los controles multimedia.',
 permission:'Permite que Ondia envíe notificaciones.',notifications:'Las notificaciones de Ondia están desactivadas.',
 channel:'Activa el canal «Progreso en directo» en Android.',promotion:'Autoriza las actividades en directo de Ondia en Android.',
 rejected:'Android ha mantenido los controles habituales. Activa de nuevo el interruptor para reintentarlo.',
 demoted:'Android ha retirado la píldora. Puedes volver a activarla.',dismissed:'Has cerrado la actividad. Puedes volver a activarla.',
 pending:'Esperando a que Android confirme la actividad.',active:'Actividad en curso. Se oculta al pausar la música.',
 idle:'Se solicitará al reproducir música y se ocultará al pausar.'
};
const cardRow=(a,k,title,sub,extra='')=>`<button class="prefRow" data-a="${a}" ${extra}><span class="chip-icon">${I(k)}</span><span class="grow"><b>${esc(title)}</b><small>${esc(sub)}</small></span>${I('right')}</button>`;
const sw=(key,label)=>`<button class="toggle ${settings[key]?'on':''}" data-a="switch" data-key="${key}" role="switch" aria-label="${esc(label)}" aria-checked="${!!settings[key]}"></button>`;
const prefSwitch=(key,label)=>`<div class="between prefSwitch"><b>${esc(label)}</b>${sw(key,label)}</div>`;
const simpleChoices=(key,label,values)=>select(key,label,values.map(v=>({id:v[0],label:v[1]})));
const speedText=n=>(n/100).toLocaleString('es-ES',{maximumFractionDigits:2})+'×';
// Viajes. El servicio decide el orden y la interfaz permite ajustar la voz.
const journey=(()=>{
 const sources={library:'Biblioteca',queue:'Cola actual',fav:'Favoritas'};
 let data={items:[],active:'',job:null,message:'',free:0};
 let from='library',building=false,plan=null,estimateTimer,estimateWait,submitted=false,submitTimer;
 let hours=2,source='library',dj=true,previousY=0;
 const active=()=>!!data.active;
 const item=id=>data.items.find(s=>s.id===id);
 const current=()=>item(data.active)||{};
 const count=(n,one,many)=>n+' '+(n===1?one:many);
 const hoursText=n=>count(n,'hora','horas');
 const songs=n=>count(n,'canción','canciones');
 const voices=n=>count(n,'locución','locuciones');
 const pct=n=>Math.min(100,Math.max(0,Math.round(Number(n)||0)));
 const bytes=n=>{
  if(!(n>0))return '0 MB';
  const gb=n>=1e9;
  return (gb?n/1e9:Math.max(1,Math.round(n/1e6))).toLocaleString('es-ES',{maximumFractionDigits:gb?2:0})+(gb?' GB':' MB');
 };
 const duration=n=>{
  const min=Math.floor(n/60000),h=Math.floor(min/60);
  return (h?h+' h':'')+(min%60||!h?(h?' ':'')+(min%60)+' min':'');
 };
 const date=n=>n?new Date(n).toLocaleDateString('es-ES',{day:'numeric',month:'short'}):'';
 const label=s=>s.name||'Sesión de '+hoursText(s.hours);
 const engine=()=>engines[settings.engine]||'DJ';
 const title='Sesiones sin conexión';
 const editable=()=>!data.job&&!data.opening&&!active()&&!submitted;
 const fresh=()=>!data.items.length||building;
 const summary=()=>active()?'En reproducción · '+label(current()):
  data.job?data.job.phase+' · '+pct(data.job.percent)+' %':
  data.items.length?count(data.items.length,'sesión guardada','sesiones guardadas'):'Música, letras y DJ';
 // El viaje copia las preferencias de la radio al abrirse y después tiene su
 // propia frecuencia. Solo el usuario puede confirmar o pedir un plan de pago.
 const modes={smart:'Automático',fixed:'Fijo',random:'Aleatorio'};
 const clampGap=n=>Math.min(12,Math.max(1,Math.round(Number(n)||1)));
 let timing={},requestId=0,draft=null,pending=null;
 function initialTiming(){
  const {mode,interval,min,max}=settings;
  timing={mode:Object.prototype.hasOwnProperty.call(modes,mode)?mode:'smart',interval:clampGap(interval),min:clampGap(min),max:Math.max(clampGap(min),clampGap(max))};
 }
 function frequency(){
  if(timing.mode==='smart')return 'DJ local';
  return timing.mode==='fixed'||timing.min===timing.max?'Cada '+songs(timing.mode==='fixed'?timing.interval:timing.min):
   'Entre '+timing.min+' y '+timing.max+' canciones';
 }
 function timingRange(k,title){
  const n=timing[k];
  return `<div class="range"><div class="between"><label for="trip-${k}">${title}</label>
   <b id="trip-n-${k}">${n}</b></div>
   <input id="trip-${k}" data-cadence="${k}" type="range" min="1" max="12" step="1" value="${n}"
     aria-valuetext="${songs(n)}" style="--percent:${100*(n-1)/11}%"></div>`;
 }
 function automaticHelp(){
  return 'El DJ local elige según la duración y los cambios de artista. '+
   (plan?.planner?'Al revisar puedes elegir con '+plan.planner+'.':'Luego puedes editar la selección.');
 }
 function cadence(){
  return `<div class="tripCadence">
   <h3>Cuándo interviene</h3>
   <div class="segment" role="group" aria-label="Frecuencia del DJ en esta sesión">${Object.entries(modes).map(([id,label])=>
    `<button data-a="tripMode" data-id="${id}" aria-pressed="${timing.mode===id}" class="${timing.mode===id?'selected':''}">${label}</button>`).join('')}</div>
   ${timing.mode==='smart'?`<p id="tripAutoHelp">${esc(automaticHelp())}</p>`:
   timing.mode==='fixed'?timingRange('interval','Cada cuántas canciones'):
   timingRange('min','Mínimo de canciones')+timingRange('max','Máximo de canciones')}
  </div>`;
 }
 function setTiming(k,value){
  const n=clampGap(value);
  if(n===timing[k])return;
  timing[k]=n;
  if(k==='min'&&timing.max<n)timing.max=n;
  if(k==='max'&&timing.min>n)timing.min=n;
  for(const t of $$('[data-cadence]')){
   const key=t.dataset.cadence,v=timing[key];
   t.value=v;t.setAttribute('aria-valuetext',songs(v));
   t.style.setProperty('--percent',100*(v-1)/11+'%');
   $('#trip-n-'+key).textContent=v;
  }
  estimate(180);
 }

 function entry(){
  return cardRow('trips','tape',title,summary());
 }
 function open(){
  if(page==='trips')return;
  from=page;previousY=$('#main').scrollTop;
  dj=!!settings.enabled;building=false;initialTiming();resetEstimate();
  changePage('trips');send('tripState');
  if(editable()&&fresh())estimate();
 }
 function resetEstimate(){
  clearTimeout(estimateTimer);clearTimeout(estimateWait);
  cancelSuggestion();draft=null;estimateTimer=estimateWait=plan=null;
 }
 function back(){
  resetEstimate();
  changePage(from);$('#main').scrollTop=previousY;
 }
 function status(){
  if(!plan)return `<div class="tripWait">${I('spin')}Calculando la sesión…</div>`;
  if(plan.error)return `<div class="tripFailure" role="alert">${esc(plan.error)}${rowbtn('tripRecalc','refresh','Volver a calcular')}</div>`;
  const stats=[[plan.tracks,'Canciones'],[bytes(draft?estimateSize():plan.size),'Espacio aprox.']];
  if(plan.dj)stats.splice(1,0,[draft?draft.marked.size:plan.expected,'Locuciones']);
  return `<div class="tripStats">${stats.map(([value,name])=>`<div><b>${esc(value)}</b><small>${name}</small></div>`).join('')}</div>
  ${plan.overlapMs>0?'<p class="tripHint">La selección incluye música extra para cubrir el tiempo que se solapan las canciones.</p>':''}
  ${plan.repeat?'<p class="tripHint">Se repetirán canciones para completar la duración.</p>':''}`;
 }
 function updateEstimate(){
  if(page!=='trips'||!$('#tripEstimate'))return;
  const help=$('#tripAutoHelp');if(help)help.textContent=automaticHelp();
  $('#tripEstimate').innerHTML=status();
  $('#tripReview').disabled=!(plan?.token&&!plan.error&&editable());
 }
 function estimate(delay=0){
  resetEstimate();updateEstimate();
  const seq=++requestId;
  estimateTimer=setTimeout(()=>{
   estimateTimer=null;
   if(!editable()||page!=='trips'||!fresh())return;
   estimateWait=setTimeout(()=>{
    estimateWait=null;plan={error:'No ha llegado la estimación. Vuelve a intentarlo.'};updateEstimate();
   },20000);
   send('tripEstimate',{hours,source,dj,...timing,requestId:seq});
  },delay);
 }
 function receiveEstimate(info){
  if(!estimateWait||info.requestId!==requestId||page!=='trips'||!fresh()||!editable()||info.hours!=null&&info.hours!==hours||
      info.source!=null&&info.source!==source||info.dj!=null&&info.dj!==dj)return;
  clearTimeout(estimateWait);estimateWait=null;
  plan=info.token||info.error?info:{error:'No se pudo preparar esta selección.'};
  if(plan.dj&&!plan.error&&(!Array.isArray(plan.playlist)||plan.playlist.length!==plan.tracks||!validTurns(plan.turns))){
   plan={error:'No se pudieron comprobar las intervenciones.'};
  }
  updateEstimate();
 }
 function builder(){
  return `<section class="tripBuilder">
   <div class="tripHours">
    <div class="tripDial">
     ${button('tripLess','minus','Restar una hora','',hours<=1?'disabled':'')}
     <div class="tripLength">
      <span aria-hidden="true"><b id="tripNumber">${hours}</b> <span id="tripUnit">${hours===1?'hora':'horas'}</span>${I('down')}</span>
      <select aria-label="Horas de música" id="tripHours">${Array.from({length:24},(_,i)=>`<option value="${i+1}" ${hours===i+1?'selected':''}>${hoursText(i+1)}</option>`).join('')}</select>
     </div>
     ${button('tripMore','plus','Sumar una hora','',hours>=24?'disabled':'')}
    </div>
    <div class="tripScale">
     <input type="range" id="tripRange" min="1" max="24" step="1" value="${hours}" aria-label="Ajustar horas" aria-valuetext="${hoursText(hours)}" style="--percent:${100*(hours-1)/23}%">
     <div aria-hidden="true">${Array.from({length:24},(_,i)=>`<span class="${[0,5,11,17,23].includes(i)?'marked':''}">${[0,5,11,17,23].includes(i)?i+1:''}</span>`).join('')}</div>
    </div>
   </div>
   <div class="tripOptions">
    <div class="between"><label for="tripSource">Música</label>
    <select id="tripSource">${Object.entries(sources).map(([v,s])=>`<option value="${v}" ${source===v?'selected':''}>${s}</option>`).join('')}</select></div>
    <div class="between"><div><b>Incluir al DJ</b><small id="tripEngine">${esc(dj?engine():'Solo música')}</small></div>
     <button class="toggle ${dj?'on':''}" data-a="tripDj" role="switch" aria-label="Incluir al DJ" aria-checked="${dj}"></button></div>
    ${dj?cadence():''}
    <div id="tripEstimate" aria-live="polite">${status()}</div>
    <button id="tripReview" class="primary" data-a="tripReview" ${!plan?.token||plan.error||!editable()?'disabled':''}>${I('download')}Revisar descarga</button>
    <p>Se guardan canciones completas, su ajuste de volumen y las letras disponibles.${dj?' También las intervenciones del DJ.':''}</p>
   </div></section>`;
 }
 function adjust(n){
  const next=Math.max(1,Math.min(24,Math.round(n)||1));
  if(hours===next)return;
  hours=next;
  $('#tripHours').value=hours;$('#tripNumber').textContent=hours;
  $('#tripUnit').textContent=hours===1?'hora':'horas';
  const range=$('#tripRange');range.value=hours;range.setAttribute('aria-valuetext',hoursText(hours));
  range.style.setProperty('--percent',100*(hours-1)/23+'%');
  $('[data-a=tripMore]').disabled=hours>=24;$('[data-a=tripLess]').disabled=hours<=1;
  estimate(180);
 }
 const costNotice=n=>`<p class="tripCost">${n?'Hasta '+voices(n)+'. ':''}Las API pueden cobrar los guiones y el audio al prepararlos, incluso si cancelas después.</p>`;
 // Cada fila representa una aparición en la cola, incluso si se repite la
 // canción. Nunca se envían títulos, rutas ni credenciales al confirmar.
 function validTurns(turns){
  return Array.isArray(turns)&&turns.every(n=>Number.isInteger(n)&&n>=0&&n<plan.playlist.length)
   &&new Set(turns).size===turns.length;
 }
 function chosen(){
  return [...draft.marked].sort((a,b)=>a-b);
 }
 function estimateSize(){
  return Math.max(0,plan.size+(draft.marked.size-plan.expected)*(plan.clipBytes||0));
 }
 function amount(){
  const n=draft.marked.size;
  return n?'Hasta '+voices(n)+' · '+(plan.engine||engine()):'Solo música';
 }
 function space(){
  return 'Unos '+bytes(estimateSize())+(plan.free?' · '+bytes(plan.free)+' libres':'');
 }
 function turnRows(from){
  const end=Math.min(plan.playlist.length,from+60);
  let html='';
  for(let i=from;i<end;i++){
   const t=plan.playlist[i];
   html+=`<button data-a="tripTurn" data-id="${i}" role="checkbox" aria-checked="${draft.marked.has(i)}">
    <span class="tripNumber">${i+1}</span><span class="grow"><b class="ellipsis">${esc(t.title||'Sin título')}</b>
    <small class="ellipsis">${esc(t.artist||'Artista desconocido')}</small></span>
    <span class="tripMark">${I('check')}</span></button>`;
  }
  if(end<plan.playlist.length)html+=`<button data-a="tripMoreSongs" data-id="${end}">${I('down')}Ver más canciones</button>`;
  return html;
 }
 function planner(){
  if(!plan.dj)return '';
  return `<section class="tripTurns">
   <div class="between"><h3>Intervenciones</h3><span id="tripCount" aria-live="polite"></span></div>
   <p>Marca las canciones que quieres que presente el DJ. Puedes elegirlas una a una.</p>
   ${timing.mode==='smart'&&plan.planner?`<div class="tripAI">
    <button data-a="tripSuggest" class="secondary"></button>
    <p>Al pedir una propuesta, ${esc(plan.planner)} recibirá los títulos, los artistas y la duración. La consulta puede tener coste.</p>
    <p id="tripProblem" role="alert" hidden></p>
   </div>`:''}
   <div class="between tripSelection">
    <span id="tripOrigin" role="status"></span>
    <button data-a="tripClear">Desmarcar</button><button data-a="tripReset">Restaurar</button>
   </div>
   <div id="tripSongs" role="group" aria-label="Canciones que presenta el DJ">${turnRows(0)}</div>
  </section>`;
 }
 function updateReview(){
  if(sheet!=='tripReview'||!draft||!plan)return;
  $('#tripAmount').textContent=amount();
  $('#tripSpace').textContent=space();
  const pay=$('#tripCharge');if(pay)pay.hidden=!draft.marked.size;
  $('#tripVoiceNote').hidden=!draft.marked.size;
  $('[data-a=tripCreate]').disabled=!!pending;
  if(!plan.dj)return;
  const n=draft.marked.size,changed=n!==draft.base.length||draft.base.some(i=>!draft.marked.has(i));
  $('#tripCount').textContent=voices(n);
  $('#tripOrigin').textContent=pending?'Eligiendo…':changed?'Manual':draft.origin;
  $('[data-a=tripReset]').disabled=!changed;
  $('[data-a=tripClear]').disabled=!n;
  const ask=$('[data-a=tripSuggest]');
  if(ask){
   ask.innerHTML=pending?I('spin')+'Cancelar propuesta':I('radio')+'Elegir con '+esc(plan.planner);
   $('#tripProblem').hidden=!draft.error;$('#tripProblem').textContent=draft.error;
  }
  for(const row of $$('[data-a=tripTurn]')){
   row.setAttribute('aria-checked',String(draft.marked.has(Number(row.dataset.id))));
  }
 }
 function cancelSuggestion(){
  if(!pending)return;
  const {token,requestId,timer}=pending;
  clearTimeout(timer);pending=null;
  send('tripCancelSuggest',{token,requestId});
 }
 function askSuggestion(){
  if(!plan?.planner||timing.mode!=='smart'||sheet!=='tripReview'||!editable()||!draft)return;
  if(pending){cancelSuggestion();updateReview();return}
  draft.error='';
  const token=plan.token,id=++requestId;
  pending={token,requestId:id,timer:setTimeout(()=>{
   cancelSuggestion();
   if(draft){draft.error='La propuesta ha tardado demasiado. Se mantiene tu selección.';updateReview()}
  },60000)};
  updateReview();
  send('tripSuggest',{token,requestId:id});
 }
 function receiveSuggestion(info){
  if(!pending||sheet!=='tripReview'||!plan||!draft||pending.token!==info.token||
     info.requestId!==pending.requestId||plan.token!==info.token)return;
  clearTimeout(pending.timer);pending=null;
  if(info.error||!validTurns(info.turns))draft.error=info.error||'La propuesta no es válida. Se mantiene tu selección.';
  else{
   draft.origin=plan.planner;draft.error='';
   draft.base=info.turns;draft.marked=new Set(info.turns);
   $('#tripSongs').scrollTop=0;
  }
  updateReview();
 }
 function changeTurns(action,id){
  if(sheet!=='tripReview'||!draft||!plan?.dj)return;
  cancelSuggestion();draft.error='';
  const n=Number(id);
  if(action==='tripClear')draft.marked.clear();
  else if(action==='tripReset')draft.marked=new Set(draft.base);
  else if(Number.isInteger(n)&&n>=0&&n<plan.playlist.length){
   if(draft.marked.has(n))draft.marked.delete(n);else draft.marked.add(n);
  }
  updateReview();
 }
 function closeReview(){
  cancelSuggestion();
  if(draft&&$('#tripName')){draft.name=$('#tripName').value;updateEstimate()}
 }
 function review(){
  if(!plan?.token||plan.error||!editable())return;
  if(!draft){
   const base=plan.dj?plan.turns:[];
   draft={name:'',base,marked:new Set(base),origin:frequency(),error:''};
  }
  modal('tripReview','Revisar descarga',`<div class="tripFacts">
     <div>${I('music')}<span>${sources[source]} · ${songs(plan.tracks)} · ${duration(plan.duration)}</span></div>
     <div>${I('mic')}<span id="tripAmount">${esc(amount())}</span></div>
     <div>${I('download')}<span id="tripSpace">${esc(space())}</span></div>
    </div>
    ${planner()}
    <label for="tripName">Nombre de la sesión <small>· Opcional</small></label>
    <input id="tripName" maxlength="64" autocomplete="off" placeholder="Viaje de ${hoursText(hours)}" value="${esc(draft.name)}">
    ${plan.overlapMs>0?'<p class="tripHint">La selección incluye música extra para cubrir el tiempo que se solapan las canciones.</p>':''}
  ${plan.repeat?`<p class="tripHint">La selección tiene ${songs(plan.unique)}. Se repetirá para llegar a la duración elegida.</p>`:''}
    ${plan.warning?`<p class="tripHint">${esc(plan.warning)}</p>`:''}
    ${plan.paid&&plan.dj?'<div id="tripCharge">'+costNotice(0)+'</div>':''}
    <p class="note"><span id="tripVoiceNote">Las voces se piden al confirmar. </span>Usa wifi si quieres evitar el consumo de datos móviles.</p>
    ${flat('tripCreate','download','Preparar sesión','primary')}`);
  updateReview();
 }

 function jobCard(job){
  const percent=pct(job.percent);
  return `<section id="tripJob" class="tripBuilder">
    <div class="tripJob">
     <div class="between"><span class="overline">${job.stopping?'CANCELANDO':'PREPARANDO'}</span><b>${percent} %</b></div>
     <h2>${esc(job.name||'Sesión sin conexión')}</h2>
     <div class="meter" role="progressbar" aria-label="Progreso" aria-valuenow="${percent}" aria-valuemin="0" aria-valuemax="100"><div style="width:${percent}%"></div></div>
     <div class="between"><b>${esc(job.phase||'Organizando la música')}</b>${job.total?`<small>${job.done||0} de ${job.total}</small>`:''}</div>
     <small class="ellipsis">${esc(job.title||'')}</small>
    </div>
    <div class="tripOptions"><p>Las sesiones guardadas estarán disponibles cuando termine la preparación.</p>
     ${flat('tripCancelAsk','x','Cancelar preparación','secondary',job.stopping?'disabled':'')}</div>
   </section>`;
 }
 function saved(s){
  const playing=data.active===s.id,extra='data-id="'+esc(s.id)+'"';
  const missing=Math.max(0,s.expected-s.clips),warn=missing||s.levels<s.tracks;
  const facts=[
   ['wave','Volumen ajustado',s.levels+' de '+s.tracks],
   ['lyrics','Letras guardadas',s.lyrics+' de '+s.tracks],
   ['clock','Letras con tiempos',s.synced+' de '+s.tracks],
   ['mic','Intervenciones',s.expected?s.clips+' de '+s.expected:'Sin DJ']
  ];
  const btn=playing?flat('tripStop','stop','Salir de la sesión','secondary'):
    flat('tripPlay','play','Escuchar','primary',extra);
  return `<section class="block tripSaved ${playing?'tripPlaying':''}">
    <div class="row"><span class="tripTape">${I(playing?'wave':'tape')}</span>
     <div class="grow"><small>${playing?'EN REPRODUCCIÓN':s.broken?'NO DISPONIBLE':warn?'PARCIAL':'GUARDADA'}${s.created?' · '+esc(date(s.created)):''}</small>
      <h3>${esc(label(s))}</h3></div>
      ${editable()?button('tripDeleteAsk','trash','Eliminar '+label(s),'pale small',extra):''}
    </div>
    ${s.broken?'':`<div class="tripMeta">${duration(s.duration)} · ${songs(s.tracks)} · ${bytes(s.size)}</div>
    <div class="tripReport">${facts.map(f=>`<div>${I(f[0])}<span class="grow">${f[1]}</span><b>${f[2]}</b></div>`).join('')}</div>`}
    ${s.error?`<p class="tripHint">${esc(s.error)}</p>`:''}
    ${editable()&&missing?flat('tripRetryAsk','refresh','Completar '+voices(missing),'secondary',extra):''}
    ${!s.broken&&(playing||editable())?btn:''}
   </section>`;
 }
 function dashboard(){
  const showBuilder=editable()&&fresh(),size=data.items.reduce((n,s)=>n+s.size,0);
  return `<div class="page tripPage">
    <button data-a="tripBack" class="tripBack">${I('left')}${esc(tabs.find(v=>v[0]===from)?.[1]||'Volver')}</button>
    <h1>${title}</h1>
    <div class="subtitle">${data.free?bytes(data.free)+' libres en el móvil':'Tu emisora en modo avión.'}</div>
    ${data.message&&!data.job?`<p class="tripMessage" role="status">${esc(data.message)}</p>`:''}
    ${data.job?jobCard(data.job):submitted?'<p class="tripWait" role="status">'+I('spin')+'Preparando la sesión…</p>':''}
    ${editable()&&!fresh()?flat('tripNew','plus','Preparar otra sesión','primary'):''}
    ${showBuilder?builder():''}
    ${showBuilder&&data.items.length?rowbtn('tripCloseNew','left','Volver a mis sesiones'):''}
    ${data.items.length?`<div class="between overline"><span>EN EL MÓVIL</span><span>${bytes(size)}</span></div>`:''}
    ${data.items.map(saved).join('')}
   </div>`;
 }

 function receive(next){
  const was=data,changed=(was.active||'')!==(next.active||'');
  data={...next,items:Array.isArray(next.items)?next.items:[]};
  if(data.job||active()||data.opening){building=false;resetEstimate()}
  if(submitted&&(data.job||data.message||data.items.length!==was.items.length)){
   submitted=false;clearTimeout(submitTimer);
  }
  if(changed){
   hide();plan=null;groupKey='';listIndex=-1;filter='own';query='';limit=65;
   changePage(active()?'radio':page==='fm'?'fm':'trips');
   if(page==='trips'&&editable()&&fresh())estimate();
   return;
  }
  if(page==='trips'){
   if(was.job&&data.job&&was.job.id===data.job.id&&$('#tripJob')){
    let template=document.createElement('template');template.innerHTML=jobCard(data.job);
    if(was.job.stopping!==data.job.stopping)$('#tripJob').replaceWith(template.content.firstElementChild);
    else $('#tripJob .tripJob').replaceWith(template.content.querySelector('.tripJob'));
   }else{
    if(!data.job&&was.job&&sheet==='tripCancelAsk')hide();
    if(data.job&&sheet==='tripReview')hide();
    render();
    if(editable()&&fresh()&&!plan&&!estimateTimer&&!estimateWait)estimate();
   }
   return;
  }
  for(const el of $$('button[data-a=trips] .tripSummary, button.prefRow[data-a=trips] small'))el.textContent=summary();
  const badge=$('#tripWork');
  if(badge)badge.innerHTML=radioStatus();
  if(was.job&&!data.job)toast(data.message||'La preparación ha terminado.');
 }
 function submit(action,args){
  if(submitted||!editable())return;
  hide();submitted=true;plan=null;render(true);
  submitTimer=setTimeout(()=>{
   submitted=false;
   send('tripState');
   if(page==='trips'){render();if(fresh()&&editable())estimate()}
  },8000);
  send(action,args);
 }
 function action(a,id){
  const s=item(id),attr='data-id="'+esc(id)+'"';
  switch(a){
   case 'trips':open();return;
   case 'tripBack':back();return;
   case 'tripMore':adjust(hours+1);return;
   case 'tripLess':adjust(hours-1);return;
   case 'tripDj':dj=!dj;plan=null;render();estimate();return;
   case 'tripMode':
    if(!dj||timing.mode===id||!Object.prototype.hasOwnProperty.call(modes,id))return;
    timing.mode=id;plan=null;render();estimate();return;
   case 'tripSuggest':askSuggestion();return;
   case 'tripTurn':case 'tripClear':case 'tripReset':changeTurns(a,id);return;
   case 'tripMoreSongs':
    if(sheet==='tripReview'&&plan?.dj){
     const more=$('[data-a=tripMoreSongs]');
     if(more&&more.dataset.id===id)more.outerHTML=turnRows(Number(id));
    }
    return;
   case 'tripRecalc':estimate();return;
   case 'tripReview':review();return;
   case 'tripNew':building=true;dj=!!settings.enabled;initialTiming();plan=null;render(true);estimate();return;
   case 'tripCloseNew':building=false;resetEstimate();render(true);return;
   case 'tripCreate':
    if(sheet==='tripReview'&&plan?.token&&draft&&!pending)submit(a,{token:plan.token,name:$('#tripName').value.trim(),turns:chosen()});
    return;
   case 'tripCancelAsk':
    if(!data.job||data.job.stopping)return;
    modal(a,'¿Cancelar la preparación?',`<p>Se interrumpirá la descarga de «${esc(data.job.name)}». Las llamadas a las API que ya se hayan hecho pueden tener coste.</p>`+
     flat('tripCancel','stop','Cancelar preparación','primary','data-id="'+esc(data.job.id)+'"')+rowbtn('close','left','Seguir preparando'));return;
   case 'tripCancel':hide();if(data.job&&String(data.job.id)===id)send(a);return;
   case 'tripRetryAsk':
    if(!s||!editable())return;
    modal(a,'Completar el DJ',`<p>Se prepararán las intervenciones pendientes de «${esc(label(s))}» con la voz y los ajustes actuales de ${esc(engine())}. Se conservarán las que ya tienes.</p>`+
     (isPaid()||settings.engine==='studio'?costNotice(Math.max(0,s.expected-s.clips)):'')+
     flat('tripRetry','refresh','Completar intervenciones','primary',attr)+rowbtn('close','left','Volver'));return;
   case 'tripRetry':if(s&&sheet==='tripRetryAsk')submit(a,{id});return;
   case 'tripPlay':if(s&&!s.broken&&editable()){send(a,{id});hide()}return;
   case 'tripStop':if(active()){send(a);hide()}return;
   case 'tripDeleteAsk':
    if(!s||!editable())return;
    modal(a,'¿Eliminar la sesión?',`<p>Se borrará la copia de «${esc(label(s))}» de este móvil${s.size?' y se liberarán '+bytes(s.size):''}. La música original se conserva.</p>`+
     flat('tripDelete','trash','Eliminar sesión','primary',attr)+rowbtn('close','left','Cancelar'));return;
   case 'tripDelete':
    if(s&&editable()&&sheet==='tripDeleteAsk'){hide();send(a,{id})}return;
  }
 }
 function change(t){
  if(t.dataset.cadence)setTiming(t.dataset.cadence,t.value);
  else if(t.id==='tripSource'){source=t.value;estimate()}
  else if(t.id==='tripHours'||t.id==='tripRange')adjust(Number(t.value));
 }
 function radioStatus(){
  if(data.job)return `<button data-a="trips" class="tripBadge" aria-label="Sesión en preparación, ${pct(data.job.percent)} por ciento">${I('download')}${pct(data.job.percent)} %</button>`;
  return state.playing?'<span class="liveDot">Al aire</span>':'';
 }
 function progressStrip(){
  let bar=$('#tripBar');
  document.documentElement.dataset.journey=active()?'yes':'no';
  if(!active()){if(bar)bar.remove();return}
  if(!bar){
   bar=document.createElement('div');bar.id='tripBar';$('#shell').insertBefore(bar,$('#main'));
  }
  bar.innerHTML=`<button data-a="trips" class="grow">${I('tape')}<span class="ellipsis">Sin conexión · ${esc(label(current()))}</span></button>
   <button data-a="tripStop" class="tripExit" aria-label="Salir de la sesión sin conexión">Salir ${I('x')}</button>`;
 }
 function libraryView(){
  return `<div class="page"><h1>Biblioteca</h1>
   <div class="subtitle">${esc(label(current()))} · ${songs(queue.ids.length)}</div>
   <div class="search">${I('search')}<input type="search" id="search" placeholder="Buscar en la sesión" aria-label="Buscar en la sesión" value="${esc(query)}"></div>
   <div id="results"></div></div>`;
 }
 function sessionRow(t,i,playing=state.index){
  return `<div class="track ${playing===i?'current':''}"><button class="row grow" data-a="jump" data-i="${i}">${cover(t)}${details(t)}</button>
   ${playing===i?'<span class="tint">'+I('wave')+'</span>':''}
   ${button('fav','heart',fav(t.id)?'Quitar de favoritas':'Añadir a favoritas',fav(t.id)?'active':'','data-id="'+esc(t.id)+'"',fav(t.id))}</div>`;
 }
 function sessionResults(){
  const q=fold(query),songs=queue.ids.map((id,i)=>[lookup.get(id),i]).filter(([t])=>t&&(!q||fold([t.title,t.artist,t.album].join(' ')).includes(q)));
  $('#results').innerHTML=songs.slice(0,limit).map(([t,i])=>sessionRow(t,i)).join('')+
   (limit<songs.length?flat('more','down','Ver más'):'')+(!songs.length?'<p class="note">Sin coincidencias.</p>':'');
 }
 function sessionDJ(){
  const s=current(),clips=s.clips||0;
  return `<div class="page"><h1>Mi DJ</h1><p class="subtitle">${esc(label(s))}</p>
   <div class="block radioMix"><h3>${clips?voices(clips)+' en el móvil':'Solo música'}</h3>
   <p>${clips?'El DJ reproduce las intervenciones grabadas para esta sesión.':'Esta sesión no tiene intervenciones guardadas.'} Sal de la sesión para cambiar la personalidad o probar otra voz.</p>
   ${clips?range('djGain','Volumen del DJ',-12,12,' dB'):''}
   ${flat('trips','tape','Ver sesión')}</div>
   <section class="block" id="transcript" ${state.speech?'':'hidden'}>${transcript()}</section></div>`;
 }
 function sessionStrip(){
  const playing=state.holding||state.live;
  return `<div class="djstrip"><button class="voice" data-a="${playing?'silence':'trips'}" aria-label="${playing?'Interrumpir voz':'Ver sesión'}">${I(playing?'stop':'tape')}</button>
   <button class="grow" data-a="${state.speech?'detail':'trips'}"><b>${state.overlap?'DJ sobre la intro':playing?'DJ de la sesión':'Sesión sin conexión'}</b>
   <small class="ellipsis">${playing?esc(state.speech):'Tema '+(state.index+1)+' de '+queue.ids.length+' · '+esc(label(current()))}</small></button>
   ${button('tab','right','DJ de la sesión','grey','data-page="mic"')}</div>`;
 }
 function device(){
  return `<div class="page"><button data-a="sourceBack" class="tripBack">${I('left')}${sourceOrigin==='library'?'Biblioteca':sourceOrigin==='settings'?'Ajustes':'Mi DJ'}</button><h1>Fuentes de música</h1><div class="block"><h3>Escuchando sin conexión</h3>
   <p>La música de «${esc(label(current()))}» está en el móvil. Para añadir archivos o conectar un servidor, sal de la sesión.</p>
   ${flat('tripStop','x','Salir de la sesión','secondary')}</div></div>`;
 }
 return {receive,receiveEstimate,receiveSuggestion,closeReview,dashboard,active,open,back,action,change,entry,summary,progressStrip,radioStatus,
  libraryView,sessionResults,sessionRow,sessionDJ,sessionStrip,device};
})();


function analyst(){
 if(energy.running)return 'Analizando '+(energy.done||0)+' de '+energy.total+' pistas';
 if(!energy.total)return 'Añade canciones del móvil para empezar';
 return (energy.leveled||0)+' de '+energy.total+' con nivel medido';
}
function voiceState(){
 if(pack.percent>=0)return pack.removing?'Eliminando…':(pack.hdTransfer?'Kokoro':'Piper')+' · '+pack.percent+' %';
 if(omni.installed)return 'OmniVoice instalado · '+(omni.reference?'Con referencia':'Cinco perfiles');
 if(pack.hdInstalled)return pack.installed?'Kokoro y Piper · Cinco voces':'Kokoro · Tres voces instaladas';
 return pack.installed?'Piper instalado · También tienes Kokoro':'Kokoro y Piper · Cinco voces';
}
const chipEnabled=()=>chip.unified?(chip.mode==='system'?!!chip.originPanel:!!settings.chip):!!(chip.supported&&settings.chip&&!chip.blocked);
const playerModes={live:'Píldora y tarjeta',card:'Tarjeta clásica',system:'Isla Origin',legacy:'Compatibilidad 1.14'};
const availableModes=()=>chip.supported?['live','card','system','legacy']:['card','system'];
const playerMode=()=>availableModes().includes(chip.mode)?chip.mode:availableModes()[0];
function playerStatus(mode){
 const live=mode==='live'||mode==='legacy';
 const reason=chip.reason||(chip.active?'active':'idle');
 const issue=mode==='system'?'':['permission','notifications','channel','promotion'].includes(reason)?reason:
    chip.permission===false?'permission':chip.notifications===false?'notifications':
    live&&chip.promotion===false?'promotion':mode!=='system'&&chip.channel===false?'channel':'';
 const messages={
  permission:chipReasons.permission,notifications:chipReasons.notifications,
  channel:'Activa el canal de notificaciones del reproductor en Android.',promotion:chipReasons.promotion,
  pending:'Esperando a que Android confirme la píldora.',active:'Android ha confirmado la actividad en directo.',
  rejected:'Android no ha activado la píldora. Puedes volver a intentarlo con «Restablecer reproductor».',
  demoted:'Android ha retirado la píldora. Puedes restablecer el reproductor para recuperarla.',
  paused:'Música en pausa. La píldora se solicitará al reanudar.',
  system:'OriginOS recibe la portada y los controles. El teléfono decide si muestra el reproductor en la isla.',
  card:'Ondia usa una notificación de reproducción sin solicitar la píldora.',
  idle:'Al reproducir música, Ondia solicitará la píldora y la tarjeta a Android.'
 };
 return {text:messages[issue]||messages[live?reason:mode]||messages.idle,help:issue==='permission'?'notifications':issue};
}
function pillState(){
 if(chip.unified)return playerModes[playerMode()]+(chip.foreground?' · Audio en primer plano':'');
 if(!chip.supported)return 'Requiere Android 16 o posterior';
 if(!settings.chip)return 'Actividad en directo desactivada';
 if(chip.blocked)return 'Inactiva · Toca para reactivar';
 if(chip.active)return 'Actividad en curso';
 return chip.reason==='idle'?'Activada · En espera':chip.reason==='pending'?'Esperando al sistema':'Comprueba los permisos';
}
let prefQuery='', part='show', sourceOrigin='library', sourceScroll=0;
function beatCaption(){
 if(!settings.beatMix)return 'Desactivada';
 return settings.mixSeconds+' s · Hasta un '+settings.mixLimit+' %';
}
const bpmLabel=n=>Number.isFinite(n)&&n>0?Math.round(n):'–';
function deckCaption(){
 if(audioRoute.direct())return 'Sin mezcla';
 return settings.beatMix&&state.bpm>0?bpmLabel(state.bpm)+' BPM':'Mezcla';
}
function beatCard(){
 let i=state.index+1;
 if(i>=queue.ids.length&&queue.repeat===1)i=0;
 const stop=state.stopAfter===1||queue.repeat===2||state.stopAfter===2&&(!hasBlocks()||!i||!!queue.blocks?.[i]);
 const next=stop?null:lookup.get(state.nextBeatId??queue.ids[i]);
 const bpm=(song,incoming)=>{
   const manual=incoming?state.nextBeatManual:state.beatManual;
   const n=incoming?state.nextBpm:state.bpm;
   return `<section class="beatTune">
    <div><small>${incoming?'Siguiente':'Suena ahora'}</small><span class="ellipsis">${esc(song.title)}</span></div>
    <div><b>${bpmLabel(n)} <em>BPM</em>${manual?'<small>Manual</small>':''}</b>${Scenes.beatChoices(state,song,incoming)}</div>
   </section>`;
 };
 return `<div class="beatMeter beatAdjust ${state.mixing?'inMix':''}">
  ${bpm(track(),false)}${next&&next.id!==state.id?bpm(next,true):''}
 </div><p role="status">${esc(state.mixStatus||'El tempo aparecerá cuando Ondia detecte un pulso estable.')}</p>
 <p>${state.mixing?'Podrás ajustar el pulso cuando termine la mezcla.':'Si oyes el pulso a la mitad o al doble, elige el valor que encaja. Ondia lo guarda para esa canción.'}</p>`;
}
function updateConnection(){
 const el=$('#cacheProgress');
 if(el)el.textContent=Scenes.cacheText(settings.streamCache,state.streamReady,state.streamTarget,state.streamFailed).replace(' en caché',' precargadas');
}
// El inventario se mide en el servicio. Los bytes de archivos externos no
// se suman al uso de Ondia, y la precarga tiene un ciclo de vida separado.
const diskUsage=(()=>{
 const units=['B','KiB','MiB','GiB','TiB'];
 const value=n=>Number.isFinite(n)&&n>0?n:0;
 function size(n){
  n=value(n);let u=0;
  while(n>=1024&&u<units.length-1){n/=1024;u++}
  return n.toLocaleString('es-ES',{maximumFractionDigits:u===0?0:n<10?2:1})+' '+units[u];
 }
 const tracks=n=>value(n).toLocaleString('es-ES')+(n===1?' canción':' canciones');
 let data=null,pending=false,clearing=false,origin='',notice='',fromConnection=false;
 const retained=()=>data?value(data.streams)+value(data.streamPending):0;
 const limits=[[1,'1 GiB'],[5,'5 GiB'],[10,'10 GiB'],[25,'25 GiB'],[0,'Sin límite']];
 function hint(){
  return settings.keepStreams?(settings.cacheGb?'Caché de hasta '+settings.cacheGb+' GiB':'Caché sin límite'):
   settings.streamCache?'Precargar '+settings.streamCache+' canciones':'Precarga desactivada';
 }
 function switchPanel(){
  return `<section class="streamStore">
   ${prefSwitch('keepStreams','Guardar música en caché')}
   <p id="cacheHelp">Reutiliza las canciones que escuchas en streaming. Al desactivar la caché, Ondia deja de usar las copias sin borrarlas.</p>
   <div id="streamLimit" ${settings.keepStreams?'':'hidden'}>
    <div class="between">${simpleChoices('cacheGb','Tamaño máximo',limits)}</div>
    <p id="limitNote"></p>
    <details><summary>Escuchar sin conexión</summary><p>Con la caché activa y la cuenta configurada, puedes escuchar los temas guardados que sigan en tu biblioteca. Android puede liberar espacio. Para llevar también las letras y el DJ, prepara una sesión sin conexión.</p></details>
   </div>
   <div class="between cacheCount"><span id="cacheCount" role="status"></span>${clearButton()}</div>
   <button data-a="storage" class="storageLink">Ver almacenamiento ${I('right')}</button>
  </section>`;
 }
 function clearButton(){
  return `<button class="clearStreams" data-a="clearStreamsAsk" ${!retained()||pending||clearing?'disabled':''}>${I('trash')}Vaciar caché</button>`;
 }
 function group(key,title,parts){
  const total=parts.reduce((a,[field])=>a+value(data[field]),0);
  const byPart=parts.map(([field,label])=>`<div><dt>${label}</dt><dd>${size(data[field])}</dd></div>`).join('');
  const keep=$('#disk-'+key)?.open??(key==='music');
  return {key,total,html:`<details id="disk-${key}" ${keep?'open':''}>
   <summary><i aria-hidden="true" class="disk-${key}"></i><b>${title}</b><strong>${size(total)}</strong>${I('down')}</summary>
   <dl>${byPart}</dl>${key==='music'?clearButton():''}</details>`};
 }
 function report(){
  if(!data)return '';
  const music=[['streams','Caché de streaming · '+tracks(data.streamCount)]];
  if(data.streamPending)music.push(['streamPending','Caché en descarga']);
  music.push(['preload','Precarga y temporales'],['trips','Sesiones sin conexión']);
  const groups=[
   group('music','Música',music),
   group('models','Modelos de IA',[['modelPiper','Piper'],['modelKokoro','Kokoro'],['modelOmni','OmniVoice']]),
   group('app','Aplicación',[['apk','Paquete instalado'],['nativeLibs','Bibliotecas nativas']]),
   group('more','Otros datos',[['voices','Voces y clips del DJ'],['lyrics','Letras'],['covers','Carátulas'],['other','Otros archivos']])
  ];
  const bars=groups.map(g=>g.total?`<i class="disk-${g.key}" style="flex-grow:${g.total}"></i>`:'').join('');
  const external=data.localCount?`<p>Fuera de Ondia · ${tracks(data.localCount)} del móvil${data.localBytes?' ('+(data.localUnknown?'al menos ':'')+size(data.localBytes)+')':''}. No se suman al total.</p>`:'';
  return `<div class="diskTotal"><b>${size(data.total)}</b> en Ondia</div>
   <p>${size(data.available)} libres en el móvil</p>
   <div class="diskBar" aria-hidden="true">${bars}</div>
   ${groups.map(g=>g.html).join('')}
   ${data.partial?'<p>La medida es parcial. Algunas carpetas no se han podido leer.</p>':''}${external}`;
 }
 function update(){
  const el=$('#cacheCount');
  if(el)el.textContent=clearing?'Vaciando…':pending?'Calculando…':data?size(retained())+' · '+tracks(data.streamCount):'Sin datos';
  const link=$('.clearStreams');if(link)link.disabled=!retained()||pending||clearing;
  if($('#diskStatus'))$('#diskStatus').textContent=clearing?'Vaciando la caché…':pending?'Calculando el espacio…':notice||'En este móvil';
  if($('#diskRefresh'))$('#diskRefresh').disabled=pending||clearing;
  if($('#connectionStatus'))$('#connectionStatus').textContent=notice;
  if($('#streamLimit')){
   $('#streamLimit').hidden=!settings.keepStreams;
   $('#limitNote').textContent=settings.cacheGb?'Si se llena, se borran primero las canciones que llevan más tiempo sin sonar.':'Ondia reserva espacio libre aunque no fijes un límite.';
   const toggle=$('.streamStore .toggle');
   toggle.classList.toggle('on',!!settings.keepStreams);
   toggle.setAttribute('aria-checked',String(!!settings.keepStreams));
   $('#cfg-cacheGb').value=settings.cacheGb;
  }
 }
 function measure(){
  if(clearing){update();return}
  pending=true;notice='';update();send('storage');
 }
 function receive(next){
  if(!next)return;
  pending=false;
  if(next.cleared||next.failed){
   clearing=false;
   notice=next.failed?'No se pudo vaciar toda la caché. Inténtalo de nuevo.':'Se ha vaciado la caché de streaming.';
   if(!$('#diskStatus')&&!$('#connectionStatus'))toast(notice);
  }
  if(Number.isFinite(next.total)){
   data=next;
   if($('#diskDetails'))$('#diskDetails').innerHTML=report();
  }else if(next.cleared){
   pending=true;send('storage');
  }else if(!next.failed)notice='No se ha podido medir el espacio.';
  update();
 }
 function open(refresh=true){
  if(refresh)fromConnection=sheet==='connection';
  modal('storage','Almacenamiento',`<div class="storageView">
   <div class="between"><span id="diskStatus" role="status"></span>
   <button id="diskRefresh" data-a="measureStorage">${I('refresh')}Actualizar</button></div>
   <div id="diskDetails">${report()}</div></div>`);
  if(refresh)measure();else update();
 }
 function ask(){
  if(!data||!retained()||pending||clearing)return;
  origin=sheet;
  modal('clearStreams','¿Vaciar la caché?',`<div id="clearCheck">
   <p>Se borrarán las copias de streaming y sus descargas parciales (${size(retained())}). Se conservarán la precarga, tus sesiones sin conexión y los archivos del móvil.</p>
   <button class="primary" data-a="confirmStreams">Vaciar caché</button>
   <button class="secondary" data-a="cancelStreams">Cancelar</button></div>`);
  $('#clearCheck .secondary').focus({preventScroll:true});
 }
 function finish(clear=false){
  if(sheet!=='clearStreams')return;
  if(clear){clearing=true;notice=''}
  if(origin==='connection')connectionPanel(false);else open(false);
  if(clear)send('clearStreams');
 }
 function back(){
  if(sheet==='clearStreams'){finish();return true}
  if(sheet==='storage'&&fromConnection){connectionPanel(false);return true}
  return false;
 }
 return {hint,switchPanel,measure,receive,open,ask,finish,update,back};
})();
function connectionPanel(refresh=true){
 modal('connection','Conexión',`
 ${diskUsage.switchPanel()}
 <p id="connectionStatus" role="status"></p>
 <section class="streamLoad">
  ${simpleChoices('streamCache','Precargar las próximas canciones',[[0,'Desactivado'],[3,'3 canciones'],[4,'4 canciones']])}
  <p>Precarga temporal según el orden de la cola. También usa datos móviles.</p>
  <div class="mixNote" role="status" id="cacheProgress"></div>
 </section>
 ${flat('close','check','Listo','primary')}`,sheet==='connection');
 updateConnection();
 if(refresh)diskUsage.measure();else diskUsage.update();
}
function beatPanel(){
 modal('beatPanel','Mezcla al ritmo',`${audioRoute.direct()?'<p class="mixNote">Cast está reproduciendo pistas independientes. Para escuchar los fundidos, desconecta el receptor y vuelve a conectar en modo Radio.</p>':''}<div class="mixToggle">${prefSwitch('beatMix','Sincronizar canciones')}
 <p>La canción que entra sigue el pulso de la que termina y recupera su velocidad poco a poco, sin cambiar el tono.</p></div>
 <div id="beatReading" ${settings.beatMix?'':'hidden'}>${beatCard()}</div>
 ${prefSwitch('wideMix','Mezclar BPM muy distintos')}
 <p>Con la sincronización activa, busca pulsos en común, por ejemplo, tres golpes por cada dos. Si están muy lejos, cambia de tema en un golpe marcado.</p>
 <div class="beatForm">
 ${simpleChoices('mixSeconds','Duración de la transición',[4,8,12,16].map(n=>[n,n+' segundos']))}
 ${simpleChoices('mixLimit','Ajuste máximo del tempo',[[4,'4 % · Suave'],[8,'8 % · Equilibrado'],[12,'12 % · Amplio']])}
 </div>
 <div class="beatNote">${I('mic')}<p>La voz del DJ tiene prioridad. Sin un pulso claro, las canciones se funden a su velocidad original.</p></div>
 <h3 class="sectionName">Orden de la cola</h3>
 ${prefSwitch('djShuffle','Aleatorio DJ')}
 <p>Al activar el aleatorio, la energía sube y baja por etapas. Si saltas a otro tema, Ondia adapta lo que viene después. Desactívalo para barajar al azar.</p>
 <p>En streaming, analizar y preparar la siguiente canción puede consumir datos adicionales.</p>
 ${flat('close','check','Listo','primary')}`,sheet==='beatPanel');
}
function updateBeat(){
 updateConnection();
 const mood=queue.shuffle&&settings.djShuffle?(state.sessionMood||queue.sessionMood||''):'';
 Scenes.live(state.playing,state.bpm,mood);

 if($('#beatReading')&&settings.beatMix)Scenes.replaceBeat($('#beatReading'),beatCard());
 const b=$('#mixDeck');
 if(b){
   b.classList.toggle('on',!!settings.beatMix&&!audioRoute.direct());
   b.classList.toggle('inMix',!!state.mixing);
   b.querySelector('span').textContent=deckCaption();
 }
}
// La sesión externa solo existe en memoria. Los cambios de pista, permisos y
// controles llegan por el puente de Android mientras el selector está abierto.
const universal=(()=>{
 let active=false,subtitle='';
 const opened=()=>sheet==='universal';
 const call=op=>send('universal',{op});
 const hint=()=>active?subtitle:'Presenta la música de otras apps';
 const entry=()=>cardRow('universal','output','DJ universal',hint(),'aria-haspopup="dialog"');
 const phases={
  waiting:'Esperando al reproductor',listening:'Escuchando',preparing:'Preparando la voz',
  ready:'Intervención lista',mixing:'DJ sobre la música',pausing:'Pausando la música',speaking:'DJ al micrófono',paused:'En pausa'
 };
 const song=(title,artist)=>[title,artist].filter(Boolean).join(' · ');
 const op=(name,allowed=true)=>`data-value="${name}" ${allowed?'':'disabled'}`;
 const action=(name,icon,label,allowed=true)=>button('universalOp',icon,label,'',op(name,allowed));
 function voice(){
  const {engine,voice}=settings;
  switch(engine){
   case 'eleven':return settings.elevenName;
   case 'studio':return settings.studioName;
   case 'magnific':return magCurrent()[1];
   case 'omni':return omniVoices().find(v=>v.id===voice)?.label;
   case 'kokoro':return hdVoices.find(v=>v.id===voice)?.label;
   case 'piper':return voice==='1'?'Voz femenina':'Voz masculina';
   case 'android':return voices?.find(v=>v.id===voice)?.label||'Automática';
   case 'gemini':case 'grok':return voice;
   case 'direct':case 'openai':return (voiceRoster.find(v=>v[0]===voice)||voiceRoster[0])[1];
  }
 }
 function cueOption(){
  const enabled=!!settings.universalCuesOnline;
  return `<div id="universalCues">
   <button class="between" data-a="switch" data-key="universalCuesOnline" role="switch" aria-checked="${enabled}" aria-describedby="universalCueHint">
    <b>Consultar letras en línea</b><span class="toggle ${enabled?'on':''}" aria-hidden="true"></span>
   </button>
   <p id="universalCueHint">La letra sincronizada ayuda a estimar cuándo canta el vocalista. Ondia puede enviar el título y el artista a LRCLIB según los ajustes de red de Letras. No graba audio.</p>
  </div>`;
 }
 function syncCue(){
  const control=$('#universalCues button');
  if(!control)return;
  control.setAttribute('aria-checked',String(!!settings.universalCuesOnline));
  control.querySelector('.toggle').classList.toggle('on',!!settings.universalCuesOnline);
 }
 function shared(){
  syncCue();
  $('#universalShared').innerHTML=`<h3 class="sectionName">Ajustes compartidos con Ondia</h3>
   ${cardRow('toDJ','clock','Cuándo interviene',modeText(),'data-value="show"')}
   ${cardRow('toDJ','mic','Voz',[engines[settings.engine],voice()].filter(Boolean).join(' · '),'data-value="voice"')}
   ${cardRow('toDJ','pen','Guion y personalidad',personas[settings.persona][0]+(settings.soul?' · Con mis pautas':''),'data-value="script"')}`;
 }
 function open(){
  modal('universal','DJ universal',`<div id="universalPanel">
   <div id="universalSession"><p role="status">Buscando reproductores…</p></div>
   <div id="universalShared"></div></div>`);
  shared();call('refresh');
 }
 function device(d){
  const enabled=!!d.id&&!!d.available&&!d.remote;
  const detail=d.remote?'Reproducción en otro dispositivo':!enabled?'Sin control de pausa y reproducción':
    [d.playing?'':'En pausa', song(d.title,d.artist)].filter(Boolean).join(' · ')||'En reproducción';
  return cardRow('universalOp',d.remote?'castScreen':d.playing?'wave':'music',d.name,detail,
    op('start',enabled)+(enabled?` data-id="${esc(d.id)}"`:''));
 }
 function picker(data){
  const privacy='<p>Si usas servicios externos de guion o voz, pueden recibir los datos del tema y cobrar por uso.</p>';
  const transition='<p>El DJ prepara su intervención mientras suena el tema y pide bajar la música al final. Si no puede estimar cuándo canta el vocalista, hace una pausa al cambiar de canción.</p>';
  if(!data.access)return `<h3>Tu DJ en otras apps</h3>
   ${transition}
   <p>Android pide acceso a las notificaciones para conectar con los controles multimedia. Ondia no lee tus mensajes ni usa Accesibilidad.</p>
   ${flat('universalOp','settings','Abrir ajustes de Android','primary',op('permission'))}
   ${cueOption()}${privacy}`;
  return `<div class="between"><h3>Elige una app</h3>${action('refresh','refresh','Actualizar reproductores')}</div>
   ${data.devices?.length?transition:'<p>Pon música en otra app de este móvil y vuelve aquí. Aparecerá si comparte sus controles con Android.</p>'}
   ${cueOption()}
   ${data.devices?.length?`<div id="universalDevices">${data.devices.map(device).join('')}</div>`:''}
   ${privacy}`;
 }
 function live(d){
  const next=song(d.nextTitle,d.nextArtist);
  return `<div id="universalTrack" role="status">
    <div>${I('wave')}${esc(subtitle)}</div>
    <h3>${esc(d.title||'Sin título')}</h3>
    <span>${esc(d.artist)}</span>
   </div>
   <div id="universalTransport" role="group" aria-label="Controles del reproductor">
    ${action('previous','prev','Anterior',!!d.canPrev)}
    ${action('toggle',d.playing?'pause':'play',d.playing?'Pausar':'Reproducir',!!d.canToggle)}
    ${action('next','next','Siguiente',!!d.canNext)}
   </div>
   <div id="universalActions">
    ${d.canSkip?flat('universalOp','stop','Parar voz','primary',op('skipVoice')):
      flat('universalOp','mic','Habla ahora','primary',op('request',!!d.canRequest))}
    ${flat('universalOp','x','Terminar','secondary',op('stop'))}
   </div>
   <p id="universalNext">${next?'<b>Después</b> · '+esc(next):'La app no indica qué viene después. El DJ prepara la despedida del tema actual.'}</p>
   ${d.timing?`<p id="universalTiming" role="status">${I('clock')}<span>${esc(d.timing)}</span></p>`:''}
   ${d.voiceText?`<blockquote>${esc(d.voiceText)}</blockquote>`:''}
   <p>El DJ sigue al cerrar este panel. Se detiene al pulsar «Terminar» o al reproducir en Ondia.</p>
   ${cueOption()}`;
 }
 function receive(data){
  const wasActive=active;
  active=!!(data.access&&data.active);
  subtitle=active?[data.name,phases[data.phase]||'Activo'].filter(Boolean).join(' · '):'';
  const cue=$('#main .boothPage .cueDesk');
  if(cue)cue.hidden=active;
  const row=$('#main [data-a=universal] small');
  if(row){
   row.textContent=hint();
   if(page==='settings'&&prefQuery)filterPrefs();
  }
  if(!opened())return;
  const panel=$('#universalSession'),focus=panel.contains(document.activeElement)?document.activeElement.dataset:null;
  const message=data.message?`<p class="mixNote" role="status">${esc(data.message)}</p>`:'';
  panel.innerHTML=message+(active?live(data):picker(data));
  if(wasActive!==active || message&&!active)$('#sheet').scrollTop=0;
  if(focus)Array.from(panel.querySelectorAll('button:enabled')).find(b=>b.dataset.value===focus.value&&b.dataset.id===focus.id)?.focus({preventScroll:true});
 }
 function run(btn){
  if(!opened()||btn.disabled)return;
  const {value:op,id}=btn.dataset;
  if(op==='start'){
   if(!id||active)return;
   send('universal',{op,id});
  }else call(op);
 }
 return {entry,open,receive,run,shared,syncCue,active:()=>active,close:()=>call('close')};
})();

// Mantener las secciones durante los cambios de opción y las actualizaciones del reproductor.
const openPrefs=new Set();
function preferences(){
 const away=journey.active();
 const group=(section,title,rows)=>{
   const open=openPrefs.has(section);
   return `<section class="prefUnit" data-group="${section}" aria-labelledby="set-${section}">
    <h2 class="overline"><button class="prefCategory" id="set-${section}" data-a="prefGroup" data-value="${section}" aria-expanded="${open}" aria-controls="prefs-${section}">
     <span class="prefLabel">${title}</span><span class="prefCount"></span>${I('down')}
    </button></h2>
    <div class="prefList" id="prefs-${section}" ${open?'':'hidden'}>${rows.join('')}</div>
   </section>`;
 };
 const direct=(key,icon,name,hint)=>cardRow('toDJ',icon,name,hint,'data-value="'+key+'"');
 return `<div class="page prefs">
 <div class="deskTitle"><h1>Ajustes</h1>
 <button data-a="look" class="designLink" aria-label="Personalizar el diseño, ${Scenes.name(settings.skinId)}">${I('autoTheme')}${Scenes.name(settings.skinId)}</button></div>
 <label class="search prefSearch">${I('search')}<input type="search" id="prefFind" aria-label="Buscar en ajustes" aria-controls="prefGroups" placeholder="Buscar en ajustes" value="${esc(prefQuery)}" autocomplete="off" enterkeyhint="go"></label>
 <div class="deskCount" id="matchInfo" role="status"></div>
 <div id="prefGroups">
 ${group('audio','Reproducción',[
    cardRow('playSettings','sliders','Sonido y controles',speedText(settings.speed)+' · '+eqNames[settings.eq]+' · '+['Una vuelta','Repetir cola','Repetir tema'][queue.repeat]),
    cardRow('beatPanel','blend','Mezcla al ritmo',beatCaption()),
    cardRow('timer','moon','Temporizador',state.stopAfter===2?'Pausa al finalizar la tanda':state.stopAfter===1?'Pausa al terminar el tema':deadline>Date.now()?'Pausa programada':'Por tiempo, canción o tanda')
 ])}
 ${group('library','Biblioteca',[
    cardRow('c24Stats','stats','Estadísticas','Historial y Wrapped'),
    away?'':cardRow('c24Radio','fm','Radio FM','Emisoras por país, género y nombre'),
    cardRow('sources','folder','Fuentes de música',away?'Archivos de la sesión':'Móvil, Subsonic y servidor de Ondia'),
    away?'':cardRow('connection','server','Conexión',diskUsage.hint()),
    cardRow('storage','storage','Almacenamiento','Música, modelos de IA y aplicación'),
    cardRow('backup','backup','Copia de seguridad','Claves de API, listas, historial y ajustes'),
    journey.entry(),!away&&window.LyricsSync?LyricsSync.row():'',
    away?'':cardRow('analysis','wave','Análisis musical',analyst())
 ])}
 ${group('screen','Pantalla',[
    cardRow('look','autoTheme','Personalizar',Scenes.name(settings.skinId)+' · '+appearanceText()),
    cardRow('chipSettings','pill',chip.unified?'Controles multimedia':'Píldora superior',pillState())
 ])}
 ${away?'':group('station','Mi DJ',[
    direct('show','radio','Emisión',modeText()+' · Volumen e intervenciones'),
    universal.entry(),
    direct('voice','mic','Voz y proveedor',engines[settings.engine]||'Elegir voz'),
    direct('script','pen','Guion y personalidad',personas[settings.persona][0]+' · Pautas del DJ'),
    cardRow('stationEdit','wave','Personalizar emisora',settings.station||'Ondia')
 ])}
 ${away?'':group('services','Voces y conexiones',[
    cardRow('packSettings','download','Voces sin conexión',voiceState()),
    cardRow('studio','server','Estudio de voces',studioSummary()),
    cardRow('keys','key','Claves de API',keyCount())
 ])}
 <div id="prefNone" class="empty" hidden>Prueba con «voz», «BPM» o «letras».<button data-a="resetFind" class="under">Borrar búsqueda</button></div>
 </div>
 <button data-a="about" class="under ondiaAbout">Ondia 2.4.10 · Acerca de la app</button></div>`;
}
const prefHints={
 universal:'otras apps reproductor externo música sesión multimedia acceso notificaciones spotify apple music youtube yt music',
 playSettings:'nivelar ecualizador volumen audio velocidad fundido pausa repetir cola deslizamiento gestos reanudar recordar doble toque normalizar normalizacion',
 connection:'precarga anticipar caché streaming datos descargar canciones buffer red servidor guardar límite',
 storage:'espacio libre ocupado memoria caché streaming descargar canciones borrar vaciar tamaño disco voces carátulas letras',
 backup:'exportar importar copia cifrada restaurar contraseña favoritas favoritos fuentes dj emisora historial estadísticas respaldo backup .ondia',
 beatPanel:'aleatorio ambientes sesion transiciones mezcla entre bpm diferentes saltos dj transiciones bpm ritmo tempo fundido entrada salida sincronizar canciones crossfade beatmatch',
 chipSettings:'notificaciones capsula pildora live activities tarjeta bloqueo panel android isla origin origin island originos vivo iqoo reproductor origin administrar fuentes de audio widget',
 timer:'dormir apagar descanso noche',
 look:'vinilo giro scratch rpm apariencia diseño interfaz estilo personalizar original surco cinta pulso prisma cyberpunk ciberpunk brisa ghibli pixel 8 bits 8bits linde tolkien skins ipod classic rueda táctil winamp win amp clásico retro ecualizador transición visual tema claro oscuro sistema colores carátula portada disco',
 trips:'offline sin conexion viaje viajar descargar horas intervenciones sesiones',
 sources:'importar musica carpeta archivos biblioteca conectar nextcloud subsonic servidor qr enlace',
 lyricSync:'letra letras sincronizar sincronizacion lrc descarga unison',
 analysis:'intensidad estilo energia deteccion nivelar ritmo bpm voz',
 keys:'api secretas proveedor elevenlabs eleven labs openai chatgpt magnific gemini google grok cuotas cuentas límites consumo',
 packSettings:'piper kokoro omnivoice local descargar voces modelo',
 studio:'mac voxcpm2 voicestudio servidor perfil remoto',
 stationEdit:'nombre radio fondo instrumental dedicatoria',
 show:'intervenciones automatico frecuencia hablar intro voz volumen locutor tandas estilos',
 script:'pautas humor sesgo tiempo historias duración chistes personalidad soul.md texto',
 voice:'voz motor acento castellano españa tono velocidad probar openai elevenlabs eleven labs magnific android studio kokoro piper omnivoice'
};
function filterPrefs(){
 const words=fold(prefQuery.trim()).split(/\s+/);
 let found=0;
 for(const box of $$('.prefUnit')){
   const title=box.querySelector('.prefLabel').textContent;
   let count=0;
   for(const row of box.querySelectorAll('.prefRow')){
    const hay=fold(title+' '+row.textContent+' '+(prefHints[row.dataset.value||row.dataset.a]||''));
    row.hidden=!words.every(word=>hay.includes(word));if(!row.hidden)count++;
   }
   box.hidden=!count;found+=count;
   box.querySelector('.prefCount').textContent=prefQuery.trim()?(count===1?'1 ajuste':count+' ajustes'):'';
 }
 if($('#prefNone'))$('#prefNone').hidden=!!found;
 const status=$('#matchInfo');
 if(status)status.textContent=prefQuery.trim()?(found===1?'Un ajuste':found?found+' ajustes':'Sin resultados'):'';
}
document.addEventListener('keydown',e=>{
 if(e.target.id!=='prefFind'||e.key!=='Enter'||e.isComposing)return;
 e.preventDefault();
 const rows=$$('#prefGroups .prefRow:not([hidden])');
 const first=rows[0];
 if(!first)return;
 if(first.closest('.prefList').hidden)first.closest('.prefUnit').querySelector('.prefCategory').focus();
 else if(rows.length===1)first.click();
 else first.focus();
});
function showDJ(key){
 part=key;
 changePage('mic');
}


function gainText(n){return (n>0?'+':'')+Number(n).toLocaleString('es-ES',{maximumFractionDigits:1})+' dB'}
function levelText(){
 if(!settings.levelMusic)return 'Se conserva el volumen de cada grabación.';
 if(track()?.src!=='local'||!Number.isFinite(state.gainDb))return 'El móvil analiza tu música local en segundo plano.';
 return Math.abs(state.gainDb)<.05?'Esta pista conserva su volumen.':'Ajuste de esta canción · '+gainText(state.gainDb)
}
function mixText(){
 if(!settings.talkIntro)return 'El DJ hablará antes de que empiece la canción.';
 if(state.overlap)return 'En directo sobre la intro · Música atenuada';
 const ms=state.introMs;
 if(!Number.isFinite(ms)||ms<0)return 'Sin una entrada vocal clara, el DJ habla entre canciones.';
 return ms<1500+20*settings.speed?'La voz entra pronto. El DJ deja libre el comienzo.':'Entrada vocal estimada a los '+(ms/1000).toLocaleString('es-ES',{maximumFractionDigits:1})+' s · Margen de 1,5 s'
}
function mixStatus(){
 updateBeat();
 if($('#mixStatus'))$('#mixStatus').textContent=mixText();
 if($('#levelStatus'))$('#levelStatus').textContent=levelText()
}
function playback(){
 modal('playSettings','Sonido y controles',`<h3 class="sectionName">Audio</h3>${prefSwitch('levelMusic','Nivelar volumen')}
 <p>Equilibra las canciones guardadas en el móvil sin modificar los archivos.</p>
 <div class="mixNote" id="levelStatus">${esc(levelText())}</div>
 <div class="range"><div class="between"><span>Velocidad</span><b id="v-speed">${speedText(settings.speed)}</b></div>
 <input data-key="speed" type="range" min="80" max="125" step="5" aria-label="Velocidad" value="${settings.speed}" style="--percent:${100*(settings.speed-80)/45}%"></div>
 ${simpleChoices('eq','Ecualizador',Object.entries(eqNames))}
 <button class="beatLink" data-a="beatPanel">${I('blend')}<span class="grow">Mezcla al ritmo<small>${esc(beatCaption())}</small></span>${I('right')}</button>
 <h3 class="sectionName">Reproducción</h3>
 ${simpleChoices('fadeIn','Entrada de cada canción',[0,1,2,3,4,5].map(n=>[n,n?'Fundido de '+n+(n===1?' segundo':' segundos'):'Inmediata']))}
 ${journey.active()?'':`<label for="loop">Al terminar</label><select id="loop">${['Detener al final de la cola','Repetir la cola','Repetir esta canción'].map((m,i)=>`<option value="${i}" ${i===queue.repeat?'selected':''}>${m}</option>`).join('')}</select>`}
 <h3 class="sectionName">Gestos y memoria</h3>
 ${simpleChoices('jumpSeconds','Doble toque a los lados de la carátula',[[0,'Desactivado'],[5,'Saltar 5 segundos'],[10,'Saltar 10 segundos'],[15,'Saltar 15 segundos'],[30,'Saltar 30 segundos']])}
 ${prefSwitch('resumePosition','Recordar dónde lo dejé')}
 ${prefSwitch('swipe','Deslizar para cambiar de tema')}
 <p>Desliza la carátula hacia abajo para dejar el minirreproductor al pie de la pantalla. Tócalo o deslízalo hacia arriba para volver. Toca dos veces el centro de la carátula para marcar o quitar un favorito.</p>
 <p>En la cola, arrastra una carátula para mover la canción. También puedes usar las flechas.</p>
 ${journey.active()?'':flat('defaultSound','refresh','Restaurar ajustes de reproducción')}`,sheet==='playSettings');
}
const panelTime=ms=>ms>=3600000?Math.floor(ms/3600000)+':'+fmt(ms%3600000).padStart(5,'0'):fmt(ms||0);
// Mismas siluetas que los recursos chip_*.xml de la notificación.
const chipSigns={
 winamp:'<path d="M12,1H21L13,9H22L3,23L10,13H2Z" fill="currentColor"/>',
 brisa:'<path d="M5.7,19.5C-.4,19.5 -.9,10.8 4.7,9.6C5.6,2.4 15.8,1.5 18.1,8.4C25.6,9 25.1,19.5 18,19.5ZM7.5,10.1Q7.3,7.4 10.4,6.9Q13.2,6.8 13.5,9Q10,8 10,11.4Z" fill="currentColor" fill-rule="evenodd"/>',
 cinta:'<path d="M4,4H20Q23,4 23,7V17Q23,20 20,20H4Q1,20 1,17V7Q1,4 4,4ZM7,7H17A3,3 0,0 1,17,13H7A3,3 0,0 1,7,7ZM8,15H16L18,18H6Z" fill="currentColor" fill-rule="evenodd"/><path d="M5.65,10a1.35,1.35 0,1 0,2.7,0a1.35,1.35 0,1 0,-2.7,0ZM15.65,10a1.35,1.35 0,1 0,2.7,0a1.35,1.35 0,1 0,-2.7,0Z" fill="currentColor" fill-rule="evenodd"/>',
 cyber:'<path d="M6,3H10L5,21H1ZM12,3H16L11,21H7ZM18,3H22L19,14H15Z" fill="currentColor" fill-rule="evenodd"/>',
 linde:'<path d="M12,0L14.1,6.9L20,4L17.1,9.9L24,12L17.1,14.1L20,20L14.1,17.1L12,24L9.9,17.1L4,20L6.9,14.1L0,12L6.9,9.9L4,4L9.9,6.9ZM12,7.7L9.1,12L12,16.3L14.9,12Z" fill="currentColor" fill-rule="evenodd"/>',
 pixel:'<path d="M5,1H19Q21,1 21,3V17Q21,23 15,23H5Q3,23 3,21V3Q3,1 5,1ZM6,4V11H18V4ZM5,15V17H7V19H9V17H11V15H9V13H7V15ZM12.5,17a1.5,1.5 0,1 0,3.0,0a1.5,1.5 0,1 0,-3.0,0ZM16.5,15a1.5,1.5 0,1 0,3.0,0a1.5,1.5 0,1 0,-3.0,0Z" fill="currentColor" fill-rule="evenodd"/>',
 prisma:'<path d="M12,2.5L1.8,20.5H22.2ZM12,2.5L10,14L1.8,20.5M10,14L22.2,20.5" stroke="currentColor" stroke-width="2.0" stroke-linecap="round" stroke-linejoin="round" fill="none"/>',
 pulso:'<path d="M2,13H6L9,4L14,20L17,10L19,13H22" stroke="currentColor" stroke-width="2.7" stroke-linecap="round" stroke-linejoin="round" fill="none"/>',
 surco:'<path d="M1.5,12a10.5,10.5 0,1 0,21.0,0a10.5,10.5 0,1 0,-21.0,0ZM8,12a4,4 0,1 0,8,0a4,4 0,1 0,-8,0Z" fill="currentColor" fill-rule="evenodd"/><path d="M10.4,12a1.6,1.6 0,1 0,3.2,0a1.6,1.6 0,1 0,-3.2,0Z" fill="currentColor" fill-rule="evenodd"/>'
};
function chipSign(){
 const mark=chipSigns[Scenes.id(settings.skinId)];
 return mark?'<svg viewBox="0 0 24 24" aria-hidden="true">'+mark+'</svg>':I('wave');
}
function panelPreview(){
 const t=track();
 if(!t)return '';
 const amp=settings.skinId==='winamp';
 const title=state.djTrack?playingItem().title:state.holding&&!amp?'DJ al micrófono':t.title;
 const subtitle=state.djTrack?playingItem().artist:state.holding?(amp?'DJ al micrófono':t.title):t.artist;
 const pos=state.position||0,duration=state.duration||(!state.djTrack&&t.duration)||0;
 // La portada de fondo conserva su posición en el mosaico de muestras.
 return `<button type="button" class="panelDemo" data-a="showPanel" aria-label="Probar los controles del reproductor">
   <span class="chipPreview" aria-hidden="true">
    ${amp?'<span class="ampPanelTitle">ONDIA</span>':cover(t,'pillGlow')}
    <span class="panelInfo">
     <span class="panelArt">${cover(t)}<span>${chipSign()}</span></span>
     <span class="grow${amp&&state.holding?' ampMic':''}"><b class="ellipsis">${esc(title)}</b><span class="ellipsis">${esc(subtitle)}</span></span>
     ${I('output')}
    </span>
    <span class="panelTime${amp&&(!duration||state.holding)?' ampLocked':''}"><span id="panelElapsed">${panelTime(pos)}</span><span class="grow"><i id="panelFill" style="width:${duration?Math.min(100,100*pos/duration):0}%"></i></span>${amp?'<span>'+(duration?panelTime(duration):'–:––')+'</span>':panelTime(duration)}</span>
    <span class="panelTransport"><span class="${fav(t.id)?'tint':''}">${I('thumb',fav(t.id))}</span>${I('prev',true)}${I(playIcon(),!state.loading)}${I('next',true)}<span class="${queue.shuffle?'tint':''}">${I('shuffle')}</span></span>
   </span>
   <small>Probar los controles</small>
 </button>`;
}
function pill(){
 const enabled=chipEnabled(),preview=panelPreview();
 if(chip.unified){
  const mode=playerMode(),status=playerStatus(mode);
  modal('pill','Controles multimedia',`
  <section class="pillChoice playerChoice">
   <label for="playerMode">Modo del reproductor</label>
   <select id="playerMode" aria-describedby="playerStatus originHelp">
    ${availableModes().map(id=>`<option value="${id}" ${id===mode?'selected':''}>${playerModes[id]}</option>`).join('')}
   </select>
   ${mode==='legacy'?'<p class="warn">Úsalo solo si los demás modos fallan. Pueden aparecer dos tarjetas.</p>':''}
   <p role="status" id="playerStatus">${esc(status.text)}</p>
   <p id="originHelp">${mode==='system'?'En el móvil, activa «Mostrar en Isla Origin» en Reproductor Origin. «Administrar fuentes de audio» gestiona el widget. Si Ondia no figura, puedes seguir usando los controles de Android en Notificaciones y barra de estado.':'Prueba «Isla Origin» para usar los controles del sistema. Si desaparecen los controles, pulsa «Restablecer reproductor».'}</p>
   <p id="playerService" class="${chip.foreground?'running':state.playing?'warn':''}">${chip.foreground?'Servicio de audio en primer plano.':state.playing?'El servicio de audio no está en primer plano.':'Servicio de audio en espera.'}</p>
   ${status.help?flat('permissions','settings','Abrir ajustes de Android','secondary','data-value="'+status.help+'"'):''}
   ${flat('restorePlayer','refresh','Restablecer reproductor')}
   <p>Vuelve a «${playerModes[availableModes()[0]]}» y renueva los controles sin pausar la música.</p>
  </section>
  <section class="pillChoice">
   <div class="between prefSwitch"><b>Abrir el panel de Ondia</b>
    <button role="switch" aria-label="Abrir el panel de Ondia" aria-describedby="chipStatus" aria-checked="${enabled}" data-a="toggleChip" class="toggle ${enabled?'on':''}"></button>
   </div>
   <p id="chipStatus" role="status">${enabled?'Cuando vivo envíe el toque a Ondia, aparecerá el panel de controles con tu diseño.':'Cuando vivo envíe el toque a Ondia, se abrirá la app directamente.'}</p>
  </section>
  <section class="panelPreview"><h3>Panel de Ondia</h3>
   ${preview||'<p>Elige una canción para probar los controles.</p>'}
  </section>`,sheet==='pill');
  return;
 }
 const needsHelp=chip.supported&&(settings.chip||chip.reason==='permission'||chip.reason==='notifications')&&
        ['promotion','channel','notifications','permission'].includes(chip.reason);
 const status=!chip.supported?chipReasons.unsupported:
        settings.chip||needsHelp?chipReasons[chip.reason]||chipReasons.idle:'Sigue la canción desde la barra de estado.';
 modal('pill','Píldora superior',`
 <section class="pillChoice">
  <div class="between prefSwitch"><b>Actividad en directo</b>
   <button role="switch" aria-label="Actividad en directo" aria-describedby="chipStatus" aria-checked="${enabled}" data-a="toggleChip" ${chip.supported?'':'disabled'} class="toggle ${enabled?'on':''}"></button>
  </div>
  <p id="chipStatus" role="status">${esc(status)}</p>
  ${chip.supported?'<p>Android decide el diseño de la píldora y del aviso.</p>':''}
  ${needsHelp?flat('permissions','settings','Abrir ajustes de Android','secondary','data-value="'+chip.reason+'"'):''}
 </section>
 <section class="panelPreview">
  <h3>Panel de Ondia</h3>
  ${preview?(chip.supported?'<p>Toca la notificación de progreso para abrir este panel.</p>':'')+preview:'<p>Elige una canción para probar los controles.</p>'}
 </section>`,sheet==='pill');
}
let systemLight=false;
const palette=[
 ['coral','Coral','#ff855e'],['aqua','Agua','#56d8ca'],['violet','Lila','#b79aff'],
 ['amber','Ámbar','#ffbf56'],['rose','Rosa','#ff89ae']
];
const themes=[['light','Claro','sun'],['dark','Oscuro','moon'],['system','Sistema','autoTheme']];
function skin(){
 const el=document.documentElement;
 el.dataset.theme=settings.theme==='system'?(systemLight?'light':'dark'):settings.theme==='light'?'light':'dark';
 el.dataset.accent=settings.accent;
 el.dataset.art=settings.artShape;
 el.dataset.skin=Scenes.id(settings.skinId);
 Scenes.rpm(settings.platterSpeed,settings.speed/100);
}
const activePalette=()=>settings.skinId==='classic'?palette:[['auto','Diseño',Scenes.accent(settings.skinId)],...palette];
function appearanceText(){
 const mode=themes.find(t=>t[0]===settings.theme)||themes[1];
 return mode[1]+' · '+(activePalette().find(p=>p[0]===settings.accent)||palette[0])[1];
}
function lookPanel(){
 const t=track();
 const chip=(key,val)=>`data-a="customize" data-key="${key}" data-value="${val}" aria-pressed="${settings[key]===val}"`;
 modal('look','Personalizar',`
 ${Scenes.picker(settings.skinId,t,cover,id=>chip('skinId',id))}
 ${flat('tab','radio','Ver en el aire','secondary','data-page="radio"')}
 ${settings.skinId==='surco'?`<div class="lookTitle"><h3>Giro del plato</h3></div>
 <div class="segment"><button ${chip('platterSpeed','33')}>33⅓ rpm</button><button ${chip('platterSpeed','45')}>45 rpm</button></div>
 <p class="lookHint">Mantén el dedo en el vinilo para frenarlo. Gira el borde en ambos sentidos para hacer scratch y suéltalo con impulso para acelerar. Cada vuelta recorre ${settings.platterSpeed==='45'?'1,33':'1,8'} s de música. Desliza desde el centro para cambiar de tema o minimizar.</p>`:''}
 <div class="lookTitle"><h3>Tema</h3></div>
 <div class="lookModes">${themes.map(([id,label,icon])=>`<button ${chip('theme',id)}>
 <span class="lookScreen ${id}"><i></i><i></i><i></i></span>
 <b>${I(icon)}${label}</b></button>`).join('')}</div>
 <p class="lookHint">${settings.theme==='system'?'Ondia cambia de tema con el móvil.':'Elige Sistema para seguir el tema del móvil.'}</p>
 <div class="lookTitle"><h3>Color de acento</h3></div>
 <div class="lookHues">${activePalette().map(([id,label,hex])=>`<button ${chip('accent',id)} style="--swatch:${hex}">
 <span>${settings.accent===id?I('check'):''}</span><small>${label}</small></button>`).join('')}</div>
 <div class="lookTitle"><h3>Carátula en el diseño Original</h3></div>
 <div class="lookShapes">${[['soft','Suave'],['square','Recta'],['disc','Disco']].map(([id,label])=>`<button ${chip('artShape',id)}><div class="shape-${id}">${cover(t)}</div><b>${label}</b></button>`).join('')}</div>
 ${flat('close','check','Listo','primary')}`,sheet==='look');
}
const voiceRoster=[
 ['marin','Marin','Cercana','Una charla entre amigos, con una sonrisa en los incisos.'],
 ['cedar','Cedar','Grave','Un registro bajo, con pausas y finales reposados.'],
 ['coral','Coral','Luminosa','Va ganando energía a medida que se acerca a la canción.'],
 ['alloy','Alloy','Sobria','Fraseo directo, preciso y sin adornos.'],
 ['ash','Ash','Íntima','Un punto de aspereza y el micro muy cerca.'],
 ['ballad','Ballad','Narrativa','Se toma su tiempo para contar una historia.'],
 ['echo','Echo','Ágil','Frases cortas y ritmo de radio en directo.'],
 ['sage','Sage','Suave','Deja respirar cada idea, con poco énfasis.'],
 ['shimmer','Shimmer','Chispeante','Cambios de entonación y un toque juguetón.'],
 ['verse','Verse','Irónica','Remates secos, con una pausa antes de la broma.']
];
const hdVoices=[{id:'alex',label:'Álex'},{id:'dora',label:'Dora'},{id:'santa',label:'Santa'}];
let keys={},magCatalog=[],catalogBusy=false,magError='',magLimit=50,magQuery='';
const providers={eleven:'ElevenLabs',openai:'OpenAI',gemini:'Gemini',grok:'Grok',magnific:'Magnific'};
const keyName=id=>providers[id];
const hasIssue=id=>keys[{magnific:'magFailed',openai:'openFailed'}[id]||id+'Failed'];
function keyStatus(id){
 if(!keys[id])return hasIssue(id)?'No se ha podido abrir':'Sin configurar';
 if(id!=='eleven')return 'Guardada en este móvil';
 if(elevenBusy)return 'Consultando las voces…';
 if(elevenError)return 'Guardada · Revisa el catálogo';
 return elevenRows.length?'Guardada · '+voiceCount():'Guardada en este móvil';
}
function keyCount(){
 const ids=Object.keys(providers);
 if(ids.some(hasIssue))return 'Revisa las claves guardadas';
 return ids.filter(id=>keys[id]).map(keyName).join(' · ')||Object.values(providers).join(' · ');
}
// Las credenciales y los tokens viven en el servicio. Solo se representan estados y contadores.
const aiNames={chatgpt:'ChatGPT',gemini:'Gemini',grok:'Grok',openai:'OpenAI API'};
const aiVoices={
 gemini:'Zephyr Puck Charon Kore Fenrir Leda Orus Aoede Callirrhoe Autonoe Enceladus Iapetus Umbriel Algieba Despina Erinome Algenib Rasalgethi Laomedeia Achernar Alnilam Schedar Gacrux Pulcherrima Achird Zubenelgenubi Vindemiatrix Sadachbia Sadaltager Sulafat'.split(' '),
 grok:'carina zagan helix orion luna iris altair zenith perseus helios lux kepler rigel cosmo celeste ursa sirius lumen castor naksh atlas aurora liora ara eve leo rex sal'.split(' ')
};
function aiReady(id){
 if(id==='chatgpt')return !!keys.accounts?.plan;
 return !!keys[id]||id==='gemini'&&!!keys.accounts?.google;
}
function currentWriter(){
 if(settings.engine==='openai')return 'server';
 if(settings.djWriter&&settings.djWriter!=='auto')return settings.djWriter;
 if(settings.engine==='eleven')return settings.elevenWriter||'local';
 return settings.engine==='direct'||settings.engine==='magnific'&&settings.magWriter||
   settings.engine==='studio'&&settings.studioWriter?'openai':'local';
}
function writerLabel(){return aiNames[currentWriter()]||(currentWriter()==='server'?'Servidor':'Ondia en el móvil')}
function varietyControls(){
 const hints={
  auto:'Cuando queden dos peticiones o menos, o hasta el 20 % de cuota, ahorra. Con más del 60 %, busca máxima variedad. Si no conoce el margen, equilibra.',
  save:'Recupera guiones de esta sesión cuando coinciden las canciones y el contexto. Evita repetir el último. La voz se genera aparte.',
  balanced:'Solo permite reutilizar un guion después de otras diez intervenciones.',
  fresh:'Escribe de nuevo en cada turno y compara más intervenciones anteriores. Puede gastar más cuota.'
 };
 return select('scriptVariety','Variedad de guiones',[
  {id:'auto',label:'Automática · según la cuota'},{id:'save',label:'Ahorro'},
  {id:'balanced',label:'Equilibrada'},{id:'fresh',label:'Máxima variedad'}
 ])+'<p>'+hints[settings.scriptVariety]+'</p>';
}
function writerControls(){
 if(settings.engine==='openai')return '<p>Tu servidor gestiona el guion y la voz. Cambia la voz para elegir guionista.</p>';
 const choices=[{id:'auto',label:'Según la voz'},{id:'local',label:'Ondia en el móvil'}];
 for(const [id,name] of Object.entries(aiNames))if(aiReady(id))choices.push({id,label:name});
 return select('djWriter','Quién escribe el guion',choices)+
  '<p>Guion actual · '+writerLabel()+'. La voz se elige por separado. El guionista externo recibe datos de canciones, preferencias e intervenciones recientes. Puede consumir saldo.</p>'+
  rowbtn('accounts','key','Conectar otro guionista');
}
function aiVoiceControls(){
 const id=settings.engine;
 const voices=aiVoices[id].map(v=>({id:v,label:v[0].toUpperCase()+v.slice(1)}));
 return select('voice','Voz de '+aiNames[id],voices)+(id==='grok'?range('voicePace','Velocidad de voz',85,115,' %'):'')+
  '<p>'+voices.length+' voces · '+(id==='grok'?'Grok Voice':'Gemini 3.8 Flash TTS')+'. Guion de '+writerLabel()+'.</p>';
}
let accountFocus='';
function accountPanel(id='',refresh=false){
 accountFocus=id;
 const a=keys.accounts||{};
 const caps=p=>p==='chatgpt'?'Solo guion':'Guion y voz'+(aiVoices[p]?' · '+aiVoices[p].length+' voces':'');
 const connection=p=>p==='chatgpt'?a.plan?'Plan autorizado':a.chat?'Falta autorizar el plan':'Sin vincular':
  p==='gemini'&&a.google?'Cuenta de Google':keys[p]?'Clave guardada':'Sin conectar';
 const stats=p=>`${a[p]?.scripts||0} guiones · ${a[p]?.voices||0} voces · ${a[p]?.text||0} consultas · ${a[p]?.errors||0} errores`;
 if(!id){
  modal('accounts','Cuentas y consumo',`<p>Elige quién escribe y quién habla en Mi DJ. Al conectar podrás elegir el proveedor. Las pruebas y las intervenciones pueden consumir saldo.</p>
   ${a.error?'<p>'+esc(a.error)+'</p>':''}
   ${Object.entries(aiNames).map(([p,label])=>`<button class="aiRow" data-a="account" data-value="${p}">
   <span><b>${label}</b><small>${caps(p)}</small></span>${I('right')}
   <span class="aiMeta">${connection(p)}${aiReady(p)?' · '+(a[p]?.requests||0)+' solicitudes hoy':''}</span></button>`).join('')}
   <p class="note">La cuota depende de cada plan o proyecto. La API de OpenAI se factura aparte de ChatGPT.</p>`,sheet==='accounts');
 }else{
  const c=a[id]||{},ready=aiReady(id),busy=keys.busy||keys.accountBusy;
  const chat=id==='chatgpt',google=id==='gemini'&&a.google;
  const btn=(op,text)=>`<button class="keyAct" data-a="aiAction" data-id="${id}" data-value="${op}" ${busy&&op!=='cancel'?'disabled':''}>${text}</button>`;
  const twice=(x,y)=>'<div class="aiActions">'+x+y+'</div>';
  const pause=c.pause>Date.now()?(c.pause>8e15?'En pausa. Revisa la cuota y vuelve a comprobar el acceso.':'En pausa hasta '+new Date(c.pause).toLocaleString('es-ES')):'';
  const unit=chat?'Los guiones consumen tu plan si la cuenta y el espacio lo permiten. Para voz, elige otro proveedor.':
    id==='gemini'?'Usa un proyecto con Gemini API. La suscripción de la app Gemini es independiente. Google requiere un cliente OAuth registrado para esta firma de Ondia.':
    id==='grok'?'Entra en la consola de xAI y crea una clave. La API se factura aparte de la suscripción personal de Grok.':
    'Tu clave de OpenAI puede generar guiones y voz Realtime. Los costes son independientes del plan de ChatGPT.';
  modal('account',aiNames[id],`<div class="aiProfile"><b>${caps(id)}</b><small>${connection(id)}</small>
   ${chat&&a.chat?'<small>'+esc(a.chat)+(a.model?' · '+esc(a.model):'')+'</small>':''}
   ${google?'<small>'+esc(a.google)+'</small>':''}</div>
   <p>${unit}</p>
   ${chat?twice(btn('login',a.chat?'Volver a autorizar':'Continuar con ChatGPT'),a.chat?btn('switch','Otra cuenta'):'')+
    (keys.accountBusy?twice(btn('cancel','Cancelar espera'),''):''):
    (id==='gemini'&&!google?twice(btn('login','Continuar con Google'),''):'')+
    (!google?twice(btn('manage',id==='gemini'?'AI Studio':id==='grok'?'Consola xAI':'Obtener clave'),btn('key',keys[id]?'Cambiar clave':'Guardar clave')):'')}
   ${ready?twice(btn('check','Comprobar acceso'),btn('usage','Ver cuota oficial')):twice(btn('usage','Ver cuota oficial'),'')}
   ${busy?'<p role="status">Conectando…</p>':''}
   ${c.checked?'<p>Catálogo verificado · '+new Date(c.checked).toLocaleString('es-ES')+'</p>':''}
   ${pause?'<p class="aiPause">'+pause+'</p>':''}
   <div class="aiStats"><b>Hoy en este móvil</b><strong>${c.requests||0}${c.cap?' / '+c.cap:''}</strong><small>${stats(id)}</small>
   ${c.cap?`<progress value="${Math.min(c.requests||0,c.cap)}" max="${c.cap}"></progress>`:''}
   ${c.remaining>=0?'<p>Última cuota comunicada · '+c.remaining+(c.limit>=0?' de '+c.limit:'')+' solicitudes disponibles</p>':''}
   </div>
   <p>Se cuenta cada intento de guion, voz o consulta de texto del DJ, incluidas las pruebas y las entradas preparadas. El contador diario se reinicia a medianoche. La cuota global se consulta en el proveedor.</p>
   <label for="aiLimit">Máximo diario en Ondia · 0 sin límite</label>
   <div class="aiActions"><input id="aiLimit" aria-label="Máximo diario" type="number" min="0" max="10000" value="${c.cap||0}" inputmode="numeric">${btn('limit','Guardar límite')}</div>
   ${(chat&&a.chat||google)?twice(btn('logout','Desvincular de Ondia'),''):keys[id]?twice(btn('delete','Borrar clave'),''):''}
   ${rowbtn('accounts','left','Todas las cuentas')}`,sheet==='account');
 }
 if(refresh)send('account',{op:'status'});
}
function aiAction(id,op){
 if(op==='key')return send('personal',{provider:id,activate:false});
 if(op==='delete')return modal('forgetKey','Borrar clave','<p>La clave se eliminará de este móvil. Si la usaba el DJ, pasará a guion o voz local.</p>'+flat('forgetKey','x','Borrar clave','primary','data-value="'+id+'"')+flat('accounts','left','Cancelar'));
 if(op==='limit'){
  const n=Number($('#aiLimit').value);
  if(!Number.isInteger(n)||n<0||n>10000)return toast('Elige un máximo entre 0 y 10.000.');
  return send('account',{id,op,value:n});
 }
 send('account',{id,op});
}

function keyPanel(){
 modal('keys','Claves de API',`<p>Se guardan cifradas en este móvil y se conservan al actualizar Ondia. Puedes cambiar de motor sin volver a escribirlas.</p>
 ${rowbtn('accounts','key','Cuentas y consumo')}
 ${Object.keys(providers).map(id=>`<div class="keyItem">
 <div class="between"><div><b>${keyName(id)}</b><small>${keyStatus(id)}</small></div>${I(keys[id]?'check':'key')}</div>
 ${id==='eleven'&&keys.eleven?flat('elevenCast','wave','Ver mis voces','primary directVoices',keys.busy?'disabled':''):''}
 <div class="row"><button class="keyAct" data-a="editSecret" data-value="${id}" ${keys.busy?'disabled':''}>${keys[id]||hasIssue(id)?'Cambiar clave':'Añadir clave'}</button>
 ${keys[id]||hasIssue(id)?`<button class="keyAct cut" data-a="removeSecret" data-value="${id}" ${keys.busy?'disabled':''}>Borrar</button>`:''}</div></div>`).join('')}
 <p class="note">${keys.busy?'Guardando…':'Las claves se eliminan al borrar los datos o desinstalar la app. Cada proveedor cobra el uso de su API por separado.'}</p>`);
}
function connectProvider(id){
 const mag=id==='magnific',name=keyName(id);
 let extra='data-value="'+id+'"';
 const saved=keys[id]?flat('useSaved','check','Usar clave guardada','primary',extra):flat('personal','key','Guardar clave de '+name,'primary',extra);
 modal(mag?'magnific':'ai',mag?'Magnific':'Voces de OpenAI',
 (mag?'<div class="providerHero"><span>'+I('wave')+'</span><div><b>Voces de ElevenLabs</b><small>A través de Magnific</small></div></div><p>Usa tu clave de Magnific. Elige un timbre de España, abre tu catálogo o pega un identificador de voz de ElevenLabs.</p><p>Por defecto el DJ escribe en el móvil y envía a Magnific el texto que va a leer.</p>':
 '<p>Se envían los datos de las canciones cercanas, la tanda, las preferencias del DJ y sus últimas locuciones a OpenAI. La música se queda en el móvil.</p>')+
 '<p class="apiHint">Las pruebas y las locuciones preparadas consumen créditos, incluso si saltas la canción.</p>'+saved+
 (keys[id]?flat('keys','key','Gestionar claves'):'<p class="note">La clave se guarda cifrada en el móvil hasta que la borres.</p>')+
 (mag?'':(ai?flat('agree','server','Activar a través del servidor'):flat('tab','server','Enlazar el servidor','secondary','data-page="source"'))));
}
// La API directa tiene sus propias voces y claves, independientes de Magnific.
const elevenModels=[
 {id:'eleven_multilingual_v2',label:'Multilingual v2'},
 {id:'eleven_v3',label:'Eleven v3'},
 {id:'eleven_v4',label:'Eleven v4'},
 {id:'eleven_flash_v2_5',label:'Flash v2.5'}
];
const elevenWriters=[
 {id:'local',label:'Ondia · En el móvil'},
 {id:'openai',label:'OpenAI'},
 {id:'gemini',label:'Gemini 3.8 Flash'}
];
let elevenRows=[],elevenBusy=false,elevenError='',elevenQuery='',elevenLimit=50,elevenDraft=null;
let elevenSeq=0,elevenTimer=0,elevenWarning='';
const voiceCount=()=>elevenRows.length===1?'1 voz':elevenRows.length+' voces';
function resetElevenCatalog(){
 clearTimeout(elevenTimer);elevenSeq++;
 elevenRows=[];elevenBusy=false;elevenError='';elevenWarning='';
 elevenQuery='';elevenLimit=50;elevenDraft=null;
}
function receiveElevenCatalog(data){
 if(!elevenBusy||!keys.eleven||data.requestId!==elevenSeq)return;
 clearTimeout(elevenTimer);
 elevenBusy=false;
 if(data.error){
  elevenError=data.error;
  elevenWarning=elevenRows.length?'Se conserva la última lista descargada.':'';
 }else{
  const rows=Array.isArray(data.voices)?data.voices:[];
  if(data.warning&&elevenRows.length){
   const all=new Map(rows.map(v=>[v.id,v]));
   for(const v of elevenRows)if(!all.has(v.id))all.set(v.id,v);
   elevenRows=Array.from(all.values());
  }else elevenRows=rows;
  elevenWarning=data.warning||'';
  elevenError=elevenRows.length?'':'ElevenLabs ha devuelto una lista vacía. Añade una voz a tu cuenta o introduce su ID.';
 }
 if(sheet==='elevenCast')elevenCast();
 else if(sheet==='keys')keyPanel();
}
function elevenVoiceButton(v){
 return `<button data-a="elevenCast" class="voiceCurrent"><span>${I('wave')}</span><span class="grow"><b>${esc(v.elevenName||v.elevenVoice)}</b><small>ElevenLabs · Cambiar voz</small></span>${I('right')}</button>`;
}
function elevenControls(){
 const writer=elevenWriters.find(w=>w.id===settings.elevenWriter)||elevenWriters[0];
 const model=elevenModels.find(m=>m.id===settings.elevenModel)||elevenModels[0];
 return elevenVoiceButton(settings)+`<div class="prefList cloudRows">${cardRow('elevenEdit','sliders','Guion · '+(settings.djWriter==='auto'?writer.label:writerLabel()),'Modelo de voz · '+model.label)}</div>`;
}
function elevenKeyButton(id){
 return flat('elevenSecret','key','Añadir clave de '+keyName(id),'primary','data-value="'+id+'"'+(keys.busy?' disabled':''));
}
function elevenList(){
 const q=fold(elevenQuery.trim());
 const categories={premade:'De serie',cloned:'Clonada',generated:'Generada',professional:'Profesional'};
 const matches=elevenRows.map((v,i)=>{
  const lang=/^es(?:-|$)|^spanish$/i.test(v.language)?'Español':v.language;
  const accent=/^(?:spain|castilian|es-es|español de españa|castellano)$/i.test(v.accent)||(!v.accent&&/^es-es$/i.test(v.language))?'España':v.accent;
  return {v,i,info:[lang,accent,categories[v.category]||v.category].filter(Boolean).join(' · ')};
 }).filter(({v,info})=>!q||fold([v.name,info,v.language,v.id].join(' ')).includes(q));
 return matches.slice(0,elevenLimit).map(({v,i,info})=>cardRow('elevenPick',v.id===settings.elevenVoice?'check':'wave',v.name||v.id,info||'ElevenLabs','data-i="'+i+'"')).join('')+
  (matches.length>elevenLimit?flat('elevenMore','plus','Mostrar más'):'')+(!matches.length?'<p>Sin coincidencias.</p>':'');
}
function elevenCast(force=false){
 if(!keys.eleven)return modal('elevenSetup','ElevenLabs',
  '<p>Usa tu cuenta de ElevenLabs para la voz. Puedes encargar el guion a OpenAI o Gemini, o escribirlo con Ondia en el móvil.</p>'+
  '<p>La clave necesita permiso de síntesis de voz. Para ver tus voces, permite también leer el catálogo.</p>'+
  elevenKeyButton('eleven')+'<p class="note">La clave se guarda cifrada en el móvil. Tú eliges cuándo activar la voz.</p>');
 const start=!elevenBusy&&(force||(!elevenRows.length&&!elevenError));
 if(start){elevenBusy=true;elevenError='';elevenWarning=''}
 const saved=settings.elevenVoice&&settings.engine!=='eleven'?cardRow('elevenEdit','wave',settings.elevenName||settings.elevenVoice,'Última voz elegida'):'';
 const body=!elevenRows.length?'':
  '<input type="search" autocorrect="off" autocomplete="off" id="elevenFind" aria-label="Buscar voces" placeholder="Voz, idioma o acento" value="'+esc(elevenQuery)+'">'+
  '<div class="prefList cloudRows" id="elevenResults">'+elevenList()+'</div>';
 const summary=elevenBusy?'Consultando tus voces…':elevenError||(voiceCount()+' en el catálogo');
 const status='<div class="directStatus" role="status"><span class="grow">'+
    '<b>'+esc(summary)+'</b>'+(elevenWarning?'<small>'+esc(elevenWarning)+'</small>':'')+
    '</span>'+(!elevenBusy&&!elevenError?button('elevenRetry','refresh','Actualizar catálogo','pale small'):'')+'</div>';
 const retry=elevenError?flat('elevenRetry','refresh','Volver a intentar','primary'):'';
 modal('elevenCast','Voces de ElevenLabs',status+retry+saved+rowbtn('elevenId','plus','Usar un ID de voz')+
  (elevenError?rowbtn('keys','key','Gestionar claves de API'):'')+body+
  (elevenError?'':rowbtn('keys','key','Gestionar claves de API')));
 if(start){
  const requestId=++elevenSeq;
  elevenTimer=setTimeout(()=>receiveElevenCatalog({requestId,error:'El reproductor no ha recibido la lista de voces. Vuelve a intentarlo.'}),36000);
  send('elevenCatalog',{requestId});
 }
}
// Guardar una clave o cambiar el borrador nunca lanza el DJ en segundo plano.
function editEleven(id=settings.elevenVoice,name=settings.elevenName){
 if(!keys.eleven||!id)return elevenCast();
 const current=elevenDraft||settings;
 elevenDraft={elevenVoice:id,elevenName:name,elevenModel:current.elevenModel,elevenWriter:current.elevenWriter};
 elevenPanel();
}
function elevenPanel(){
 const writer=elevenDraft.elevenWriter;
 const automatic=settings.djWriter==='auto';
 const info=!automatic?'Guionista seleccionado en Mi DJ · '+writerLabel()+'.':writer==='local'?'Ondia escribe el guion en el móvil.':keyName(writer)+' recibe los datos de las canciones, las preferencias del DJ y sus intervenciones recientes. El guion se factura por separado.';
 const ready=writer==='local'||keys[writer];
 const action=settings.engine==='eleven'?'Guardar cambios':'Activar ElevenLabs';
 modal('elevenEdit','Guion y voz',elevenVoiceButton(elevenDraft)+
  (automatic?select('elevenWriter','Quién escribe el guion',elevenWriters,elevenDraft):'')+
  select('elevenModel','Modelo de voz',elevenModels,elevenDraft)+
  '<p class="apiHint">'+info+' ElevenLabs recibe el texto final para crear el audio.</p>'+
  ((automatic?writer:settings.djWriter)==='openai'&&settings.research?'<p>La búsqueda web está activada y puede tener un coste adicional.</p>':'')+
  '<p>Las pruebas y las locuciones que el DJ prepara en segundo plano consumen créditos, incluso si saltas la canción.</p>'+
  (ready?flat('elevenApply','check',action,'primary',keys.busy?'disabled':''):elevenKeyButton(writer)),sheet==='elevenEdit');
}
function applyEleven(){
 if(!elevenDraft||keys.busy)return;
 if(!keys.eleven)return elevenCast();
 if(elevenDraft.elevenWriter!=='local'&&!keys[elevenDraft.elevenWriter])return elevenPanel();
 Object.assign(settings,elevenDraft,{engine:'eleven',voice:''});
 part='voice';if(page==='settings')page='mic';
 config();hide();render();
 $('#voicebox')?.scrollIntoView({block:'center'});
}
// Voces publicadas en el muestrario de castellano de ElevenLabs. La disponibilidad
// depende del modelo y de la cuenta que Magnific utiliza para atender la petición.
const magPresets=[
 ['KHCvMklQZZo0O30ERnVn','Sara Martin','Suave y cercana'],
 ['Nh2zY9kknu6z4pZy6FhD','David Martin','Seguro y equilibrado'],
 ['RgXx32WYOGrd7gFNifSf','Eva Dorado','Cálida y serena'],
 ['5egO01tkUjEzu7xSSE8M','Carmelo','Grave y pausado'],
 ['orF2qy9215xjwqqxqsWW','Rafael','Expresivo y teatral'],
 ['W5JElH3dK1UYYAiHH7uh','Martin Osborne','Íntimo y cálido']
];
function magCurrent(){
 const current=magPresets.find(v=>v[0]===settings.magVoice);
 return current || [settings.magVoice,settings.magName||'Voz personalizada',settings.magVoice.startsWith('mine:')?'Mis voces de Magnific':settings.magVoice.startsWith('catalog:')?'Catálogo de Magnific':'ID de ElevenLabs'];
}
function magStudio(){
 const v=magCurrent(),turbo=settings.magModel==='turbo';
 return `<button data-a="magCast" class="voiceCurrent"><span>${I('wave')}</span><span class="grow"><b>${esc(v[1])}</b><small>${esc(v[2])}</small></span>${I('right')}</button>
 ${select('magModel','Modelo de ElevenLabs',[{id:'v4',label:'Eleven v4'},{id:'v3',label:'Eleven v3'},{id:'turbo',label:'Turbo v2.5'}])}
 <div class="voiceExtra">Estabilidad</div>
 <div class="segment">${['Creativa','Natural','Estable'].map((l,i)=>`<button data-a="stability" data-value="${i*50}" class="${settings.magStability===i*50?'selected':''}">${l}</button>`).join('')}</div>
 ${turbo?range('magSpeed','Velocidad de voz',70,120,' %'):''}
 ${settings.djWriter==='auto'?`<div class="between writer"><b>Guiones de OpenAI</b><button role="switch" aria-label="Guiones de OpenAI" aria-checked="${!!settings.magWriter}" class="toggle ${settings.magWriter?'on':''}" data-a="writer"></button></div>
 <p>${settings.magWriter?'OpenAI escribe el guion y Magnific genera la voz. Se utilizan las dos API.':'El DJ escribe en el móvil. Magnific recibe el texto para generar la voz.'}</p>`:'<p>Guionista de Mi DJ · '+writerLabel()+'</p>'}`;
}
function magCast(){
 const selected=magCurrent();
 modal('magCast','Elegir voz',`<p>Voces en castellano de la biblioteca de ElevenLabs. La disponibilidad depende de Magnific.</p>
 <div class="castGrid magGrid">${magPresets.map((v,i)=>`<button data-a="magPick" data-i="${i}" aria-pressed="${v[0]===selected[0]}"><b>${esc(v[1])}</b><small>${esc(v[2])}</small></button>`).join('')}</div>
 <div class="prefList cloudRows">
 ${cardRow('magList','list','Catálogo de Magnific','Explora las voces de tu cuenta')}
 ${cardRow('customId','plus','Usar un ID de voz','Pega el identificador de ElevenLabs')}</div>
 <p class="note">Elegir un timbre lo activa para las próximas intervenciones. Cada prueba consume créditos.</p>
 ${flat('previewMag','play','Probar · '+selected[1],'primary')}`,sheet==='magCast');
}
function pickMag(id,label){
 if(!id)return;
 settings.magVoice=id;settings.magName=label;config();render();magCast();
}
function catalogContent(){
 let q=magQuery.toLocaleLowerCase().trim();
 const items=magCatalog.map((v,i)=>({v,i,info:[v.accent,v.langs,v.gender].filter(Boolean).join(' · ')}))
 .filter(x=>!q||(x.v.name+' '+x.info).toLocaleLowerCase().includes(q));
 return items.slice(0,magLimit).map(x=>cardRow('magCatalogPick',settings.magVoice===x.v.id?'check':'wave',x.v.name,x.info||'ElevenLabs','data-i="'+x.i+'"')).join('')+
 (items.length>magLimit?flat('magMore','plus','Mostrar más'):'')+(!items.length?'<p>Sin coincidencias.</p>':'');
}
function showCatalog(force=false){
 if(!catalogBusy&&(force||(!magCatalog.length&&!magError))){
  magError='';catalogBusy=true;send('catalog');
 }
 let body=catalogBusy?'<p>Consultando voces de ElevenLabs…</p>':magError?'<p>'+esc(magError)+'</p>'+flat('magRetry','refresh','Volver a intentar'):
 '<input type="search" autocorrect="off" autocomplete="off" id="magFind" aria-label="Buscar voces" placeholder="Voz, idioma o acento" value="'+esc(magQuery)+'"><div class="prefList cloudRows" id="magResults">'+catalogContent()+'</div>';
 modal('magList','Catálogo de Magnific',rowbtn('magCast','left','Volver a las voces')+body+(!catalogBusy&&!magError?flat('magRetry','refresh','Actualizar catálogo'):'')+flat('customId','plus','Usar ID de ElevenLabs'));
}
function customVoice(direct=false){
 modal(direct?'elevenId':'customId','ID de voz',`<p>Copia el identificador que aparece en la ficha de una voz en ElevenLabs. Aquí solo va el ID de voz. Las claves de API se guardan en Ajustes.</p>
 <label for="voiceID">Identificador</label><input id="voiceID" maxlength="128" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="Ej. 21m00Tcm4TlvDq8ikWAM">
 <label for="voiceAlias">Nombre en Ondia (opcional)</label><input id="voiceAlias" maxlength="38" autocomplete="off" placeholder="Mi voz de radio">
 ${flat('applyId','check','Elegir voz','primary')+flat('elevenVoices','source','Abrir biblioteca de ElevenLabs')+(direct?rowbtn('elevenCast','left','Volver a mis voces'):'')}`);
}
function writerPanel(){
 if(settings.magWriter){settings.magWriter=false;config();render();return;}
 modal('writer','Guiones de OpenAI','<p>OpenAI recibirá los datos de las canciones cercanas, las preferencias del DJ, los nombres personalizados y las locuciones recientes. Magnific recibirá el texto final. Se facturan por separado.</p>'+
 (keys.openai?flat('yesWriter','check','Activar guiones de OpenAI','primary'):flat('editSecret','key','Añadir clave de OpenAI','primary','data-value="openai"')+'<p class="note">Después de guardarla, activa aquí los guiones.</p>'));
}
function syncIntro(){
 if(sheet||!window.LyricsSync)return;
 send('syncNotice');
 modal('introSync','Letras sin conexión','<div class="providerHero"><span>'+I('lyrics')+'</span><div><b>Sincronización automática</b><small>La canción actual va primero</small></div></div><p>Ondia busca letras en LRCLIB, Unison y lyrics.ovh y las guarda en el móvil. Para encontrarlas comparte el título, el artista y, cuando haga falta, el álbum y la duración.</p><p>Usa wifi y datos móviles. Puedes limitar las descargas a wifi o desactivarlas.</p>'+flat('close','check','Entendido','primary')+flat('showSync','sliders','Ajustar descargas'));
}


let linkedStudio={},omni={};
const studioName=()=>linkedStudio.ondia?'Ondia en el Mac':linkedStudio.phone?'VoiceStudio móvil':'VoiceStudio';
const studioSummary=()=>linkedStudio.busy?'Comprobando conexión…':linkedStudio.saved?studioName()+' · '+linkedStudio.host:
  linkedStudio.failed?'Revisa el acceso guardado':'Conecta el Mac o VoiceStudio';
function studioPanel(){
 const s=linkedStudio;
 const info=s.saved?`<div class="providerHero"><span>${I('server')}</span><div class="grow"><b>${studioName()}</b><small>${esc(s.host)}${s.http?' · HTTP sin cifrar':''}</small></div></div>`:
  '<p>Genera la locución en el ordenador y escúchala en el móvil. En el Mac, activa el uso compartido del estudio. También puedes usar un servidor VoiceStudio.</p>';
 modal('studio','Estudio de voces',info+
  (s.note?'<p role="status">'+esc(s.note)+'</p>':'')+
  (s.busy?'':(s.saved?
   (settings.engine==='studio'?(s.phone?'':flat('studioCast','wave','Elegir voz','primary')):flat('studioUse','check','Usar esta conexión','primary'))+
   flat('studioRefresh','refresh','Probar conexión y actualizar voces'):'')+
   flat('studioSetup','server',s.saved?'Cambiar conexión':'Conectar y usar',s.saved?'secondary':'primary')+
   (s.saved||s.failed?rowbtn('studioRemove','x','Olvidar acceso','','danger'):'')
  )+
  '<p class="note">La prueba de conexión solo consulta el catálogo. Las locuciones se envían como texto. Si el ordenador deja de responder, el DJ puede usar la voz de Android.</p>');
}
function studioProfiles(){
 const rows=[{id:'default',name:'Predeterminada',language:studioName()},...(linkedStudio.rows||[])];
 const id=settings.studioVoice;
 if(id!=='default' && !rows.some(v=>v.id===id))rows.push({id,name:settings.studioName||id,language:'Guardada en Ondia'});
 return rows;
}
function studioCast(){
 if(linkedStudio.phone)return studioPanel();
 const s=linkedStudio;
 modal('studioCast','Voces del estudio',
  (s.note?'<p role="status">'+esc(s.note)+'</p>':'')+
  (!s.busy?flat('studioRefresh','refresh','Actualizar catálogo'):'')+
  '<div class="prefList cloudRows">'+studioProfiles().map((v,i)=>cardRow('studioPick',v.id===settings.studioVoice?'check':'wave',v.name,
   [v.language,v.id==='default'?'':v.id].filter(Boolean).join(' · '),'data-i="'+i+'"')).join('')+'</div>'+
  flat('studioManual','plus','Introducir ID o nombre de voz')+rowbtn('studio','server','Gestionar conexión'));
}
function studioPick(v){
 if(!v||!linkedStudio.saved)return;
 settings.studioVoice=v.id;settings.studioName=v.name;settings.engine='studio';settings.voice='';
 config();if(page!=='mic'){showDJ('voice');$('#voicebox')?.scrollIntoView({block:'center'})}else{hide();render()}
}
function studioManual(){
 modal('studioManual','Perfil de voz',`<p>Usa el identificador de un perfil del estudio. Para cambiar el acceso, abre «Gestionar conexión».</p>
 <label for="studioID">ID o nombre único</label><input id="studioID" maxlength="128" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="${linkedStudio.ondia?'luna':'Mi locutora'}">
 ${flat('studioApply','check','Elegir voz','primary')+rowbtn('studioCast','left','Volver al catálogo')}`);
}
function studioControls(){
 const v=studioProfiles().find(x=>x.id===settings.studioVoice);
 return `<button data-a="studioCast" class="voiceCurrent"><span>${I('wave')}</span><span class="grow"><b>${esc(v?.name||'Predeterminada')}</b><small>${esc(studioSummary())}</small></span>${I('right')}</button>
 ${linkedStudio.phone?'<p>Usa la voz activa en el otro móvil. Mantén su pantalla de API abierta en primer plano.</p>':`
 ${linkedStudio.ondia?'':select('studioModel','Motor de VoiceStudio',[{id:'tts-1',label:'Activo en el servidor'},{id:'voxcpm2',label:'VoxCPM2'},{id:'omnivoice',label:'OmniVoice'},{id:'omnivoice-gguf',label:'OmniVoice GGUF'}])}
 <div class="studioDirect">${prefSwitch('studioDirect','Adaptar la interpretación')}</div>
 ${settings.studioDirect?`${select('dialect','Acento sugerido',[{id:'es-ES',label:'Castellano peninsular'},{id:'sur',label:'España · Andaluz suave'},{id:'canarias',label:'España · Canario suave'},{id:'libre',label:'Español · Acento libre'}])}
 <div class="voiceExtra">Expresividad</div>
 ${segment('expression',[['soft','Contenida'],['natural','Natural'],['bold','Marcada']])}
 <p>El DJ ajusta el tono a cada historia o broma. El acento y la expresividad dependen de la voz y del motor.</p>`:'<p>El estudio decide cómo interpretar el guion.</p>'}`}
 ${range('voicePace','Velocidad de voz',85,115,' %')}
 ${settings.djWriter==='auto'?`<div class="between writer"><b>Guiones de OpenAI</b><button role="switch" aria-label="Guiones de OpenAI" aria-checked="${!!settings.studioWriter}" class="toggle ${settings.studioWriter?'on':''}" data-a="studioWriter"></button></div>
 <p>${settings.studioWriter?'OpenAI escribe los guiones y cobra por su API. La voz se genera en el estudio.':'El DJ escribe en el móvil y envía el texto al estudio.'}</p>`:'<p>Guionista de Mi DJ · '+writerLabel()+'</p>'}`;
}
function studioWriter(){
 if(settings.studioWriter){settings.studioWriter=false;config();render();return;}
 modal('studioWriter','Guiones de OpenAI','<p>OpenAI recibirá los datos de las canciones cercanas, las preferencias y las últimas locuciones. Tiene coste de API. Solo el texto final se envía al estudio.</p>'+
 (keys.openai?flat('studioWriteOn','check','Activar guiones de OpenAI','primary'):flat('editSecret','key','Añadir clave de OpenAI','primary','data-value="openai"')+'<p class="note">Después de guardarla, activa aquí los guiones.</p>'));
}
const omniSummary=()=>!omni.supported?'Requiere el módulo ARM64':omni.installed?(omni.reference?'Instalado · Voz propia':'Instalado · 5 voces'):'5 voces y voz propia · 1,4 GB';
function omniVoices(){
 return [{id:'lara',label:'Lara · Femenina joven'},{id:'luna',label:'Luna · Voz del Mac'},{id:'sofia',label:'Sofía · Femenina madura'},
  {id:'marcos',label:'Marcos · Masculina joven'},{id:'dario',label:'Darío · Masculina madura'},
  ...(omni.reference?[{id:'propia',label:'Mi voz de referencia'}]:[])];
}
function laraSample(){
 return flat('laraSample',state.lara?'stop':'play',state.lara?'Detener muestra':'Escuchar a Lara');
}
function omniPanel(){
 modal('omni','OmniVoice',
  `<div class="providerHero"><span>${I('wave')}</span><div><b>Voces en el móvil</b><small>${omniSummary()}</small></div></div>
  <div id="laraSample">${laraSample()}</div>
  <p class="note">Muestra de OmniVoice incluida en la app. Puedes escucharla antes de descargar el modelo.</p>
  ${!omni.supported?'<p>Para usar OmniVoice necesitas un móvil ARM de 64 bits y una versión de Ondia que incluya el módulo. También puedes usar Piper, Kokoro o el estudio del Mac.</p>'+flat('studio','server','Estudio de voces'):
  '<p>Puedes elegir cinco perfiles o importar una grabación propia o autorizada de hasta 2 minutos. Ondia elige un fragmento en el móvil para que lo escuches y transcribas. Luna utiliza la misma referencia que en el Mac. Una referencia en castellano ayuda a fijar el acento y el timbre.</p><p>Solo para uso no comercial. Se recomiendan 8 GB de RAM. Generar voz puede tardar y consumir bastante batería.</p>'+
  (omni.installed?flat('omniUse','mic','Elegir voz en Mi DJ','primary'):'')+flat('omniSetup',omni.installed?'sliders':'download',omni.installed?'Referencia y modelo':'Descargar modelo',omni.installed?'secondary':'primary')}`);
}
function voiceActions(){
 return (state.preview||state.studio==='manual'||state.live||state.holding)?
  flat('silence','stop',state.live||state.holding?'Detener voz':'Cancelar preparación'):
  flat('preview','play','Probar voz')+flat('request','mic','Habla ahora','primary');
}

function studioCloud(){
 const voice=voiceRoster.find(x=>x[0]===settings.voice)||voiceRoster[0];
 return `<button data-a="voiceRoster" class="voiceCurrent"><span>${I('wave')}</span><span class="grow"><b>${voice[1]} · ${voice[2]}</b><small>${voice[3]}</small></span>${I('right')}</button>
 ${select('dialect','Acento',[{id:'es-ES',label:'Castellano peninsular'},{id:'sur',label:'España · Andaluz suave'},{id:'canarias',label:'España · Canario suave'},{id:'libre',label:'Español · Acento libre'}])}
 <div class="voiceExtra">Expresividad</div>
 ${segment('expression',[['soft','Contenida'],['natural','Natural'],['bold','Marcada']])}
 ${range('voicePace','Velocidad de voz',85,115,' %')}
 ${select('voiceModel','Modelo de voz',[{id:'mini',label:'Realtime 2.1 mini'},{id:'full',label:'Realtime 2.1 · Mayor coste'}])}
 <p>El modelo completo puede consumir más saldo. El acento es una indicación de voz y puede variar.${settings.engine==='openai'?' Estos ajustes requieren el servidor 1.5 o posterior.':''}</p>`;
}
function castPanel(){
 const mine=settings.voice||'marin';
 modal('casting','Voces de OpenAI',`<p>Elige una interpretación. Cada prueba usa la misma frase y consume saldo de la API.</p>
 <div class="castGrid">${voiceRoster.map(([id,name,tone,note])=>`<button data-a="cast" data-value="${id}" aria-pressed="${id===mine}">
 <b>${name}${mine===id?I('check'):''}</b><small>${tone}</small></button>`).join('')}</div>
 <p class="castNote">${(voiceRoster.find(v=>v[0]===mine)||voiceRoster[0])[3]}</p>
 <div class="row castActions">${flat('preview','play','Probar voz') }${flat('close','check','Listo','primary')}</div>`,sheet==='casting');
}
function modelPanel(hd){
 const installing=pack.percent>=0;
 const installed=hd?pack.hdInstalled:pack.installed;
 const id=hd?'kokoro':'piper';
 let title=hd?'Kokoro 82M':'Piper';
 let html=`<div class="voiceArt"><span>${I('wave')}</span><div><h3>${title}</h3><small>${hd?'Tres voces · Español · 24 kHz':'Dos voces · Español de España'}</small></div></div>`;
 if(installing && !!pack.hdTransfer===hd){
  html+=`<p>${esc(voiceState())}</p><div class="meter"><div style="width:${pack.percent}%"></div></div>`+(pack.removing?'':flat('cancelPack','x','Cancelar descarga'));
 }else if(installed){
  const options=hd?hdVoices:[{id:'1',label:'Voz femenina'},{id:'0',label:'Voz masculina'}];
  html+='<p>La voz se genera en el móvil. Toca una para elegirla y escuchar la prueba.</p><div class="prefList offlineOptions">'+
     options.map(o=>cardRow(hd?'useHD':'usePack','mic',o.label,settings.engine===id&&settings.voice===o.id?'Seleccionada · Toca para probar':'Seleccionar y probar','data-value="'+o.id+'"')).join('')+'</div>';
  if(!installing)html+=flat(hd?'deleteHDAsk':'deletePackAsk','x','Eliminar voces · '+(hd?'372 MB':'40 MB'));
 }else if(installing){
  html+='<p>Espera a que termine la otra instalación.</p>';
 }else{
  html+='<p>'+(hd?'Modelo completo para escuchar al DJ sin conexión. Reserva 800 MB libres para instalarlo. El primer arranque puede tardar y el acento cambia según la voz.':'Paquete ligero con dos voces en castellano. Necesitas unos 70 MB libres para instalarlo.')+'</p>'+
    (pack.error&&!!pack.hdTransfer===hd?'<p class="note warn">'+esc(pack.error)+'</p>':'')+
    (hd?'<div class="sampleTitle">Escuchar antes de descargar</div><div class="sampleHD">'+hdVoices.map(o=>flat('sampleHD','play',o.label,'','data-value="'+o.id+'" aria-label="Escuchar a '+o.label+'"')).join('')+'</div>':'')+
    flat(hd?'downloadHD':'download','download','Descargar · '+(hd?'350 MB':'23,5 MB'),'primary')+
    flat(hd?'importHD':'importPack','folder','Importar paquete de voces')+
    '<p class="note">Puedes importar '+(hd?'kokoro-multi-lang-v1_0.tar.bz2':'el archivo SHARVARD INT8 de Ondia en formato .tar.bz2')+' sin descomprimir.</p>';
 }
 html+='<p class="note fine">'+(hd?'Kokoro-82M · Hexgrad · Apache 2.0 · sherpa-onnx.':'Piper SHARVARD · Sherpa-ONNX. Corpus de C. Mayo, M. Cooke, V. Aubanel y M. L. García Lecumberri. LISTA Consortium, 2013 · CC BY 3.0.')+'</p>'+rowbtn('packs','left','Todos los modelos');
 modal(hd?'hd':'pack',title,html,sheet===(hd?'hd':'pack'));
}
function packPanel(){
 const desc=(hd,available,title)=>pack.percent>=0 && !!pack.hdTransfer===hd?voiceState():(available?'Instalado · ':'')+title;
 modal('packs','Voces sin conexión',`<p>Elige un modelo de voz para el DJ. Una vez instalado, funciona en el móvil sin conexión ni clave.</p>
 <div class="prefList offlineOptions">
 ${cardRow('omniPanel','wave','OmniVoice',omniSummary())}
 ${cardRow('hdPanel','wave','Kokoro 82M',desc(true,pack.hdInstalled,'3 voces · 350 MB'))}
 ${cardRow('litePanel','mic','Piper',desc(false,pack.installed,'2 voces · 23,5 MB'))}</div>
 <p>Puedes instalar varios modelos y cambiar de voz en Mi DJ.</p>`,sheet==='packs');
}
function refreshModels(){
 if(sheet==='packs')packPanel();
 if(sheet==='pack'||sheet==='hd')modelPanel(sheet==='hd');
}

function analysis(){
 modal('analysis','Análisis musical',`<p>Ondia mide el volumen por fragmentos y busca el inicio del canto en los primeros 30 segundos. El análisis se hace en el móvil y solo se guardan los resultados.</p>
 ${prefSwitch('autoEnergy','Analizar el ritmo')}
 <p>${esc(analyst())}</p><p>${energy.leveled||0} con nivel medido · ${energy.intros||0} con intro detectada</p>
 <div class="meter"><div style="width:${Math.round(100*(energy.running?energy.done:energy.leveled||0)/(energy.total||1))}%"></div></div>
 <p class="note">El análisis sigue activo si usas el nivelador o las intros. En streaming se usan las marcas de la letra cuando están disponibles.</p>
 ${energy.total&&!energy.running?flat('analyze','refresh','Analizar de nuevo'):''}
 ${flat('openBlocks','wave','Tandas del DJ','primary')}`,sheet==='analysis');
}
const soulSamples=[
 ['De tú a tú','Habla con tono cercano, como si compartiéramos un café. Cuéntame anécdotas de los grupos cuando tengas una buena historia.'],
 ['Humor seco','Usa humor seco y sorpréndeme con alguna broma. Evita los tópicos de la radio y los saludos repetidos.'],
 ['Al grano','Ve al grano. Habla poco, sin bromas. Fíjate en la música y déjame disfrutar de cada canción.']
];
function soulEditor(){
 // El borrador se queda en el diálogo, fuera de las vistas que se actualizan con el reproductor.
 modal('soul','Personalidad del DJ',`<p>Cuéntale cómo quieres que te hable, qué te interesa y qué prefieres evitar.</p>
  <div class="soulBox">
   <textarea id="soulText" aria-label="Pautas para el DJ" maxlength="1200" autocomplete="off" placeholder="Háblame como en un programa de madrugada. Me gusta el humor seco y soy fan de los solos de guitarra."></textarea>
   <div class="between"><button data-a="soulClear">${I('x')}Vaciar</button><small id="soulCount"></small></div>
  </div>
  <div id="soulIdeas"><small>Empieza con un ejemplo y edítalo a tu gusto</small><div class="genres">
   ${soulSamples.map(([title],i)=>`<button data-a="soulSample" data-i="${i}">${esc(title)}</button>`).join('')}
  </div></div>
  <p class="soulPrivacy">El DJ local reconoce pautas de tono, humor, duración y temas. Si eliges un guionista en la nube, recibirá el texto completo. Evita incluir datos privados.</p>
  ${flat('soulSave','check','Guardar pautas','primary')}`);
 $('#soulText').value=settings.soul||'';
 refreshSoul();
}
function refreshSoul(){
 const v=$('#soulText').value;
 $('#soulCount').textContent=v.length+' / 1200';
 $('#soulIdeas').hidden=!!v.trim();
 $('[data-a=soulClear]').disabled=!v.length;
 const save=$('[data-a=soulSave]');
 save.disabled=v.trim()===(settings.soul||'');
 save.lastChild.nodeValue=!v.trim()&&settings.soul?'Borrar pautas':'Guardar pautas';
}
function stationPanel(){
 modal('station','Personalizar emisora',`<label for="station">Nombre de la emisora</label><input id="station" data-key="station" maxlength="42" value="${esc(settings.station)}" placeholder="Ondia">
 <label for="listener">Cómo te llama el DJ</label><input id="listener" data-key="listener" maxlength="30" value="${esc(settings.listener)}" placeholder="Tu nombre, si quieres">
 ${range('bed','Fondo instrumental del DJ',0,60,' %')}
 <p>Este control ajusta la música de fondo de la cabina. Para regular la voz o las presentaciones sobre la intro, entra en Mi DJ.</p>
 ${flat('endStation','check','Listo','primary')}`);
}
function refreshPref(){
 if(page==='settings')render();
 if(sheet==='pill')pill();else if(sheet==='analysis')analysis();else refreshModels();
}

function launchBlocks(subset){
 const own=tracks.filter(t=>t.src!=='demo');
 picked=Array.from(new Set((subset?shown:own.length?own:tracks).map(t=>t.id)));
 if(picked.length<2)return toast('Selecciona al menos dos canciones para montar una tanda.');
 const liked=Number(settings.tanda||0);
 modal('blocks','Tandas del DJ',
 '<p>'+picked.length+' canciones. El DJ elige los temas y abre cada tanda una sola vez.</p>'+
 '<label for="grouping">Agrupar por</label><select id="grouping">'+[['blend','Estilo y energía'],['style','Estilo musical'],['energy','Ritmo y energía']].map(([id,name])=>'<option value="'+id+'" '+(settings.grouping===id?'selected':'')+'>'+name+'</option>').join('')+'</select>'+
 '<p class="note" id="analysisHint"></p>'+
 '<label for="opening">Para empezar</label><select id="opening"><option value="">Que elija el DJ</option></select>'+
 '<label for="blocksize">Canciones por tanda</label><select id="blocksize">'+[0,2,3,4,5,6].map(n=>'<option value="'+n+'" '+(n===liked?'selected':'')+'>'+(n?'Unas '+n+' canciones':'Sorpresa · de 2 a 5')+'</option>').join('')+'</select>'+
 '<p class="note" id="taginfo">Buscando estilos…</p>'+
 '<p class="note">La sesión sustituye la cola. Para volver a tu frecuencia habitual, pulsa una canción en Biblioteca.</p>'+
 flat('startBlocks','play',settings.enabled?'Empezar sesión':'Activar DJ y empezar','primary'));
 requestFamilies();
}
function requestFamilies(){
 if(!$('#grouping'))return;
 const mode=$('#grouping').value;
 const analysisText=mode==='style'?'Géneros y subgéneros de los archivos.':mode==='blend'?'Primero el estilo. Si faltan etiquetas o variedad, busco ritmos afines.':'Agrupo por el pulso del audio, aunque los géneros sean distintos.';
 $('#analysisHint').textContent=analysisText+(mode!=='style'&&energy.running?' '+analyst()+'. La cola usará el análisis disponible al empezar.':'');
 lastLookup=Date.now();send('families',{ids:picked,mode});
}
function families(counts){
 if(sheet!=='blocks')return;
 let fields=Object.keys(counts).filter(k=>counts[k]>=2).sort((a,b)=>counts[b]-counts[a]||a.localeCompare(b,'es'));
 const saved=$('#opening').value;
 $('#opening').innerHTML='<option value="">Que elija el DJ</option>'+fields.map(k=>'<option value="'+esc(k)+'">'+esc(sentenceCase(k))+' · '+counts[k]+'</option>').join('');
 if(fields.includes(saved))$('#opening').value=saved;
 const rhythm=$('#grouping').value==='energy';
 $('#taginfo').textContent=fields.length?'Alternaré artistas siempre que pueda. El tamaño de la tanda se adapta a tu selección.':rhythm?'No hay dos temas con el mismo ritmo identificado. Revisa Análisis musical en Ajustes o prueba con más canciones.':'Si no encuentro una categoría compartida, mezclaré artistas. Puedes asignar estilos desde el menú de cada canción.';
}
function styleEditor(){
 const t=lookup.get(focusId);if(!t)return hide();
 const chips=['Heavy metal','Rock','Pop','Electrónica','Indie','Soul','Jazz','Hip hop'];
 modal('editor','Asignar estilo','<div class="row sheetCover">'+cover(t)+details(t)+'</div><p>Solo cambia cómo agrupa Ondia tu música.</p>'+
 '<input id="styleName" aria-label="Estilo musical" maxlength="48" placeholder="Escribe un estilo" value="'+esc(styleOf(t))+'">'+
 '<div class="genres">'+chips.map(k=>'<button data-a="suggest" data-value="'+esc(k)+'">'+esc(k)+'</button>').join('')+'</div>'+
 flat('saveGenre','check','Guardar para esta canción','primary')+
 (t.artist&&!/^(artista desconocido|unknown|<unknown>)$/i.test(t.artist)?flat('byArtist','music','Aplicar a todo el artista'):'')+
 (styles[t.id]?rowbtn('resetGenre','refresh','Recuperar estilo del archivo'):''));
}
function tandemCard(){
 const current=blockAt(state.index);
 return '<button class="program" data-a="openBlocks"><span class="chip-icon">'+I('wave')+'</span><span class="grow"><b>Tandas del DJ</b><small class="ellipsis">'+(current?'En curso · '+esc(blockName(current)):'Combina estilos, ritmos y energía')+'</small></span>'+I('right')+'</button>';
}

const details=t=>`<span class="grow"><b class="ellipsis">${esc(t.title)}</b><small class="ellipsis">${esc(t.artist)}</small></span>`;
const modeText=()=>settings.mode==='smart'?'Automático':settings.mode==='random'?`Cada ${settings.min}–${settings.max} temas`:settings.interval===1?'Cada canción':`Cada ${settings.interval} temas`;
function toast(text){if(!text)return;let el=$('#toast');el.hidden=false;el.textContent=text;clearTimeout(toastID);toastID=setTimeout(()=>el.hidden=true,3700)}
function nav(){
 journey.progressStrip();
 document.body.dataset.view=page;
 const active=page==='trips'?'library':page==='source'?sourceOrigin:page;
 const bar=$('#nav');
 bar.dataset.active=active;
 bar.innerHTML=tabs.map(([id,label])=>`<button ${tab(id)} aria-label="${label}" ${id===active?'aria-current="page" class="active"':''}><span>${I(id)}</span><b>${label}</b></button>`).join('');
}
function mini(){
 const el=$('#mini');el.hidden=page==='radio'||(!state.station&&!track());if(el.hidden)return;
 if(state.station){el.innerHTML=`<div class="miniContent"><button class="row grow" ${tab('radio')}>${I('radio')}<span class="ellipsis">${esc(state.station)}</span></button>${button('toggle',playIcon(),state.playing?'Pausar':'Escuchar')}${button('c24Stop','x','Cerrar emisora')}</div>`;return}
 const t=playingItem();
 el.innerHTML=`<div class="miniContent"><button class="row grow" ${tab('radio')} aria-label="Abrir reproductor · ${esc(t.title)} · ${esc(t.artist)}">${cover(t)}${details(t)}</button>
 ${button('prev','prev','Anterior','extraSpace')}
 ${button('toggle',playIcon(),state.playing?'Pausar':'Reproducir')}
 ${button('next','next',skipLabel())}${button('lyrics','lyrics','Letra de la canción','extraSpace')}${button('queue','queue','Abrir cola')}</div><div id="miniprogress"></div>`;
}
// Los títulos largos se desplazan solo si no caben. Una animación de
// composición evita temporizadores periódicos en la vista del reproductor.
function fitTitle(){window.OndiaTitles?.refresh()}
window.addEventListener('resize',fitTitle);
document.addEventListener('visibilitychange',fitTitle);
document.fonts?.ready.then(fitTitle);
// El servicio mantiene la conexión. La hoja solo es dueña de la búsqueda
// en la red local y se cierra sin interrumpir un envío en curso.
const audioRoute=(()=>{
 let current={status:'idle',devices:[]},resumeScan=false;
 const active=()=>['connecting','connected','waiting'].includes(current.status);
 // La salida en curso pertenece al servicio. Solo se elige el modo de la
 // próxima conexión cuando el selector está libre, incluso tras un reinicio.
 const modes=['radio','dj','song'];
 const selected=()=>{
   if(active()){
     if(modes.includes(current.mode))return current.mode;
     if(typeof current.radio==='boolean')return current.radio?'radio':'song';
   }
   return modes.includes(settings.castMode)?settings.castMode:settings.castRadio===false?'song':'radio';
 };
 const direct=()=>active()&&selected()!=='radio';
 const messages={
   connecting:'Abriendo el reproductor del dispositivo…',
   preparing:'Preparando la canción…',
   loading:'Esperando a que el receptor pida el audio…',
   reading:'Leyendo la canción…',
   buffering:'Audio enviado. Esperando a que empiece a sonar…',
   retrying:'Volviendo a conectar con el receptor…',
   waiting:'Pulsa Reproducir para volver a conectar.',
   playing:'Reproduciendo por Google Cast',
   paused:'En pausa'
 };
 const broadcast={...messages,preparing:'Preparando la emisión…',reading:'Enviando la mezcla…',playing:'Emitiendo como radio'};
 const opened=()=>sheet==='audioRoute';
 const name=()=>current.name||current.devices.find(d=>d.id===current.id)?.name||'Google Cast';
 function label(){
  if(current.status==='waiting')return 'Salida de audio. Volver a conectar con '+name();
  if(current.status==='connected')return 'Salida de audio. '+(current.phase==='paused'?'En pausa en ':selected()==='radio'?'Emitiendo como radio en ':selected()==='dj'?'DJ por pistas en ':'Enviando solo la canción a ')+name();
  if(current.status==='connecting')return 'Salida de audio. Conectando con '+name();
  return 'Salida de audio y Google Cast';
 }
 function trigger(){
  return button('outputs','castScreen',label(),active()?'active':'',
   'id="routeButton" aria-haspopup="dialog" aria-controls="sheet" aria-expanded="'+opened()+'" data-status="'+esc(current.status)+'"');
 }
 function syncButton(){
  const b=$('#routeButton');if(!b)return;
  b.classList.toggle('active',active());
  b.dataset.status=current.status;
  b.setAttribute('aria-label',label());
  b.setAttribute('aria-expanded',String(opened()));
 }
 function refresh(){
  if(!opened())return;
  const linked=current.status==='connected',busy=current.status==='scanning',waiting=current.status==='waiting';
  const picker=$('#routePicker'),list=$('#routeList'),retry=$('#routeScan'),message=$('#routeStatus');
  const focus=document.activeElement;
  const routeFocus=picker.contains(focus);
  const choice=selected(),live=choice==='radio',dj=choice==='dj',phrases=live?broadcast:messages;
  for(const button of $('#routeMode').children){
   const chosen=choice===button.dataset.value;
   button.classList.toggle('selected',chosen);
   button.setAttribute('aria-pressed',String(chosen));
   button.disabled=active();
  }
  const info=$('#routeInfo'),description=live?
   'Escucha al DJ y las mezclas que tengas activadas, con unos segundos de retardo.':dj?
   (settings.enabled===false&&!journey.active()?'El DJ está desactivado. Actívalo en Mi DJ para oír su voz entre canciones.':
    'La voz y la música suenan por separado, sin fundidos. Pulsa Siguiente durante la voz para pasar a la canción.'):
   'Se envía la pista original, sin DJ, fundidos ni ecualizador.';
  if(info.textContent!==description)info.textContent=description;
  $('#routeKind').textContent='Google Cast · '+(live?'Radio':dj?'DJ por pistas':'Solo canción');
  $('#routeLocal').hidden=active();
  $('#routeConnected').hidden=!active();
  $('#routeDevice').textContent=active()?name():'';
  $('#routeConnected').classList.toggle('linked',linked);
  $('#routeConnected').classList.toggle('waiting',waiting);
  $('#routeRetry').hidden=!waiting;
  $('#routeRetry').disabled=false;
  $('#routeDisconnect').textContent=waiting?'Volver al móvil':linked?'Desconectar':current.selected?'Cancelar envío':'Cancelar conexión';
  $('#routeDisconnect').classList.toggle('primary',!waiting);
  $('#routeDisconnect').disabled=false;
  $('#routeDisconnect').hidden=!active();
  $('#routeSearch').hidden=active();
  retry.disabled=busy;
  retry.querySelector('span').textContent=busy?'Buscando…':current.error?'Reintentar':'Buscar';
  let notice='';
  if(current.error)notice=current.error;
  else if(dj&&linked&&current.djTrack&&current.phase==='playing')notice=current.djTitle||'DJ al micrófono';
  else if(active()&&phrases[current.phase])notice=phrases[current.phase];
  else if(linked)notice='Conectado con Google Cast';
  else if(active())notice='Conectando con '+name()+'…';
  else if(!current.devices.length)notice=busy?'Buscando dispositivos en tu red Wi-Fi…':'No se han encontrado dispositivos.';
  if(message.textContent!==notice)message.textContent=notice;
  message.hidden=!notice;
  $('#routeHelp').hidden=active()||busy||(!current.error&&current.devices.length>0);
  // Mantener los botones ya anunciados y su foco durante el descubrimiento.
  const buttons=new Map(Array.from(list.children,b=>[b.dataset.id,b]));
  if(!active())for(const d of current.devices){
   let row=buttons.get(d.id);
   if(!row){
    row=document.createElement('button');row.type='button';row.dataset.a='routeConnect';row.dataset.id=d.id;
    row.innerHTML=I('castScreen')+'<b dir="auto"></b>'+I('right');list.append(row);
   }
   if(row.querySelector('b').textContent!==d.name)row.querySelector('b').textContent=d.name;
   buttons.delete(d.id);
  }
  for(const row of buttons.values())row.remove();
  if(routeFocus&&(!focus.isConnected||!focus.offsetWidth||focus.disabled)){
   const next=waiting?$('#routeRetry'):active()?$('#routeDisconnect'):list.firstElementChild||(!busy?retry:$('#routeLocal button'));
   next.focus({preventScroll:true});
  }
 }
 function receive(data){
  const previous=active(),oldError=current.error,wasDirect=direct();
  const devices=Array.isArray(data.devices)?data.devices.filter(d=>d?.id&&d.name):[];
  current={...data,devices};
  syncButton();refresh();
  if(wasDirect!==direct()&&started)updateBeat();
  if(previous&&!opened()&&current.error&&oldError!==current.error)toast(current.status==='waiting'?'Cast en pausa. Pulsa Reproducir para reintentar.':current.error);
 }
 function scan(){
  if(!opened()||active())return;
  current={status:'scanning',devices:[]};
  refresh();send('castScan');
 }
 function open(){
  modal('audioRoute','Salida de audio',`
   <div id="routePicker">
    <div id="routeLocal">
     <button data-a="audioOutput">${I('handset')}<span><b>Salida de Android</b><small>Altavoz, auriculares y dispositivos conectados</small></span>${I('right')}</button>
     <button data-a="bluetoothOutput">${I('bluetooth')}<span><b>Ajustes de Bluetooth</b></span>${I('right')}</button>
    </div>
    <div id="routeCast">
     <div id="routeSearch">
      <div class="between"><h3>Google Cast</h3><button id="routeScan" data-a="routeScan">${I('refresh')}<span>Buscar</span></button></div>
      <div id="routeMode" class="segment" role="group" aria-label="Qué enviar a Google Cast" aria-describedby="routeInfo">
       <button data-a="routeMode" data-value="radio" aria-label="Emitir como radio">Radio</button>
       <button data-a="routeMode" data-value="dj">DJ por pistas</button>
       <button data-a="routeMode" data-value="song">Solo canción</button>
      </div>
     </div>
     <div id="routeConnected" hidden>${I('castScreen')}<span><small id="routeKind"></small><b dir="auto" id="routeDevice"></b></span></div>
     <p id="routeInfo" aria-live="polite"></p>
     <div id="routeList"></div>
     <p id="routeStatus" role="status" aria-live="polite" aria-atomic="true"></p>
     <p id="routeHelp">Comprueba que el receptor esté encendido y conectado a la misma red Wi-Fi que el móvil.</p>
     <button class="primary" id="routeRetry" data-a="routeRetry" hidden>Reintentar en el receptor</button>
     <button class="primary" id="routeDisconnect" data-a="routeDisconnect">Desconectar</button>
    </div>
   </div>`);
  $('#sheet .sheethead h2').id='routeHeading';
  $('#sheet').setAttribute('aria-labelledby','routeHeading');
  $('#shell').setAttribute('inert','');
  syncButton();
  if(active()||current.error)refresh();else scan();
  $('#sheet .sheethead button').focus({preventScroll:true});
 }
 function close(){
  resumeScan=false;
  if(current.status==='scanning')send('castStopScan');
  $('#sheet').removeAttribute('aria-labelledby');
  $('#shell').removeAttribute('inert');
  const b=$('#routeButton');
  if(b){b.setAttribute('aria-expanded','false');b.focus({preventScroll:true})}
 }
 function mode(value){
  if(!opened()||active()||!modes.includes(value)||value===selected())return;
  settings.castMode=value;
  settings.castRadio=value==='radio';
  config();refresh();
 }
 function connect(id){
  const device=current.devices.find(d=>d.id===id);
  if(!opened()||!device||active())return;
  current={status:'connecting',devices:[],id,name:device.name,mode:selected()};
  updateBeat();
  syncButton();refresh();send('castConnect',{id});
 }
 document.addEventListener('visibilitychange',()=>{
  if(!opened())return;
  if(document.hidden){
   resumeScan=current.status==='scanning';
   if(resumeScan)send('castStopScan');
  }else if(resumeScan){resumeScan=false;scan()}
 });
 return {trigger,open,close,receive,scan,mode,connect,refresh,direct};
})();
// En reposo basta la pestaña Mi DJ. La sesión de viaje tiene su propio indicador.
function playerDJ(){
 if(journey.active())return journey.sessionStrip();
 if(!state.live&&!state.holding&&!state.preview&&state.studio!=='manual')return '';
 const transcript=state.live&&state.speech;
 const title=state.overlap?'DJ sobre la intro':state.live?'DJ al micrófono':state.preview?'Prueba de voz':'Preparando al DJ…';
 return `<div class="djstrip"><button class="voice" data-a="silence" aria-label="Interrumpir voz">${I('stop')}</button>
 <button class="grow" data-a="${transcript?'detail':'silence'}"><b>${title}</b>
 <small class="ellipsis">${transcript?esc(transcript):'Toca para pasar a la música'}</small></button></div>`;
}
function updatePlayerDJ(player){
 const old=player.querySelector('.djstrip'),strip=playerDJ();
 if(!old&&!strip)return;
 const focused=old?.contains(document.activeElement)?document.activeElement.dataset.a:null;
 player.classList.toggle('djIdle',!strip);
 if(old)old.remove();
 if(strip){
   player.querySelector('.quickDock,.cwDock').insertAdjacentHTML('afterend',strip);
   if(player.querySelector('.cwMenu:not([hidden])'))player.querySelector('.djstrip').inert=true;
 }
 if(focused){
   const next=player.querySelector(`.djstrip [data-a="${focused}"]`)||player.querySelector('[data-a="toggle"]');
   next?.focus({preventScroll:true});
 }
}
function radio(){
 if(state.station)return Listening24.receiver();
 if(settings.skinId==='ipod')return ClassicWheel.html();
 if(settings.skinId==='winamp')return Amp.html();
 const strip=playerDJ(),t=playingItem(),tint=({d1:'#7a4324',d2:'#443878',d3:'#245957'})[t.id]||'#42362f';
 return `<div class="radio${strip?'':' djIdle'}${window.Ediciones24?.has(settings.skinId)?' ed24':''}" style="--glow:${tint}">
 <header class="between"><button class="brand" data-a="look" aria-label="Personalizar Ondia" aria-haspopup="dialog">${I('wave')}ondia<span class="brandCaret">${I('down')}</span></button><span class="sessionMood" hidden></span>
 <div class="flex"><span id="tripWork">${journey.radioStatus()}</span>${audioRoute.trigger()}${button('timer','moon','Temporizador',deadline>Date.now()||state.stopAfter?'active':'') }${button('queue','queue','Cola de reproducción')}</div></header>
 <div class="hero">${window.Ediciones24?.art(t,settings.skinId) ?? Air.art(t,settings.skinId)}</div>
 ${settings.skinId==='classic'?'':Air.entry(t,settings.skinId)}
 <div class="info"><div class="between"><div class="grow"><h1 class="ellipsis marquee"><span>${esc(t.title)}</span></h1><div class="artist ellipsis marquee"><span>${esc(t.artist)}${settings.skinId==='classic'&&t.album&&t.album!==t.artist?'<span class="albumCredit"> · '+esc(t.album)+'</span>':''}</span></div></div>
 ${button('fav','heart',fav(t.id)?'Quitar de favoritas':'Añadir a favoritas',fav(t.id)?'active':'',`data-id="${t.id}"`,fav(t.id))}
 ${button('menu','more','Opciones de canción','',`data-id="${t.id}"`)}</div>
 ${Dial.scrub()}</div>
 <div class="between controls" role="group" aria-label="Reproducción">${button('shuffle','shuffle','Orden aleatorio',queue.shuffle?'active':'',journey.active()?'disabled':'')}
 ${button('prev','prev','Anterior','skip') }${button('toggle',playIcon(),state.playing?'Pausar':'Reproducir','play') }${button('next','next',skipLabel(),'skip')}
 ${button('repeat',queue.repeat===2?'one':'repeat','Repetición',queue.repeat?'active':'',journey.active()?'disabled':'')}</div>
 <div class="quickDock">
 <button class="lyricsEntry" data-a="lyrics" aria-label="Letra de la canción">${I('lyrics')}Letra</button>
 <button id="mixDeck" class="${settings.beatMix&&!audioRoute.direct()?'on':''} ${state.mixing?'inMix':''}" data-a="beatPanel" aria-label="Mezcla al ritmo">${I('blend')}<span>${deckCaption()}</span></button>
 <button data-a="playSettings" aria-label="Sonido y controles">${I('sliders')}Sonido</button></div>
 ${settings.skinId==='classic'?Air.entry(t,settings.skinId):''}
 ${strip}
 </div>`;
}
function progress(pos){
 if(settings.skinId==='ipod')ClassicWheel.sync(pos);
 if(settings.skinId==='winamp')Amp.sync(pos);
 const duration=state.duration>0?state.duration:state.djTrack?0:Math.max(0,lookup.get(state.id)?.duration||0);
 const point=duration>0?Math.min(duration,Math.max(0,pos||0)):0;
 Scenes.time(point,duration);
 if(settings.skinId==='cinta')Air.time(pos);
 const p=(duration>0?100*point/duration:0)+'%',seek=$('#seek');
 if(seek){
   if(+seek.max!==(duration||1)){
     seek.max=duration||1;
     $('#seekEnd').textContent=duration?fmt(duration):'–:––';
   }
   seek.disabled=!duration;
   seek.style.setProperty('--percent',p);seek.value=point;Dial.paint(point,duration,dragging);
 }
 if($('#miniprogress'))$('#miniprogress').style.width=p;
 if(sheet==='pill' && $('#panelElapsed')){
  $('#panelElapsed').textContent=panelTime(pos);
  $('#panelFill').style.width=p;
 }
}
function row(t,i=-1,playing=state.index){
 let inqueue=i>=0,current=inqueue?i===playing:state.id===t.id;
 return `<div class="track ${current?'current':''}"><button class="row grow" data-a="${inqueue?'jump':'select'}" data-id="${esc(t.id)}" data-i="${i}">${cover(t)}${details(t)}</button>
 ${inqueue?`${i>0?button('move','up','Subir '+t.title,'','data-i="'+i+'" data-to="'+(i-1)+'"'):''}${i<queue.ids.length-1?button('move','down','Bajar '+t.title,'','data-i="'+i+'" data-to="'+(i+1)+'"'):''}${current?'<span class="tint">'+I('wave')+'</span>':button('remove','x','Quitar '+t.title+' de la cola','grey','data-i="'+i+'"')}`:
 `${fav(t.id)?'<span class="tint">'+I('heart',true)+'</span>':`<span class="muted">${fmt(t.duration)}</span>`}${button('menu','more','Opciones de canción','','data-id="'+t.id+'"')}`}</div>`;
}
let groupKey='';
function library(){
 if(journey.active())return journey.libraryView();
 const custom=tracks.some(t=>t.src!=='demo');
 const sections=[['own','Canciones'],['fav','Favoritas'],['albums','Álbumes'],['artists','Artistas'],['lists','Listas'],['tags','Etiquetas']];
 if(tracks.some(t=>t.src==='subsonic'))sections.push(['subsonic','Subsonic']);
 if(custom)sections.push(['local','Móvil'],['remote','Servidor de Ondia'],['demo','Muestras']);
 return `<div class="page collection">
 <div class="between catalogHead"><h1>Biblioteca</h1><div class="flex">${button('c24Stats','stats','Estadísticas')}${button('import','plus','Añadir música','pale')}</div></div>
 <div class="libraryLinks"><button class="tripEntry" data-a="trips">${I('tape')}<span class="grow"><b>Sin conexión</b><small class="tripSummary ellipsis">${esc(journey.summary())}</small></span></button>
 <button data-a="sources" class="sourceLink">${I('folder')}Fuentes</button></div>
 <div class="search">${I('search')}<input type="search" id="search" placeholder="Canción, artista o álbum" aria-label="Buscar canciones, artistas, estilos o álbumes" value="${esc(query)}"></div>
 <div class="filters" role="group" aria-label="Mostrar">${sections.map(([k,v])=>`<button data-a="filter" data-value="${k}" aria-pressed="${filter===k}" class="${filter===k?'selected':''}">${v}</button>`).join('')}</div>
 <div id="results"></div></div>`;
}
function catalogDuration(items){
 const total=items.reduce((n,t)=>n+Math.max(0,Number(t.duration)||0),0);
 if(!total)return '';
 const minutes=Math.floor(total/60000);
 if(minutes<60)return fmt(total);
 return Math.floor(minutes/60)+' h'+(minutes%60?' '+minutes%60+' min':'');
}
const fold=s=>String(s).normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();
function results(){
 if(journey.active())return journey.sessionResults();
 if(!$('#results'))return;
 let list=shelves.lists[listIndex],title='Canciones',items=[],header='';
 if(filter==='tags'){
   if(!groupKey){shown=[];$('#results').innerHTML=Collection24.tags();return}
   title=groupKey;items=tracks.filter(t=>Collection24.matches(t.id,groupKey));header=flat('allgroups','back','Etiquetas','tiny');
 }
 const group=filter==='albums'||filter==='artists';
 if(group){
   const personal=tracks.filter(t=>t.src!=='demo');
   const groups=new Map();
   for(let t of personal.length?personal:tracks){
     let name=filter==='artists'?t.artist:(t.album||'Sin álbum');
     if(!groups.has(name))groups.set(name,[]);
     groups.get(name).push(t);
   }
   if(!groupKey || !groups.has(groupKey)){
     groupKey='';
     const term=fold(query.trim());
     const groupList=Array.from(groups.entries()).filter(([k,ts])=>!term||fold(k+' '+ts[0].artist).includes(term)).sort(([a],[b])=>a.localeCompare(b,'es'));
     $('#results').innerHTML='<div class="catalogGroups">'+groupList.slice(0,limit).map(([k,ts])=>'<div class="track"><button class="row grow" data-a="group" data-value="'+esc(k)+'">'+cover(ts[0])+'<span class="grow"><b class="ellipsis">'+esc(k||'Sin identificar')+'</b><small class="ellipsis">'+(filter==='albums'&&ts[0].artist?esc(ts[0].artist)+' · ':'')+ts.length+(ts.length===1?' canción':' canciones')+'</small></span>'+I('right')+'</button></div>').join('')+'</div>'+(groupList.length>limit?flat('more','down','Ver más'):'')+(!groupList.length?'<p>Sin coincidencias.</p>':'');
     return;
   }
   title=groupKey;items=groups.get(groupKey);header=flat('allgroups','back',filter==='artists'?'Artistas':'Álbumes','tiny');
 }
 if(filter==='lists' && !list){
  $('#results').innerHTML=flat('c24Ask','mic','Pedir una lista al DJ','primary')+flat('create','plus','Nueva lista')+shelves.lists.map((l,i)=>({l,i})).filter(({l})=>fold(l.name).includes(fold(query))).map(({l,i})=>`<div class="track"><button data-a="list" data-i="${i}" class="row grow"><span class="chip-icon">${I('music')}</span><span class="grow"><b class="ellipsis">${esc(l.name)}</b><small>${l.ids.filter(id=>lookup.has(id)).length} canciones</small></span>${I('right')}</button></div>`).join('');return;
 }
 if(filter==='lists'){items=list.ids.map(id=>lookup.get(id)).filter(Boolean);title=list.name;header=`<div class="between">${flat('lists','back','Mis listas','tiny') }${flat('deleteList','x','Borrar lista','tiny')}</div>`;}
 else if(filter==='fav'){items=shelves.fav.map(id=>lookup.get(id)).filter(Boolean);title='Favoritas';}
 else if(group||filter==='tags'){}
 else if(filter==='own'){items=tracks.filter(t=>t.src!=='demo');if(!items.length){items=tracks;title='De muestra';}}
 else{items=tracks.filter(t=>t.src===filter);title={local:'En el móvil',subsonic:'Subsonic',remote:'Servidor de Ondia',demo:'De muestra'}[filter];}
 const searchTerm=fold(query.trim());
 shown=searchTerm?items.filter(t=>fold(t.title+' '+t.artist+' '+t.album+' '+styleOf(t)+' '+(shelves.tags?.[t.id]||[]).join(' ')).includes(searchTerm)):items;
 const span=catalogDuration(shown);
 const label=query?'Resultados':title==='De muestra'?'Muestras':title;
 const tally=shown.length.toLocaleString('es-ES')+(title==='De muestra'&&!query?(shown.length===1?' muestra':' muestras'):(shown.length===1?' tema':' temas'));
 const tools=(shown.length>=2?flat('subset','wave','Tandas del DJ','catalogTool'):'')+
   (shown.length?flat('mix','shuffle','Aleatorio','catalogTool'):'');
 $('#results').innerHTML=header+`<div class="catalogActions"><div class="catalogCount" role="status">
 ${group||filter==='lists'||filter==='tags'?'<h2 class="ellipsis">'+esc(label)+'</h2>':''}
 <span>${tally}</span>${span?'<span class="catalogSpan">· '+span+'</span>':''}</div>${tools?'<div class="catalogTools">'+tools+'</div>':''}</div>`+
 (shown.length?`<div class="catalogSongs">${shown.slice(0,limit).map(t=>row(t)).join('')}</div>`:'')+
 (shown.length>limit?flat('more','down','Ver más'):'')+
 (!shown.length?`<div class="empty"><p>${query?'Sin coincidencias.':filter==='fav'?'Toca el corazón de una canción para guardarla aquí.':filter==='lists'?'Abre el menú de una canción para añadirla a la lista.':'Aún no hay canciones de esta fuente.'}</p>${!query&&filter!=='lists'&&filter!=='fav'?flat('import','plus','Añadir música'):''}</div>`:'');
}

function range(key,label,min,max,unit=''){
 let n=settings[key];
 return `<div class="range"><div class="between"><span>${label}</span><b id="v-${key}">${key==='djGain'?gainText(n):n+unit}</b></div><input aria-label="${label}" data-key="${key}" type="range" min="${min}" max="${max}" value="${n}" style="--percent:${100*(n-min)/(max-min)}%"></div>`;
}
const segment=(key,choices)=>`<div class="segment">${choices.map(([id,text])=>`<button data-a="choice" data-key="${key}" data-value="${id}" aria-pressed="${settings[key]===id||key==='engine'&&id==='openai'&&settings.engine==='direct'}" class="${(settings[key]===id||key==='engine'&&id==='openai'&&settings.engine==='direct')?'selected':''}">${text}</button>`).join('')}</div>`;
function select(key,label,items,draft=null){
 return `<label for="cfg-${key}">${label}</label><select ${draft?'data-eleven':'data-key'}="${key}" id="cfg-${key}">${items.map(v=>`<option value="${esc(v.id)}" ${(draft||settings)[key]===v.id?'selected':''}>${esc(v.label)}</option>`).join('')}</select>`;
}
function voiceSelect(){
 if(aiVoices[settings.engine])return aiVoiceControls();
 if(settings.engine==='studio')return studioControls();
 if(settings.engine==='omni')return select('voice','Perfil de voz',omniVoices())+rowbtn('omniSetup','sliders','Referencia y modelo');
 if(settings.engine==='magnific')return magStudio();
 if(settings.engine==='eleven')return elevenControls();
 if(isPaid())return studioCloud();
 return select('voice','Voz',settings.engine==='kokoro'?hdVoices:settings.engine==='piper'?[{id:'1',label:'Español · Voz femenina'},{id:'0',label:'Español · Voz masculina'}]:[{id:'',label:'Automática · Español'},...voices]);
}
function onAirControls(){
 const live=state.live||state.holding;
 const pending=state.preview||state.studio==='manual';
 const label=live?'Parar voz':pending?'Cancelar':'Habla ahora';
 const action=live||pending?'silence':'request';
 return `<button class="cueDJ" data-a="${action}" ${action==='request'&&(!settings.enabled||!state.playing)?'disabled':''}>${I(live||pending?'stop':'mic')}${label}</button>`;
}
function djPage(){
 if(journey.active())return journey.sessionDJ();
 let cloud=isPaid(),mode=settings.mode,studio=settings.engine==='studio',localAI=settings.engine==='omni';
 return `<div class="page djPage boothPage" data-panel="${part}">
 <div class="deskTitle"><h1>Mi DJ</h1><button class="powerDJ" data-a="enable" role="switch" aria-label="Activar DJ en el reproductor de Ondia" aria-checked="${settings.enabled}">
 <span>En Ondia</span><span class="toggle ${settings.enabled?'on':''}" aria-hidden="true"></span></button></div>
 <div class="djCaption"><button class="stationSign" data-a="stationEdit">${esc(settings.station||'Ondia')}${I('pen')}</button>
 <span>${esc((engines[settings.engine]||'Voz')+' · '+personas[settings.persona][0])}</span></div>
 ${universal.entry()}
 <button class="onLive24" data-a="c24Ask">${I('list')} Pedir una lista al DJ${I('right')}</button>
 <button class="onLive24" data-a="accounts">${I('key')} Cuentas y consumo${I('right')}</button>
 <div class="djTabs" role="group" aria-label="Secciones de Mi DJ">
 ${[['show','radio','Emisión'],['voice','mic','Voz'],['script','pen','Guion']].map(([key,icon,label])=>`<button data-a="djPart" data-value="${key}" aria-pressed="${part===key}">${I(icon)}${label}</button>`).join('')}</div>
 ${part==='voice'?` <div class="block providersDesk"><h3>Proveedor de voz</h3>
 ${segment('engine',[['android','Android'],['piper','Piper'],['kokoro','Kokoro']])}
 <div class="cloudModes">${[['studio','Estudio de voces',linkedStudio.saved?studioName():'Mac o VoiceStudio'],['omni','OmniVoice',omni.installed?'En el móvil':'Local · 1,4 GB'],['openai','OpenAI','Voz Realtime · API'],['gemini','Gemini','30 voces · API'],['grok','Grok','28 voces · API'],['magnific','Magnific','Voces de ElevenLabs'],['eleven','ElevenLabs','Cuenta propia']].map(([id,title,sub])=>`<button data-a="choice" data-key="engine" data-value="${id}" aria-pressed="${settings.engine===id||id==='openai'&&settings.engine==='direct'}"><b>${title}</b><small>${sub}</small></button>`).join('')}</div>
 <div id="voicebox">${voiceSelect()}</div>
 ${select('style','Tono de voz',['Cercano','Nocturno','Enérgico','Minimalista'].map(id=>({id,label:id})))}
 ${(localAI||settings.engine==='piper'||settings.engine==='kokoro')?range('neuralSpeed','Velocidad de voz',80,120,' %'):''}
 <p id="voicehint">${studio?'La primera prueba puede tardar hasta tres minutos si el motor aún está cargando.':localAI?'El modelo funciona en este móvil. La prueba puede tardar hasta tres minutos. Las voces sin referencia pueden variar de una toma a otra.':(settings.engine==='piper'||settings.engine==='kokoro')?'Voz sintética descargada. Las intervenciones se generan en este móvil.':settings.engine==='eleven'?'«Probar voz» usa un texto de muestra. Para oír el guion, activa el DJ y pulsa «Habla ahora» mientras suena una canción. Ambas opciones consumen créditos.':cloud?'Voz generada por IA. La prueba y las locuciones consumen saldo de la API. También pueden tener coste las entradas preparadas que te saltes.':voices.length?'Usa las voces en español instaladas en el móvil. Funciona sin conexión.':'Si no oyes la prueba, instala una voz en español en los ajustes de síntesis de voz de Android.'}</p>
 ${!cloud&&!studio?flat('packSettings',omni.installed||pack.installed||pack.hdInstalled?'check':'download','Modelos sin conexión'):''}
 ${settings.engine==='android'&&voices.length===0?flat('tts','source','Ajustes de voz del móvil'):''}
 <div class="row actionrow" id="voiceActions">${voiceActions()}</div>
 ${studio?rowbtn('studio','server','Gestionar conexión'):''}
 ${['direct','magnific','eleven'].includes(settings.engine)?rowbtn('keys','key','Gestionar claves de API'):''}
 </div>
`:part==='script'?` <div class="block">${writerControls()}${varietyControls()}</div><section class="block profile"><h3>Personalidad del DJ</h3>
 <div class="personaGrid">${Object.keys(personas).map(k=>`<button data-a="choice" data-key="persona" data-value="${k}" aria-pressed="${settings.persona===k}" class="${settings.persona===k?'chosen':''}"><span></span>${personas[k][0]}</button>`).join('')}</div>
 <p>${personas[settings.persona][1]}</p>
 <button class="soulEdit" data-a="soul">${I('pen')}<span class="grow"><b>${settings.soul?'Editar mis pautas':'Escribir mis pautas'}</b><small class="ellipsis">${esc(settings.soul||'Tono, temas y humor')}</small></span>${I('right')}</button>
 <div class="divider"></div>
 <h3>Duración del guion</h3>
 ${segment('length',[['short','Breve'],['auto','Natural'],['long','Con calma']])}
 <p>${lengths[settings.length]||lengths.auto}</p></section>
 <div class="block"><h3>Qué te cuenta</h3>
 ${select('bias','En las intervenciones normales',[{id:'mix',label:'Sorpréndeme'},{id:'stories',label:'Más anécdotas'},{id:'fun',label:'Más humor'},{id:'music',label:'Más sobre las canciones'}])}
 <p>Alterna historias, bromas y guiños a lo que ha sonado. Incluye curiosidades de 32 artistas sin conexión.</p>
 ${['server','openai'].includes(currentWriter())?`<div class="divider"></div><div class="between"><b>Buscar historias en la web</b><button class="toggle ${settings.research?'on':''}" data-a="research" role="switch" aria-label="Buscar historias en la web" aria-checked="${settings.research}"></button></div><p>Si falta una historia, el DJ puede consultar el artista, la canción y el álbum con OpenAI. Cada búsqueda puede tener un coste adicional en la API.</p>`:''}
 </div>
 <section class="block" id="transcript" ${state.speech?'':'hidden'}>${transcript()}</section>
`:`
 <div class="cueDesk" ${universal.active()?'hidden':''}><span id="cueActions">${onAirControls()}</span><p id="studioInfo" role="status">${studioInfo()}</p></div>
 <div class="block frequency"><h3>Cuándo interviene</h3>
 ${hasBlocks()?'<p>El DJ presenta las tandas cuando tiene la voz lista. Para recuperar la frecuencia de abajo, sal de las tandas.</p>'+flat('unblock','x','Salir de las tandas'):''}
 ${segment('mode',[['smart','Automático'],['fixed','Fijo'],['random','Aleatorio']])}
 ${mode==='smart'?'<p>El DJ elige las pausas según los cambios de artista y el tiempo desde la última intervención.</p>':mode==='fixed'?range('interval','Cada cuántas canciones',1,12):range('min','Mínimo de canciones',1,12)+range('max','Máximo de canciones',1,12)}
 </div>
 <section class="block radioMix"><h3>Voz sobre la música</h3>
 ${range('djGain','Volumen del DJ',-12,12,' dB')}
 ${prefSwitch('talkIntro','Hablar sobre la intro')}
 <p>El DJ baja la música e intenta terminar antes de que empiece a cantar el artista.</p>
 <div class="mixNote" id="mixStatus">${esc(mixText())}</div></section>
 ${tandemCard()}
 <div class="prefList">
 ${cardRow('beatPanel','blend','Mezcla al ritmo',beatCaption())}
 ${journey.entry()}${cardRow('stationEdit','radio','Personalizar emisora','Nombre, dedicatorias y fondo instrumental')}</div>
`}
 </div>`;
}
function subsonicCard(){
 const {host,port,connected,running,saving,count,message,error}=subsonic;
 const place=host?`<span class="ellipsis">${esc(host)}</span><span> · Puerto ${esc(port)}</span>`:'Nextcloud Music y otros servidores';
 const total=Number(count).toLocaleString('es-ES')+(count===1?' canción':' canciones');
 const heading=connected&&!running?button('subSetup','settings','Configurar Subsonic','pale'):'';
 const note=running?(message||'Sincronizando la biblioteca…'):message||(!connected?'Introduce la URL de tu servidor Subsonic. Puedes indicar el puerto por separado.':'');
 const controls=saving?'':running?flat('subCancel','x','Cancelar'):!connected?flat('subSetup','key','Conectar Subsonic','primary'):
  !count?flat('subRefresh','refresh','Actualizar','primary'):
  `<div class="subActions">${flat('filter','library','Ver canciones','primary','data-value="subsonic"')}${flat('subRefresh','refresh','Actualizar')}</div>`;
 return `<div class="row"><span class="sourceicon">${I(running?'spin':'subsonic')}</span>
  <div class="grow"><h3>Subsonic</h3><small class="subPlace">${place}</small></div>${heading}</div>
  ${note?`<p class="${error?'subError':''}" role="status">${esc(note)}</p>`:''}
  ${controls}
  ${connected&&!running?`<div class="between subFoot"><small>${total}</small><button data-a="subUnlink">Desconectar</button></div>`:''}`;
}
// Actualizar solo este bloque para mantener el reproductor y los campos de la otra fuente.
function setSubsonic(data){
 const prev=subsonic;
 subsonic=data;
 $('#nav').classList.toggle('subSyncing',!!data.running);
 const card=$('#subsonic');
 if(!card)return;
 if(data.running&&prev.running&&prev.saving===data.saving&&prev.host===data.host&&prev.port===data.port&&$('#subsonic p')){
  $('#subsonic p').textContent=data.message||'Sincronizando la biblioteca…';
 }else card.innerHTML=subsonicCard();
}
function sources(){
 if(journey.active())return journey.device();
 let count=src=>tracks.filter(t=>t.src===src).length;
 return `<div class="page"><button data-a="sourceBack" class="tripBack">${I('left')}${sourceOrigin==='library'?'Biblioteca':sourceOrigin==='settings'?'Ajustes':'Mi DJ'}</button><h1>Fuentes de música</h1><div class="subtitle">Añade archivos o conecta un servidor.</div>
 <section class="block" id="subsonic" aria-label="Subsonic">${subsonicCard()}</section>
 <section class="block"><div class="row"><span class="sourceicon">${I('folder')}</span><div><h3>En este móvil</h3><small>${count('local')} ${count('local')===1?'canción':'canciones'}</small></div></div>
 <p>Busca la música que Android reconoce en el teléfono o elige tú las carpetas. Los archivos se quedan donde están.</p>
 ${flat('device','search','Buscar música en el móvil','primary')}
 ${flat('folder','folder','Añadir carpeta') }${flat('files','music','Elegir archivos')}</section>
 <section class="block"><div class="row"><span class="sourceicon">${I('server')}</span><div class="grow"><h3>Servidor de Ondia</h3><small>${url?count('remote')+(count('remote')===1?' canción · ':' canciones · ')+(ai?'OpenAI configurado':'Sin OpenAI'):'Streaming y voces de OpenAI'}</small></div></div>
 ${url?`<p>${esc(url)}</p>${flat('refresh','refresh','Actualizar biblioteca','primary') }${flat('disconnect','x','Desenlazar equipo')}`:
 `<p>Abre el servidor en el ordenador y escanea su QR con la cámara del móvil. También puedes enlazarlo a mano.</p>
 <label for="url">Dirección del servidor</label><input id="url" type="url" inputmode="url" autocapitalize="off" autocomplete="off" placeholder="http://192.168.1.25:8787">
 <label for="token">Código de enlace</label><input id="token" type="password" autocomplete="off" placeholder="Token del servidor">
 <p>Usa HTTP solo en tu red de confianza. La conexión va sin cifrar. La clave de OpenAI se introduce en el ordenador.</p>
 ${flat('pair','server','Enlazar equipo','primary')}`}
 </section>
 <section class="block"><h3>Cómo empezar</h3>${rowbtn('guide','radio','Preparar la emisora') }${rowbtn('demo','music','Escuchar las tres muestras') }${rowbtn('timer','moon','Temporizador')}</section>
 <div class="empty"><small>Ondia · Versión 2.4.10</small></div></div>`;
}
function render(reset=false){
 if(!started||(!track()&&!(state.station&&page==='radio')&&page!=='fm'))return;
 // Al retirar el control de la pantalla el navegador puede omitir «change».
 dragging=false;
 const focusFind=document.activeElement?.id==='prefFind'&&!reset&&!sheet;
 const focusCategory=!reset&&!sheet&&document.activeElement?.matches('.prefCategory')&&document.activeElement.id;
 const cursor=focusFind?document.activeElement.selectionStart:0;
 let y=reset?0:$('#main').scrollTop,x=($('.filters')||{}).scrollLeft||0;
 const ampPage=!state.station&&page==='radio'&&settings.skinId==='winamp';
 if(!ampPage)Amp.leave();
 if(!ampPage||!$('#main>.amp'))$('#main').innerHTML=page==='trips'?journey.dashboard():page==='radio'?radio():page==='library'?library():page==='fm'?Listening24.fmPage():page==='mic'?djPage():page==='settings'?preferences():sources();
 if(page==='settings'){
   filterPrefs();
   if(focusCategory)document.getElementById(focusCategory)?.focus({preventScroll:true});
   if(focusFind){$('#prefFind').focus({preventScroll:true});$('#prefFind').setSelectionRange(cursor,cursor);}
 }
 if(page==='radio')refreshQueue=false;
 if(page==='fm')Listening24.mountFM();
 if(page==='library')results();
 if(page==='library'&&!journey.active()){
   const filters=$('.filters'),selected=$('.filters .selected');
   filters.scrollLeft=x;
   if(selected){
     const box=filters.getBoundingClientRect(),r=selected.getBoundingClientRect();
     if(r.right>box.right||r.left<box.left)filters.scrollLeft+=r.left-(box.left+(box.width-r.width)/2);
   }
 }
 nav();mini();progress(state.position);$('#main').scrollTop=y;
 if(page==='radio'){updateBeat();requestAnimationFrame(fitTitle);}
}
let collectionView=null,playerOrigin=null;
function playerReturnPage(){
 return playerOrigin?.journey===journey.active()?playerOrigin.id:'library';
}
function minimizePlayer(){
 if(page!=='radio')return;
 const id=playerReturnPage(),origin=playerOrigin;
 changePage(id,true);
 // La Biblioteca ya restaura la colección, la búsqueda y ambos ejes.
 if(origin?.id===id&&origin.journey===journey.active()&&(id!=='library'||origin.journey))$('#main').scrollTop=origin.y;
}
function changePage(id,returning=false){
 if(id==='radio'&&page!==id)playerOrigin={id:page,y:$('#main').scrollTop,journey:journey.active()};
 if(page==='library'&&id!==page&&!journey.active()){
  collectionView={filter,groupKey,listIndex,query,y:$('#main').scrollTop,x:$('.filters')?.scrollLeft||0};
 }
 const goBackToList=id==='library'&&page!=='library'&&!journey.active()&&collectionView&&
      collectionView.filter===filter&&collectionView.groupKey===groupKey&&collectionView.listIndex===listIndex&&collectionView.query===query;
 if(id==='source'&&page!==id&&!returning){
  sourceOrigin=['library','settings','mic'].includes(page)?page:'library';sourceScroll=$('#main').scrollTop;
 }
 if(id==='settings'&&!returning){
  openPrefs.clear();
  if(page!=='source'&&page!=='trips')prefQuery='';
 }
 hide();page=id;render(true);
 if(goBackToList&&$('.filters')){
  $('.filters').scrollLeft=collectionView.x;
  $('#main').scrollTop=collectionView.y;
 }
}
function backToSourceOrigin(){
 changePage(sourceOrigin);$('#main').scrollTop=sourceScroll;
}
function hide(){if(sheet==='queue')endQueueMove();Collection24.close(sheet);if(sheet==='universal')universal.close();if(sheet==='audioRoute')audioRoute.close();if(sheet==='tripReview')journey.closeReview();elevenDraft=null;elevenQuery='';elevenLimit=50;if(sheet==='omni')send('cancelLara');sheet='';$('#overlay').hidden=true;delete $('#sheet').dataset.dialog;$('#sheet').innerHTML=''}
function modal(id,title,html,keep=false){
 if(sheet==='queue'&&id!==sheet)endQueueMove();
 if(sheet!==id)Collection24.close(sheet);
 if(sheet==='universal'&&id!==sheet)universal.close();
 if(sheet==='audioRoute'&&id!==sheet)audioRoute.close();
 if(sheet==='tripReview'&&id!=='tripReview')journey.closeReview();
 if(sheet==='omni'&&id!=='omni')send('cancelLara');
 let el=$('#sheet'),prev=keep?el.scrollTop:0;
 sheet=id;el.dataset.dialog=id;el.setAttribute('aria-label',title);$('#overlay').hidden=false;
 const markup=`<div class="between sheethead"><h2 class="ellipsis">${esc(title)}</h2>${button('close','x','Cerrar','pale small')}</div>`+html;
 const status=id==='queue'&&el.querySelector('#queueStatus');
 if(status){
   // Mantener la región viva ya registrada por TalkBack al renovar la lista.
   while(status.previousSibling)status.previousSibling.remove();
   el.insertAdjacentHTML('afterbegin',markup);
 }else el.innerHTML=markup+(id==='queue'?'<span id="queueStatus" role="status" aria-atomic="true"></span>':'');
 el.scrollTop=prev;
}
let pendingMove=null;
function endQueueMove(){
 pendingMove=null;
 window.QueueMotion?.stop();
}
const queueRow=i=>$('#sheet .lineup [data-a=jump][data-i="'+i+'"]')?.closest('.track')||null;
function moveQueue(index,to,id,drag=false){
 if(sheet!=='queue'||journey.active()||queue.ids[index]!==id||!queue.ids[to]||index===to)return;
 if(pendingMove&&pendingMove.until>performance.now())return;
 const snapshot=drag?null:window.QueueMotion?.capture($('#sheet'),index,to,queueRow);
 const current=Number($('#sheet .lineup').dataset.playing);
 const crossed=current>=Math.min(index,to)&&current<=Math.max(index,to);
 const playing=current===index?to:crossed?current-Math.sign(to-index):current;
 pendingMove={index,to,id,drag,snapshot,playing,ids:queue.ids,until:performance.now()+2000};
 send('move',{index,to,id});
}
// El motor responde con la cola definitiva. Comparar por posición, pues una
// pista puede aparecer más de una vez y el DJ puede reprogramar las siguientes.
function confirmedMove(){
 const m=pendingMove;
 pendingMove=null;
 if(!m||journey.active()||m.until<performance.now()||m.ids.length!==queue.ids.length||
   queue.index!==m.playing||queue.ids[m.to]!==m.id||queue.ids[m.playing]!==state.id)return;
 const step=Math.sign(m.to-m.index);
 for(let i=m.index;i!==m.to;i+=step)if(queue.ids[i]!==m.ids[i+step])return;
 return m;
}
function showQueue(keep=false,playing=state.index,move=null){
 const panel=$('#sheet'),focus=document.activeElement,control=focus?.closest('#sheet .lineup button');
 const closing=focus?.matches('#sheet [data-a=close]');
 const slot=control?.closest('.track').querySelector('[data-a=jump]');
 const from=Number(slot?.dataset.i);
 const follow=move&&(from===move.index||(!move.drag&&(!focus||focus===document.body)));
 if(move){
   // La flecha puede mover una fila fuera del tramo de la cola cargado.
   if(move.to<qstart){qlimit+=qstart-move.to;qstart=move.to}
   qlimit=Math.max(qlimit,move.to-qstart+1);
 }
 if(qstart>=queue.ids.length)qstart=Math.max(0,playing-1);
 const count=queue.ids.length,end=Math.min(count,qstart+qlimit);
 const fixed=journey.active(),pos=playing>=0&&playing<count?playing:queue.index;
 const header=count&&pos>=0&&pos<count?`<div class="queueSummary"><strong>Pista ${pos+1} de ${count}</strong><span>${['Parar al final','Repetir cola','Repetir canción'][queue.repeat]||''}</span></div>`:'';
 modal('queue','Cola',header+
 (queue.shuffle&&settings.djShuffle&&queue.sessionMood?Scenes.journeyMap(queue.index,count,i=>'data-a="jump" data-i="'+i+'" data-id="'+esc(queue.ids[i])+'"'):'')+
 (fixed?'<p>El orden se conserva para que coincidan las intervenciones del DJ.</p>':hasBlocks()?'<p>Al editar la cola se desactivan las tandas.</p>':'')+
 (qstart?flat('qprev','up','Ver anteriores'):'')+
 '<div class="lineup" data-playing="'+pos+'">'+queue.ids.slice(qstart,end).map((id,i)=>{
   const t=lookup.get(id),index=i+qstart;
   return !t?'':fixed?journey.sessionRow(t,index,pos):blockTitle(index)+row(t,index,pos);
 }).join('')+'</div>'+
 (end<count?flat('qnext','down','Ver más'):'')+
 (!fixed&&count>1?'<p class="queueHelp">Arrastra la carátula para mover una canción.</p>':''),keep);
 for(const b of $$('#sheet .lineup [data-a=jump]')){
   const i=Number(b.dataset.i),t=lookup.get(queue.ids[i]);
   b.dataset.slot=String(i+1).padStart(2,'0');
   if(t.duration>0)b.querySelector('small').dataset.duration=b.dataset.duration=fmt(t.duration);
   if(i===pos)b.setAttribute('aria-current','true');
   b.setAttribute('aria-label',(i===pos?'Pista actual, ':'Reproducir pista ')+(i+1)+', '+t.title+' · '+t.artist);
 }
 const index=follow?move.to:from;
 if(closing)panel.querySelector('[data-a=close]').focus({preventScroll:true});
 else if(follow||control){
   const target=queueRow(index);
   const delta=follow?move.to-move.index:Number(control.dataset.to)-from;
   const same=target&&(follow||slot.dataset.id===queue.ids[index]||fixed);
   const action=follow?(move.drag?'jump':'move'):control.dataset.a;
   const selector=action==='move'?'[data-a=move][data-to="'+(index+delta)+'"]':'[data-a="'+action+'"]';
   const next=(same&&target.querySelector(selector))||target?.querySelector('[data-a=jump]')||panel.querySelector('[data-a=close]');
   next.focus({preventScroll:true});
   if(follow&&!move.drag&&target){
     const top=panel.querySelector('.sheethead').getBoundingClientRect().bottom+3;
     const bottom=panel.getBoundingClientRect().bottom-3;
     const rect=target.getBoundingClientRect();
     panel.scrollTop+=Math.min(0,rect.top-top)+Math.max(0,rect.bottom-bottom);
   }
 }
 if(move&&lookup.has(move.id)){
   $('#queueStatus').textContent=lookup.get(move.id).title+', posición '+(move.to+1)+' de '+count;
   if(follow&&move.snapshot)window.QueueMotion?.play(move.snapshot,panel,queueRow);
 }
}
function menu(id){
 focusId=id;let t=lookup.get(id);if(!t)return hide();
 if(journey.active())return modal('menu','Canción','<div class="row sheetCover">'+cover(t)+details(t)+'</div>'+
  rowbtn('c24Tag','tag','Etiquetas',`data-id="${esc(id)}"`)+rowbtn('fav','heart',fav(id)?'Quitar de favoritas':'Añadir a favoritas',`data-id="${esc(id)}"`)+
  rowbtn('lyrics','lyrics','Letra de la canción')+rowbtn('trips','tape','Ver sesión sin conexión'));
 modal('menu','Canción',`<div class="row sheetCover">${cover(t)}${details(t)}</div><p>${esc([t.album,styleOf(t),{remote:'Servidor de Ondia',subsonic:'Subsonic',demo:'Muestra',local:'Móvil'}[t.src],fmt(t.duration)].filter(Boolean).join(' · '))}</p>`+
 rowbtn('c24Tag','tag','Etiquetas',`data-id="${esc(id)}"`)+rowbtn('fav','heart',fav(id)?'Quitar de favoritas':'Añadir a favoritas',`data-id="${id}"`)+
 (id===state.id?rowbtn('lyrics','lyrics','Letra de la canción'):'')+
 rowbtn('measureTempo','wave','Medir BPM',`data-id="${esc(id)}"`)+
 rowbtn('soon','next','Reproducir a continuación')+rowbtn('end','queue','Añadir al final de la cola')+
 rowbtn('addList','list','Añadir a una lista')+rowbtn('editStyle','wave','Asignar estilo')+
 (page==='library'&&listIndex>=0?rowbtn('unlist','x','Quitar de esta lista'):'')+
 (t.src==='local'?rowbtn('forget','x','Quitar de la biblioteca','','danger'):''));
}
function listPicker(){
 modal('pickList','Añadir a una lista',flat('createWith','plus','Nueva lista')+shelves.lists.map((l,i)=>rowbtn('include',l.ids.includes(focusId)?'check':'list',l.name,`data-i="${i}"`)).join(''));
}
function saveShelves(deletedPlaylist=-1){send('shelves',{value:shelves,deletedPlaylist});render()}
function config(){send('config',{value:settings})}
function goBack(){
 if(window.LyricView && window.LyricView.back())return;
 if(diskUsage.back())return;
 if(sheet==='hd'||sheet==='pack')return packPanel();
 if(sheet)return hide();
 if(page==='trips')return journey.back();
 if(page==='settings'&&prefQuery){prefQuery='';render(true);return}
 if(page==='source')return backToSourceOrigin();
 if(page==='library'&&groupKey){loadFilter(filter);return}
 if(page==='library'&&listIndex>=0){listIndex=-1;results();return}
 if(page!=='radio')changePage('radio');else send('exit');
}
function timer(){
 let n=Math.max(0,Math.ceil((deadline-Date.now())/60000));
 const ending=state.station?'':rowbtn('stopAfter','music','Al terminar esta canción','data-i="1"')+
   (hasBlocks()?rowbtn('stopAfter','wave','Al terminar esta tanda','data-i="2"'):'');
 const text=n?'Se detendrá en unos '+n+' minutos.':state.station?'Elige cuándo se pausará la emisión.':
   state.stopAfter?'Pausa al finalizar '+(state.stopAfter===2?'la tanda.':'la canción.'):'Elige cuándo se detendrán la música y el DJ.';
 modal('timer','Temporizador','<p>'+text+'</p>'+ending+[15,30,45,60,90,0].map(v=>rowbtn('sleep',v?'clock':'x',v?v+' minutos':'Desactivar','data-i="'+v+'"')).join(''));
}
function choose(key,value){
 if(key==='engine'&&aiVoices[value]){
  if(!aiReady(value))return accountPanel(value,true);
  if(settings.engine===value)return;
  settings.engine=value;
  const last=settings[value+'Voice'];
  settings.voice=aiVoices[value].includes(last)?last:value==='gemini'?'Kore':'carina';
  config();render();return;
 }
 if(key==='engine'&&value==='eleven')return elevenCast();
 if(key==='engine'&&value==='studio'){
  if(!linkedStudio.saved)return studioPanel();
  if(settings.engine==='studio')return studioCast();
  settings.engine='studio';settings.voice='';config();render();return;
 }
 if(key==='engine'&&value==='omni'){
  if(!omni.supported||!omni.installed||settings.engine==='omni')return omniPanel();
  settings.engine='omni';settings.voice=omni.reference?'propia':'lara';config();render();return;
 }
 if(key==='engine'&&value==='kokoro'){
  if(!pack.hdInstalled||pack.removing)return modelPanel(true);
  if(settings.engine==='kokoro')return;
  settings.engine='kokoro';settings.voice='alex';config();render();return;
 }
 if(key==='engine'&&value==='piper'){
  if(!pack.installed||pack.removing)return modelPanel(false);
  if(settings.engine==='piper')return;
  settings.engine='piper';settings.voice='1';config();render();return;
 }
 if(key==='engine'&&(value==='openai'||value==='magnific')){
  if(value==='magnific'&&settings.engine===value)return magCast();
  return connectProvider(value);
 }
 if(settings[key]===value)return;
 settings[key]=value;if(key==='engine')settings.voice='';config();render();
}
function loadFilter(k){collectionView=null;groupKey='';filter=k;listIndex=-1;query='';limit=65;page='library';hide();render(true)}
function newList(withSong){
 modal(withSong?'createWith':'create','Nueva lista','<input maxlength="50" autocomplete="off" placeholder="Nombre de la lista" id="listname">'+flat('saveList','check','Crear lista','primary'));$('#listname').focus();
}
function studioInfo(){
 if(!settings.enabled)return 'Solo música. Tus ajustes se conservan.';
 if(!state.playing&&!state.live&&!state.holding)return 'Reproduce una canción para pedir una intervención.';
 const info={planning:'Preparando la próxima intervención mientras suena la música.',ready:'Locución lista para salir al aire.',manual:'Preparando la voz que has pedido…',air:'DJ al micrófono.'};
 return info[state.studio]||'Si la voz aún no está lista, la música sigue sin cortes.';
}
function askDJ(){
 if(state.live||state.holding)return send('silence');
 if(!settings.enabled)return toast('Activa el DJ en Mi DJ.');
 if(!state.playing)return toast('Pulsa reproducir para que el DJ presente el tema.');
 send('request');toast('Preparando la intervención…');
}

document.addEventListener('click',e=>{
 if(e.target===$('#overlay'))return hide();
 let btn=e.target.closest('button[data-a]');if(!btn)return;
 let {a,id,page:nextPage,key,value,i,to}=btn.dataset,n=Number(i);
 if(a.startsWith('c24'))return Collection24.action(a,btn);
 if(a.startsWith('trip'))return journey.action(a,id);
 if(journey.active()&&['shuffle','repeat','move','remove','soon','end','select','mix','request','preview','previewMag','openBlocks','subset','sourceLink','startBlocks','keys','research'].includes(a))return toast('Sal de la sesión para usar esta opción.');
 switch(a){
 case 'tab':changePage(nextPage);break;
 case 'universal':universal.open();break;
 case 'universalOp':universal.run(btn);break;
 case 'outputs':audioRoute.open();break;
 case 'routeScan':audioRoute.scan();break;
 case 'routeMode':audioRoute.mode(value);break;
 case 'routeConnect':audioRoute.connect(id);break;
 case 'routeRetry':btn.disabled=true;send('castRetry');break;
 case 'routeDisconnect':btn.disabled=true;send('castDisconnect');break;
 case 'audioOutput':case 'bluetoothOutput':hide();send(a);break;
 case 'sources':changePage('source');break;
 case 'sourceBack':backToSourceOrigin();break;
 case 'beatPanel':beatPanel();break;
 case 'measureTempo':TempoPanel.open(id);break;
 case 'tempoChoice':TempoPanel.choose(id,Number(value));break;
 case 'beatScale':if(!state.mixing&&settings.beatMix&&!btn.disabled)send('beatScale',{id,value:Number(value)});break;
 case 'prefGroup':{
   const open=!openPrefs.has(value);
   if(open)openPrefs.add(value);else openPrefs.delete(value);
   btn.setAttribute('aria-expanded',String(open));
   document.getElementById(btn.getAttribute('aria-controls')).hidden=!open;
   break;
 }
 case 'resetFind':prefQuery='';$('#prefFind').value='';filterPrefs();$('#prefFind').focus();break;
 case 'djPart':case 'toDJ':showDJ(value);break;
 case 'close':hide();break;
 case 'playSettings':playback();break;
 case 'analysis':analysis();break;
 case 'soul':soulEditor();break;
 case 'soulSample':case 'soulClear':{
  const field=$('#soulText');
  field.value=a==='soulClear'?'':soulSamples[n][1];
  refreshSoul();field.focus();field.setSelectionRange(field.value.length,field.value.length);break;
 }
 case 'soulSave':{
  const value=$('#soulText').value.trim();
  if(/\b(?:sk[-_]|mgf_|fp_|AIza)[\w-]{8,}|\bBearer\s+\S+|https?:\/\/|[^\s@]+@[^\s@]+\.[^\s@]+/i.test(value))
   return toast('Quita claves, enlaces y correos antes de guardar.');
  settings.soul=value;config();hide();render();break;
 }
 case 'lyrics':hide();if(window.LyricView)window.LyricView.open();else toast('No se pudo abrir la letra.');break;
 case 'connection':connectionPanel();break;
 case 'storage':diskUsage.open();break;
 case 'backup':{
  const away=journey.active();
  modal('backup','Copia de seguridad',
   '<p>Guarda tus claves de API, fuentes, favoritos, listas y ajustes de Ondia y del DJ en un archivo .ondia cifrado con tu contraseña. Al exportar puedes incluir el historial de escucha.</p>'+
   rowbtn('backupExport','upload','Exportar copia')+rowbtn('backupImport','download','Importar copia',away?'disabled aria-describedby="backupHint"':'')+
   '<p class="note" id="backupHint">'+(away?'Sal de la sesión sin conexión para importar una copia.':'Podrás revisar la copia antes de restaurarla.')+
   ' La música, las sesiones sin conexión y los modelos de voz se guardan aparte.</p>');
  break;
 }
 case 'backupExport':case 'backupImport':hide();send(a);break;
 case 'measureStorage':diskUsage.measure();break;
 case 'clearStreamsAsk':diskUsage.ask();break;
 case 'confirmStreams':diskUsage.finish(true);break;
 case 'cancelStreams':diskUsage.finish();break;
 case 'look':lookPanel();break;
 case 'customize':
   if(['theme','artShape','accent','skinId','platterSpeed'].includes(key)){
    if(key==='skinId'&&settings.skinId==='classic'&&settings.accent==='coral')settings.accent='auto';
    if(key==='skinId'&&value==='classic'&&settings.accent==='auto')settings.accent='coral';
    settings[key]=value;skin();
    send('appearance',{skinId:settings.skinId,platterSpeed:settings.platterSpeed,theme:settings.theme,accent:settings.accent,artShape:settings.artShape});
    render();lookPanel();
   }break;
 case 'studio':studioPanel();break;
 case 'studioSetup':if(!linkedStudio.busy)send(a);break;
 case 'studioUse':if(!linkedStudio.busy&&linkedStudio.saved){
   settings.engine='studio';settings.voice='';config();showDJ('voice');studioCast();
  }break;
 case 'studioRefresh':if(!linkedStudio.busy)send(a);break;
 case 'studioCast':studioCast();break;
 case 'studioPick':studioPick(studioProfiles()[n]);break;
 case 'studioManual':studioManual();break;
 case 'studioApply':{
  const v=$('#studioID').value.trim();
  if(!/^[\p{L}\p{M}0-9][\p{L}\p{M}0-9 ._:+'-]{0,127}$/u.test(v)||/^(sk[-_]|fp_|mgf_|bearer)/i.test(v))return toast('Revisa el ID o el nombre del perfil.');
  studioPick({id:v,name:v});break;
 }
 case 'studioWriter':studioWriter();break;
 case 'studioWriteOn':settings.studioWriter=true;config();hide();render();break;
 case 'studioRemove':
  modal('studioRemove','Olvidar acceso','<p>Se borrará la conexión de este móvil. Si la usas ahora, el DJ pasará a Android. Tus perfiles seguirán en el ordenador.</p>'+
   flat('studioForget','x','Olvidar acceso','primary')+flat('studio','left','Cancelar'));break;
 case 'studioForget':hide();send(a);break;
 case 'omniPanel':omniPanel();break;
 case 'omniSetup':send('cancelLara');send(a);break;
 case 'laraSample':if(state.lara)send('cancelLara');else send('sampleHD',{id:'lara'});break;
 case 'omniUse':if(omni.installed){
  if(settings.engine!=='omni'){settings.engine='omni';settings.voice=omni.reference?'propia':'lara';config()}
  showDJ('voice');$('#voicebox')?.scrollIntoView({block:'center'});
 }break;
 case 'voiceRoster':castPanel();break;
 case 'cast':if(settings.voice!==value){settings.voice=value;config();render();castPanel();}break;
 case 'packSettings':case 'packs':packPanel();break;
 case 'hdPanel':modelPanel(true);break;
 case 'sampleHD':send('sampleHD',{id:value});break;
 case 'litePanel':modelPanel(false);break;
 case 'chipSettings':pill();break;
 case 'showPanel':send('showPanel');break;
 case 'restorePlayer':if(chip.unified)send('restorePlayer');break;
 case 'toggleChip':if(chip.unified||chip.supported)send(chipEnabled()?'chipOff':'chipOn');break;
 case 'permissions':send('permissions',{type:value});break;
 case 'stationEdit':stationPanel();break;
 case 'endStation':hide();render();break;
 case 'switch':settings[key]=!settings[key];config();
   if(key==='universalCuesOnline'){universal.syncCue();break}
   if(key==='keepStreams'){diskUsage.measure();if(page==='settings')render();break}
   if(['beatMix','wideMix','djShuffle'].includes(key)){beatPanel();render();break}
   if(key==='talkIntro'||key==='studioDirect'){render();break}if(sheet==='analysis')analysis();else playback();if(page==='settings')render();break;
 case 'analyze':send('analyze',{force:true});break;
 case 'download':case 'downloadHD':case 'cancelPack':case 'importPack':case 'importHD':send(a);break;
 case 'deleteHDAsk':modal('delHD','Eliminar Kokoro','<p>Podrás volver a descargar el modelo. Si lo estás usando, el DJ pasará a la voz de Android.</p>'+flat('deleteHD','x','Eliminar Kokoro','primary'));break;
 case 'deleteHD':send(a);modelPanel(true);break;
 case 'useHD':settings.engine='kokoro';settings.voice=value;config();hide();render();send('preview');toast('Preparando la voz en el móvil…');break;
 case 'deletePackAsk':modal('delPack','Eliminar las voces','<p>Podrás descargarlas de nuevo. Si las estás usando, el DJ pasará a la voz de Android.</p>'+flat('deletePack','x','Eliminar voces','primary'));break;
 case 'deletePack':send(a);modelPanel(false);break;
 case 'usePack':settings.engine='piper';settings.voice=value;config();hide();render();send('preview');toast('Preparando la voz en el móvil…');break;
 case 'defaultSound':settings={...settings,...soundDefaults};config();send('repeatMode',{value:1});queue.repeat=1;playback();render();break;
 case 'stopAfter':send('timer',{after:n});hide();toast(n===2?'Pausa al terminar la tanda.':'Pausa al terminar la canción.');break;
 case 'sourceLink':send('sourceLink');break;
 case 'subset':case 'openBlocks':launchBlocks(a==='subset');break;
 case 'unblock':send('unblock');toast('Vuelve la frecuencia habitual del DJ.');break;
 case 'startBlocks':{
  const size=Number($('#blocksize').value),wanted=$('#opening').value;
  settings.enabled=true;settings.tanda=size;settings.grouping=$('#grouping').value;config();
  send('blocks',{ids:picked,size,wanted,mode:settings.grouping});hide();break;
 }
 case 'research':settings.research=!settings.research;config();render();break;
 case 'editStyle':styleEditor();break;
 case 'suggest':$('#styleName').value=value;break;
 case 'byArtist':case 'saveGenre':case 'resetGenre':{
   let genre=a==='resetGenre'?'':$('#styleName').value.trim();
   if(a!=='resetGenre'&&!genre)return toast('Selecciona un estilo o escribe el tuyo.');
   if(a==='byArtist'){
    modal('confirmArtist','Aplicar al artista','<p>Se asignará '+esc(genre)+' a todas las canciones de '+esc(lookup.get(focusId).artist)+' en esta biblioteca.</p><br>'+flat('allGenres','check','Aplicar a todas','primary','data-value="'+esc(genre)+'"'));break;
   }
   send('styles',{id:focusId,value:genre});hide();break;
 }
 case 'allGenres':send('styles',{id:focusId,value,artist:true});hide();break;
 case 'toggle':case 'prev':case 'next':case 'shuffle':case 'silence':send(a);break;
 case 'repeat':send(a);toast(['Repetición desactivada','Repetir cola','Repetir canción'][(queue.repeat+1)%3]);break;
 case 'queue':qstart=Math.max(0,state.index-1);qlimit=45;showQueue();break;
 case 'qprev':qstart=Math.max(0,qstart-35);qlimit+=35;showQueue();break;
 case 'qnext':qlimit+=50;showQueue(true);break;
 case 'move':moveQueue(n,Number(to),btn.closest('.track').querySelector('[data-a=jump]').dataset.id);break;
 case 'remove':send(a,{index:n,to:Number(to)});break;
 case 'jump':send(a,{index:n,id:id||''});hide();if(journey.active()&&page==='library')changePage('radio');break;
 case 'timer':timer();break;
 case 'sleep':send('timer',{minutes:n});hide();toast(n?'Pausa en '+n+' minutos':'Temporizador desactivado');break;
 case 'detail':if(!state.speech)return changePage('mic');
  quote();break;
 case 'select':case 'mix':
  if(shown.length){send('play',{ids:shown.map(t=>t.id),id:id||'',mix:a==='mix',playlist:query.trim()?'':filter==='lists'?'list-'+listIndex:filter==='fav'?'fav':''});changePage('radio')}break;
 case 'fav':
  if(fav(id))shelves.fav=shelves.fav.filter(x=>x!==id);else shelves.fav.unshift(id);
  hide();saveShelves();toast(fav(id)?'Guardada en favoritas':'Eliminada de favoritas');break;
 case 'menu':menu(id);break;
 case 'soon':case 'end':send('enqueue',{id:focusId,soon:a==='soon'});hide();break;
 case 'forget':modal('forget','Quitar canción','<p>El archivo original seguirá en el móvil.</p><br>'+flat('yesforget','check','Quitar de la biblioteca','primary'));break;
 case 'yesforget':send('forget',{id:focusId});hide();break;
 case 'filter':loadFilter(value);break;
 case 'group':groupKey=value;query='';limit=65;render(true);break;
 case 'allgroups':loadFilter(filter);break;
 case 'tts':send('tts');break;
 case 'more':limit+=85;results();break;
 case 'create':case 'createWith':newList(a==='createWith');break;
 case 'saveList':{
  let name=$('#listname').value.trim();if(!name)return toast('Escribe un nombre.');
  shelves.lists.push({name,ids:sheet==='createWith'?[focusId]:[]});hide();saveShelves();toast('Lista creada.');break;
 }
 case 'addList':listPicker();break;
 case 'include':if(!shelves.lists[n].ids.includes(focusId))shelves.lists[n].ids.push(focusId);hide();saveShelves();toast('Guardada en la lista.');break;
 case 'list':query='';listIndex=n;limit=65;render();break;
 case 'lists':loadFilter('lists');break;
 case 'deleteList':modal('delete','Borrar lista','<p>Se conservarán todas las canciones.</p><br>'+flat('confirmDelete','x','Borrar la lista','primary'));break;
 case 'confirmDelete':{const deleted=listIndex;shelves.lists.splice(deleted,1);listIndex=-1;hide();saveShelves(deleted);break;}
 case 'unlist':shelves.lists[listIndex].ids=shelves.lists[listIndex].ids.filter(x=>x!==focusId);hide();saveShelves();break;
 case 'enable':settings.enabled=!settings.enabled;config();render();break;
 case 'choice':choose(key,value);break;
 case 'agree':settings.engine='openai';settings.voice='marin';config();hide();render();break;
 case 'preview':send('preview');toast('Preparando la prueba de voz…');break;
 case 'request':askDJ();break;
 case 'import':modal('import','Añadir música',rowbtn('device','search','Buscar música en el móvil')+rowbtn('folder','folder','Añadir una carpeta')+rowbtn('files','music','Elegir archivos')+rowbtn('tab','server','Conectar un servidor','data-page="source"'));break;
 case 'about':send(a);break;
 case 'device':hide();send(a);break;
 case 'accounts':accountPanel('',true);break;
 case 'account':accountPanel(value);break;
 case 'aiAction':aiAction(id,value);break;
 case 'keys':keyPanel();break;
 case 'showSync':hide();if(window.LyricsSync)LyricsSync.open();break;
 case 'editSecret':case 'personal':
   if(keys.busy)return toast('Espera a que termine el guardado.');
   hide();send('personal',{provider:value,activate:a==='personal'});break;
 case 'useSaved':hide();send('useSaved',{provider:value});break;
 case 'removeSecret':modal('forgetKey','Borrar clave','<p>Se eliminará la clave de '+keyName(value)+' de este móvil. '+(settings.engine==='eleven'&&settings.elevenWriter===value?'Ondia escribirá el guion en el móvil.':value==='eleven'?'Se olvidará la voz elegida. Si está en uso, el DJ pasará a Android.':'Si es el motor de voz en uso, el DJ pasará a Android.')+'</p>'+flat('forgetKey','x','Borrar clave','primary','data-value="'+value+'"')+flat('keys','left','Cancelar'));break;
 case 'forgetKey':hide();send(a,{provider:value});break;
 case 'elevenSecret':
  if(!keys.busy)send('personal',{provider:value,activate:false});break;
 case 'elevenCast':elevenCast(!!elevenError&&sheet!=='elevenId');break;
 case 'elevenRetry':elevenCast(true);break;
 case 'elevenMore':elevenLimit+=50;$('#elevenResults').innerHTML=elevenList();break;
 case 'elevenPick':if(elevenRows[n])editEleven(elevenRows[n].id,elevenRows[n].name);break;
 case 'elevenEdit':editEleven();break;
 case 'elevenId':customVoice(true);break;
 case 'elevenApply':applyEleven();break;
 case 'magCast':magCast();break;
 case 'magPick':pickMag(magPresets[n][0],magPresets[n][1]);break;
 case 'stability':settings.magStability=Number(value);config();render();break;
 case 'magList':magQuery='';magLimit=50;showCatalog();break;
 case 'magRetry':showCatalog(true);break;
 case 'magMore':magLimit+=50;$('#magResults').innerHTML=catalogContent();break;
 case 'magCatalogPick':if(magCatalog[n])pickMag(magCatalog[n].id,magCatalog[n].name);break;
 case 'customId':customVoice();break;
 case 'elevenVoices':send(a);break;
 case 'applyId':{
  const v=$('#voiceID').value.trim(),name=$('#voiceAlias').value.trim();
  const secret=/\b(?:sk[-_]|fp_|mgf_|bearer|aiza[\w-]{12}|xi-api-key|x-magnific-api-key)/i;
  if(!/^[a-z0-9_-]{1,128}$/i.test(v)||secret.test(v)||secret.test(name))return toast('Introduce un ID de voz válido de ElevenLabs.');
  if(sheet==='elevenId'){editEleven(v,name||'Voz personalizada');break;}
  pickMag(v,name||'Voz personalizada');break;
 }
 case 'writer':writerPanel();break;
 case 'yesWriter':settings.magWriter=true;config();hide();render();break;
 case 'previewMag':send('preview');toast('Preparando la prueba en Magnific…');break;
 case 'folder':case 'files':hide();if(busy)return toast(busy);send('pick',{tree:a==='folder'});break;
 case 'subSetup':case 'subRefresh':if(busy)return toast(busy);if(!subsonic.running)send(a);break;
 case 'subCancel':send(a);break;
 case 'subUnlink':
   modal('subUnlink','Desconectar Subsonic',`<p>Ondia olvidará la clave y retirará de tu biblioteca los temas de ${esc(subsonic.host)}. Los archivos del servidor seguirán intactos.</p>`+flat('subDisconnect','x','Desconectar','primary')+flat('close','back','Cancelar'));break;
 case 'subDisconnect':hide();if(busy)return toast(busy);if(!subsonic.running)send(a);break;
 case 'refresh':if(busy)return toast(busy);send('refresh');break;
 case 'pair':{
  let url=$('#url').value.trim(),token=$('#token').value.trim();if(!url||!token)return toast('Rellena la dirección y el código de enlace.');
  if(busy)return toast(busy);send('pair',{url,token});break;
 }
 case 'disconnect':modal('disconnect','Desenlazar equipo','<p>Las canciones del servidor se quitarán de esta biblioteca y el DJ volverá a usar la voz de Android.</p><br>'+flat('confirmOff','check','Desenlazar','primary'));break;
 case 'confirmOff':hide();send('disconnect');break;
 case 'demo':send('play',{ids:['d1','d2','d3'],id:'d1'});changePage('radio');break;
 case 'guide':modal('guide','Prepara tu emisora','<h3>1. Elige la música</h3><p>En Biblioteca → Fuentes puedes añadir una carpeta, conectar Subsonic o enlazar tu ordenador. Espera a que termine el análisis en Ajustes y prueba Tandas del DJ en Biblioteca. Desde el menú de cada canción puedes asignarle un estilo.</p><br><h3>2. Dale voz</h3><p>En Ajustes → Voces sin conexión puedes descargar dos voces Piper. En Mi DJ elige la personalidad, la voz y la frecuencia de las intervenciones. También puedes conectar el Mac o VoiceStudio en Estudio de voces y descargar OmniVoice para usarlo en el móvil.</p><br><h3>3. Ponte al mando</h3><p>En Radio toca el micrófono para pedir una intervención. Tócalo de nuevo para cortar la voz. En Ajustes puedes cambiar la reproducción y activar la píldora superior si tu móvil es compatible.</p>');break;
 }
});
document.addEventListener('input',e=>{
 let t=e.target,k=t.dataset.key;
 if(t.id==='tripRange'||t.dataset.cadence){journey.change(t);return}
 if(t.id==='prefFind'){prefQuery=t.value;filterPrefs();return}
 if(t.id==='soulText'){refreshSoul();return}
 if(t.id==='seek'&&!t.disabled){dragging=true;progress(Number(t.value))}
 if(t.id==='search'){query=t.value;limit=65;results();}
 if(k&&t.type==='range'){
  let num=Number(t.value);t.style.setProperty('--percent',100*(num-t.min)/(t.max-t.min)+'%');
  if(k==='djGain'&&settings[k]!==num){settings[k]=num;config()}
  $('#v-'+k).textContent=k==='djGain'?gainText(num):k==='speed'?speedText(num):num+(k==='bed'||k==='neuralSpeed'||k==='voicePace'?' %':'');
 }
 if(k&&['station','listener'].includes(k)){settings[k]=t.value;config()}
});
document.addEventListener('input',e=>{
 if(e.target.id==='elevenFind'){
  elevenQuery=e.target.value;elevenLimit=50;$('#elevenResults').innerHTML=elevenList();return;
 }
 if(e.target.id!=='magFind')return;
 magQuery=e.target.value;magLimit=50;$('#magResults').innerHTML=catalogContent();
});
document.addEventListener('change',e=>{
 let t=e.target,k=t.dataset.key;
 if(t.id==='tripRange'||t.id==='tripHours'||t.id==='tripSource'||t.dataset.cadence){journey.change(t);return}
 if(t.dataset.eleven&&elevenDraft){
  elevenDraft[t.dataset.eleven]=t.value;
  if(t.dataset.eleven==='elevenWriter')elevenPanel();
  return;
 }
 if(t.id==='playerMode'&&chip.unified){send('playerMode',{mode:t.value});return}
 if(t.id==='grouping'){$('#opening').value='';requestFamilies();return}
 if(t.id==='loop'){send('repeatMode',{value:Number(t.value)});return}
 if(t.id==='seek'){finishSeek();if(!t.disabled)send('seek',{ms:Number(t.value)})}
 if(k){
  settings[k]=t.type==='range'||['jumpSeconds','fadeIn','mixSeconds','mixLimit','streamCache','cacheGb'].includes(k)?Number(t.value):t.value;
  if(k==='voice'&&aiVoices[settings.engine])settings[settings.engine+'Voice']=t.value;
  if(k==='min'&&settings.max<settings.min)settings.max=settings.min;
  if(k==='max'&&settings.min>settings.max)settings.min=settings.max;
  config();if(k==='streamCache')updateConnection();if(k==='cacheGb')diskUsage.measure();if(k==='scriptVariety'||k==='djWriter'||k==='min'||k==='max'||k==='magModel'||page==='settings'||sheet==='beatPanel')render();
 }
});
function finishSeek(){
 dragging=false;
 // El micro puede haber cambiado mientras manteníamos la barra bajo el dedo.
 const player=$('#main>.radio');
 if(player)updatePlayerDJ(player);
}
function cancelSeek(){if(dragging){finishSeek();progress(state.position)}}
document.addEventListener('pointercancel',cancelSeek);
window.addEventListener('blur',cancelSeek);
document.addEventListener('keydown',e=>{if(e.key==='Escape')goBack();if(e.key==='Enter'&&e.target.id==='listname')$('[data-a=saveList]').click()});
function showBusy(){
 let el=$('#work');
 if(!busy){if(el)el.remove();return}
 if(!el){el=document.createElement('div');el.id='work';document.body.appendChild(el)}
 el.textContent=busy;
}
window.receive=(event,data)=>{
 switch(event){
 case 'storage':diskUsage.receive(data);break;
 case 'universal':universal.receive(data);break;
 case 'cast':audioRoute.receive(data);break;
 case 'writerResult':if(data.kind==='translateLyrics')window.LyricView?.translated(data);else Collection24.result(data);break;
 case 'listeningStats':Listening24.stats(data);break;
 case 'storyAudio':Listening24.audio(data);break;
 case 'dialWave':Dial.receive(data);break;
 case 'stationHistory':Listening24.history(data);break;
 case 'stationCountries':Listening24.countries(data);break;
 case 'stationResult':Listening24.stations(data);break;
 case 'tempoResult':TempoPanel.receive(data);break;
 case 'ampFrames':Amp.frames(data);break;
 case 'trips':journey.receive(data);break;
 case 'tripEstimate':journey.receiveEstimate(data);break;
 case 'tripSuggestion':journey.receiveSuggestion(data);break;
 case 'systemLight':systemLight=!!data;skin();break;
 case 'lyrics':if(window.LyricView)window.LyricView.receive(data);break;
 case 'lyricSync':if(window.LyricsSync)LyricsSync.receive(data);break;
 case 'studioState':
  linkedStudio=data;
  if(sheet==='studio')studioPanel();else if(sheet==='studioCast')studioCast();
  if(page==='mic'||page==='settings')render();break;
 case 'omni':
  omni=data;if(sheet==='omni')omniPanel();else if(sheet==='packs')packPanel();
  if(page==='mic'||page==='settings')render();break;
 case 'credentials':
  keys=data;
  if(sheet==='accounts'||sheet==='account')accountPanel(accountFocus);
  else if(sheet==='keys')keyPanel();
  else if(sheet==='elevenSetup'&&!keys.eleven)elevenCast();
  else if(sheet==='elevenEdit')elevenPanel();
  if(page==='settings'||page==='mic')render();break;
 case 'clearElevenCatalog':
  resetElevenCatalog();
  if(['elevenCast','elevenEdit','elevenId'].includes(sheet))hide();
  break;
 case 'elevenSaved':
  if(keys.eleven&&!elevenBusy)elevenCast(true);
  break;
 case 'elevenCatalog':
  receiveElevenCatalog(data);break;
 case 'clearCatalog':magCatalog=[];catalogBusy=false;magError='';if(sheet==='magList')hide();break;
 case 'catalog':
  catalogBusy=false;magCatalog=data.voices||[];
  magError=data.error||(magCatalog.length?'':'No hay voces disponibles. Prueba con un ID de ElevenLabs.');
  if(sheet==='magList')showCatalog();break;
 case 'subsonic':setSubsonic(data);break;
 case 'tracks':collectionView=null;tracks=data;lookup=new Map(data.map(t=>[t.id,t]));
   if(filter==='subsonic'&&!tracks.some(t=>t.src==='subsonic')){filter='own';query='';limit=65}
   break;
 case 'styles':styles=data;if(page==='library')results();break;
 case 'shelves':
   shelves={fav:[],lists:[],tags:{},...data};
   if(page==='library'||page==='radio')render();
   if(sheet==='pill')pill();else if(sheet==='menu')menu(focusId);
   break;
 case 'families':families(data);break;
 case 'chip':chip=data;refreshPref();break;
 case 'pack':pack=data;refreshPref();break;
 case 'energy':energy=data;
   if(sheet==='blocks'&&(!energy.running||Date.now()-lastLookup>4500))requestFamilies();
   if(page==='settings'||sheet==='analysis')refreshPref();break;
 case 'programmed':changePage('radio');break;
 case 'boot':{
   Dial.available=!!data.dialAnalysis;
   Listening24.history(data.stationHistory||[]);
   keys=data.credentials||{};linkedStudio=data.studioState||{};omni=data.omni||{};
   if(sheet==='omni')omniPanel();else if(sheet==='studio')studioPanel();
   if(data.subsonic)setSubsonic(data.subsonic);
   if(window.LyricsSync)LyricsSync.receive(data.lyricSync);
   if(data.syncNotice&&data.lyricSync&&data.lyricSync.mode==='all')syncIntro();
   styles=data.styles||{};pack=data.pack||pack;chip=data.chip||chip;energy=data.energy||energy;
   settings={...defaults,...data.options};skin();shelves={fav:[],lists:[],tags:{},...data.shelves};url=data.url;ai=data.ai;voices=data.voices;busy=data.busy;showBusy();
   if(data.trips)journey.receive(data.trips);
   if(sheet==='audioRoute')audioRoute.refresh();if(sheet==='universal')universal.shared();
   if(!shelves.lists[listIndex])listIndex=-1;
   if(started && !((document.activeElement||{}).tagName==='INPUT' && page==='source'))render();break;
 }
 case 'queue':queue=data;refreshQueue=true;if(settings.skinId==='winamp')Amp.sync();if(settings.skinId==='ipod')ClassicWheel.sync();if(page==='radio'&&state.id)Air.refresh();if(sheet==='beatPanel')updateBeat();if(journey.active()&&page==='library')results();if(sheet==='queue')showQueue(true,data.index,confirmedMove());if(sheet==='pill')pill();if(page==='mic'&&!sheet||page==='settings')render();break;
 case 'state':{
   const previous=state;state=data;Listening24.update();mixStatus();deadline=data.sleep?Date.now()+data.sleep:0;
   const changedVoice=previous.station!==state.station||previous.stationUrl!==state.stationUrl||!!previous.djTrack!==!!state.djTrack||previous.djTitle!==state.djTitle||previous.djArtist!==state.djArtist;
   if(previous.id!==state.id||previous.index!==state.index||changedVoice)dragging=false;
   if(!started){started=true;render(true);}
   else if(page==='radio'&&!dragging&&(changedVoice||!Listening24.tuning())){
    // Reutilizar la carátula también cuando aparece o desaparece la locución.
    const player=$('#main>.radio');
    if(!changedVoice&&previous.id===state.id&&previous.index===state.index&&previous.loading===state.loading&&
       previous.playing===state.playing&&previous.duration===state.duration&&!!previous.sleep===!!state.sleep&&previous.stopAfter===state.stopAfter&&
       player&&!refreshQueue){
      if(previous.live!==state.live||previous.holding!==state.holding||previous.overlap!==state.overlap||
         previous.speech!==state.speech||previous.preview!==state.preview||previous.studio!==state.studio)updatePlayerDJ(player);
      progress(state.position);
    }else render();
    refreshQueue=false;
   }
   else if(page!=='radio'){if(page==='library'&&(previous.id!==state.id||journey.active()&&previous.index!==state.index))results();mini();progress(state.position);}
   if(page==='settings'&&(previous.stopAfter!==state.stopAfter||!!previous.sleep!==!!state.sleep))render();
   if(sheet==='queue'&&previous.index!==state.index&&Number($('#sheet .lineup')?.dataset.playing)!==state.index)showQueue(true);
   if(sheet==='pill'&&(previous.id!==state.id||previous.playing!==state.playing||previous.loading!==state.loading||previous.duration!==state.duration||previous.holding!==state.holding))pill();
   if(sheet==='speech'&&(previous.speech!==state.speech||previous.live!==state.live))quote();
   if($('#laraSample')&&previous.lara!==state.lara)$('#laraSample').innerHTML=laraSample();
   if($('#voiceActions')&&(previous.studio!==state.studio||previous.preview!==state.preview||previous.live!==state.live||previous.holding!==state.holding))$('#voiceActions').innerHTML=voiceActions();
   if($('#cueActions')&&(previous.studio!==state.studio||previous.playing!==state.playing||previous.live!==state.live||previous.holding!==state.holding||previous.preview!==state.preview)){
     $('#cueActions').innerHTML=onAirControls();
     $('#studioInfo').textContent=studioInfo();
   }else if($('#studioInfo')&&previous.studio!==state.studio)$('#studioInfo').textContent=studioInfo();
   if($('#transcript')&&previous.speech!==state.speech){$('#transcript').hidden=!state.speech;$('#transcript').innerHTML=transcript();}
   if(page==='mic'&&previous.index!==state.index&&$('.program'))$('.program').outerHTML=tandemCard();
   window.MixWheel?.accept(data);
   break;
 }
 case 'mixFrame':if(settings.skinId==='winamp')Amp.mix(data);window.MixWheel?.accept(data);break;
 case 'tick':state.position=data;if(!dragging)progress(data);break;
 case 'msg':toast(data);break;
 case 'options':settings={...defaults,...data};skin();render();if(sheet==='audioRoute')audioRoute.refresh();if(sheet==='universal')universal.shared();if(sheet==='beatPanel')beatPanel();if(sheet==='pill')pill();if(sheet==='studio')studioPanel();refreshModels();break;
 case 'voices':voices=data;if(sheet==='universal')universal.shared();if($('#voicebox')&&settings.engine==='android')$('#voicebox').innerHTML=voiceSelect();break;
 case 'busy':busy=data;showBusy();break;
 case 'installed':
   if(data==='subsonic')break;
   if(data==='append'||data==='device')loadFilter('local');
   else if(data==='remote'&&url&&tracks.some(t=>t.src==='remote'))loadFilter('remote');
   else render();break;
 }
 if((event==='state'||event==='tick') && window.LyricView)window.LyricView.sync();
};
window.goBack=goBack;

