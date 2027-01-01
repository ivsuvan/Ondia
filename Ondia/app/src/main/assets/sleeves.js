'use strict';
// Cada funda procede del mismo <img> que ya sirve el reproductor. Los archivos
// de música, sus etiquetas y la caché permanecen intactos.
(()=>{
 const root=document.documentElement;
 const modes=new Set(['cyber','brisa','pixel','linde']);
 const selector='[data-sleeve]';
 const stage='.radio>.hero,.mainart';
 const live='.radio>.hero:not(.gCover)>.heroArt,.mainart>.art,#mini .miniContent>.row>.cover,.dockArt>.art,#sleeve>.art,.ly-art>.cover';
 const memory=new Map(),active=new WeakMap(),queue=new Map(),drawn=new WeakMap();
 let work=null,worker=null,disabled=location.protocol==='file:',running=false;
 let demo=null,waiting=false,back='',backURL='',playing=null;
 const surface=(n,h=n)=>Object.assign(document.createElement('canvas'),{width:n,height:h});
 const touch=(key,entry)=>{
   memory.delete(key);memory.set(key,entry);
   let count=0;
   for(const [k,v] of memory)if(v.big===entry.big)count++;
   if(count>(entry.big?6:64))for(const [k,v] of memory){
     if(v.big===entry.big){memory.delete(k);break}
   }
 };
 // Para temas sin imagen, cada disco tiene su propia composición, estable
 // incluso al reiniciar. Este dibujo también pasa por la imprenta elegida.
 function jacket(ctx,n,key){
   let s=19957;
   for(const c of key)s=(Math.imul(s,33)^c.charCodeAt(0))>>>0;
   const rand=()=>((s=Math.imul(s,1664525)+1013904223>>>0)/4294967296);
   ctx.scale(n,n);
   const hue=rand()*360,sky=ctx.createLinearGradient(0,0,.2,.77);
   sky.addColorStop(0,'hsl('+hue+',65%,33%)');sky.addColorStop(1,'hsl('+(hue+66)+',95%,86%)');
   ctx.fillStyle=sky;ctx.fillRect(0,0,1,1);
   ctx.fillStyle='#ffedb4';ctx.beginPath();ctx.arc(.22+rand()*.56,.23+rand()*.25,.09+rand()*.13,0,Math.PI*2);ctx.fill();
   for(let layer=0;layer<5;layer++){
     const phase=rand()*6;
     ctx.beginPath();ctx.moveTo(0,1);
     for(let i=0;i<=70;i++)ctx.lineTo(i/70,.42+.112*layer+.075*Math.sin(i/15+phase)+.045*Math.sin(i/6+phase*2)+.024*rand());
     ctx.lineTo(1,1);ctx.closePath();
     ctx.fillStyle='hsl('+(hue+layer*9)+',45%,'+(53-10*layer)+'%)';ctx.fill();
   }
   ctx.resetTransform();
 }
 function source(node,skin,big){
   const image=node.querySelector('img');
   let bitmap=image,index=-1;
   if(node.matches('.demo,.sample')){
     if(!demo){
       demo=new Image();
       demo.onload=demo.onerror=()=>document.querySelectorAll('.demo[data-sleeve],.sample[data-sleeve]').forEach(register);
       demo.src='demo/covers.png';
     }
     bitmap=demo;index=Math.max(0,Math.min(2,Math.round(parseFloat(node.style.backgroundPositionX)/50)||0));
   }
   if(bitmap&&!bitmap.complete)return null;
   if(!bitmap?.naturalWidth)bitmap=null;
   const id=bitmap?(index>=0?'demo/'+index:bitmap.src):'empty/'+node.dataset.sleeve;
   const n=skin==='pixel'?(big?80:36):(big?512:88);
   return {id,index,n,big,skin,bitmap,key:skin+'|'+n+'|'+id};
 }
 // El fondo sale de la portada central ya decodificada. Se desenfocan
 // 96 × 96 píxeles una sola vez, nunca la pantalla ni las fundas de la cola.
 const flat=matchMedia('(prefers-contrast: more), (forced-colors: active), (prefers-reduced-transparency: reduce)');
 const front='.radio>.hero:not(.gCover)>.heroArt,#stage>.hero>.mainart>.art';
 let light;
 function illuminate(node){
   const player=node.closest('.radio,#stage>.hero');
   if(!player)return;
   const previous=player.querySelector(':scope > .albumLight');
   if(flat.matches||!['classic','pulso'].includes(root.dataset.skin)){
     previous?.remove();
     return;
   }
   const q=source(node,'classic',false);
   if(!q?.bitmap){
     previous?.remove();
     return;
   }
   if(previous&&previous._source===q.id)return;
   try{
     const changed=light?.id!==q.id;
     if(changed){
       const {bitmap,index}=q,w=bitmap.naturalWidth/(index<0?1:3),h=bitmap.naturalHeight;
       const side=Math.min(w,h),small=surface(96),out=surface(72);
       const input=small.getContext('2d'),ink=out.getContext('2d');
       input.imageSmoothingQuality='high';
       input.drawImage(bitmap,w*Math.max(index,0)+(w-side)/2,(h-side)/2,side,side,0,0,96,96);
       ink.filter='blur(11px) saturate(145%)';
       ink.drawImage(small,-12,-12);
       light={id:q.id,out};
     }
     const layer=surface(72);
     layer.className=changed?'albumLight revealLight':'albumLight';
     layer.setAttribute('aria-hidden','true');
     layer._source=q.id;
     layer.getContext('2d').drawImage(light.out,0,0);
     if(previous)previous.replaceWith(layer);
     else player.prepend(layer);
   }catch{previous?.remove()}
 }
 flat.addEventListener?.('change',()=>document.querySelectorAll(front).forEach(illuminate));
 function getInput(q){
   const {n,bitmap,index,id}=q,temp=surface(n),ctx=temp.getContext('2d',{willReadFrequently:true});
   if(!bitmap)jacket(ctx,n,id);
   else{
     const w=bitmap.naturalWidth/(index<0?1:3),h=bitmap.naturalHeight,s=Math.min(w,h);
     ctx.fillStyle='#15182d';ctx.fillRect(0,0,n,n);ctx.imageSmoothingQuality='high';
     ctx.drawImage(bitmap,w*Math.max(index,0)+(w-s)/2,(h-s)/2,s,s,0,0,n,n);
   }
   return ctx.getImageData(0,0,n,n).data;
 }
 function dispatch(){
   if(running||!queue.size)return;
   running=true;
   // Prioridad al cambio de pista. Las listas sólo solicitan fundas visibles.
   let chosen;
   for(const q of queue.values()){
     if(!chosen||q.priority>chosen.priority)chosen=q;
     if(q.priority===3)break;
   }
   queue.delete(chosen.key);
   const valid=()=>[...chosen.nodes].some(node=>node.isConnected&&active.get(node)===chosen.key);
   const next=()=>{work=null;running=false;if(queue.size)setTimeout(dispatch,0)};
   if(!valid()){next();return}
   const {skin,n,key,big}=chosen;
   const done=pixels=>{
     if(!valid()){next();return}
     const image=surface(n);
     image.getContext('2d').putImageData(new ImageData(pixels,n,n),0,0);
     const entry={image,big,skin,key};
     touch(key,entry);
     for(const node of chosen.nodes)if(node.isConnected&&active.get(node)===key)show(node,entry);
     next();
   };
   const fallback=()=>{
     disabled=true;worker?.terminate();worker=null;
     setTimeout(()=>{
       try{if(valid())return done(window.OndiaPress({skin,n,pixels:getInput(chosen)}))}
       catch{} // Una imagen dañada conserva su presentación estándar.
       next();
     },0);
   };
   work=chosen;
   if(disabled){fallback();return}
   try{
     if(!worker)worker=new Worker('press.js');
     const pixels=getInput(chosen);
     worker.onmessage=e=>done(e.data);
     worker.onerror=e=>{e.preventDefault();fallback()};
     worker.onmessageerror=fallback;
     worker.postMessage({skin,n,pixels},[pixels.buffer]);
   }catch{fallback()}
 }
 function resetBackdrop(id=null){
   playing=id;back='';root.style.removeProperty('--playing-art');
   if(backURL){URL.revokeObjectURL(backURL);backURL=''}
 }
 function current(node){
   if(!node.matches(live)||node.closest('.wheelFace,.gCover'))return false;
   const hero=document.querySelector('.radio>.hero:not(.gCover)>.heroArt,.mainart>.art,#sleeve>.art');
   return !hero||hero===node;
 }
 function backdrop(node,entry){
   if(!current(node)||entry.skin!==root.dataset.skin||playing!==node.dataset.sleeve)return;
   const id=entry.key;
   if(back===id)return;
   back=id;
   const sample=surface(112),ctx=sample.getContext('2d');
   ctx.imageSmoothingEnabled=entry.skin!=='pixel';ctx.drawImage(entry.image,0,0,112,112);
   sample.toBlob(blob=>{
     if(!blob||back!==id||root.dataset.skin!==entry.skin)return;
     const old=backURL;
     backURL=URL.createObjectURL(blob);
     root.style.setProperty('--playing-art','url("'+backURL+'")');
     if(old)URL.revokeObjectURL(old);
   });
 }
 function show(node,entry){
   if(drawn.get(node)===entry)return;
   let canvas=node.querySelector(':scope > canvas.imprint');
   if(!canvas){
     canvas=surface(1);canvas.className='imprint';canvas.setAttribute('aria-hidden','true');
     node.append(canvas);
   }
   drawn.set(node,entry);node.dataset.print=entry.skin;
   if(entry.big)resize.observe(node);
   render(node,canvas,entry);
   backdrop(node,entry);
 }
 const resize=new ResizeObserver(items=>{
   for(const {target:n} of items){
     const result=drawn.get(n),c=n.querySelector(':scope > canvas.imprint');
     if(result&&c)render(n,c,result);
   }
 });
 function render(node,canvas,entry){
   const {skin,image,big}=entry;
   const ratio=big&&skin!=='pixel'?Math.max(1,Math.min(3.6,node.clientWidth/Math.max(1,node.clientHeight))):1;
   const n=image.width,w=Math.round(n*ratio);
   if(canvas.width===w&&canvas.height===n&&canvas.dataset.for===entry.key)return;
   canvas.width=w;canvas.height=n;canvas.dataset.for=entry.key;
   const ctx=canvas.getContext('2d'),left=Math.floor((w-n)/2);
   if(left>0)window.OndiaWings(ctx,image,w,n,left,skin);
   else ctx.drawImage(image,0,0);
 }
 function clear(node){
   resize.unobserve(node);active.delete(node);drawn.delete(node);
   node.querySelector(':scope > canvas.imprint')?.remove();delete node.dataset.print;
 }
 function request(node){
   if(!node.isConnected)return;
   const skin=node.closest('[data-design]')?.dataset.design||root.dataset.skin;
   if(!modes.has(skin)){if(active.has(node)||node.dataset.print)clear(node);return}
   if(current(node)&&playing!==node.dataset.sleeve)resetBackdrop(node.dataset.sleeve);
   const q=source(node,skin,!!node.closest(stage));
   if(!q){
     if(node.dataset.print&&node.dataset.print!==skin)clear(node);
     // Durante un salto, la cara saliente puede reconstruirse antes de que
     // termine el segundo evento de carga para la misma imagen.
     const pending=node.querySelector('img');
     if(pending&&node.closest('.wheelFace,.gCover')){
       const big=!!node.closest(stage),n=skin==='pixel'?(big?80:36):(big?512:88);
       const known=memory.get(skin+'|'+n+'|'+pending.src);
       if(known){active.set(node,known.key);show(node,known)}
     }
     return;
   }
   const key=q.key;
   if(active.get(node)===key){const rendered=drawn.get(node);if(rendered)backdrop(node,rendered);return}
   if(node.dataset.print)clear(node);
   active.set(node,key);
   const hit=memory.get(key);
   if(hit){touch(key,hit);show(node,hit);return}
   const priority=q.big?3:node.matches(live)||node.closest('.wheelFace')?2:node.closest('[data-design]')?1:0;
   let task=work?.key===key?work:queue.get(key);
   if(!task){task={...q,priority,nodes:new Set()};queue.set(key,task)}
   task.priority=Math.max(priority,task.priority);task.nodes.add(node);
   if(!waiting){waiting=true;queueMicrotask(()=>{waiting=false;dispatch()})}
 }
 const visible=new WeakSet();
 const watch=new IntersectionObserver(items=>{
   for(const {target:n,isIntersecting:seen} of items){
     if(seen){visible.add(n);request(n)}
     else{
       visible.delete(n);
       if(!n.closest(stage)&&!n.matches(live)&&!n.closest('.wheelFace')&&active.has(n))clear(n);
     }
   }
 },{rootMargin:'96px 0px'});
 function register(node){
   if(!node.isConnected)return;
   if(node.matches(front))illuminate(node);
   const mode=node.closest('[data-design]')?.dataset.design||root.dataset.skin;
   if(!modes.has(mode)){if(active.has(node)||node.dataset.print)clear(node);watch.unobserve(node);return}
   if(node.closest(stage)||node.matches(live)||node.closest('.wheelFace')||visible.has(node))request(node);
   else watch.observe(node);
 }
 function scan(n,fn){
   if(n.nodeType!==1)return;
   if(n.matches(selector))fn(n);
   else if(!n.matches('svg,canvas,img,path,use,span.ellipsis'))n.querySelectorAll(selector).forEach(fn);
 }
 function forget(n){
   if(n.isConnected)return;
   const k=active.get(n),task=queue.get(k);
   if(task){task.nodes.delete(n);if(!task.nodes.size)queue.delete(k)}
   if(work&&work.key===k)work.nodes.delete(n);
   watch.unobserve(n);resize.unobserve(n);active.delete(n);drawn.delete(n);visible.delete(n);
 }
 document.addEventListener('load',e=>{
   const n=e.target.tagName==='IMG'&&e.target.closest(selector);
   if(n)register(n);
 },true);
 new MutationObserver(list=>{
   for(const m of list){
     for(const n of m.removedNodes){
       if(n.nodeName==='IMG'&&m.target.matches?.(selector)){clear(m.target);register(m.target)}
       scan(n,forget);
     }
     for(const n of m.addedNodes)scan(n,register);
   }
 }).observe(document.body,{childList:true,subtree:true});
 let last=root.dataset.skin;
 new MutationObserver(()=>{
   if(last===root.dataset.skin)return;
   last=root.dataset.skin;resetBackdrop();
   document.querySelectorAll(selector).forEach(register);
 }).observe(root,{attributes:true,attributeFilter:['data-skin']});
 document.querySelectorAll(selector).forEach(register);
})();
