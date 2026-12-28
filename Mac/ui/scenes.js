'use strict';
// El mismo módulo se utiliza en la WebView de Android y en el escritorio.
// Cada diseño se monta en el transporte existente. No recrea los reproductores de audio.
window.Scenes=(()=>{
 const designs={
  classic:['Original','Carátula y lista de temas'],
  surco:['Surco','Gira y frena el vinilo'],
  pulso:['Pulso','BPM y alto contraste'],
  prisma:['Prisma','Portada panorámica'],
  cinta:['Cinta','Casete e índice de pistas'],
  cyber:['Cyberpunk','Secuenciador modular'],
  brisa:['Brisa','Postal de verano'],
  pixel:['8 bits','Consola arcade'],
  linde:['Linde','Códice del bosque'],
  ipod:['iPod Classic','Rueda táctil'],
  winamp:['Winamp','Clásico de 10 bandas']
 };
 const id=key=>Object.prototype.hasOwnProperty.call(designs,key)?key:'classic';
 const name=key=>designs[id(key)][0];
 function cacheText(size,ready,total,failed=0){
   if(!size)return 'Precarga desactivada. La mezcla puede seguir preparando el tema entrante.';
   if(!total)return 'A la espera de canciones en streaming en la cola.';
   return (ready||0)+' de '+total+' en caché'+(failed?' · Algunas pistas se reproducirán en streaming.':ready===total?' · Todo listo':' · Preparando…');
 }
 function picker(key,t,cover,attrs){
  // La misma carátula se encuadra en una funda, la etiqueta del disco o la cinta.
  const photo=cover(t,'pvPhoto');
  const reel=x=>`<g transform="translate(${x} 51)"><circle r="12" fill="#171818"/><circle r="7" stroke="#e1decb" stroke-width="4" fill="#202120"/><circle r="5" stroke="#e1decb" stroke-width="3" stroke-dasharray="2 3.24"/></g>`;
  const overlays={
   ipod:`<rect x="28" y="6" width="124" height="88" rx="8" fill="#222529" stroke="#fff"/>
     <path fill="#f3f5f8" d="M32 10h116v80H32z"/><path fill="#c6ced8" d="M32 10h116v11H32z"/>
     <text x="90" y="18" text-anchor="middle" font-family="Arial" font-weight="bold" font-size="8" fill="#121416">iPod</text>
     <path stroke="#b6bbc3" d="M87 21v69"/><path fill="#2286ec" d="M32 24h55v14H32z"/>
     <text x="37" y="34" fill="white" font-size="8" font-weight="bold">Música  ›</text>
     <path stroke="#383b40" stroke-width="2.5" d="M37 45h32M37 55h40M37 65h28M37 75h34"/>
     <circle cx="117" cy="55" r="26" fill="#17191d"/><circle cx="117" cy="55" r="10" fill="#aeb4bb"/>
     <path d="M96 55l5 -3v6zM138 55l-5 -3v6zM113 76v-6l5 3z" fill="#fff"/><text x="117" y="39" text-anchor="middle" font-size="5" fill="#fff">MENU</text>`,
   surco:`<circle cx="79" cy="50" r="2.6" fill="#151412" stroke="#e2dac5"/>
     <circle cx="145" cy="18" r="13" fill="#231f1b" stroke="#ae9c7d"/>
     <circle cx="145" cy="18" r="9" fill="#9e9587" stroke="#100f0f" stroke-width="3"/>
     <path d="M145 10V54Q145 63 141 67L124 82" fill="none" stroke="#171614" stroke-width="8"/>
     <path d="M144 10V54Q144 63 140 67L124 82" fill="none" stroke="#ece9da" stroke-width="4"/>
     <path d="M134 72l-11 11" stroke="#231f1b" stroke-width="11"/><path d="M124 82l-5 5" stroke="#ef6f47" stroke-width="10"/>
     <circle cx="13" cy="86" r="7" fill="#202020" stroke="#cec4ad" stroke-width="2"/>`,
   pulso:`<path d="M0 0h94l-7 14H0zM0 86h82l-8 14H0z" fill="#161817"/>
     <text x="4" y="76" font-size="79" font-weight="700" font-family="Bill,sans-serif" letter-spacing="-3" fill="#151615">FM</text>`,
   cinta:`<rect x="17" y="4" width="146" height="92" rx="6" fill="#18191a" stroke="#626464" stroke-width="2"/>
     <rect x="24" y="12" width="132" height="61" rx="3" fill="#ffefce"/>
     <path d="M24 33h132v32H24z" fill="#d45c32"/><path d="M24 57h132v12H24z" fill="#1b7975"/>
     <path d="M73 26h78" stroke="#6a5046" stroke-width="2"/>
     <rect x="40" y="36" width="100" height="30" rx="15" fill="#111214" stroke="#f3ddb5" stroke-width="2"/>
     ${reel(56)}${reel(124)}
     <path d="M72 45h36v12H72z" fill="#9b9084"/><path d="M72 45h12q2 6 0 12H72z" fill="#45301f"/>
     <path d="M37 94l6-15h94l6 15z" fill="#2d2f31" stroke="#54575b"/>
     <circle cx="54" cy="88" r="4" fill="#111"/><circle cx="126" cy="88" r="4" fill="#111"/>`
  };
  return `<div class="skinGallery editions" role="group" aria-label="Diseño de Ondia">${Object.entries(designs).map(([k,[title,subtitle]])=>
   `<button type="button" class="skinOption" data-design="${k}" ${attrs(k)}>
    <span class="skinPreview" aria-hidden="true">${k==='winamp'?window.Amp?.preview()||'':photo}${overlays[k]?'<svg viewBox="0 0 180 100" focusable="false">'+overlays[k]+'</svg>':''}</span>
    <span class="skinWords"><b>${title}</b><small>${subtitle}</small></span>
    <span class="skinMark" aria-hidden="true">${k===id(key)?'<svg viewBox="0 0 20 20" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="m4 10 4 4 8-9"/></svg>':''}</span>
   </button>`).join('')}</div>`;
 }
 const screw='<i class="screw"></i>';
 function arm(){
  return `<div class="skinDecor platter" aria-hidden="true">
   <div class="groove"></div><div class="spindle"></div>
   <div class="arm">
    <svg viewBox="0 0 100 340" width="100%" height="100%" fill="none">
     <defs><linearGradient id="steel" gradientUnits="userSpaceOnUse" x1="45" x2="59"><stop stop-color="#4a4946"/><stop offset=".28" stop-color="#e4decc"/><stop offset=".42" stop-color="#fff"/><stop offset=".8" stop-color="#acafa6"/><stop offset="1" stop-color="#62635d"/></linearGradient></defs>
     <path d="M52 50v175q0 14-7 24l-24 35" stroke="#101010" stroke-width="17"/>
     <path d="M52 50v175q0 14-7 24l-24 35" stroke="url(#steel)" stroke-width="14"/>
     <path d="M50 65v158q0 15-7 24l-25 35" stroke="#f9f7ed" stroke-width="2"/>
     <g transform="rotate(34 20 280)"><path d="M12 260h16v18H12z" fill="#141415"/><rect x="5" y="269" width="30" height="50" fill="#0e1011" stroke="#74716c" stroke-width="1.5" rx="4"/><path d="M10 303h20v14H10z" fill="#d76233"/><path d="M11 277h18M11 282h18M11 287h18" stroke="#434140" stroke-width="2"/></g>
    </svg>
    <i></i>
   </div>
   <div class="rpm"><span>33⅓</span><span>45</span></div><div class="needleReadout"></div>
  </div>`;
 }
 function cassette(t,num){
  const reel='<span class="tapeReel"><i></i></span>';
  return `<div class="skinDecor cassette" aria-hidden="true">
   <div class="tapeShell">${screw.repeat(4)}
    <div class="tapeLabel">
     <div class="tapeName"><b>${esc(t.album||t.title)}</b><em>ONDIA &nbsp;/&nbsp; STEREO</em></div>
     <div class="tapeSide">A</div>
     <div class="tapeRolls">${reel}<div class="tapeSlot"><span></span></div>${reel}</div>
     <div class="tapeFace"><span>TYPE I &nbsp; NORMAL</span><b>${num}</b></div>
    </div>
    <div class="tapeFoot"><i></i><i></i>${screw}<i></i><i></i></div>
   </div>
  </div>`;
 }
 function poster(num,genre){
  // La regla de progreso recorre la duración real. El número alterna entre posición y BPM medido.
  return `<div class="skinDecor poster" aria-hidden="true">
   <div class="psTop"><b>ONDIA &nbsp;/&nbsp; FM</b><i></i><span>${esc(genre||'ONDIA')}</span></div>
   <span class="psNumber"><b data-position="${num}">${num}</b><em>PISTA</em></span>
   <div class="psGrille"></div><div class="psRuler"></div>
  </div>`
 }
 const plume='<path d="M0 0C-2-8-10-12-17-10Q-15-1 0 0M-4-1Q-10-7-15-9Q-7-6-4-1" fill-rule="evenodd"/>';
 function bough(dir){
   return `<g transform="translate(200 200)scale(${dir} 1)" fill="currentColor">
     <path stroke="currentColor" fill="none" stroke-width="1.45" d="M-20 174 A175 175 0 0 1 -169-45 Q-153-100-128-133 Q-120-146-107-147 Q-120-133-124-114 Q-133-94-152-87"/>
     <path stroke="currentColor" stroke-width="1" fill="none" d="M-57 173 Q-112 147-146 155 Q-131 132-92 148M-166 55Q-193 23-193-12Q-178-5-174 24"/>
     ${Array.from({length:15},(_,i)=>`<g transform="rotate(${18+i*7.7}) translate(0 175) scale(${.75+.26*Math.cos(i*.8)})">${plume}<g transform="scale(1 -1)rotate(10)">${plume}</g></g>`).join('')}
     <path d="M-133-127 Q-142-152-174-168 Q-169-133-133-127 M-138-130 Q-154-138-167-160 Q-160-140-138-130" fill-rule="evenodd"/>
     <path d="M-160-95 Q-184-112-181-142 Q-157-124-160-95M-121-143Q-138-163-117-188Q-109-164-121-143M-102 146 Q-137 151-155 181 Q-119 181-102 146" opacity=".8"/>
     <path d="M-8-176Q-85-174-118-140Q-85-182-8-176 M-173 93L-169 108L-154 112L-169 116L-173 131L-177 116L-192 112L-177 108Z"/>
     <circle cx="-108" cy="-161" r="2.4"/><circle cx="-143" cy="-168" r="3.5"/><circle cx="-164" cy="147" r="3.6"/><circle cx="-184" cy="-75" r="2.6"/>
   </g>`;
 }
 const compass=`<svg viewBox="0 0 400 400" fill="none" class="compass">
   <circle cx="200" cy="200" r="159.5" stroke="currentColor" stroke-width="1.4"/>
   <circle cx="200" cy="200" r="166" stroke="currentColor" opacity=".47" stroke-width="1"/>
   ${bough(1)}${bough(-1)}
   <path fill="currentColor" d="M200 1L204 19L216 12L209 23L231 26L208 29L215 41L204 33L200 53L196 33L185 41L192 29L169 26L191 23L184 12L196 19Z"/>
   <path d="M166 373L200 388L234 373L200 360Z" stroke="currentColor"/><path d="M188 374L200 366L212 374L200 382Z" fill="currentColor"/>
   <circle class="cycleMoon" cx="200" cy="35" r="5" fill="currentColor" stroke="var(--bg)" stroke-width="2"/>
 </svg>`;
 const clouds=`<svg viewBox="0 0 600 125" preserveAspectRatio="none" class="skyEdge">
   <path fill="currentColor" opacity=".63" d="M0 4q26-3 53 24t52 17q14-18 50 10q30 21 102 27q-46 2-105-2l190 41H0zM600 22q-30-10-50 24q-21-9-33 10q-12-8-39 13q-27 21-70 23q22 6 79-2l-155 31h268z"/>
   <path fill="currentColor" opacity=".71" d="M52 67c20-12 30-10 45-7q13-9 22-4q12-1 40 14q-35-5-107-3M357 87q36-5 43-12t22-1q12-4 22 5q-47 8-87 8"/>
   <path fill="currentColor" d="M0 21q30 0 50 24q47-6 69 29q46-10 68 20q93 10 201 5q-37-4-66-4q79-5 140-3q28-37 60-29q9-22 33-15q15-24 45-23v102H0Z"/>
 </svg>`;
 function jacketFrame(skin,t,num,genre){
   if(skin==='brisa')return `<div class="skinDecor cloudBank" aria-hidden="true">${clouds}</div>`;
   if(skin==='linde')return `<div class="skinDecor wreath" aria-hidden="true">${compass}</div>`;
   if(skin==='pixel')return '<div class="skinDecor lcdLens" aria-hidden="true"></div>';
   if(skin==='cyber')return `<div class="skinDecor spine" aria-hidden="true"><div>
     <b style="font-size:${Math.min(11,21/num.length)}cqw">${num}</b>
     <span>${esc(t.album||genre||t.artist)}</span>
     <svg viewBox="0 0 42 21" fill="currentColor"><path d="M9 0H17L8 21H0ZM21 0H29L20 21H12ZM33 0H41L32 21H24Z"/></svg>
   </div></div>`;
   return '';
 }
 function art(key,t,index,genre){
  const num=String((Number(index)||0)+1).padStart(2,'0');
  switch(id(key)){
    case 'surco':return arm();
    case 'cinta':return cassette(t,num);
    case 'pulso':return poster(num,genre);
    case 'prisma':return `<div class="skinDecor film" aria-hidden="true"><i></i>${esc(t.album||genre||'Ondia')}</div>`;
    default:return jacketFrame(id(key),t,num,genre);
  }
 }
 function live(playing,bpm,mood){
   const el=document.documentElement;
   const running=playing?'yes':'no';
   if(el.dataset.running!==running)el.dataset.running=running;
   const node=document.querySelector('.sessionMood');
   if(node){
    node.hidden=!mood;
    if(node.textContent!==(mood||''))node.textContent=mood||'';
   }
   const number=document.querySelector('.psNumber b');
   if(number){
    number.textContent=bpm>0?Math.round(bpm):number.dataset.position;
    number.nextElementSibling.textContent=bpm>0?'BPM':'PISTA';
    number.parentElement.classList.toggle('long',number.textContent.length>=3);
    number.parentElement.classList.toggle('longer',number.textContent.length>=4);
   }
 }
 function time(ms,duration){
  const key=document.documentElement.dataset.skin;
  if(!key||key==='classic'||key==='prisma')return;
  const art=document.querySelector('.skinDecor');
  if(!art)return;
  const pos=Math.round(Math.min(1,Math.max(0,(ms||0)/(duration||1)))*1000);
  if(art.dataset.progress===String(pos))return;
  art.dataset.progress=pos;
  art.style.setProperty('--elapsed',(pos/10)+'%');
  if(key==='linde')art.style.setProperty('--lunar',pos*.36+'deg');
  if(key==='surco'){
   // Radio medido desde el husillo. El pivote y la longitud del brazo son fijos.
   const r=41.4-19.55*pos/1000;
   const angle=38.7-180/Math.PI*Math.acos((53.2**2+59.5**2-r*r)/(2*53.2*59.5));
   art.style.setProperty('--tilt',angle+'deg');
  }
 }
  // Una vuelta completa de la sesión ocupa como máximo 20 pistas. Es el
 // mismo reparto que el motor de ordenación, también si la lista es muy corta.
 function journeyMap(i,n,attr){
  if(n<2||i<0||i>=n)return '';
  const phase=['Apertura','Subida','Cima','Respiro','Cierre'],cycles=Math.ceil(n/20);
  const group=Math.floor((i+.5)*cycles/n),stops=[];
  for(let slot=Math.max(0,i-20);slot<Math.min(n,i+21);slot++){
   const x=(slot+.5)*cycles/n;
   if(Math.floor(x)!==group)continue;
   const f=x%1,part=f<.20?0:f<.45?1:f<.65?2:f<.80?3:4;
   if(stops.at(-1)?.part!==part)stops.push({part,slot});
   if(slot===i)stops.at(-1).on=true;
  }
  const levels=[[21,26,32,38,44,47,51],[55,60,65,72,75,81,85],[88,94,97,100,98,93,87],[79,69,60,51,44,40,39],[44,50,55,52,41,29,22]];
  return `<section class="sceneArc" aria-label="Tramos del aleatorio DJ">
    <div>Aleatorio DJ <span>${cycles>1?'Ciclo '+(group+1)+' de '+cycles:'Energía de la sesión'}</span></div>
    <div class="arcSteps">${stops.map(({part,slot,on})=>`<button type="button" ${attr(slot)}
       title="${phase[part]} · Canción ${slot+1}" aria-label="Ir a ${phase[part]}, canción ${slot+1}" aria-current="${on?'step':'false'}">
      <span aria-hidden="true">${levels[part].map(v=>`<i style="height:${v}%"></i>`).join('')}</span>
      ${phase[part]}</button>`).join('')}</div>
   </section>`;
 }
 const accent=key=>({surco:'#f4be6f',pulso:'#d2ff36',prisma:'#cbb6ff',cyber:'#c4ff47',brisa:'#8ee6f3',pixel:'#ffd25a',linde:'#ebcb88',ipod:'#2286ec',winamp:'#00ff00'})[key]||'#ff714e';

 // Un surco a 33⅓ rpm abarca 1,8 s de la canción. A 45 rpm abarca 4/3 s.
 function rpm(value,speed){
   const html=document.documentElement,high=String(value)==='45';
   html.dataset.rpm=high?'45':'33';
   html.style.setProperty('--turn-time',(high?4000/3:1800)/(Number(speed)||1)+'ms');
 }
 // La lectura original evita que dos pulsaciones seguidas dividan dos veces el tempo.
 function beatChoices(clock,song,next=false,command='beatScale'){
   if(!song)return '';
   const bpm=next?clock.nextBpm:clock.bpm;
   const factor=(next?clock.nextBeatScale:clock.beatScale)||1;
   const manual=(next?clock.nextBeatManual:clock.beatManual)||factor!==1;
   const raw=(next?clock.nextDetectedBpm:clock.detectedBpm)||bpm/factor;
   const attr=document.getElementById('main')?'data-a':'data-act';
   const hint=clock.mixing?'Espera al final de la mezcla':!raw?'Sin pulso detectado':'';
   const keys=[[.5,'÷2','Mitad'],[1,'Auto','Detección automática'],[2,'×2','Doble']];
   return '<div class="beatChoices" role="group" aria-label="Pulso de '+esc(song.title)+'">'+keys.map(([value,op,label])=>{
     const target=raw*value,valid=target>=35&&target<=300;
     const active=value===1?!manual:factor===value;
     const text=valid?Math.round(target)+' BPM':raw?'Fuera del intervalo de 35 a 300 BPM':'Sin medición';
     const disabled=clock.mixing||(!valid&&!(value===1&&manual));
     const title=label+' · '+(disabled&&hint?hint:text);
     return `<button type="button" ${attr}="${command}" data-id="${esc(song.id)}" data-value="${value}" aria-pressed="${active}" aria-label="${title}" title="${title}" ${disabled?'disabled':''}>
       <span>${op}</span><strong>${valid?Math.round(target):'–'}</strong></button>`;
   }).join('')+'</div>';
 }
 // Conserva el foco del teclado al confirmarse una corrección desde el motor.
 function replaceBeat(el,html){
   if(el._beatHTML===html)return;
   const current=el.contains(document.activeElement)?document.activeElement.dataset:null;
   el._beatHTML=html;el.innerHTML=html;
   if(current)for(const button of el.querySelectorAll('.beatChoices button')){
     if(button.dataset.id===current.id&&button.dataset.value===current.value)button.focus({preventScroll:true});
   }
 }
 return {rpm,picker,id,name,art,live,time,cacheText,journeyMap,accent,beatChoices,replaceBeat};
})();
