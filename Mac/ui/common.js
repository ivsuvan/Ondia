'use strict';
const $=s=>document.querySelector(s),$$=s=>[...document.querySelectorAll(s)],esc=v=>String(v??'').replace(/[<>"'&]/g,k=>({'<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;','&':'&amp;'}[k]));
const two=n=>String(n).padStart(2,'0'),fmt=ms=>{let s=Math.floor(Math.max(0,ms||0)/1000);return Math.floor(s/60)+':'+two(s%60)};
const I=(name,size=18)=>`<svg aria-hidden="true" width="${size}" height="${size}" viewBox="0 0 24 24" fill="${['play','pause','skip-forward','skip-back'].includes(name)?'currentColor':'none'}" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round">${icons[name]||icons.music}</svg>`;
const act=(a,id='')=>`data-act="${a}" data-id="${esc(id)}"`;
const btn=(a,icon,label,cls='',id='',size=18)=>`<button class="ib ${cls}" ${act(a,id)} title="${esc(label)}" aria-label="${esc(label)}">${I(icon,size)}</button>`;
const chip=(a,icon,label,cls='',id='')=>`<button type="button" class="chip ${cls}" ${act(a,id)}>${icon?I(icon,16):''}${esc(label)}</button>`;
function cover(t,cls=''){
 if(t.src==='demo')return `<span data-sleeve="${esc(t.id)}" class="art sample ${cls}" style="background-position:${(Number(t.id[1])-1)*50}% 0%"></span>`;
 let seed=0;for(const c of (t.artist||'')+t.album)seed=(seed*31+c.charCodeAt(0))%360;
 return `<span data-sleeve="${esc(t.id)}" class="art ${cls}" style="--h:${seed}"><span class="vinyl"></span>${t.art?`<img draggable="false" loading="lazy" src="art/${encodeURIComponent(t.id)}" alt="">`:''}</span>`
}
document.addEventListener('error',e=>{if(e.target?.tagName==='IMG')e.target.remove()},true);
const accents={coral:['#ff714e','#b53815'],aqua:['#62e3cf','#006e68'],violet:['#bea3ff','#7547c3'],rose:['#ff87ae','#b72b5c'],amber:['#ffc26a','#975200']};
function skin(o){
 const light=o.theme==='light'||o.theme==='system'&&matchMedia('(prefers-color-scheme:light)').matches;
 document.documentElement.dataset.theme=light?'light':'dark';
 document.documentElement.style.setProperty('--accent',(accents[o.accent]||accents.coral)[light?1:0]);
 document.documentElement.dataset.skin=window.Scenes?.id(o.skinId)||'classic';
 document.documentElement.dataset.accent=o.accent||'coral';
 document.documentElement.dataset.shape=o.shape||'round';
 window.Scenes?.rpm?.(o.platterSpeed,o.speed);
}
function paintRange(el){if(el)el.style.setProperty('--value',100*(Number(el.value)-Number(el.min))/(Number(el.max)-Number(el.min))+'%')}
function switcher(k,on,label){return `<button type="button" title="${esc(label)}" aria-label="${esc(label)}" role="switch" aria-checked="${!!on}" class="switch" ${act('switch',k)}></button>`}

