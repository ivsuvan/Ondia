'use strict';
// Vistas de la misma cola. La funda y sus dos caras durante la mezcla siguen
// usando el lienzo procesado por sleeves.js. El marco sólo se dibuja una vez.
window.Ediciones24=(()=>{
 const svg=(content,view='0 0 400 400',fit='xMidYMid meet')=>
   '<svg viewBox="'+view+'" preserveAspectRatio="'+fit+'" fill="none" focusable="false">'+content+'</svg>';

 function cyber(){
   const scale=Array.from({length:41},(_,i)=>
     '<path d="M2 '+(10+9.5*i)+'h'+(i%10===0?37:i%5===0?23:10)+'"/>').join('');
   return svg('<g stroke="currentColor" stroke-width="2">'+scale+
     '<path d="M80 1h229l26 26h64v145M399 260v139H69l-17-17M62 65v-45h44"/>'+
     '<path d="M59 180v30m-15-15h30M350 340v30m-15-15h30"/>'+
     '<path d="M374 156v60m-30-30h60" opacity=".55"/></g>'+
     '<g fill="currentColor"><path d="M72 2h115l-11 12H60zM360 0h40v17h-22z"/>'+
     '<path d="M325 381h13l-11 15h-13zm20 0h13l-11 15h-13zm20 0h13l-11 15h-13z"/></g>','0 0 400 400','none')+
     '<i class="ed24Head"></i>';
 }

 // Postal de costa. Las líneas de las nubes y la costa continúan a ambos
 // lados de la foto. El sello se imprime sobre la esquina de la postal.
 function brisa(){
   const shore=svg(`
   <g fill="#fffdf2">
     <path d="M-5 96Q0 68 19 74T50 67C66 12 104 48 110 70Q131 60 136 84T193 106L-5 111Z"/>
     <path d="M443 167c17-41 47-8 66-53s60-34 75-8c28-14 40-5 54 18v41Z"/>
     <path d="M420 36q11-20 27-9c18-35 45-21 50-7q13-7 26 6l21 6Z" opacity=".7"/>
   </g>
   <path d="M0 224q34-37 47-25l33-6q24-18 65 8l86 11 124 6 55-16q39-29 63-8l31 1q48-23 96-15v66H0Z" fill="#699eb6"/>
   <path d="M0 201q39-13 57 8t86 20l266 12 36-14q27-14 65-10l26-17q39-19 64 6v52H0Z" fill="#276f82"/>
   <path d="M0 236h600v149H0Z" fill="#2395a4"/>
   <path d="M0 246l84-6 44 14 67 22 221-22 184-4v133H0Z" fill="#60c5c6"/>
   <g fill="#fff7cd"><path d="M9 262h64l-12 2zm55 19h53l-11 3zm371-23 32 2h-50zm72-8h77l-56 4zm-38 35h43l30 2zm72-14h44l-15 3zm-524-18 24-1-8 3z"/>
     <path d="M38 207l42-3-7 8-29 2zm5-5 27-29-1 27zm30-3 1-28 9 28z" transform="translate(-2 65) scale(.9)"/>
   </g>
   <path d="M600 222q-39-5-51 8t-74 19l60 4q27-11 65-8Z" fill="#215361"/>
   <g transform="translate(550 170)"><path d="M0 63 8 8h13l7 55Z" fill="#fff3d3"/><path fill="#d64f3c" d="M1 7 15-6l14 13ZM5 28l2-12h15l2 12Zm-3 22 2-13h21l2 13Z"/><path d="M11 16V9h6v7zm0 48V54h5v10Z" fill="#233d5b"/></g>
   <g stroke="#22526b" stroke-width="2.6" stroke-linecap="round"><path d="M84 136q15-9 25 4 5-18 21-18m-93 37q12-5 18 2 3-10 13-11M484 72q13-6 17 2 6-14 14-10"/></g>
   <path fill="var(--bg)" d="M0 285q69 32 141 26c171-16 221 30 314 4 67-19 85 1 145-15v100H0Z"/>
   `,'0 0 600 400','none');
   const mark=svg(`
   <g transform="translate(328 296) rotate(12)" stroke="#ae402c" stroke-width="2.3" opacity=".95">
     <circle r="50"/><circle r="43" stroke-dasharray="2 2"/><circle r="31"/>
     <path d="M-19 3h38M-15 11q5-4 10 0t10 0 10 0M-16 0a16 16 0 0 1 32 0M0-19v-7m-13 12-6-5m32 5 6-5"/>
     <path d="M-116-13q20-10 41 0t35-1m-76 9q20-10 41 0t35-1m-76 9q20-10 41 0t35-1"/>
   </g>`);
   return '<div class="ed24Coast">'+shore+'</div><div class="ed24Post">'+mark+'</div>';
 }

 function pixel(){
   const bot=svg(`
   <g shape-rendering="crispEdges">
     <path fill="#110d23" d="M6 0h4v2h-1v1h4v2h2v7h-3v2h2v2H9v-3H7v3H2v-2h2v-2H1V5h2V3h4V2H6Z"/>
     <path fill="#ffcf4f" d="M7 0h2v2H7ZM4 4h8v1h1v5H3V5h1Z"/>
     <path fill="#fff6c4" d="M4 5h6v1H4Z"/>
     <path fill="#27233e" d="M5 6h8v3H5Z"/>
     <path fill="#99ffdf" d="M7 7h1v1H7zm4 0h1v1h-1zM2 9h1v2H2zm11 0h1v2h-1zM5 11h6v1H5z"/>
     <path fill="#db5d68" d="M3 10h10v1H3zM3 14h3v1H3zm7 0h3v1h-3z"/>
   </g>`,'0 0 16 16');
   return svg(`
    <g shape-rendering="crispEdges">
      <path d="M0 9h9V0h13v3H12v9H3v9H0zm160 0h-9V0h-13v3h10v9h9v9h3ZM0 100h160v10H0Z" fill="#56dcd2"/>
      <path d="M0 103h160v7H0Z" fill="#443092"/>
      <path d="M0 101h160M0 106h160" stroke="#151333" stroke-width="2" stroke-dasharray="1 9"/>
      <path d="M2 100V86h5v-6h9v7h5v13zm136 0V82h6v8h6v-5h7v15z" fill="#53c298"/>
      <path d="M9 69h3v9H9zm-3 3h9v3H6zm140-8h3v9h-3zm-3 3h9v3h-9zM8 28h3v3H8zm139-9h3v3h-3z" fill="#ffe874"/>
    </g>`,'0 0 160 110','none')+'<i class="ed24Bot">'+bot+'</i>';
 }

 // La mitad derecha se refleja para mantener las dos jambas alineadas.
 function linde(){
   const branch=`
    <path d="M61 355Q46 127 200 13Q34 101 49 324L36 363Z" fill="currentColor"/>
    <path d="M18 380Q81 253 24 177Q54 214 47 303M70 364Q49 138 200 25M8 128Q72 157 45 248M8 129Q7 237 17 283Q23 323 48 275M18 128Q39 120 64 143M30 114Q50 63 112 74M51 249Q22 271 18 347M101 68Q60 36 34 71M200 6Q74 39 61 131M0 382Q93 319 132 365T200 374M16 382Q84 343 132 383" stroke="currentColor" stroke-width="2"/>
    <g fill="currentColor">
      <path d="M15 147Q21 170 37 185Q34 152 15 147ZM11 201Q36 223 31 246Q8 235 11 201ZM24 327Q39 327 40 310Q26 310 24 327ZM23 126Q25 109 10 99Q5 117 23 126ZM30 125Q46 106 54 119Q50 129 30 125ZM46 96Q50 74 75 78Q74 89 46 96ZM44 59Q51 31 82 44Q73 56 44 59ZM32 71Q44 94 22 102Q19 81 32 71ZM95 44Q105 18 144 20Q125 44 95 44ZM73 341Q92 316 115 340Q87 353 73 341ZM115 365Q135 353 150 371Q133 377 115 365Z"/>
      <path d="M48 9l2 10 10 4-10 3-2 11-3-11-9-3 9-4ZM25 241l2 7 6 2-6 2-2 8-3-8-6-2 6-2Z"/>
    </g>`;
   return svg(branch+'<g transform="translate(400) scale(-1 1)">'+branch+'</g>'+
    '<g stroke="currentColor" stroke-width="2"><path d="M74 355H326M139 362h122M165 378l35-22 35 22-35 17z" fill="var(--bg)"/>'+
    '<circle cx="200" cy="374" r="13"/></g><path fill="currentColor" d="M200 366l3 5 6 3-6 3-3 6-3-6-6-3 6-3Z"/>' );
 }

 const frames={cyber,brisa,pixel,linde};
 const has=key=>Object.prototype.hasOwnProperty.call(frames,key);
 function art(t,key){
   if(!has(key))return;
   return cover(t,document.getElementById('main')?'heroArt':'').replace('loading="lazy"','loading="eager" fetchpriority="high"')+
     '<div class="skinDecor ed24Frame" aria-hidden="true">'+frames[key]()+'</div>';
 }
 return {art,has};
})();
