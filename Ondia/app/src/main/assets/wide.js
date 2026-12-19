/* Cambia solo la distribución al girar, plegar o redimensionar. No se monta
   de nuevo la vista ni se interrumpe el audio, el foco o la cola. */
(()=>{
 const body=document.body, main=document.getElementById('main');
 const layout=()=>{
  const w=document.documentElement.clientWidth,h=document.documentElement.clientHeight;
  const format=w<560?'phone':w>=h*1.19?'wide':w>=640&&w>=h*.83?'book':'portrait';
  if(body.dataset.layout!==format)body.dataset.layout=format;
 };
 layout();
 let request;
 function resize(){
  layout();
  cancelAnimationFrame(request);
  request=requestAnimationFrame(()=>{
    const input=document.activeElement;
    if(input?.matches('input:not([type=range]), textarea, select, [contenteditable=true]')){
      const r=input.getBoundingClientRect();
      if(r.bottom>innerHeight||r.top<0||main.contains(input)&&r.bottom>main.getBoundingClientRect().bottom)
        input.scrollIntoView({block:'nearest',inline:'nearest'});
    }
    const selected=main.querySelector('.filters .selected');
    if(selected){
      const viewport=selected.parentElement,box=viewport.getBoundingClientRect(),r=selected.getBoundingClientRect();
      if(r.left<box.left||r.right>box.right)viewport.scrollLeft+=r.left-(box.left+(box.width-r.width)/2);
    }
    window.OndiaTitles?.refresh();
  });
 }
 window.addEventListener('resize',resize);
})();
