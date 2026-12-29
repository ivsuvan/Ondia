/* Letra sincronizada. La posición que comunica el servicio es la referencia:
   no se inicia un segundo reloj cuando se pausa la pista o entra el DJ. */
'use strict';
window.LyricView = (() => {
  const offlineTrip=()=>document.documentElement.dataset.journey==='yes';
  const clamp = (n,low,high) => Math.min(high,Math.max(low,Number(n)||0));
  const two = n => String(n).padStart(2,'0');
  const stamp = ms => `[${two(Math.floor(ms/60000))}:${two(Math.floor(ms/1000)%60)}.${String(ms%1000).padStart(3,'0')}]`;
  const timeSource = '(?:(\\d{1,2}):(?=\\d{2}:\\d{2}[.,]))?(\\d{1,5}):([0-5]?\\d)(?:[.,:](\\d{1,3}))?';
  const lineTime = new RegExp('\\[\\s*'+timeSource+'\\s*\\]','gy');
  const wordTime = new RegExp('<\\s*'+timeSource+'\\s*>','g');
  // El crédito viaja con la letra. Los enlaces solo se construyen con identificadores válidos.
  const creditLine=/^\[source:Unison\|([A-Za-z0-9_-]{1,128})\|([A-Za-z0-9_-]{1,128})\|([^\]\r\n|]{1,100})\]\r?\n/;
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

  let view=null,id='',payload={},lines=[],nodes=[],timed=false,enhanced=false,credit=null;
  let previousFocus=null,current=-2,lastTick=0,drag=false,follow=true,followTimer=0,touchY=null;
  let offset=0,size=26,mode='',pending='',editing=false,marks=[],lastSeek=null,refreshWhenFree=false;
  // La etiqueta viene de la configuración nativa, no del idioma del HTML.
  function targetLanguage(){
    let preferred;
    try{preferred=window.Ondia?.lyricsLanguage?.();}catch{}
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

  let original=null,translation=null,translationJob=null,translatedView=false,sequence=0;
  const drafts=new Map();
  const el=sel=>view.querySelector(sel);
  const control=(key,icon,label,cls='')=>`<button type="button" class="ly-icon ${cls}" data-ly="${key}" aria-label="${esc(label)}">${I(icon)}</button>`;
  const action=(key,icon,title,cls='')=>`<button type="button" class="ly-action ${cls}" data-ly="${key}">${icon?I(icon):''}${esc(title)}</button>`;
  const duration=()=>Number(state.duration || (track()||{}).duration || 0);
  const held=()=>!!(state.holding || state.live);
  function tell(key,value){
    cancelTranslation();
    pending=key;
    el('.ly-busy').hidden=false;
    el('.ly-busy-text').textContent=key==='lookupLyrics'?'Buscando la letra…':key==='saveLyrics'?'Guardando…':'Leyendo la letra…';
    send(key,Object.assign({id},value||{}));
  }
  function rememberDraft(){
    if(!editing || !marks.length)return;
    if(drafts.size>=5)drafts.delete(drafts.keys().next().value);
    drafts.set(id,{text:payload.text,marks:marks.slice()});
  }
  function open(){
    if(view || !track())return;
    previousFocus=document.activeElement;
    view=document.createElement('section');
    view.id='lyricView';
    view.setAttribute('role','dialog');
    view.tabIndex=-1;
    view.setAttribute('aria-modal','true');
    view.setAttribute('aria-label','Letra de la canción');
    view.innerHTML=`<div class="ly-projection" aria-hidden="true"></div><div class="ly-frame">
      <div class="ly-head">
        ${control('close','down','Volver al reproductor')}
        <div class="ly-art"></div>
        <div class="grow"><b class="ly-title ellipsis"></b><span class="ly-artist ellipsis"></span></div>
        ${control('options','sliders','Opciones de letra')}
      </div>
      <div class="ly-bar" hidden>
        <div class="ly-mode">${I('wave')}<span></span></div>
        <button data-ly="edit" hidden>Sincronizar</button>
        <span class="ly-readout"></span>
        <button type="button" data-ly="translate" hidden aria-live="polite"></button>
      </div>
      <div class="ly-stage">
        <div class="ly-lines" role="region" aria-label="Versos" tabindex="0"></div>
        <div class="ly-empty" hidden></div>
        <button data-ly="follow" hidden>${I('wave')} Seguir la letra</button>
      </div>
      <div class="ly-credit" hidden></div>
      <div class="ly-edit" hidden></div>
      <div class="ly-bottom">
        <input type="range" min="0" max="1" value="0" step="10" aria-label="Posición en la canción" class="ly-seek">
        <div class="ly-times"><span></span><span></span></div>
        <div class="ly-keys">
          ${control('timing','clock','Ajustar sincronización','ly-minor')}
          ${control('prev','prev','Anterior')}
          ${control('toggle','play','Reproducir','ly-toggle')}
          ${control('next','next','Siguiente')}
          <button data-ly="size" class="ly-icon ly-minor" aria-label="Tamaño de letra">Aa</button>
        </div>
      </div>
    </div>
    <div class="ly-layer" hidden><div class="ly-pop" role="dialog" aria-modal="true" aria-labelledby="ly-heading"></div></div>
    <div class="ly-busy" role="status" hidden>${I('spin')}<span class="ly-busy-text"></span></div>`;
    document.body.appendChild(view);
    $('#shell').setAttribute('aria-hidden','true');
    $('#shell').setAttribute('inert','');
    view.addEventListener('click',click);
    view.addEventListener('keydown',trap);
    let list=el('.ly-lines');
    list.addEventListener('wheel',suspend,{passive:true});
    list.addEventListener('keydown',e=>{if(/^(ArrowUp|ArrowDown|PageUp|PageDown|Home|End)$/.test(e.key))suspend();});
    list.addEventListener('touchstart',e=>{touchY=e.touches[0].clientY;},{passive:true});
    list.addEventListener('touchmove',e=>{if(touchY!==null && Math.abs(e.touches[0].clientY-touchY)>5)suspend();},{passive:true});
    list.addEventListener('touchend',()=>{touchY=null;resumeLater();},{passive:true});
    list.addEventListener('touchcancel',()=>{touchY=null;resumeLater();},{passive:true});
    let slider=el('.ly-seek');
    slider.addEventListener('input',()=>{drag=true;showPosition(+slider.value);});
    slider.addEventListener('change',()=>{drag=false;seek(+slider.value);});
    slider.addEventListener('pointercancel',()=>{drag=false;sync();});
    window.addEventListener('resize',resize);
    send('lyricsOpen',{value:true});
    sync();
    view.focus();
  }
  function close(){
    clearTimeout(followTimer);
    clearTranslation();
    window.removeEventListener('resize',resize);
    rememberDraft();
    view.remove();view=null;
    id='';nodes=[];lines=[];payload={};pending='';mode='';marks=[];lastSeek=null;credit=null;
    $('#shell').removeAttribute('aria-hidden');
    $('#shell').removeAttribute('inert');
    if(previousFocus && document.contains(previousFocus))previousFocus.focus();
    previousFocus=null;
    send('lyricsOpen',{value:false});
  }
  function back(){
    if(!view)return false;
    if(mode)dismissPanel();
    else if(editing)cancelEdit();
    else close();
    return true;
  }
  function trap(event){
    if(event.key!=='Tab')return;
    const buttons=Array.from((mode?el('.ly-pop'):view).querySelectorAll('button:not(:disabled),[tabindex="0"],input:not(:disabled),select:not(:disabled)')).filter(b=>b.offsetWidth);
    if(!buttons.length)return;
    if(event.shiftKey && document.activeElement===buttons[0]){buttons[buttons.length-1].focus();event.preventDefault();}
    else if(!event.shiftKey && document.activeElement===buttons[buttons.length-1]){buttons[0].focus();event.preventDefault();}
  }

  function changeTrack(t){
    clearTranslation();
    if(editing && marks.length){
      rememberDraft();
      toast('Hemos guardado el borrador para cuando vuelvas a este tema en esta sesión.');
    }
    id=t.id;pending='';current=-2;timed=enhanced=drag=editing=refreshWhenFree=false;
    lastSeek=null;nodes=[];lines=[];payload={};marks=[];offset=0;
    follow=true;touchY=null;clearTimeout(followTimer);
    hidePanel();
    el('.ly-title').textContent=t.title||'Sin título';
    el('.ly-artist').textContent=t.artist||'';
    el('.ly-art').innerHTML=cover(t);
    el('.ly-projection').innerHTML=document.documentElement.dataset.skin==='prisma'?cover(t):'';
    el('.ly-lines').textContent='';
    el('.ly-bar').hidden=true;
    credit=null;
    el('.ly-credit').hidden=true;
    el('.ly-credit').textContent='';
    el('.ly-empty').hidden=el('.ly-edit').hidden=el('[data-ly="follow"]').hidden=true;
    el('[data-ly="timing"]').disabled=el('[data-ly="size"]').disabled=true;
    el('[data-ly="options"]').disabled=false;
    editControls();
    tell('lyrics');
  }

  function receive(data){
    if(!view || !data || data.id!==id)return;
    if(data.autoUpdate&&!pending&&payload.text===data.text&&payload.source===data.source)return;
    cancelTranslation();
    if(data.autoUpdate && (editing || mode || (pending && pending!=='lyrics'))){
      refreshWhenFree=true;
      return;
    }
    if(data.autoUpdate && !pending && (payload.custom || (lines.length && !data.text)))return;
    let operation=pending;
    pending='';
    el('.ly-busy').hidden=true;
    if(data.error && !data.text){
      if(!data.autoUpdate && !(operation==='lyrics' && LyricsSync.status(id,data.syncStatus).busy))toast(data.error);
      if(editing)updateEdit();
      if(!lines.length){
        if(operation==='lyrics')payload=data;
        empty();
      }
      return;
    }
    let parsed;
    const raw=String(data.text||''), creditTag=creditLine.exec(raw);
    try{parsed=parse(creditTag?raw.slice(creditTag[0].length):raw);}
    catch(error){
      toast(error.message);
      if(editing)updateEdit();
      else if(!lines.length){payload=data;empty();}
      return;
    }
    hidePanel();
    if(operation==='saveLyrics')toast('Letra sincronizada guardada.');
    payload=data;
    refreshWhenFree=false;
    credit=creditTag;
    const by=el('.ly-credit');
    by.hidden=!credit || !parsed.lines.length;
    by.innerHTML=by.hidden?'':`<button data-ly="song" role="link">Lyrics from Unison</button><span>·</span><button data-ly="curator" role="link" dir="auto">${esc(credit[3])}</button>`;
    by.scrollLeft=0;
    offset=clamp(data.offset,-30000,30000);
    size=clamp(data.size||size,16,40);
    clearTranslation();
    original=parsed;
    lines=parsed.lines;timed=parsed.timed;enhanced=parsed.enhanced;
    marks=[];editing=false;
    if(!timed && drafts.has(id) && drafts.get(id).text===data.text){
      marks=drafts.get(id).marks;
      editing=true;
    }
    drafts.delete(id);
    render();
  }

  function empty(){
    el('.ly-empty').hidden=false;
    el('.ly-empty').innerHTML=`<div class="ly-welcome">
      <div class="ly-badge"></div>
      <h2 role="status"></h2>
      <p></p>
      ${action('import','folder','Abrir archivo','ly-primary')}
      ${action('online','search','Buscar en internet')}
    </div>`;
    updateEmpty();
  }
  function updateEmpty(){
    if(!view || lines.length || el('.ly-empty').hidden)return;
    const info=offlineTrip()
      ?{icon:'lyrics',title:'Letra no disponible',note:'La sesión no incluye la letra de esta canción.'}
      :window.LyricsSync.status(id,payload.syncStatus);
    const badge=el('.ly-welcome .ly-badge');
    if(badge.dataset.icon!==info.icon){
      badge.dataset.icon=info.icon;
      badge.innerHTML=I(info.icon);
    }
    if(el('.ly-welcome h2').textContent!==info.title)el('.ly-welcome h2').textContent=info.title;
    if(el('.ly-welcome p').textContent!==info.note)el('.ly-welcome p').textContent=info.note;
    el('.ly-welcome [data-ly="online"]').hidden=!!info.busy;
  }

  function editControls(){
    const prev=el('[data-ly="prev"]');
    prev.innerHTML=I(editing?'refresh':'prev');
    prev.setAttribute('aria-label',editing?'Volver al principio':'Anterior');
    el('[data-ly="next"]').disabled=editing;
  }

  function updateTranslateButton(){
    const btn=el('[data-ly="translate"]');
    btn.hidden=!lines.length || offlineTrip() || editing;
    if(btn.hidden)return;
    const label=translationJob?'Cancelar':translatedView?'Ocultar':translation?'Mostrar':'Traducir';
    const icon=translationJob?I('spin'):'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 5h12M8 2v3M12 5c0 3-4 9-9 12M5 8c1 3 3 5 6 7m1 6 4.5-12L21 21m-7.5-4h6"/></svg>';
    btn.innerHTML=icon+'<span>'+esc(label)+'</span>';
    btn.setAttribute('aria-label',translationJob?'Traduciendo. Cancelar traducción':translatedView?'Ocultar traducción':translation?'Mostrar traducción':'Traducir letra');
  }
  function cancelTranslation(){
    if(!translationJob)return;
    send('writerCancel',{request:translationJob.request});
    translationJob=null;
    updateTranslateButton();
  }
  function clearTranslation(){
    cancelTranslation();
    original=translation=null;translatedView=false;
  }
  function showTranslation(enabled){
    if(!translation || !original || editing || pending)return;
    const list=el('.ly-lines');
    translatedView=enabled;
    placeNotes(list,nodes,translation,enabled,timed&&follow);
    el('[data-ly="edit"]').hidden=timed||editing||translatedView;
    updateTranslateButton();
    if(timed&&follow)center(false);
  }
  function requestTranslation(){
    if(!original || !lines.length || editing || pending || offlineTrip() || translationJob)return;
    const writer=Collection24.writerInfo();
    const language=targetLanguage(),confirmation=el('.ly-confirm');
    if(!language)return toast('No se pudo determinar el idioma del dispositivo.');
    if(!writer.ready||writer.name!==confirmation?.dataset.provider||language!==confirmation.dataset.target)return panel('translate');
    hidePanel();
    if(refreshWhenFree){
      refreshAfterDialog();
      toast('La letra ha cambiado. Vuelve a pedir la traducción.');
      return;
    }
    if(translation && translation.language===language){showTranslation(true);return;}
    translationJob={id,language,provider:writer.name,request:'ly-'+Date.now()+'-'+(++sequence)};
    updateTranslateButton();
    send('translateLyrics',translationJob);
  }
  function translated(data){
    if(!view || !translationJob || !data || data.request!==translationJob.request ||
        data.id!==id || data.id!==translationJob.id || !track() || track().id!==id)return;
    const job=translationJob;
    translationJob=null;
    updateTranslateButton();
    if(editing || pending || offlineTrip() || !original)return;
    if(data.error)return toast(data.error);
    if(data.language!==job.language || typeof data.text!=='string')return toast('No se pudo leer la traducción.');
    try {
      const parsed=parse(data.text.replace(creditLine,''));
      if(job.language!==targetLanguage())return toast('El idioma ha cambiado. Vuelve a pedir la traducción.');
      translation={notes:annotations(original,parsed),language:job.language};
      showTranslation(true);
      if(!translation.notes.some(Boolean))toast('La traducción coincide con la letra original.');
    }catch(error){toast('No se pudo sincronizar la traducción. Conservamos la letra original.');}
  }
  function render(){
    current=-2;follow=true;
    el('[data-ly="follow"]').hidden=true;
    el('.ly-bar').hidden=!lines.length;
    el('.ly-empty').hidden=!!lines.length;
    el('.ly-edit').hidden=!editing;
    el('[data-ly="edit"]').hidden=timed || editing || translatedView;
    el('.ly-mode span').textContent=editing?'Marcar versos':timed?(enhanced?'Por palabras':'Sincronizada'):'Solo texto';
    updateTranslateButton();
    el('[data-ly="timing"]').disabled=!timed;
    el('[data-ly="size"]').disabled=!lines.length;
    editControls();
    el('[data-ly="options"]').disabled=editing;
    el('.ly-readout').textContent='';
    view.style.setProperty('--ly-size',size+'px');
    let list=el('.ly-lines');
    list.classList.toggle('ly-timed',timed||editing);
    list.classList.toggle('ly-marking',editing);
    list.innerHTML=lines.map((c,i)=>{
      const tag=timed?'button':'div';
      const mark=timed&&['cinta','cyber'].includes(document.documentElement.dataset.skin)?' data-mark="'+fmt(Math.max(0,c.ms))+'"':'';
      return `<${tag}${mark} class="ly-line${c.gap?' ly-gap':''}"${timed?' data-ly="cue" data-index="'+i+'"':''}><span dir="auto" class="lyric-source">${c.text?esc(c.text):'<span aria-label="Instrumental">♪</span>'}</span></${tag}>`;
    }).join('');
    nodes=Array.from(list.children);
    list.scrollTop=0;
    if(!lines.length)empty();
    if(editing){
      el('.ly-edit').innerHTML=`<p>Al oír el verso destacado, toca «Marcar».</p>
        <div>${action('cancel','','Cancelar')}${action('undo','','Deshacer')}${action('mark','','Marcar','ly-primary')}</div>`;
    }
    resize();
    sync();
  }
  function resize(){
    if(!view || !nodes.length)return;
    let list=el('.ly-lines'), height=list.parentNode.clientHeight, space=Math.round(height*.41);
    list.style.paddingTop=timed||editing?space+'px':'12px';
    list.style.paddingBottom=timed||editing?Math.max(0,height-space)+'px':'35px';
    if(follow && (timed||editing))center(false);
  }
  const motion=()=>!window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  function center(animate){
    const row=nodes[clamp(current,0,nodes.length-1)];
    if(!row)return;
    const list=el('.ly-lines');
    const y=row.offsetTop+Math.min(row.offsetHeight*.5,list.clientHeight*.28)-list.clientHeight*.44;
    if(animate && motion() && list.scrollTo)list.scrollTo({top:y,behavior:'smooth'});
    else list.scrollTop=y;
  }
  function resumeLater(){
    clearTimeout(followTimer);
    if(view && !follow && touchY===null)followTimer=setTimeout(resume,6500);
  }
  function suspend(){
    if(!timed && !editing)return;
    follow=false;
    el('[data-ly="follow"]').hidden=false;
    resumeLater();
  }
  function resume(){
    if(!view)return;
    clearTimeout(followTimer);
    follow=true;
    el('[data-ly="follow"]').hidden=true;
    if(timed||editing)center(true);
  }
  function highlight(i,ms,animate=true){
    if(i!==current){
      const old=nodes[current],row=nodes[i];
      if(old){
        old.classList.remove('ly-current');
        old.removeAttribute('aria-current');
        if(lines[current].parts)old.firstElementChild.textContent=lines[current].text;
      }
      current=i;
      if(row){
        row.classList.add('ly-current');
        row.setAttribute('aria-current','true');
        const cue=lines[i];
        if(cue.parts && cue.text)row.firstElementChild.innerHTML=cue.parts.map(piece=>piece.at===null?esc(piece.text):`<span class="ly-word" data-at="${piece.at+cue.shift}">${esc(piece.text)}</span>`).join('');
      }
      if(follow)center(animate);
    }
    if(i>=0 && nodes[i] && lines[i].parts){
      const spans=nodes[i].querySelectorAll('.ly-word');
      for(const span of spans)span.classList.toggle('ly-sung',Number(span.dataset.at)<=ms);
    }
  }

  function sync(){
    if(!view)return;
    const t=track();
    if(!t){close();return;}
    if(t.id!==id)changeTrack(t);
    lastTick=performance.now();
    if(lastSeek!==null && (Math.abs(state.position-lastSeek.ms)<900 || lastTick-lastSeek.time>1300))lastSeek=null;
    const key=playIcon(),toggle=el('[data-ly="toggle"]');
    if(toggle.dataset.play!==key){
      toggle.dataset.play=key;toggle.innerHTML=I(key);
      toggle.setAttribute('aria-label',state.playing?'Pausar':'Reproducir');
    }
    if(!drag)showPosition(lastSeek?lastSeek.ms:state.position||0);
  }
  function showPosition(ms){
    const total=duration(),slider=el('.ly-seek');
    const end=Math.max(total,1);
    if(+slider.max!==end)slider.max=end;
    slider.disabled=total<=0 || held();
    if(!drag)slider.value=total>0?ms:0;
    slider.style.setProperty('--percent',(total>0?clamp(100*ms/end,0,100):0)+'%');
    const times=el('.ly-times').children;
    let a=fmt(ms),b=total?fmt(total):'–:––';
    if(times[0].textContent!==a)times[0].textContent=a;
    if(times[1].textContent!==b)times[1].textContent=b;
    if(editing){
      updateEdit();
    }else if(timed){
      const pos=ms+offset, i=held()?-1:currentLine(lines,pos);
      highlight(i,pos,current!==-2);
      let hint=held()?'DJ al micrófono':i<0 && lines.length?'En '+fmt(lines[0].ms-pos+999):offset?shiftCaption():'';
      if(el('.ly-readout').textContent!==hint)el('.ly-readout').textContent=hint;
    }
  }
  function seek(ms){
    if(!duration())return;
    ms=Math.round(clamp(ms,0,duration()));
    lastSeek={ms,time:performance.now()};
    showPosition(ms);
    send('seek',{ms});
  }

  function updateEdit(){
    let n=marks.length,done=n>=lines.length;
    highlight(Math.min(n,lines.length-1),0,current!==-2);
    const counter=`${n} de ${lines.length}`;
    if(el('.ly-readout').textContent!==counter){
      el('.ly-readout').textContent=counter;
      el('[data-ly="undo"]').disabled=!n;
      el('[data-ly="mark"]').textContent=done?'Guardar':'Marcar';
      el('.ly-edit p').textContent=done?'Todos los versos tienen su tiempo.':'Al oír el verso destacado, toca «Marcar».';
    }
    el('[data-ly="mark"]').disabled=!!pending || (!done && (state.loading || held()));
  }
  function mark(){
    if(!editing || pending)return;
    if(marks.length>=lines.length){
      const text=(credit?credit[0]:'')+lines.map((l,i)=>stamp(marks[i])+l.text).join('\n');
      tell('saveLyrics',{text});
      updateEdit();
      return;
    }
    if(state.loading || held())return;
    if(!state.playing && !lastSeek && !state.position)return toast('Pulsa reproducir y marca el verso cuando empiece.');
    // Corregir el pequeño intervalo entre el último tick del reproductor y el toque.
    let ms=lastSeek?lastSeek.ms:Math.round((state.position||0)+(state.playing?clamp(performance.now()-lastTick,0,180)*(settings.speed||100)/100:0));
    if(duration())ms=Math.min(ms,duration());
    if(marks.length && ms<=marks[marks.length-1])return toast('Avanza más allá del verso anterior o deshaz su marca.');
    marks.push(ms);
    resume();updateEdit();
  }
  function cancelEdit(){
    if(!marks.length)return endEdit();
    panel('discard');
  }
  function endEdit(){
    hidePanel();editing=false;marks=[];drafts.delete(id);render();
    refreshAfterDialog();
  }
  function prefs(){
    send('lyricsPrefs',{id,offset,size});
  }
  function shiftCaption(){
    return offset===0?'Sin ajuste':(Math.abs(offset)/1000).toLocaleString('es-ES')+' s '+(offset>0?'antes':'después');
  }
  function hidePanel(){
    let opened=!!mode;
    mode='';el('.ly-layer').hidden=true;
    el('.ly-pop').textContent='';
    el('.ly-frame').removeAttribute('inert');
    if(opened)el('[data-ly="close"]').focus();
  }
  // Si el resultado llegó mientras se mostraban las opciones, se recupera del
  // almacenamiento local al cerrarlas. Nunca se interrumpe el marcado manual.
  function refreshAfterDialog(){
    if(!refreshWhenFree || editing || pending || mode || !view || payload.custom)return;
    refreshWhenFree=false;
    tell('lyrics');
  }
  function dismissPanel(){
    hidePanel();
    refreshAfterDialog();
  }
  function panel(name){
    if(pending)return;
    mode=name;
    const source=esc(payload.source||'Archivo de letra');
    let title='',content='';
    switch(name){
    case 'options':
      title='Opciones de letra';
      content=`${lines.length?'<p>'+source+'</p>':''}
        ${lines.length&&!offlineTrip()&&!translationJob?action('toggleNotes','lyrics',translatedView?'Ocultar traducción':translation?'Mostrar traducción':'Traducir letra'):''}
        ${timed?action('timing','clock','Ajustar sincronización'):''}
        ${lines.length?action('size','','Tamaño de letra'):''}
        ${action('import','folder','Abrir un archivo LRC o TXT')}
        ${action('online','search','Buscar en internet')}
        ${payload.custom||payload.online?action('forget','x','Quitar letra guardada','ly-danger'):''}`;
      break;
    case 'translate':{
      title='Traducir letra';
      const writer=Collection24.writerInfo(),language=targetLanguage();
      content=writer.ready
        ?`<p class="ly-confirm" data-provider="${esc(writer.name)}" data-target="${esc(language)}">Verás la traducción en ${esc(languageName(language))} debajo de cada verso.</p>
          <p>Al confirmar, Ondia enviará el texto de la letra a ${esc(writer.name)}. El uso de su API puede tener coste.</p>
          ${action('confirmLanguage','','Traducir','ly-primary')}`
        :`<p>${esc(writer.detail)}</p>${action('configureWriter',writer.name?'key':'mic',writer.button,'ly-primary')}`;
      break;
    }
    case 'online':
      title='Buscar la letra';
      content=`<p>${esc(LyricsSync.privacy)}</p>
        <p>Si hay una coincidencia para «${esc(track().title)}», se guardará en este móvil.${payload.custom || payload.online?' Sustituirá la letra que habías guardado para esta canción.':''}</p>
        ${action('confirmOnline','search','Buscar esta canción','ly-primary')}`;
      break;
    case 'forget':
      title='Quitar la letra guardada';
      content=`<p>Se quitará la copia de Ondia para esta canción. Si el tema ya traía letra, volverá a aparecer.${payload.online && !payload.custom?' Podrás buscarla de nuevo desde este menú.':''}</p>${action('confirmForget','x','Quitar copia','ly-danger')}`;
      break;
    case 'import':
      title='Sustituir la letra';
      content=`<p>El archivo que elijas reemplazará la letra guardada en Ondia para este tema. El original se conserva.</p>${action('confirmImport','folder','Elegir archivo','ly-primary')}`;
      break;
    case 'discard':
      title='Cancelar la sincronización';
      content=`<p>Se perderán las marcas de tiempo que acabas de añadir.</p>${action('dismiss','','Seguir marcando','ly-primary')}${action('confirmDiscard','','Descartar marcas','ly-danger')}`;
      break;
    case 'size':
      title='Tamaño de letra';
      content=`<p>Se aplica a todas las canciones.</p>
        <div class="ly-step">${action('smaller','','A−')}<b>${size} px</b>${action('larger','','A+')}</div>
        ${action('defaultSize','refresh','Restablecer tamaño')}`;
      break;
    case 'timing':
      title='Ajustar sincronización';
      content=`<p>Si la letra aparece tarde, adelántala. El ajuste se guarda solo para esta canción.</p>
        <div class="ly-step">${action('sooner','','Adelantar')}<b>${shiftCaption()}</b>${action('later','','Retrasar')}</div>
        <p>Cada toque desplaza la letra medio segundo.</p>
        ${action('defaultTime','refresh','Quitar ajuste')}`;
      break;
    }
    el('.ly-frame').setAttribute('inert','');
    el('.ly-layer').hidden=false;
    const pop=el('.ly-pop');
    pop.innerHTML=`<div class="between"><h2 id="ly-heading">${title}</h2>${control('dismiss','x','Cerrar opciones')}</div>${content}`;
    pop.scrollTop=0;
    el('[data-ly="dismiss"]').focus();
    if(name==='size' || name==='timing')updateSteps();
  }
  function updateSteps(){
    let time=mode==='timing';
    el('.ly-step b').textContent=time?shiftCaption():size+' px';
    el('.ly-step button:first-child').disabled=time?offset>=30000:size<=16;
    el('.ly-step button:last-child').disabled=time?offset<=-30000:size>=40;
  }
  function click(e){
    if(e.target===el('.ly-layer'))return dismissPanel();
    const btn=e.target.closest('button[data-ly]');
    if(!btn || btn.disabled)return;
    const key=btn.dataset.ly;
    switch(key){
      case 'close':back();break;
      case 'song':case 'curator':
        if(credit&&!offlineTrip())send('unison',{url:'https://unison.betterlyrics.org/'+key+'/'+credit[key==='song'?1:2]});
        break;
      case 'dismiss':dismissPanel();break;
      case 'toggleNotes':case 'translate':
        if(mode)dismissPanel();
        if(translationJob)cancelTranslation();
        else if(translation&&(translatedView||translation.language===targetLanguage()))showTranslation(!translatedView);
        else panel('translate');
        break;
      case 'configureWriter':close();Collection24.configureWriter();break;
      case 'confirmLanguage':requestTranslation();break;
      case 'options':case 'size':case 'timing':case 'online':case 'forget':panel(key);break;
      case 'prev':if(editing)seek(0);else send('prev');break;
      case 'toggle':case 'next':send(key);break;
      case 'cue':{
        if(!timed)return;
        if(held())return toast('Espera a que acabe el DJ para saltar a un verso.');
        const part=e.target.closest('.ly-word');
        seek((part?Number(part.dataset.at):lines[+btn.dataset.index].ms)-offset);
        resume();break;
      }
      case 'follow':resume();break;
      case 'edit':
        if(!translatedView){cancelTranslation();editing=true;marks=[];render();}
        break;
      case 'mark':mark();break;
      case 'cancel':cancelEdit();break;
      case 'confirmDiscard':endEdit();break;
      case 'undo':marks.pop();updateEdit();resume();break;
      case 'smaller':case 'larger':case 'defaultSize':
        size=key==='defaultSize'?26:clamp(size+(key==='larger'?2:-2),16,40);
        view.style.setProperty('--ly-size',size+'px');prefs();resize();updateSteps();break;
      case 'sooner':case 'later':case 'defaultTime':
        offset=key==='defaultTime'?0:clamp(offset+(key==='sooner'?500:-500),-30000,30000);
        prefs();showPosition(state.position||0);updateSteps();break;
      case 'import':
        if(payload.custom || payload.online)panel('import');
        else {hidePanel();send('pickLyrics',{id});}
        break;
      case 'confirmImport':hidePanel();send('pickLyrics',{id});break;
      case 'confirmOnline':hidePanel();tell('lookupLyrics',{replace:!!payload.custom});break;
      case 'confirmForget':hidePanel();tell('forgetLyrics');break;
    }
  }
  return {open,back,sync,receive,updateEmpty,translated};
})();

/* El dispositivo conserva la cola de descargas. La vista solo refleja el estado de
   esa cola y sus preferencias, aunque la música esté pausada o el DJ esté hablando. */
window.LyricsSync=(()=>{
  let state={mode:'all',active:'idle',total:0,ready:0,timed:0,missing:0,waiting:0};
  let timer=0;
  const modes=[['all','Siempre'],['wifi','Solo wifi'],['off','Nunca']];
  const privacy='Ondia consulta LRCLIB, Unison y lyrics.ovh con el título y el artista. Puede enviar también el álbum y la duración a los dos primeros. Estas fuentes no reciben el audio.';
  const digits=n=>n.toLocaleString('es-ES');
  const count=n=>Number.isFinite(Number(n))?Math.max(0,Math.floor(Number(n))):0;
  const title='Letras sin conexión';
  function status(id,phase){
    if(phase==='removed')return {icon:'lyrics',title:'Copia eliminada',note:'Puedes volver a buscar esta letra o abrir un archivo LRC o TXT.'};
    if(state.mode!=='off' && state.running && id && state.id===id){
      return {icon:'spin',title:'Buscando la letra…',note:'En cuanto esté lista, aparecerá aquí y se quedará guardada en el móvil.',busy:true};
    }
    if(phase==='missing')return {icon:'search',title:'Sin coincidencia',note:'No hemos encontrado la letra de esta versión. Puedes volver a buscarla o abrir un archivo LRC o TXT.'};
    if(state.mode!=='off' && phase==='pending'){
      if(state.active==='wifi')return {icon:'clock',title:'Esperando al wifi',note:'Ondia buscará la letra cuando te conectes a una red wifi. También puedes abrir un archivo del móvil.'};
      if(state.active==='offline')return {icon:'clock',title:'Sin conexión',note:'La letra queda pendiente. Ondia volverá a buscarla cuando tengas conexión.'};
      return {icon:'clock',title:'Letra en espera',note:'Ondia buscará la letra en segundo plano. También puedes abrir un archivo LRC o TXT.'};
    }
    return {icon:'lyrics',title:'Letra de la canción',note:'Abre un archivo LRC para seguir cada verso. Si tienes la letra en TXT, puedes marcar los tiempos mientras escuchas.'};
  }
  function summary(){
    const s=state;
    if(s.mode==='off')return 'Descargas desactivadas';
    if(s.active==='wifi')return 'Esperando al wifi';
    if(s.active==='offline')return 'Sin conexión';
    if(s.active==='working')return 'Buscando letras';
    if(!s.total)return 'Añade música en Fuentes';
    if(s.waiting)return 'Búsquedas pendientes';
    if(s.missing)return 'Búsqueda completada';
    return 'Biblioteca al día';
  }
  function subtitle(){
    if(!state.total)return state.mode==='off'?summary():state.mode==='wifi'?'Solo wifi':'Descarga automática';
    return digits(state.ready)+' de '+digits(state.total)+' · '+summary();
  }
  const row=()=>cardRow('lyricSync','lyrics',title,subtitle(),'data-sync="open"');
  function open(){
    modal('lyricSync',title,`<div class="ls-panel">
      <div class="ls-card">
        <div class="ls-header"><span>${I('lyrics')}</span>
          <div class="grow">
            <div class="ls-ratio"></div>
            <div class="ls-label">Canciones con letra</div>
          </div>
        </div>
        <div class="meter" role="progressbar" aria-label="Canciones con letra" aria-valuemin="0" aria-valuemax="100"><div></div></div>
        <div class="ls-stats">
          <div><b data-stat="timed"></b>Al ritmo</div>
          <div><b data-stat="text"></b>Solo texto</div>
          <div><b data-stat="waiting"></b>Pendientes</div>
          <div><b data-stat="missing"></b>Sin letra</div>
        </div>
      </div>
      <div class="ls-status"><span></span><b role="status"></b><small class="ellipsis"></small></div>
      <h3 id="ls-auto">Descarga automática</h3>
      <div class="segment" role="group" aria-labelledby="ls-auto">${modes.map(([key,label])=>`<button data-sync="${key}" type="button">${label}</button>`).join('')}</div>
      <p class="ls-caption"></p>
      <button type="button" class="secondary" data-sync="retry">${I('refresh')}Volver a buscar las que faltan</button>
      <p class="ls-privacy">${esc(privacy)}</p>
    </div>`,sheet==='lyricSync');
    paint();
  }
  function paint(){
    const rowText=$('[data-sync="open"] small');
    if(rowText)rowText.textContent=subtitle();
    const panel=$('#sheet .ls-panel');
    if(!panel)return;
    const find=key=>panel.querySelector(key);
    const s=state;
    find('.ls-ratio').innerHTML=`<b>${digits(s.ready)}</b> de ${digits(s.total)}`;
    const percent=s.total?Math.round(s.ready*1000/s.total)/10:0;
    find('.meter div').style.width=percent+'%';
    find('.meter').setAttribute('aria-valuenow',String(percent));
    find('.meter').setAttribute('aria-valuetext',digits(s.ready)+' de '+digits(s.total));
    for(const key of ['timed','text','waiting','missing']){
      find('[data-stat="'+key+'"]').textContent=digits(key==='text'?s.ready-s.timed:s[key]);
    }
    const working=s.active==='working' && s.mode!=='off';
    const badge=find('.ls-status span');
    const icon=working?'spin':s.mode==='off'?'pause':!s.total?'folder':s.waiting?'clock':'check';
    if(badge.dataset.icon!==icon){badge.dataset.icon=icon;badge.innerHTML=I(icon);}
    const label=summary();
    if(find('.ls-status b').textContent!==label)find('.ls-status b').textContent=label;
    const current=find('.ls-status small');
    current.textContent=working && s.current?s.current:'';
    current.hidden=!current.textContent;
    for(const [key] of modes){
      const choice=find('[data-sync="'+key+'"]');
      choice.classList.toggle('selected',s.mode===key);
      choice.setAttribute('aria-pressed',String(s.mode===key));
    }
    find('.ls-caption').textContent=s.mode==='off'
      ?'Las letras guardadas siguen disponibles. Puedes buscar otras a mano desde cada canción.'
      :(s.mode==='wifi'?'Solo con wifi. ':'Con wifi o datos móviles. ')+'Ondia guarda primero las letras de lo que suena y lo que viene después. Respeta las que has importado o editado.';
    const retry=find('[data-sync="retry"]');
    retry.hidden=!s.total || !s.retryable || s.mode==='off';
    retry.disabled=!!timer || s.active==='offline' || s.active==='wifi';
  }
  function receive(data){
    if(!data)return;
    const total=count(data.total),ready=Math.min(total,count(data.ready));
    const missing=Math.min(total-ready,count(data.missing));
    state={total,ready,missing,timed:Math.min(ready,count(data.timed)),
      waiting:data.waiting==null?total-ready-missing:count(data.waiting),
      retryable:data.retryable==null?total-count(data.timed):count(data.retryable),
      id:data.id,current:data.current,active:data.active,mode:data.mode||'all',running:data.active==='working' && data.running!==false};
    paint();
    window.LyricView.updateEmpty();
  }
  document.addEventListener('click',event=>{
    const button=event.target.closest('button[data-sync]');
    if(!button || button.disabled)return;
    const key=button.dataset.sync;
    if(key==='open')return open();
    if(key==='retry'){
      if(timer)return;
      timer=setTimeout(()=>{timer=0;paint();},3200);
      paint();
      send('lyricSync',{force:true});
      toast('Nueva búsqueda programada.');
    }else if(modes.some(([item])=>item===key)){
      send('lyricSync',{mode:key});
    }
  });
  return {row,receive,open,status,privacy};
})();
