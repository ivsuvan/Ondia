/* El contador y la regla funcionan también sin PCM (streaming, DJ o archivo no disponible).
   Los niveles proceden siempre del audio del tema activo. */
const Dial=(()=>{
 const skins=['classic','surco','pulso','prisma','cinta','cyber','brisa','pixel','linde','winamp','ipod'];
 const style=()=>Math.max(0,skins.indexOf(settings.skinId));
 const waves=new Map();
 let cachedLevels=null;
 let remaining=false,requested='',retryAt=0,last=null;
 function scrub(){
  return '<div class="scrub"><div class="odDial">'+
   '<button type="button" class="odClock" aria-label="Cambiar contador"><small><span class="odMode"></span><span id="seekEnd"></span></small><span id="elapsed">0:00</span></button>'+
   '<div class="odRail"><canvas class="odTrace" aria-hidden="true"></canvas>'+
   '<input id="seek" type="range" min="0" value="0" aria-label="Posición en la canción"></div></div></div>'
 }
 function receive({id,bins}){
  if(!id||!Array.isArray(bins)||!bins.length||bins.length>512||!bins.every(v=>Number.isFinite(v)&&v>=0&&v<=255))return;
  if(waves.size>=32)waves.delete(waves.keys().next().value);
  waves.set(id,bins);
  if(last?.id===id&&last.canvas.isConnected)paint(last.pos,last.total,last.drag);
 }
 // Recuperar la energía media de cada intervalo y ajustar el contraste
 // para que también se lean las diferencias en grabaciones comprimidas.
 function columns(values,n){
  if(cachedLevels?.values===values&&cachedLevels.n===n)return cachedLevels.heights;
  const power=Array.from({length:n},(_,i)=>{
   const start=Math.floor(i*values.length/n),end=Math.floor((i+1)*values.length/n);
   let sum=0;
   for(let j=start;j<end;j++)sum+=(values[j]/255)**4;
   return sum/(end-start)
  });
  const sorted=[...power].sort((a,b)=>a-b);
  const peak=Math.max(.0001,sorted[n-1]);
  const low=Math.min(peak*.65,sorted[Math.floor(n*.07)]);
  const heights=power.map(value=>value<=low ? .16*value/(low||1) : .16+.84*(value-low)/(peak-low));
  cachedLevels={values,n,heights};return heights
 }
 function paint(pos,total,drag){
  const canvas=document.querySelector('#main .odTrace');
  if(!canvas||state.station||document.hidden)return;
  const id=state.djTrack?'':state.id,k=style();
  const values=waves.get(id);
  if(Dial.available&&id&&total>=1000&&total<=600000&&!values&&(id!==requested||Date.now()>retryAt)){
   requested=id;retryAt=Date.now()+60000;
   send('dialRequest',{id});
  }
  const clock=document.querySelector('#main .odClock');
  if(clock){
   const left=remaining&&total>0;
   const val=left?'−'+fmt(Math.ceil(Math.max(0,total-pos)/1000)*1000):fmt(pos);
   const elapsed=clock.querySelector('#elapsed');
   if(elapsed.textContent!==val)elapsed.textContent=val;
   clock.classList.toggle('long',val.length>5);
   clock.classList.toggle('remaining',left);
   clock.disabled=!total;
   const mode=drag?'Posición':left?'Restante':state.loading?'Cargando':!state.playing?'En pausa':settings.enabled?'Con DJ':'En el aire';
   const label=clock.querySelector('.odMode');
   if(label.textContent!==mode)label.textContent=mode;
   clock.setAttribute('aria-label',(left?'Restante ':'Transcurrido ')+val+'. Cambiar contador');
   document.getElementById('seek').setAttribute('aria-valuetext',total?fmt(pos)+' de '+fmt(total):'Duración desconocida');
  }
  if(last?.canvas!==canvas){
   observer?.disconnect();
   observer?.observe(canvas);
  }
  last={canvas,id,pos,total,drag};
  const dur=total/1000,f=dur?Math.min(1,Math.max(0,pos/total)):0;
  const w=canvas.clientWidth-4,h=canvas.clientHeight,needle=w*f;
  if(w<1||h<1)return;
  const c=canvas.getContext('2d'),css=getComputedStyle(canvas),ratio=Math.min(3,window.devicePixelRatio||1);
  const W=Math.round((w+4)*ratio),H=Math.round(h*ratio);
  if(canvas.width!==W||canvas.height!==H){canvas.width=W;canvas.height=H}
  c.setTransform(ratio,0,0,ratio,0,0);c.clearRect(0,0,w+4,h);c.translate(2,0);
  const ink=k===9?'#9efd62':css.color,ac=k===9?ink:css.borderTopColor;
  const rect=(x,y,b,d,color,alpha=1,r=0)=>{c.fillStyle=color;c.globalAlpha=alpha;c.beginPath();if(r&&c.roundRect)c.roundRect(x,y,b,d,r);else c.rect(x,y,b,d);c.fill()};
  const poly=(coords,color,a)=>{c.beginPath();coords.forEach(p=>c.lineTo(...p));c.closePath();c.fillStyle=color;c.globalAlpha=a;c.fill()};
  const n=values?Math.max(1,Math.min(values.length,Math.floor(w/[5.3,3,5,5,4,4,2.4,5.3,3,4,4][k]))):0,pitch=w/(n||1),amp=h-14,mid=amp/2+4;
  // El recorrido completo de la onda corresponde al área táctil del control.
  // Cuando aún no hay análisis, mostrar solo progreso, sin inventar niveles.
  if(k===0||k===3||k===6||k===8){
    if(n){
      const levels=columns(values,n),bar=Math.min(pitch*.72,3.8);
      for(let i=0;i<n;i++){
        const x=(i+.5)*pitch,a=Math.max(3,levels[i]*(h-10));
        if(k===8)poly([[x,h/2-a/2],[x+bar/2,h/2],[x,h/2+a/2],[x-bar/2,h/2]],x<needle?ac:ink,x<needle?1:.4);
        else rect(x-bar/2,(h-a)/2,bar,a,x<needle?ac:ink,x<needle?1:.38,bar/2);
      }
      if(dur)rect(needle-1.5,2,3,h-4,ac,1,1.5);
    }else{
      rect(0,h/2-2,w,4,ink,.25,2);
      if(dur){
        rect(0,h/2-2,needle,4,ac,1,2);
        const r=drag?8:6;
        rect(Math.min(w-2*r,Math.max(0,needle-r)),h/2-r,2*r,2*r,ac,1,r);
      }
    }
    return;
  }
  const sec=[1,2,5,10,15,20,30,60,120].find(a=>dur/a<=w/5)||Math.ceil(dur*5/w);
  for(let t=0;t<dur-.6;t+=sec){const major=t%(sec*5)==0;rect(t/dur*w,h-(major?8:4),major?1.5:1,major?7:3,ink,.40)}
  rect(w-1,h-8,1.5,7,ink,.4);
  if(!values){
    rect(0,mid-1,w,2,ink,.23,1);
    rect(0,mid-1,needle,2,ac,1,1);
  }
  const heights=n?columns(values,n):[];
  for(let i=0;i<n;i++){
    const x=(i+.5)*pitch,v=heights[i]*(drag?1:.94),a=Math.max(2,v*amp);
    const color=k===4||x>needle?ink:ac,alpha=x<needle?1:document.documentElement.dataset.theme==='dark' ? .42 : .34;
    const b=pitch-1.4;
    if(k===7||k===9){const dy=k==7?5:3,N=Math.max(1,Math.floor(a/dy));for(let j=0;j<N;j++)rect(x-b/2,h-10-(j+1)*dy,b,dy-1,k===9&&j===N-1&&x<needle?'#ffae40':color,alpha)}
    else if(k===1)rect(x-.83,mid-a/2,1.66,a,color,alpha,.8);
    else if(k===2||k===4){rect(x-b/2,amp+4-a,b,a,color,alpha,k===2?2:0);if(k==4&&x<needle)rect(x-b/2,amp+4-a,b,2,ac)}
    else rect(x-b/2,mid-a/2,b,a,color,alpha);
  }
  if(!dur)return;
  c.clearRect(needle-2,2,4,h-2);
  rect(needle-2,2,4,h-2,k===9?'#060b0a':css.backgroundColor);
  rect(needle-1.15,2,2.3,h-2,k===9?'#ffbf57':ac);
  poly([[needle-4,0],[needle+4,0],[needle,6]],ac,1);
 }
 function grille(k){
  let buf='',cw=16,mid=7;
  for(let j=0;j<15;j++)for(let i=0;i<cw;i++){
   const x=i-7.5,y=j-7,dx=x/7.5,dy=y/mid,r=Math.hypot(x,y)/mid;let a=false,w=3.7,h=w;
   if(!k){w*=1.25-Math.min(1,r)*.6;h=w;a=Math.abs(r-.70)<.087}
   if(k===1){if(r>1)continue;a=r<.36;if(Math.floor(r*7)%2===0)h=w*=.65}
   if(k===2){w=3;h=6.4;a=Math.abs(dx)<.16}
   if(k===3){if(Math.abs(dx)+Math.abs(dy)>1.36)continue;a=Math.abs(dx)+Math.abs(dy)<.66}
   if(k===4){let z=Math.hypot(Math.abs(dx)-.5,dy*.68);if(z<.15)continue;a=z<.34}
   if(k===5){a=(i+Math.floor(j/2))%9<3;w=5.6}
   if(k===6){a=dy>.33*Math.sin(dx*4);if(!a)h=w*=.6}
   if(k===7){a=(Math.floor(j/3)+Math.floor(i/3))%2===0;w=h=6}
   if(k===8){if(Math.abs(dx)>1-Math.max(0,-dy)**2)continue;a=Math.abs(dx)+Math.abs(dy)<.50;h*=1.4}
   if(k===9){w=6.6;h=2.3;a=j%4===0}
   if(k===10){if(r>1.02||r<.32)continue;a=r>.86}
   buf+=`<rect x="${(i+.5)*8-w/2}" y="${(j+.5)*8-h/2}" width="${w}" height="${h}" rx="${[4,5,7,9].includes(k)?0:4}" fill="var(--${a?'od-accent':'od-ink'})" opacity="${a?1:.56}"/>`;
  }
  return '<svg viewBox="0 0 128 120" aria-hidden="true">'+buf+'</svg>';
 }
 function redraw(){
  if(last?.canvas.isConnected)paint(last.pos,last.total,last.drag);
 }
 const observer=typeof ResizeObserver==='function'?new ResizeObserver(redraw):null;
 document.addEventListener('visibilitychange',()=>{if(!document.hidden){retryAt=0;redraw()}});
 document.addEventListener('click',event=>{
  const clock=event.target.closest('.odClock');
  if(clock&&!clock.disabled){
    remaining=!remaining;
    redraw();
    window.PlayerMotion?.changeCounter(clock,remaining);
  }
 });
 document.addEventListener('keydown',event=>{
  const seek=event.target;
  if(seek.id!=='seek'||seek.disabled||!['ArrowLeft','ArrowRight'].includes(event.key))return;
  event.preventDefault();
  const point=Math.max(0,Math.min(+seek.max,+seek.value+(event.key==='ArrowRight'?5000:-5000)));
  progress(point);send('seek',{ms:point});
 });
 return {available:false,scrub,receive,paint,grille:()=>grille(style())};
})();
