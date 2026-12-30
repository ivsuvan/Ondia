/* Letra sincronizada. La posición que comunica el servicio es la referencia:
   no se inicia un segundo reloj cuando se pausa la pista o entra el DJ. */
'use strict';
window.Lyrics = (() => {
  const clamp = (n,low,high) => Math.min(high,Math.max(low,Number(n)||0));
  const two = n => String(n).padStart(2,'0');
  const stamp = ms => `[${two(Math.floor(ms/60000))}:${two(Math.floor(ms/1000)%60)}.${String(ms%1000).padStart(3,'0')}]`;
  const timeSource = '(?:(\\d{1,2}):(?=\\d{2}:\\d{2}[.,]))?(\\d{1,5}):([0-5]?\\d)(?:[.,:](\\d{1,3}))?';
  const lineTime = new RegExp('\\[\\s*'+timeSource+'\\s*\\]','gy');
  const wordTime = new RegExp('<\\s*'+timeSource+'\\s*>','g');
  const msOf = m => ((Number(m[1])||0)*3600+Number(m[2])*60+Number(m[3]))*1000+Number((m[4]||'').padEnd(3,'0'));

  // Cada marca angular precede a una palabra. Se conservan los espacios y signos.
  function words(line){
    wordTime.lastIndex=0;
    let m,at=0,t=null,pieces=[],text='';
    function add(end){
      if(end>at){
        const part=line.slice(at,end);
        pieces.push({at:t,text:part});
        text+=part;
      }
    }
    while((m=wordTime.exec(line))){
      add(m.index);at=wordTime.lastIndex;t=msOf(m);
    }
    add(line.length);
    // Evitar miles de nodos en una sola línea si el archivo está mal formado.
    return {text:text.trim(),parts:t===null || pieces.length>512?null:pieces};
  }

  function parse(raw){
    let delta=0, gap=false, plain=[], timed=[], expanded=0;
    for(let line of raw.replace(/^\uFEFF/,'').split(/\r\n?|\n/)){
      line=line.trim();
      if(!line){gap=true;continue;}
      let metadata=line.match(/^\[offset\s*:\s*([+-]?\d+)\s*\]/i);
      if(metadata){delta=clamp(metadata[1],-3600000,3600000);line=line.slice(metadata[0].length).trim();}
      if(!line || /^\[(?:ar|al|ti|au|by|re|ve|la|length|artist|title|album|language|id|tool|author|editor|version|source|encoding)\s*:/i.test(line))continue;
      let times=[],at=0,m;
      do{
        lineTime.lastIndex=at;
        m=lineTime.exec(line);
        if(m){times.push(msOf(m));at=lineTime.lastIndex;}
      }while(m && times.length<5000);
      const data=words(line.slice(at).trim());
      if(!times.length && data.parts && data.parts.length && data.parts[0].at!==null)times.push(data.parts[0].at);
      if(!times.length){
        plain.push({text:line,gap});
      }else{
        // Acotar ampliaciones patológicas de etiquetas de repetición.
        expanded+=times.length*line.length;
        if(expanded>2000000 || times.length+timed.length>5000)throw Error('La letra tiene demasiadas marcas de tiempo.');
        for(const ms of times){
          timed.push({ms,text:data.text,parts:data.parts,shift:ms-times[0],gap});
        }
      }
      if(plain.length>5000)throw Error('La letra tiene demasiadas líneas.');
      gap=false;
    }
    if(!timed.some(c=>c.text))return {lines:plain,timed:false,enhanced:false};
    timed.sort((a,b)=>a.ms-b.ms);
    const lines=[];
    let enhanced=false;
    for(const cue of timed){
      cue.ms-=delta;
      cue.shift-=delta;
      let last=lines[lines.length-1];
      if(last && last.ms===cue.ms){
        // Algunas letras incluyen una traducción en el mismo instante.
        if(!last.text)lines[lines.length-1]=cue;
        else if(cue.text && last.text!==cue.text){last.text+='\n'+cue.text;last.parts=null;}
      }else lines.push(cue);
      if(cue.parts && cue.text)enhanced=true;
    }
    return {lines,timed:true,enhanced};
  }

  function currentLine(lines,ms){
    let lo=0,hi=lines.length;
    while(lo<hi){
      let mid=(lo+hi)>>1;
      if(lines[mid].ms<=ms)lo=mid+1;
      else hi=mid;
    }
    return lo-1;
  }


  const paths={
    translate:'<path d="M2 5h12M8 2v3M12 5c0 3-4 9-9 12M5 8c1 3 3 5 6 7m1 6 4.5-12L21 21m-7.5-4h6"/>',
    waveform:'<path d="M3 10v4m4-8v12m5-15v18m5-13v8m4-6v4"/>',
    words:'<path d="M3 5h18M3 10h13M3 15h18M3 20h8"/>',
    clock:'<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
    more:'<path d="M5 12h.2M12 12h.2M19 12h.2" stroke-width="3.6"/>',
    close:'<path d="M6 6l12 12M6 18 18 6"/>',
    edit:'<path d="m4 16 13-13 4 4L8 20l-5 1ZM14 6l4 4"/>',
    file:'<path d="M3 7V5a1 1 0 0 1 1-1h5l2 3h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2ZM3 10h18"/>',
    undo:'<path d="m9 4-6 6 6 6M3 10h12a6 6 0 0 1 6 6v3"/>',
    retry:'<path d="M3 4v6h6M21 20v-6h-6M3.3 10a9 9 0 0 1 16-3M20.7 14a9 9 0 0 1-16 3"/>',
    search:'<circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/>',
    trash:'<path d="M3 6h18M9 6V3h6v3M5 6l1 14h12l1-14M10 10v6M14 10v6"/>',
    disc:'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2"/><path d="M6 12a6 6 0 0 1 6-6m0 12a6 6 0 0 0 6-6"/>',
    save:'<path d="m4 13 5 5L20 6"/>'
  };
  const icon=name=>`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths[name]||''}</svg>`;
  const btn=(key,label,name,cls='')=>`<button type="button" class="ol-btn ${cls}" data-ly="${key}" title="${label}" aria-label="${label}">${name?icon(name):''}${cls.includes('ol-icon')?'':label}</button>`;
  const api=(name,payload)=>window.api.call(name,payload);
  const notify=msg=>{if(msg&&window.toast)window.toast(msg);};
  const privacy='Ondia consulta LRCLIB, Unison y lyrics.ovh con el título y el artista. Los dos primeros también pueden recibir el álbum y la duración. El audio se queda fuera de estas búsquedas.';
  const digits=n=>Number(n||0).toLocaleString('es-ES');
  const label=ms=>ms?(Math.abs(ms)/1000).toLocaleString('es-ES')+' s '+(ms>0?'antes':'después'):'Sin ajuste';
  const position=t=>Math.floor(t/60000)+':'+two(Math.floor(t/1000)%60);
  const motion=()=>!matchMedia('(prefers-reduced-motion: reduce)').matches;
  const callError=()=>notify('No se pudo completar la operación. Vuelve a intentarlo.');
  const drafts=new Map();
  // La etiqueta viene de la configuración nativa, no del idioma del HTML.
  function targetLanguage(){
    let preferred;
    try{preferred=typeof cfg==='object'?cfg.lyricsLanguage:null;}catch{}
    for(const tag of [preferred,navigator.languages?.[0],navigator.language,Intl.DateTimeFormat().resolvedOptions().locale]){
      if(typeof tag!=='string'||!tag||/^und(?:-|$)/i.test(tag))continue;
      try{
        // Preservar la etiqueta exacta elegida por el sistema al devolverla al puente.
        if(Intl.getCanonicalLocales(tag)[0])return tag;
      }catch{}
    }
    return '';
  }
  function languageName(tag){
    if(!tag)return 'el idioma del dispositivo';
    try{return new Intl.DisplayNames(['es'],{type:'language'}).of(tag);}catch{return tag;}
  }
  function annotations(original,parsed){
    // Solo se extrae el texto. Las palabras, las pausas, los saltos y el reloj
    // siguen perteneciendo a la pista original, incluso con versos repetidos.
    if(original.timed!==parsed.timed||original.lines.length!==parsed.lines.length)throw Error('La traducción perdió la sincronía.');
    return original.lines.map((line,i)=>{
      const other=parsed.lines[i];
      if(other.ms!==line.ms||!!line.text!==!!other.text)throw Error('La traducción perdió la sincronía.');
      const source=line.text.trim().normalize().replace(/\s+/gu,' ');
      let text=other.text.trim().normalize().replace(/\s+/gu,' ');
      if(text===source)return '';
      while((text.startsWith('(')&&text.endsWith(')'))||(text.startsWith('（')&&text.endsWith('）'))){
        text=text.slice(1,-1).trim();
      }
      return !text||text===source||'('+text+')'===source?'':'('+text+')';
    });
  }
  function placeNotes(list,nodes,translation,visible,trackTime){
    // Conservar el verso visible al leer manualmente. El seguimiento automático
    // reposiciona la misma línea después de añadir o quitar la segunda fila.
    const top=list.getBoundingClientRect().top;
    const anchor=!trackTime&&nodes.find(row=>row.getBoundingClientRect().bottom>top);
    const y=anchor&&anchor.getBoundingClientRect().top;
    nodes.forEach((row,i)=>{
      const text=translation.notes[i];
      if(!text)return;
      const previous=row.querySelector('.lyric-note');
      if(!visible){previous?.remove();return;}
      if(previous)return;
      const note=document.createElement('span');
      note.className='lyric-note';note.lang=translation.language;note.dir='auto';
      note.textContent=text;
      row.append(note);
    });
    if(anchor)list.scrollTop+=anchor.getBoundingClientRect().top-y;
  }

  let view=null,panel=null,status={},subscribed=false,playhead=0;
  // Se activa desde el reproductor, aunque no se haya abierto la letra.
  function cueNext(){
    const p=window.player;
    if(!p?.lyricIntro||!p.queue?.length)return;
    listen();
    const ids=[];
    for(let n=0;n<Math.min(p.queue.length,5);n++){
      ids.push(p.queue[(p.index+n)%p.queue.length]);
    }
    api('lyricCues',{ids}).catch(()=>{});
  }
  function listen(){
    if(subscribed)return;
    subscribed=true;
    window.api.on('lyricCue',({id,ms})=>{
      const p=window.player;
      if(!p?.lyricIntro||!id||!Number.isInteger(ms))return;
      if(ms<0)delete p.lyricIntro[id];
      else p.lyricIntro[id]=ms;
      if(p.track?.id===id)window.dispatchEvent(new Event('lyricIntro'));
    });
    window.api.on('lyricStatus',data=>{
      status=data;
      if(panel?.isConnected)paintSettings();
      if(view?.root.isConnected)view.status();
    });
    window.api.on('lyricChanged',data=>{
      if(view?.root.isConnected&&view.id===data.id)view.receive(data);
    });
  }
  function tick(ms){
    playhead=Math.max(0,Number(ms)||0);
    if(view?.root.isConnected)view.sync();
  }
  function unmount(){
    if(!view)return;
    view.destroy();view=null;
  }
  function mount(container,track){
    if(!container)return;
    if(view?.id===track?.id&&view?.root?.parentNode===container)return;
    unmount();listen();
    const root=document.createElement('div');
    root.className='olyrics';
    container.replaceChildren(root);
    if(!track?.id){
      root.innerHTML=`<div class="ol-empty">${icon('disc')}<h3>Elige una canción</h3><p>La letra aparecerá aquí cuando empiece la música.</p></div>`;
      return;
    }
    const id=track.id,controller=new AbortController(),signal=controller.signal;
    let data={},lines=[],nodes=[],timed=false,enhanced=false,size=30,offset=0,current=-2;
    let follow=true,resumeTimer=0,pending='get',editing='',marks=[],deferred=null,request=0;
    let original=null,translation=null,translatedView=false,translationJob='';
    const find=selector=>root.querySelector(selector);
    root.innerHTML=`<div class="ol-head">
      <div class="ol-meta"><strong dir="auto"></strong><small dir="auto"></small></div>
      <div class="ol-tools">
        ${btn('translate','Traducir','translate')}
        <button type="button" class="ol-btn ol-type" data-ly="smaller" title="Reducir letra" aria-label="Reducir letra">A−</button>
        <button type="button" class="ol-btn ol-type" data-ly="larger" title="Ampliar letra" aria-label="Ampliar letra">A+</button>
        ${btn('menu','Opciones de letra','more','ol-icon')}
      </div>
    </div>
    <div class="ol-stage">
      <div class="ol-scroll" tabindex="0" role="region" aria-label="Letra de la canción"></div>
      <div class="ol-empty" hidden></div>
      <div class="ol-follow" hidden>${btn('follow','Seguir la letra','waveform','ol-dark')}</div>
    </div>
    <div class="ol-foot"></div>
    <input class="ol-file" type="file" accept=".lrc,.txt,text/plain" hidden>
    <div class="ol-overlay" hidden><div class="ol-box" role="dialog" aria-modal="true" aria-labelledby="ol-dialog-title"></div></div>`;
    find('.ol-meta strong').textContent=track.title||'Sin título';
    find('.ol-meta small').textContent=track.artist||'';
    const list=find('.ol-scroll'),empty=find('.ol-empty'),foot=find('.ol-foot'),layer=find('.ol-overlay'),box=find('.ol-box');
    const still=()=>!signal.aborted&&view?.root===root;
    function remember(){
      if(editing==='mark'&&marks.length)drafts.set(id,{text:data.text,marks:[...marks]});
      if(editing==='editor'&&find('textarea'))drafts.set(id,{draft:find('textarea').value});
      if(drafts.size>5)drafts.delete(drafts.keys().next().value);
    }
    const observer=new ResizeObserver(()=>{if(follow&&still())center(false);});
    observer.observe(list);
    function destroy(){
      cancelTranslation();
      remember();controller.abort();observer.disconnect();
      clearTimeout(resumeTimer);root.remove();
    }
    function center(animate){
      const row=nodes[Math.max(0,current)];
      if(!row||!list.clientHeight||!(timed||editing==='mark'))return;
      list.scrollTo({top:row.offsetTop+Math.min(row.offsetHeight*.5,list.clientHeight*.25)-list.clientHeight*.43,behavior:animate&&motion()?'smooth':'instant'});
    }
    function resume(){
      clearTimeout(resumeTimer);
      follow=true;find('.ol-follow').hidden=true;center(true);
    }
    function suspend(){
      if(!(timed||editing==='mark'))return;
      follow=false;find('.ol-follow').hidden=false;
      clearTimeout(resumeTimer);resumeTimer=setTimeout(resume,6500);
    }
    function highlight(i,ms){
      if(i!==current){
        const before=current,old=nodes[before],row=nodes[i];
        if(old){
          old.classList.remove('ol-current');old.removeAttribute('aria-current');
          if(lines[before].parts)old.firstElementChild.textContent=lines[before].text;
        }
        current=i;
        if(row){
          row.classList.add('ol-current');row.setAttribute('aria-current','true');
          const line=lines[i];
          if(line.parts&&line.text&&editing!=='mark'){
            const source=row.firstElementChild;
            source.replaceChildren();
            for(const word of line.parts){
              if(word.at===null)source.append(word.text);
              else{
                const span=document.createElement('span');
                span.className='ol-word';span.dataset.time=String(word.at+line.shift);
                span.textContent=word.text;source.append(span);
              }
            }
          }
        }
        if(follow)center(before!==-2);
      }
      if(nodes[i]&&lines[i].parts)for(const word of nodes[i].firstElementChild.children)word.classList.toggle('ol-sung',Number(word.dataset.time)<=ms);
    }
    function sync(){
      if(editing==='mark'){
        highlight(Math.min(marks.length,lines.length-1),playhead);
        const t=find('.ol-currentTime');
        const text=position(playhead);if(t&&t.textContent!==text)t.textContent=text;
      }else if(timed){
        const ms=playhead+offset;
        highlight(currentLine(lines,ms),ms);
      }
    }
    function style(){
      root.style.setProperty('--ol-size',size+'px');
      find('[data-ly="smaller"]').disabled=size<=16;
      find('[data-ly="larger"]').disabled=size>=48;
      if(follow)center(false);
    }
    function noLyrics(){
      if(lines.length)return;
      const demo=track.src==='demo',working=pending||['busy','manual'].includes(status.phase)&&status.id===id;
      let title='Añade la letra',note='Abre un archivo LRC para seguir cada verso. Si tienes el texto, puedes marcar los tiempos al escuchar.';
      if(demo){title='Pista instrumental';note='Esta canción de muestra no tiene letra. Puedes escribir la tuya y marcar cada verso al ritmo de la música.';}
      else if(working){title=pending==='get'?'Leyendo la letra…':'Buscando la letra…';note='Cuando esté lista se guardará en este Mac.';}
      else if(data.error){title='Búsqueda pendiente';note=data.error;}
      else if(data.removed){title='Copia eliminada';note='Puedes buscar otra versión o importar tu propio archivo LRC o TXT.';}
      else if(data.missing){title='Sin coincidencia';note='No hemos encontrado la letra de esta edición. Puedes volver a buscarla o añadirla tú.';}
      else if(status.phase==='wifi'){title='Esperando al wifi';note='Ondia reanudará las descargas al detectar wifi. También puedes buscar esta letra ahora.';}
      else if(data.pending&&status.mode!=='off'){title='Letra en espera';note='Ondia buscará la letra en segundo plano. También puedes importarla desde tu Mac.';}
      const stamp=String(!!working)+String(demo);
      if(empty.dataset.mode!==stamp){
        empty.dataset.mode=stamp;
        empty.innerHTML=`<div class="ol-illustration ${working?'ol-busy':''}">${icon('waveform')}</div><h3 role="status"></h3><p></p><div class="ol-actions">
          ${demo||working?'':btn('lookup','Buscar letra','search','ol-primary')}
          ${btn('import','Abrir archivo','file',demo||working?'ol-primary':'')}
          ${btn('editor','Pegar texto','edit')}</div>`;
      }
      empty.querySelector('h3').textContent=title;
      empty.querySelector('p').textContent=note;
    }
    function bottom(){
      if(editing==='mark'){
        const done=marks.length===lines.length;
        foot.innerHTML=`<div class="ol-mark-info"><b>${marks.length} de ${lines.length}</b><span>${done?'Tiempos listos':'Marca el verso al oírlo'}</span><span class="ol-currentTime"></span></div>
          ${btn('cancelMark','Cancelar')+btn('undo','Deshacer marca','undo','ol-icon')+btn('mark',done?'Guardar':'Marcar',done?'save':'clock','ol-primary')}`;
        find('[data-ly="undo"]').disabled=!marks.length;
        find('[data-ly="mark"]').disabled=!!pending;
        return;
      }
      foot.innerHTML=`<div class="ol-info">
        <span class="ol-type-label">${icon(timed?'waveform':'words')}${timed?enhanced?'Por palabras':'Al ritmo':'Texto'}</span>
        <span class="ol-credit"></span></div>
        ${timed?btn('adjust',offset?label(offset):'Ajustar tiempo','clock'):translatedView?'':btn('startMark','Sincronizar','clock')}`;
      const credit=find('.ol-credit');
      if(data.credit){
        credit.innerHTML=`<button type="button" data-ly="song">Lyrics from Unison</button><span> · </span><button type="button" data-ly="curator"></button>`;
        credit.lastChild.textContent=data.credit.name;
      }else credit.textContent=data.source||'';
    }
    function translateButton(){
      const b=find('[data-ly="translate"]');
      const label=translationJob?'Cancelar':translatedView?'Ocultar':translation?'Mostrar':'Traducir';
      b.title=translationJob?'Traduciendo. Cancelar traducción':translatedView?'Ocultar traducción':translation?'Mostrar traducción':'Traducir letra';
      b.setAttribute('aria-label',b.title);
      b.innerHTML=icon('translate')+label;
    }
    function cancelTranslation(){
      if(!translationJob)return;
      api('writerCancel',{request:translationJob}).catch(()=>{});
      translationJob='';translateButton();
    }
    function showTranslation(enabled){
      if(!translation||!original||editing||pending)return;
      translatedView=enabled;
      placeNotes(list,nodes,translation,enabled,timed&&follow);
      translateButton();bottom();
      if(timed&&follow)center(false);
    }
    async function translate(){
      if(!original||pending||editing||translationJob)return;
      const language=targetLanguage(),confirmation=find('.ol-confirm');
      if(!language)return notify('No se pudo determinar el idioma del Mac.');
      if(!confirmation||confirmation.dataset.provider!==WriterPanel.provider()||confirmation.dataset.target!==language)return dialog('translate');
      const before=original;
      dismiss();
      if(before!==original)return notify('La letra ha cambiado. Vuelve a pedir la traducción.');
      if(translation?.language===language)return showTranslation(true);
      const job=translationJob=crypto.randomUUID();
      translateButton();
      try{
        const reply=await api('writer',{kind:'translateLyrics',id,language,request:job,provider:WriterPanel.provider()});
        if(!still()||translationJob!==job||pending||editing||original!==before)return;
        if(reply?.id!==id||reply?.request!==job||reply?.language!==language||typeof reply?.text!=='string')throw Error('La traducción no está completa.');
        const parsed=parse(reply.text);
        if(language!==targetLanguage())return notify('El idioma ha cambiado. Vuelve a pedir la traducción.');
        translation={notes:annotations(original,parsed),language};
        showTranslation(true);
        if(!translation.notes.some(Boolean))notify('La traducción coincide con la letra original.');
      }catch(e){if(still()&&translationJob===job)notify(e.message);}
      finally{if(still()&&translationJob===job){translationJob='';translateButton();}}
    }
    function render(){
      const marking=editing==='mark';
      current=-2;follow=true;clearTimeout(resumeTimer);
      find('.ol-follow').hidden=true;
      list.hidden=!lines.length;empty.hidden=!!lines.length;foot.hidden=!lines.length;
      find('.ol-tools').hidden=!lines.length||marking;
      translateButton();
      style();
      list.classList.toggle('ol-timed',timed||marking);
      list.classList.toggle('ol-marking',marking);
      const frag=document.createDocumentFragment();
      nodes=lines.map((cue,i)=>{
        const btn=document.createElement(timed&&!marking?'button':'div');
        btn.className='ol-line'+(cue.gap?' ol-gap':'');
        btn.dir='auto';
        const source=document.createElement('span');
        source.className='lyric-source';source.dir='auto';source.textContent=cue.text||'♪';
        btn.append(source);
        if(timed&&!marking){
          btn.type='button';btn.dataset.ly='cue';btn.dataset.index=String(i);
          btn.title='Ir a '+position(Math.max(0,cue.ms-offset));
        }
        frag.appendChild(btn);return btn;
      });
      list.replaceChildren(frag);list.scrollTop=0;
      if(lines.length){
        delete empty.dataset.mode;empty.replaceChildren();bottom();
      }else{
        foot.replaceChildren();noLyrics();
      }
      sync();
    }
    function receive(next,force=false){
      if(!still()||!next||next.id!==id)return;
      if(next.text!==data.text)cancelTranslation();
      if(!force&&(editing||!layer.hidden||pending&&pending!=='get')){deferred=next;return;}
      if(!force&&pending==='get'){pending='';request++;}
      if(!force&&next.text===data.text&&next.source===data.source){
        data=next;noLyrics();return;
      }
      let parsed;
      try{parsed=parse(next.text||'');}
      catch(e){notify(e.message);parsed=parse('');}
      data=next;
      original=parsed;translation=null;translatedView=false;
      lines=parsed.lines;timed=parsed.timed;enhanced=parsed.enhanced;
      size=clamp(next.size||30,16,48);offset=clamp(next.offset,-30000,30000);
      editing='';marks=[];deferred=null;layer.hidden=true;box.replaceChildren();
      const draft=drafts.get(id);
      if(draft?.marks&&!timed&&draft.text===next.text){
        marks=draft.marks;editing='mark';
      }
      render();
    }
    function dismiss(){
      if(editing==='editor'){remember();editing='';}
      box.replaceChildren();layer.hidden=true;
      if(deferred&&!editing&&!pending)receive(deferred,true);
    }
    async function perform(action,args={}){
      cancelTranslation();
      const number=++request;
      pending=action==='lyricGet'?'get':action;
      if(pending==='lyricLookup')notify('Buscando la letra…');
      noLyrics();
      const save=find('[data-ly="save"]');if(save)save.disabled=true;
      try{
        const result=await api(action,{id,...args});
        if(!still()||request!==number)return;
        pending='';
        if(!result)throw new Error('No hay respuesta');
        if(result.error&&action==='lyricLookup'){notify(result.error);noLyrics();return;}
        // Al abrir un archivo o empezar a escribir durante una búsqueda, no
        // cerrar el editor cuando la consulta en segundo plano termine.
        if((action==='lyricGet'||action==='lyricLookup')&&(editing||!layer.hidden)){
          if(!deferred||action==='lyricLookup')deferred=result;
          noLyrics();return;
        }
        if(action==='lyricSave'||action==='lyricForget')drafts.delete(id);
        receive(action==='lyricGet'&&deferred?deferred:result,true);
        if(action==='lyricSave')notify('Letra guardada en este Mac.');
      }catch{
        if(!still()||request!==number)return;
        pending='';if(save)save.disabled=false;
        if(editing==='mark')bottom();
        noLyrics();
        notify(action==='lyricSave'?'Comprueba el texto y su tamaño. Se admiten hasta 512 KiB.':'No se pudo leer la letra.');
      }
    }
    function dialog(name,text){
      let title='',content='';
      const primary=(key,label,name='')=>btn(key,label,name,'ol-primary');
      if(name==='menu'){
        title='Opciones de letra';
        content=`<div class="ol-options">
          ${lines.length&&!translationJob?btn('toggleNotes',translatedView?'Ocultar traducción':translation?'Mostrar traducción':'Traducir letra','translate'):''}
          ${timed?btn('adjust','Ajustar sincronización','clock'):translatedView?'':btn('startMark','Marcar cada verso','clock')}
          ${btn('editor',translatedView?'Editar la letra original':'Editar la letra','edit')+btn('import','Abrir un archivo LRC o TXT','file')}
          ${track.src==='demo'?'':btn('lookup','Buscar otra versión','search')}
          ${data.text?btn('forget','Quitar copia guardada','trash','ol-danger'):''}</div>`;
      }else if(name==='translate'){
        title='Traducir letra';
        const writer=WriterPanel.providerName();
        content=writer?`<p class="ol-confirm"></p>
          <p>Al confirmar, Ondia enviará el texto de la letra a ${writer}. ${writer==='ChatGPT'?'Cuenta para el uso de tu plan.':'El uso de su API puede tener coste.'}</p>
          <div class="ol-actions">${primary('confirmLanguage','Traducir','translate')}</div>`
          :'<p>Conecta y elige un guionista en Mi DJ → Cuentas y uso para traducir.</p>';
      }else if(name==='editor'){
        cancelTranslation();
        editing='editor';
        title=typeof text==='string'?'Importar letra':data.text?'Editar letra':'Añadir letra';
        content=`<textarea spellcheck="false" aria-label="Texto de la canción" placeholder="Pega o escribe la letra, con o sin marcas de tiempo."></textarea>
          <p>Guarda una copia en Ondia. El archivo original se conserva.</p>
          <div class="ol-actions">${btn('import','Abrir LRC o TXT','file')+primary('save','Guardar','save')}</div>`;
      }else if(name==='adjust'){
        title='Ajustar sincronización';
        content=`<p>Si la letra aparece tarde, adelántala. El ajuste solo se aplica a esta canción.</p>
          <div class="ol-adjust">${btn('early','Adelantar 0,5 s')}<b></b>${btn('late','Retrasar 0,5 s')}</div>
          <div class="ol-actions">${btn('reset','Restablecer','undo')+primary('close','Listo')}</div>`;
      }else if(name==='lookup'){
        title='Buscar en internet';
        content=`<p>${privacy}</p>${data.text?'<p>Si hay una coincidencia, se sustituirá la copia guardada.</p>':''}
          <div class="ol-actions">${btn('close','Cancelar')+primary('search','Buscar letra','search')}</div>`;
      }else if(name==='forget'){
        title='¿Quitar la letra guardada?';
        content=`<p>Se quitará la copia de Ondia para esta canción. Podrás añadir otra desde el Mac o buscarla de nuevo.</p>
          <div class="ol-actions">${btn('close','Cancelar')+primary('remove','Quitar copia','trash')}</div>`;
      }else if(name==='discard'){
        title='¿Descartar las marcas?';
        content=`<p>Perderás los tiempos que acabas de marcar. El texto se conservará.</p>
          <div class="ol-actions">${btn('close','Seguir marcando')+primary('discard','Descartar')}</div>`;
      }
      box.innerHTML=`<div class="ol-dialog-head"><h3 id="ol-dialog-title">${title}</h3>${btn('close','Cerrar','close','ol-icon')}</div>${content}`;
      layer.hidden=false;
      if(name==='translate'&&find('.ol-confirm')){
        const confirmation=find('.ol-confirm'),language=targetLanguage();
        confirmation.dataset.target=language;
        confirmation.dataset.provider=WriterPanel.provider();
        confirmation.textContent='Verás la traducción en '+languageName(language)+' debajo de cada verso.';
      }
      if(name==='adjust')adjust();
      if(name==='editor'){
        const textarea=find('textarea');
        textarea.value=text??drafts.get(id)?.draft??data.text??'';
        textarea.focus();
      }else find('.ol-box button').focus();
    }
    function adjust(){
      find('.ol-adjust b').textContent=label(offset);
      find('[data-ly="early"]').disabled=offset>=30000;
      find('[data-ly="late"]').disabled=offset<=-30000;
    }
    function prefs(){
      api('lyricPrefs',{id,offset,size}).catch(callError);
    }
    function click(event){
      if(event.target===layer){dismiss();return;}
      const button=event.target.closest('button[data-ly]');
      if(!button||button.disabled)return;
      const name=button.dataset.ly;
      switch(name){
      case 'cue':{
        const t=event.target.closest('.ol-word')?.dataset.time;
        const ms=Math.max(0,Number(t??lines[Number(button.dataset.index)].ms)-offset);
        window.player.seek(track.duration?Math.min(ms,track.duration):ms);tick(ms);resume();break;
      }
      case 'smaller':case 'larger':
        size=clamp(size+(name==='larger'?2:-2),16,48);style();prefs();break;
      case 'early':case 'late':case 'reset':
        offset=name==='reset'?0:clamp(offset+(name==='early'?500:-500),-30000,30000);
        adjust();bottom();sync();prefs();break;
      case 'close':dismiss();break;
      case 'toggleNotes':case 'translate':
        if(!layer.hidden)dismiss();
        if(translationJob)cancelTranslation();
        else if(translation&&(translatedView||translation.language===targetLanguage()))showTranslation(!translatedView);
        else dialog('translate');
        break;
      case 'confirmLanguage':translate();break;
      case 'menu':case 'editor':case 'adjust':case 'forget':case 'lookup':dialog(name);break;
      case 'search':dismiss();perform('lyricLookup');break;
      case 'remove':dismiss();perform('lyricForget');break;
      case 'import':find('.ol-file').click();break;
      case 'save':{
        const text=find('textarea').value.trim();
        if(!text||new Blob([text]).size>524288)return notify('Añade texto de hasta 512 KiB.');
        try{if(!parse(text).lines.length)return notify('No hemos encontrado versos en el texto.');}
        catch(e){return notify(e.message);}
        perform('lyricSave',{text,reset:!data.text});break;
      }
      case 'startMark':
        if(translatedView)break;
        cancelTranslation();
        dismiss();
        if(!timed&&lines.length){editing='mark';marks=[];render();find('[data-ly="mark"]').focus();}
        break;
      case 'mark':{
        if(marks.length>=lines.length){
          const text=lines.map((line,i)=>stamp(marks[i])+line.text).join('\n');
          perform('lyricSave',{text,reset:true});button.disabled=true;
          return;
        }
        const t=Math.round(playhead);
        if(marks.length&&t<=marks.at(-1))return notify('Avanza más allá del verso anterior o deshaz su marca.');
        marks.push(t);bottom();sync();resume();
        find('[data-ly="mark"]').focus();break;
      }
      case 'undo':marks.pop();bottom();sync();resume();break;
      case 'cancelMark':if(marks.length){dialog('discard');break;}
        // Al cancelar sin tiempos no hay nada que descartar.
      case 'discard':
        editing='';marks=[];drafts.delete(id);dismiss();render();break;
      case 'song':case 'curator':api('lyricOpen',{id,kind:name}).catch(callError);break;
      case 'follow':resume();break;
      }
    }
    function keydown(event){
      if(event.key==='Escape'&&!layer.hidden){
        event.preventDefault();event.stopPropagation();dismiss();return;
      }
      if(!layer.hidden&&event.key==='Tab'){
        const options=Array.from(box.querySelectorAll('button:not(:disabled), textarea'));
        if(event.shiftKey&&document.activeElement===options[0]){
          options.at(-1)?.focus();event.preventDefault();
        }else if(!event.shiftKey&&document.activeElement===options.at(-1)){
          options[0]?.focus();event.preventDefault();
        }
      }
      if(editing==='editor'&&event.key==='Enter'&&event.metaKey){
        event.preventDefault();find('[data-ly="save"]').click();
      }
      if(event.target.closest('textarea'))event.stopPropagation();
    }
    async function importText(event){
      const file=event.target.files?.[0];
      if(!file)return;
      event.target.value='';
      if(file.size>524288||!/\.(txt|lrc)$/i.test(file.name))return notify('Elige un archivo LRC o TXT de hasta 512 KiB.');
      try{
        const bytes=new Uint8Array(await file.arrayBuffer());
        let encoding='utf-8',text;
        if(bytes[0]===255&&bytes[1]===254)encoding='utf-16le';
        else if(bytes[0]===254&&bytes[1]===255)encoding='utf-16be';
        try{text=new TextDecoder(encoding,{fatal:true}).decode(bytes);}
        catch{text=new TextDecoder('windows-1252').decode(bytes);}
        if(!text.trim()||text.includes('\0'))throw new Error();
        if(still())dialog('editor',text);
      }catch{notify('No hemos podido abrir el archivo de letra.');}
    }
    view={id,root,receive,sync,destroy,status:noLyrics};
    root.addEventListener('click',click,{signal});
    root.addEventListener('keydown',keydown,{signal});
    list.addEventListener('wheel',suspend,{signal,passive:true});
    list.addEventListener('keydown',event=>{if(/^(ArrowUp|ArrowDown|PageUp|PageDown|Home|End)$/.test(event.key))suspend();},{signal});
    list.addEventListener('pointerdown',event=>{if(event.target===list)suspend();},{signal});
    find('.ol-file').addEventListener('change',importText,{signal});
    render();perform('lyricGet');
  }

  const modes=[['all','Siempre'],['wifi','Solo wifi'],['off','Nunca']];
  const states={off:'Descargas desactivadas',wifi:'Esperando al wifi',busy:'Buscando letras',manual:'Búsqueda manual',loading:'Leyendo la biblioteca',paused:'Búsqueda en pausa'};
  function paintSettings(){
    if(!panel?.isConnected)return;
    const find=s=>panel.querySelector(s);
    const s=status,ready=s.ready||0,total=s.total||0;
    find('.ol-count').textContent=digits(ready)+' de '+digits(total);
    find('progress').max=total||1;find('progress').value=ready;
    const phase=states[s.phase]||(!total?'Añade música en Fuentes':s.waiting?'Búsquedas pendientes':s.missing?'Búsqueda completada':'Biblioteca al día');
    find('.ol-status').textContent=phase+(s.current?' · '+s.current:'');
    for(const [name,n] of Object.entries({timed:s.timed,plain:ready-(s.timed||0),waiting:s.waiting,missing:s.missing})){
      find('[data-stat="'+name+'"]').textContent=digits(n);
    }
    for(const [mode] of modes)find('[data-mode="'+mode+'"]').setAttribute('aria-pressed',mode===s.mode?'true':'false');
    find('[data-ly="retry"]').hidden=!s.retryable||s.mode==='off';
    find('[data-ly="retry"]').disabled=s.phase==='wifi'||s.phase==='paused';
  }
  function settings(container){
    if(!container)return;
    listen();
    const card=panel=document.createElement('section');
    card.className='ol-settings';
    card.innerHTML=`<div class="ol-setting-title"><h3>Letras sin conexión</h3><span class="ol-count"></span></div>
      <progress aria-label="Canciones con letra"></progress>
      <div class="ol-stats">${[['timed','Al ritmo'],['plain','Solo texto'],['waiting','Pendientes'],['missing','Sin letra']].map(([key,title])=>`<div><b data-stat="${key}">0</b>${title}</div>`).join('')}</div>
      <div class="ol-settings-line"><b>Descarga automática</b><div class="ol-modes" role="group" aria-label="Descarga automática">
        ${modes.map(([mode,label])=>`<button type="button" data-mode="${mode}">${label}</button>`).join('')}
      </div></div>
      <div class="ol-settings-line"><span role="status" class="ol-status"></span>${btn('retry','Volver a buscar','retry')}</div>
      <p>Ondia da prioridad a la canción que suena y conserva tus cambios. ${privacy}</p>`;
    container.replaceChildren(card);
    card.addEventListener('click',async event=>{
      const button=event.target.closest('button');
      if(!button||button.disabled)return;
      const mode=button.dataset.mode;
      try{
        const result=await api(mode?'lyricMode':'lyricRetry',{mode});
        if(!mode)notify('Nueva búsqueda programada.');
        if(result){status=result;paintSettings();}
      }catch{callError();}
    });
    api('lyricStatus',{}).then(s=>{if(s&&panel===card){status=s;paintSettings();}}).catch(callError);
  }
  return {mount,unmount,tick,settings,cueNext};
})();
