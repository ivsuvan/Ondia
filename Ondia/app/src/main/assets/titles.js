// Solo los títulos visibles se miden. El texto original sigue siendo el nombre
// accesible de la fila y la animación no duplica el contenido al dar la vuelta.
(() => {
 'use strict';
 const labels = [
   '.nextScene .sceneTitle',
   '.htitle h1', '.dockArt .info > b', '#track-title', '.srow .info > b',
   '.modalSong .info > b', '.ol-meta strong', '.tempoPair .info > small',
   '.radio .marquee', '.miniContent .grow > b', '.ly-title', '.sheetCover .grow > b',
   '.track [data-a=select] .grow > b', '.track [data-a=jump] .grow > b', '.tripJob > .ellipsis', '.tapeName > b',
   '[data-a=tripTurn] .grow > b', '.beatMeter > div > .ellipsis', '.panelInfo .grow > .ellipsis'
 ].join(',');
 const blocked = '.mixWheel,.wheelIn,.wheelOut,.gSliding,.gSong,.gCue';
 const reduced = matchMedia('(prefers-reduced-motion: reduce)');
 const visible = new Set(), pending = new Set(), motions = new WeakMap();
 let frame = 0;

 function stop(el) {
   motions.get(el)?.cancel();
   motions.delete(el);
   // El rodillo utiliza el título original para medir la altura de sus dos caras.
   if (!el.closest(blocked) && !el.querySelector(blocked)) el.classList.remove('songViewport','overlong');
 }
 function overflowsLines(el) {
   const extra = el.scrollHeight - el.clientHeight;
   if (extra <= 1) return false;
   // Las métricas de las fuentes pueden sobrepasar la caja varios píxeles.
   // En los titulares multilínea se trata de un corte si falta una línea real.
   const line = parseFloat(getComputedStyle(el).lineHeight);
   return !line || extra > line * 0.48;
 }
 function measure() {
   frame = 0;
   const batch = [...pending];
   pending.clear();
   // Primero se respeta la maquetación del skin, incluidas dos o tres
   // líneas si caben en Prisma o en una ventana grande.
   batch.forEach(stop);
   const clipped = batch.filter(el =>
     visible.has(el) && el.isConnected && !el.closest(blocked) && !el.querySelector(blocked) &&
     el.clientWidth && (el.scrollWidth > el.clientWidth || overflowsLines(el))
   );
   for (const el of clipped) {
     if (!el.firstElementChild) {
       const span = document.createElement('span');
       span.className = 'songRun';
       span.textContent = el.textContent;
       el.textContent = "";
       el.appendChild(span);
     }
     el.firstElementChild.classList.add('songRun');
     el.classList.add('songViewport');
     if (el.matches('.marquee')) el.classList.add('overlong');
     el.title = el.textContent;
   }
   if (document.hidden || reduced.matches || document.documentElement.hasAttribute('data-deck-touch')) return;
   for (const el of clipped) {
     const span = el.firstElementChild;
     const distance = span.offsetWidth - el.clientWidth;
     if (distance <= 0) continue;
     // En cada extremo, 1,8 s de lectura. Velocidad constante con independencia
     // de la longitud y algo más rápida en titulares grandes.
     const speed = Math.min(51, Math.max(27, parseFloat(getComputedStyle(el).fontSize) * 1.52));
     const duration = 1800 + 1000 * distance / speed;
     const rest = 900 / duration;
     const first = 'translateX(0px)', last = 'translateX(-' + distance + 'px)';
     motions.set(el, span.animate([
       { transform:first }, { transform:first, offset:rest },
       { transform:last, offset:1-rest }, { transform:last }
     ], { duration, delay:900, direction:'alternate', iterations:Infinity }));
   }
 }
 function schedule(el) {
   pending.add(el);
   if (!frame) frame = requestAnimationFrame(measure);
 }
 function refresh() { visible.forEach(schedule); }
 const sizes = new ResizeObserver(entries => entries.forEach(({target}) => schedule(target)));
 const viewport = new IntersectionObserver(entries => {
   for (const { target, isIntersecting } of entries) {
     if (isIntersecting && target.isConnected) {
       visible.add(target);
       sizes.observe(target);
     } else {
       sizes.unobserve(target);
       visible.delete(target);
       pending.delete(target);
       stop(target);
       if (!target.isConnected) viewport.unobserve(target);
     }
   }
 });
 function watch(node) {
   if (node.matches(labels)) viewport.observe(node);
   node.querySelectorAll(labels).forEach(el => viewport.observe(el));
 }
 const changes = new MutationObserver(records => {
   for (const {target,type,attributeName,oldValue,addedNodes} of records) {
     if (type === 'attributes') {
       if (attributeName !== 'class') {
         if (oldValue !== target.getAttribute(attributeName)) refresh();
       } else if (/\b(mixWheel|gSliding)\b/.test(oldValue) !== target.matches('.mixWheel,.gSliding')) {
         for (const el of visible) if (target.contains(el) || el.contains(target)) schedule(el);
       }
       continue;
     }
     const host = target.nodeType === 3 ? target.parentElement : target;
     const title = host?.closest('.songRun')?.parentElement || host;
     if (visible.has(title) && !addedNodes[0]?.classList?.contains('songRun')) {
       if (title.title && !title.closest(blocked) && !title.querySelector(blocked)) title.title = title.textContent;
       schedule(title);
     }
     for (const node of addedNodes) if (node.nodeType === 1 && !node.matches('.songRun,.wheelPort,.wheelIn,.wheelOut,.gSong,.gCue')) watch(node);
   }
 });
 changes.observe(document.body, { childList:true, subtree:true, characterData:true, attributes:true,
   attributeFilter:['class'], attributeOldValue:true });
 changes.observe(document.documentElement, { attributes:true, attributeOldValue:true, attributeFilter:['data-skin','data-deck-touch'] });
 watch(document.body);
 document.addEventListener('visibilitychange', () => {
   if (document.hidden) visible.forEach(el => motions.get(el)?.pause());
   else refresh();
 });
 reduced.addEventListener('change', () => {
   if (!reduced.matches) for (const el of visible) el.scrollLeft = 0;
   refresh();
 });
 document.fonts?.ready.then(refresh);
 window.OndiaTitles = { refresh };
})();
