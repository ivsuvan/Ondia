'use strict';
// Un mismo frontal se alimenta de la sesión nativa o de Web Audio.
window.Amp=(()=>{
 const phone=!!document.getElementById('main');
 const opt=()=>phone?settings:player.options, song=()=>phone?track():player.track;
 const ids=()=>phone?queue.ids:player.queue, item=id=>phone?lookup.get(id):player.tracks.get(id);
 const index=()=>phone?state.index:player.index, time=()=>phone?state.position:player.ms;
 const playing=()=>phone?state.playing:player.isPlaying;
 const fixed=()=>phone&&journey.active();
 const reduce=matchMedia('(prefers-reduced-motion: reduce)');
 const clamp=(n,a,b)=>Math.max(a,Math.min(n,b));
 const bands=['60','170','310','600','1K','3K','6K','12K','14K','16K'];
 const presets={'Plano':[0,0,0,0,0,0,0,0,0,0],'Rock':[6,4,-3,-5,-2,3,6,7,7,6],'Pop':[-2,2,4,5,4,0,-1,-1,-2,-2],'Directo':[-4,0,3,4,4,4,3,1,1,0],'Clásica':[0,0,0,0,0,0,-4,-4,-4,-6],'Electrónica':[6,5,2,0,-2,3,1,3,5,6],'Graves':[6,5,3,1,0,0,0,0,0,0],'Voces':[-5,-3,-1,2,3,4,2,0,-1,-2]};
 const controls={prev:'M1 1h3v12H1zM14 1v12L5 7z',play:'M3 1l10 6-10 6z',pause:'M2 1h4v12H2zM9 1h4v12H9z',stop:'M2 1h11v12H2z',next:'M1 1l9 6-9 6zM11 1h3v12h-3z',eject:'M1 9l6.5-8L14 9zM1 11h13v2H1z',repeat:'M2 1h12v8h-2V3H4v7h4V7l5 4-5 3v-2H2z',bolt:'M8 0h6L9 5h5L3 15l3-7H1z',drop:'M2 4h11L7.5 11Z',min:'M2 10h11v3H2z',fold:'M1 2h13v4H1zM1 6v7h13V6h-2v5H3V6z',x:'M1 2h3l3.5 4L11 2h3L9 7l5 6h-3l-3.5-4L4 13H1l5-6z'};
 const glyph=k=>'<svg viewBox="0 0 15 15" aria-hidden="true" focusable="false"><path fill="currentColor" d="'+controls[k]+'"/></svg>';
 const key=(a,title,body,cls='',attrs='')=>'<button type="button" class="'+cls+'" data-amp="'+a+'" aria-label="'+title+'" title="'+title+'" '+attrs+'>'+body+'</button>';
 const rail=(type,title)=>'<div class="wa-rail">'+(type==='main'?key('look','Personalizar Ondia',glyph('drop'),'wa-box wa-menu'): '')
    +'<i></i><strong>'+title+'</strong><i></i>'+(type==='main'?key('mini','Minimizar',glyph('min'),'wa-box'):'')
    +key(type,'Plegar o desplegar '+title,glyph('fold'),'wa-box','aria-expanded="true"')
    +key(type==='main'?'exit':type+'Close',type==='main'?'Volver a la biblioteca':'Ocultar '+title,glyph('x'),'wa-box')+'</div>';
 function fader(hz,i){
   return '<label class="wa-band"><span><input type="range" min="-12" max="12" value="0" step="1" data-wa-range="'+i+'" aria-label="'+(i<0?'Preamplificador':hz.replace('K','000')+' Hz')+'"></span><b>'+hz+'</b></label>';
 }
 function html(){
  return `<div class="amp ${phone?'wa-phone':'wa-mac'}" role="region" aria-label="Winamp clásico">
   <section class="wa-win wa-player" aria-label="Reproductor">
    ${rail('main','WINAMP')}
    <div class="wa-deck">
     <div class="wa-screen">
       <div class="wa-lcd">
        ${key('clock','Alternar tiempo transcurrido y restante','<span class="wa-flag"></span><svg class="wa-time" aria-hidden="true"></svg>','wa-clock')}
        ${key('meter','Cambiar visualización','<canvas width="76" height="16" aria-hidden="true"></canvas>','wa-viz')}
       </div>
       <div class="wa-read">
        ${key('menu','Opciones de canción','<span class="wa-strip"><span></span></span><span class="wa-flash" hidden></span>','wa-song wa-black')}
        <div class="wa-spec"><b class="wa-black wa-rate">---</b> kbps <b class="wa-black wa-hz">--</b> kHz <span class="wa-mono">mono</span><span class="wa-stereo">stereo</span></div>
        <div class="wa-dials"><input aria-label="Volumen de música" title="Volumen" data-wa-range="vol" type="range" min="0" max="100">
         <input aria-label="Balance estéreo" title="Balance" data-wa-range="pan" type="range" min="-100" max="100">
         ${key('eqOpen','Mostrar u ocultar ecualizador','<i></i>EQ','wa-switch')}${key('plOpen','Mostrar u ocultar lista','<i></i>PL','wa-switch')}
        </div>
       </div>
     </div>
     ${phone?'':'<div class="waDial"><canvas class="dialTrace" aria-hidden="true"></canvas>'}
     <input class="wa-seek" aria-label="Posición en la canción" data-wa-range="seek" type="range" min="0" max="0" value="0" step="1">
     ${phone?'':'</div>'}
     <div class="wa-transport">${['prev','play','pause','stop','next','eject'].map((a,i)=>key(a,['Anterior','Reproducir','Pausar o reanudar','Detener','Siguiente','Añadir música'][i],glyph(a),'wa-metal wa-'+a)).join('')}
      ${key('shuffle','Orden aleatorio','<i></i>SHUFFLE','wa-switch wa-shuffle')}${key('repeat','Repetición','<i></i>'+glyph('repeat')+'<sup></sup>','wa-switch wa-repeat')}
      ${key('sound','Sonido y reproducción',glyph('bolt'),'wa-bolt')}
     </div>
    </div>
    <div class="wa-shade" hidden>${key('toggle','Reproducir o pausar',glyph('play'),'wa-metal')}<button class="wa-black" data-amp="main"></button>${key('next','Siguiente',glyph('next'),'wa-metal')}</div>
   </section>
   <section class="wa-win wa-eq" aria-label="Ecualizador de diez bandas">
    ${rail('eq','WINAMP EQUALIZER')}
    <div class="wa-eqbody">
     <div class="wa-eqhead">
      ${key('on','Activar ecualizador','<i></i>ON','wa-switch')}${key('reset','Poner todas las bandas a cero','0 dB','wa-switch')}
      <svg class="wa-curve wa-black" viewBox="0 0 120 22" preserveAspectRatio="none" aria-hidden="true"><path stroke="#bfbfbf" d="M0 11H120"/><path class="wa-gain" stroke="#e9b64d" stroke-dasharray="2 2" d="M0 11H120"/><polyline fill="none" stroke="#00ff00" stroke-width="1.8"/></svg>
      <label class="wa-presets wa-metal"><span>PRESETS</span>${glyph('drop')}<select aria-label="Preajustes del ecualizador"><option value="" disabled>Personalizado</option>${Object.keys(presets).map(s=>'<option>'+s+'</option>').join('')}</select></label>
     </div>
     <div class="wa-faders">${fader('PREAMP',-1)}<div class="wa-db"><b>+12</b><b>0</b><b>−12</b></div>${bands.map(fader).join('')}</div>
    </div>
   </section>
   <section class="wa-win wa-pl" aria-label="Cola de reproducción">
    ${rail('pl','WINAMP PLAYLIST')}
    <div class="wa-editor">
     <div class="wa-listbody"><div class="wa-scroll" tabindex="0" role="group" aria-label="Canciones en cola"></div><div class="wa-slider"><input type="range" min="0" max="1000" value="0" aria-label="Desplazar lista" data-wa-range="scroll"></div></div>
     <div class="wa-foot">
       ${key('library','Abrir biblioteca','ADD','wa-listkey')}${key('delete','Quitar selección de la cola','REM','wa-listkey')}${key('select','Seleccionar para editar','SEL','wa-listkey')}${key('queue','Opciones de cola','LIST','wa-listkey')}
       <button class="wa-total wa-black" data-amp="focus" title="Localizar canción actual" aria-label="Localizar canción actual"></button>
     </div>
    </div>
   </section>
   <section class="wa-win wa-aux" aria-label="Ondia">
    <div class="wa-record">${key('lyrics','Abrir letra y carátula','','wa-cover')}
     ${key('menu','Opciones de canción','<b></b><small></small>','wa-credits')}
     ${key('fav','Favorita','<span aria-hidden="true">♥</span>','wa-fav')}
     ${phone?audioRoute.trigger():key('timer','Temporizador',I('timer',18),'wa-timer')}
     </div>
    <div class="wa-tools">${key('dj','Llamar al DJ','<i></i><span>MI DJ</span>','wa-switch')}${key('lyrics','Letra sincronizada','LETRA','wa-switch')}${key('beats','Mezcla al ritmo','<i></i><span>MEZCLA</span>','wa-switch')}${key('sound','Sonido y reproducción','AUDIO','wa-switch')}
    ${phone?key('timer','Temporizador',I('moon'),'wa-switch'):key('mini','Minirreproductor','MINI','wa-switch')}</div>
    ${phone?'<div id="tripWork">'+journey.radioStatus()+'</div>':''}
   </section>
  </div>`;
 }
 function preview(){
   return '<svg viewBox="0 0 180 100" aria-hidden="true"><path fill="#343450" stroke="#7d7e94" stroke-width="3" d="M0 0h180v100H0z"/><path stroke="#ffd484" stroke-width="4" stroke-dasharray="0" d="M8 10h47m70 0h47"/><text x="90" y="14" font-family="Chip, monospace" text-anchor="middle" fill="#fff" font-size="12">WINAMP</text><path d="M9 22h62v39H9zM76 22h94v17H76zM8 66h164v6H8z" fill="#000"/><text x="13" y="43" fill="#0f0" font-family="Chip, monospace" font-size="19">02:14</text><text x="80" y="35" fill="#0f0" font-family="Chip, monospace" font-size="10">01. ONDIA</text><path d="M80 48h48m5 0h33M80 56h88" stroke="#c3c4d2" stroke-width="4"/><path d="M10 55h58" stroke="#0f0" stroke-dasharray="3 2" stroke-width="6"/><path d="M52 69h21" stroke="#fdc560" stroke-width="6"/><path d="M9 85h110" stroke="#d4dae1" stroke-width="14" stroke-dasharray="17 2"/><path d="M158 76l-8 9h6l-4 10 16-13h-7l5-6z" fill="#ffbf35"/></svg>';
 }
 let host=null,clip=null,nowId=null,lastQueue=null,sel=-1,selecting=false,down=null;
 let meterTimer=0,mode=0,seekAt=null,reading=0,noticeTimer,clockLeft=false,sentVisible=false;
 const folds={main:false,eq:false,pl:false},closed={eq:false,pl:false};
 let topRow=-1,firstRow=-1,lastRow=-1,listLength=0,knownLength=0,allTime=0,wasPlaying=false;
 const by=s=>host.querySelector(s), action=a=>by('[data-amp="'+a+'"]'), range=k=>by('[data-wa-range="'+k+'"]');
 const txt=(el,v)=>{if(el.textContent!==String(v))el.textContent=String(v)};
 const pressed=(a,on)=>{const b=action(a),v=String(!!on);if(b.getAttribute('aria-pressed')!==v)b.setAttribute('aria-pressed',v)};
 const textTitle=t=>(t.artist?t.artist+' - ':'')+(t.title||'Sin título');
 const seek=ms=>phone?send('seek',{ms:Math.round(ms)}):player.seek(ms);
 const duration=()=>Math.max(0,Number(phone?state.duration:player.duration)||0)||song()?.duration||0;
 function visible(){
   if(!phone)return;
   const show=!!host?.isConnected&&!document.hidden&&!folds.main&&mode!==2&&!reduce.matches;
   if(show!==sentVisible){sentVisible=show;send('ampVisible',{value:show})}
 }
 function layout(){
   for(const name of ['main','eq','pl']){
     const collapsed=folds[name];
     action(name).setAttribute('aria-expanded',!collapsed+'');
     if(name!=='main'){
       by('.wa-'+name).hidden=closed[name];
       pressed(name+'Open',!closed[name]);
     }
     host.classList.toggle('wa-fold-'+name,collapsed);
     host.classList.toggle('wa-hide-'+name,!!closed[name]);
   }
   by('.wa-shade').hidden=!folds.main;
   by('.wa-deck').hidden=folds.main;
   by('.wa-editor').hidden=folds.pl;
   by('.wa-eqbody').hidden=folds.eq;
   visible();
   requestAnimationFrame(()=>{if(host?.isConnected){measureLabel();rows(false);visual()}});
 }
 function flash(message){
   const b=by('.wa-flash');txt(b,message);b.hidden=false;
   clearTimeout(noticeTimer);noticeTimer=setTimeout(()=>{b.hidden=true},1400);
 }
 function change(opts){
   if(phone){Object.assign(settings,opts);send('amp',{value:opts})}
   else player.update(opts);
   readEQ();
 }
 const curve=()=>Array.isArray(opt().ampBands)&&opt().ampBands.length===10?opt().ampBands:presets.Plano;
 const signed=v=>(v>0?'+':'')+v+' dB';
 function readEQ(){
   const o=opt(),pre=o.ampPre||0,vals=curve();
   const set=(el,v)=>{if(+el.value!==v)el.value=v};
   const vol=phone?o.ampVolume??100:Math.round((o.volume??1)*100),pan=o.ampBalance||0;
   set(range('vol'),vol);set(range('pan'),pan);
   range('vol').style.setProperty('--level',vol+'%');
   range('pan').style.setProperty('--level',50+pan/2+'%');
   pressed('on',o.ampOn);
   by('.wa-eq').classList.toggle('wa-disabled',!o.ampOn);
   for(let i=-1;i<10;i++){
     const v=i===-1?pre:vals[i],el=range(i);
     set(el,v);
     el.setAttribute('aria-valuetext',signed(v));
     el.title=el.getAttribute('aria-label')+' · '+signed(v);
     el.parentElement.style.setProperty('--bar','hsl('+(112-(v+12)*4.6)+',92%,48%)');
   }
   by('.wa-gain').setAttribute('transform','translate(0 '+(-pre*.78)+')');
   by('.wa-curve polyline').setAttribute('points',vals.map((v,i)=>(i*120/9)+','+(11-v*.78)).join(' '));
   const preset=Object.keys(presets).find(k=>!pre&&presets[k].every((v,i)=>vals[i]===v));
   by('.wa-presets select').value=preset||'';
   by('.wa-presets').title=preset||'Personalizado';
 }
 function adjust(e){
  const el=e.target,k=el.dataset.waRange,n=+el.value;
  if(k===undefined)return;
  if(k==='scroll'){const sc=by('.wa-scroll');sc.scrollTop=n*(sc.scrollHeight-sc.clientHeight)/1000;return}
  if(k==='seek'){seekAt=n;paint(n);if(!phone)window.Dial?.draw();return}
  if(k==='vol'){change(phone?{ampVolume:n}:{volume:n/100});flash('Volumen '+n+' %');return}
  if(k==='pan'){
    const value=Math.abs(n)<5?0:n;
    change({ampBalance:value});flash(value?'Balance '+Math.abs(value)+' % '+(value>0?'D':'I'):'Balance centrado');return
  }
  const i=+k,values=curve().slice();
  if(i>=0)values[i]=n;
  change(i===-1?{ampOn:true,ampPre:n}:{ampOn:true,ampBands:values});
  flash((i===-1?'Preamp':bands[i]+' Hz')+' '+signed(n));
 }
 function apply(e){
   if(e.target.matches('.wa-presets select')){
     const name=e.target.value;
     if(presets[name]){change({ampOn:true,ampBands:presets[name].slice(),ampPre:0});flash(name)}
   }else if(e.target.dataset.waRange==='seek'){
     if(seekAt!=null&&song()?.id===nowId)seek(seekAt);
     seekAt=null;
   }
 }
 // El reloj usa siete trazos por dígito. El ancho también admite grabaciones de más de 99 minutos.
 const digit=['abcdef','bc','abdeg','abcdg','bcfg','acdfg','acdefg','abc','abcdefg','abcdfg'];
 const bars=['M1 0h8L7 2H3z','M10 1v8L8 8V3z','M10 11v8l-2-2v-5z','M1 20l2-2h4l2 2z','M0 11l2 1v5l-2 2z','M0 1l2 2v5L0 9z','M0 10l2-1h6l2 1-2 1H2z'];
 function paint(ms){
   const total=duration(),pos=clamp(ms||0,0,total||ms||0),left=clockLeft&&total;
   const val=(left?'-':'')+fmt(left?Math.max(0,total-pos):pos).padStart(5,'0');
   const screen=by('.wa-time');
   if(screen.dataset.value!==val){
    let x=0,svg='';
    for(const c of val){
      const on=digit[+c]||'g';
      svg+='<g transform="translate('+x+' 0)">'+(c===':'?'<path d="M1 5h2v3H1zm0 7h2v3H1z"/>':bars.map((d,i)=>on.includes('abcdefg'[i])?'<path d="'+d+'"/>':'').join(''))+'</g>';
      x+=c===':'?6:13;
    }
    screen.setAttribute('viewBox','0 0 '+(x-2)+' 20');screen.innerHTML=svg;screen.dataset.value=val;
    action('clock').setAttribute('aria-label',(left?'Restante ':'Transcurrido ')+val+'. Cambiar contador');
   }
   const el=range('seek');
   if(+el.max!==total)el.max=total;
   if(el.disabled===!!total)el.disabled=!total;
   if(seekAt==null&&+el.value!==pos)el.value=pos;
   el.setAttribute('aria-valuetext',total?fmt(pos)+' de '+fmt(total):'Duración desconocida');
   el.title=total?fmt(pos)+' / '+fmt(total):'Duración desconocida';
   if(folds.main)txt(by('.wa-shade .wa-black'),val+'  '+textTitle(song()));
   reading=pos;
 }
 const peaks=new Float32Array(19);
 let sampleTime=0,lastPaint=0;
 function visual(){
   clearTimeout(meterTimer);
   if(!host?.isConnected||document.hidden||folds.main)return;
   const c=by('canvas'),ctx=c.getContext('2d');
   if(!ctx)return;
   ctx.fillStyle='#000';ctx.fillRect(0,0,76,16);
   if(mode===2)return;
   const t=performance.now(),delta=playing()&&seekAt===null?Math.min(850,t-sampleTime):0;
   const frame=phone?(clip?.id===nowId?clip.bars?.[Math.floor((reading+delta-clip.startMs)/clip.stepMs)]:null):player.ampLevels?.();
   const decay=Math.min(16,(t-lastPaint)*.012);lastPaint=t;
   for(let i=0;i<19;i++){
     const x=4*i;
     const h=frame&&playing()?clamp(Math.round((frame[i]||0)*16),0,16):0;
     ctx.fillStyle='#1b1b1b';for(let j=0;j<16;j+=2)ctx.fillRect(x,j,1,1);
     if(!frame||!playing()){
       ctx.fillStyle=playing()&&i<19*reading/(duration()||Infinity)?'#07ec00':'#124411';
       ctx.fillRect(x,15,3,1);peaks[i]=0;continue;
     }
     if(mode===1){
       ctx.fillStyle='#4dff32';ctx.fillRect(x,8-Math.floor(h/2),3,h||1);
     }else{
       for(let j=0;j<h;j++){ctx.fillStyle=j>=13?'#ff3421':j>=10?'#ffb32e':j>=7?'#d4ec06':'#00e600';ctx.fillRect(x,15-j,3,1)}
       peaks[i]=Math.max(h,peaks[i]-decay);
       ctx.fillStyle='#ededed';if(peaks[i]>1)ctx.fillRect(x,16-Math.round(peaks[i]),3,1);
     }
   }
   if(playing()&&!reduce.matches&&(!phone||clip))meterTimer=setTimeout(visual,phone?78:45);
 }
 function frames(data){if(host?.isConnected&&data?.id===nowId){clip=data;spec();visual()}}
 function spec(){
   const meta=phone?state:player.ampInfo?.()||{},source=clip?.id===nowId?clip:{};
   const rate=meta.kbps||meta.ampKbps||source.ampKbps,khz=meta.khz||(meta.ampHz||source.ampHz)/1000,channels=meta.channels||meta.ampChannels||source.ampChannels;
   txt(by('.wa-rate'),rate?Math.round(rate):'---');txt(by('.wa-hz'),khz?Math.round(khz):'--');
   by('.wa-mono').classList.toggle('lit',channels===1);by('.wa-stereo').classList.toggle('lit',channels>1);
 }
 function measureLabel(){
   if(!host?.isConnected)return;
   const port=by('.wa-strip'),label=port.firstElementChild;
   const overflow=label.offsetWidth-port.clientWidth;
   if(overflow>1){
     label.style.setProperty('--slide',-overflow+'px');
     label.style.setProperty('--seconds',Math.max(5,overflow/28+3)+'s');
   }
   label.classList.toggle('wa-scrolltext',overflow>1);
 }
 function title(t,n){
   const label=by('.wa-strip span'),name=(n>=0?(n+1)+'. ':'')+textTitle(t)+(t.duration?' ('+fmt(t.duration)+')':'');
   if(label.textContent===name)return;
   label.classList.remove('wa-scrolltext');
   txt(label,name);label.parentElement.parentElement.title=name;
   by('.wa-song').setAttribute('aria-label',name+'. Opciones de canción');
   txt(by('.wa-credits b'),t.title);txt(by('.wa-credits small'),[t.artist,t.album].filter(Boolean).join(' · '));
   by('.wa-credits').title=name;
   by('.wa-cover').innerHTML=cover(t);
   if(!reduce.matches)by('.wa-cover').animate?.([{clipPath:'inset(0 100% 0 0)'},{clipPath:'inset(0 0 0 0)'}],{duration:270,easing:'steps(12)'});
   requestAnimationFrame(measureLabel);
 }
 // Solo se montan las filas visibles, también en bibliotecas muy largas.
 const rowHeight=phone?34:29;
 function rows(focus=false){
   if(!host?.isConnected||closed.pl||folds.pl)return;
   const sc=by('.wa-scroll'),line=rowHeight,list=ids(),n=list.length,idx=index();
   const max=Math.max(0,n*line-sc.clientHeight);
   let y=focus?clamp((idx-1)*line,0,max):sc.scrollTop;
   const first=Math.max(0,Math.floor(y/line)-7),last=Math.min(n,Math.ceil((y+sc.clientHeight)/line)+7);
   if(first!==firstRow||last!==lastRow||topRow!==idx||n!==listLength){
     firstRow=first;lastRow=last;topRow=idx;listLength=n;
     let markup='<div aria-hidden="true" style="height:'+first*line+'px"></div>';
     for(let i=first;i<last;i++){
       const t=item(list[i]),name=esc(t?textTitle(t):'Sin información');
       markup+='<button type="button" class="wa-row" data-amp="jump" data-i="'+i+'"'+(phone?'':' draggable="true" aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown" data-index="'+i+'"')+
        (idx===i?' aria-current="true"':'')+(sel===i?' aria-pressed="true"':'')+' title="'+name+'" style="height:'+line+'px"><span>'+(i+1)+'.</span><span>'+name+'</span><span>'+(t?.duration?fmt(t.duration):'–:––')+'</span></button>';
     }
     markup+='<div aria-hidden="true" style="height:'+Math.max(0,n-last)*line+'px"></div>';
     if(!n)markup='<button class="wa-empty" data-amp="library">Abrir biblioteca</button>';
     const key=sc.contains(document.activeElement)?document.activeElement.dataset.i:null;
     sc.innerHTML=markup;
     if(key!=null)sc.querySelector('[data-i="'+key+'"]')?.focus({preventScroll:true});
   }
   if(focus)sc.scrollTop=y;
   const scroll=range('scroll');scroll.disabled=max<1;scroll.value=max?Math.round(1000*sc.scrollTop/max):0;
 }
 function focusRow(i){
   if(!host?.isConnected||closed.pl||folds.pl)return;
   const sc=by('.wa-scroll'),top=i*rowHeight;
   if(top<sc.scrollTop)sc.scrollTop=top;
   else if(top+rowHeight>sc.scrollTop+sc.clientHeight)sc.scrollTop=top+rowHeight-sc.clientHeight;
   rows();
   sc.querySelector('[data-i="'+i+'"]')?.focus({preventScroll:true});
 }
 function queueState(focus){
   const n=index(),list=ids();
   if(lastQueue!==list||list.length!==knownLength||focus||!phone&&Array.from(by('.wa-scroll').querySelectorAll('[data-i]')).some(el=>el.title!==textTitle(item(list[+el.dataset.i])||{}))){
     lastQueue=list;knownLength=list.length;firstRow=-1;sel=-1;
     allTime=list.reduce((sum,id)=>sum+(item(id)?.duration||0),0);
     rows(focus);
   }
   const selTrack=sel>=0?item(list[sel]):song();
   txt(action('focus'),fmt(selTrack?.duration||duration())+' / '+fmt(allTime));
   action('delete').disabled=fixed()||sel<0||sel===n;
   action('select').disabled=fixed();
   pressed('select',selecting);
 }
 function activate(e){
   const b=e.target.closest('button[data-amp]');if(!b||b.disabled)return;
   const a=b.dataset.amp,t=song(),n=+b.dataset.i;
   if(a in folds){folds[a]=!folds[a];layout();return}
   if(/^(eq|pl)(Open|Close)$/.test(a)){
     const section=a.slice(0,2);
     closed[section]=a.endsWith('Close')||(!closed[section]&&!folds[section]);
     folds[section]=false;layout();return
   }
   switch(a){
    case 'clock':clockLeft=!clockLeft;paint(time());return;
    case 'meter':mode=(mode+1)%3;visible();visual();flash(['Espectro','Espectro simétrico','Visor apagado'][mode]);return;
    case 'on':change({ampOn:!opt().ampOn});return;
    case 'reset':change({ampPre:0,ampBands:presets.Plano.slice()});flash('Plano');return;
    case 'sound':return phone?playback():run('sound');
    case 'look':return phone?lookPanel():run('setting','look');
    case 'exit':return phone?changePage('library'):run('nav','library');
    case 'mini':return phone?minimizePlayer():run('mini');
    case 'menu':
     if(phone&&b.classList.contains('wa-credits')&&state.live&&state.speech)return quote();
     return phone?menu(t.id):run('menu',t.id);
    case 'timer':return phone?timer():run('timer');
    case 'library':return phone?changePage('library'):run('nav','library');
    case 'eject':return phone?(fixed()?journey.open():openImport()):run('import');
    case 'queue':if(phone){qstart=Math.max(0,index()-1);qlimit=45;showQueue();return}return run('queueMenu');
    case 'beats':return phone?beatPanel():run('beatSettings');
    case 'lyrics':return phone?window.LyricView?.open():run('lyrics');
    case 'dj':
     if(phone){
       if(state.live||state.holding)return send('silence');
       if(fixed())return changePage('trips');
       if(!settings.enabled)return changePage('mic');
       return askDJ();
     }
     return player.voice||player.manualPending?player.silence():opt().enabled?run('speak'):run('nav','dj');
    case 'prev':return phone?send('prev'):player.back();
    case 'next':return phone?send('next'):player.next();
    case 'play':if(!playing())return phone?send('toggle'):player.play();return;
    case 'pause':case 'toggle':return phone?send('toggle'):player.toggle();
    case 'stop':
     if(phone){if(playing())send('toggle');send('seek',{ms:0})}
     else{player.pause();player.seek(0)}
     return;
    case 'shuffle':return phone?send('shuffle'):player.shuffleQueue();
    case 'repeat':return phone?send('repeat'):player.repeatMode();
    case 'focus':rows(true);return;
    case 'jump':
     if(!selecting)return phone?send('jump',{index:n,id:ids()[n]}):player.jump(n);
     sel=n===sel?-1:n;break;
    case 'delete':
     if(sel>=0&&sel!==index()&&!fixed()){
       if(phone)send('remove',{index:sel});else player.remove(sel);
       sel=-1;selecting=false;
     }
     break;
    case 'select':selecting=!selecting;sel=-1;if(selecting)flash('Selecciona una pista');break;
    case 'fav':
     if(!phone)return player.like(t.id);
     if(fav(t.id))shelves.fav=shelves.fav.filter(id=>id!==t.id);
     else shelves.fav.unshift(t.id);
     return saveShelves();
    default:return
   }
   firstRow=-1;queueState(false);rows();
 }
 function openImport(){
   modal('import','Añadir música',rowbtn('device','search','Buscar música en el móvil')+rowbtn('folder','folder','Añadir una carpeta')+rowbtn('files','music','Elegir archivos')+rowbtn('sources','settings','Fuentes de música'));
 }
 function leave(){
   if(!host)return;
   observer?.disconnect();observer=null;clearTimeout(meterTimer);clearTimeout(noticeTimer);
   host=null;nowId=null;clip=null;lastQueue=null;seekAt=null;down=null;firstRow=-1;sel=-1;selecting=false;visible()
 }
 let observer=null,lastOpts='',lastTrack='',prevIndex=-1;
 function mount(node){
   leave();host=node;lastOpts='';prevIndex=-1;lastTrack='';
   node.addEventListener('input',adjust);
   node.addEventListener('change',apply);
   node.addEventListener('click',activate);
   node.addEventListener('pointercancel',()=>{down=null;seekAt=null});
   node.addEventListener('dblclick',e=>{if(e.target.dataset.waRange==='pan')change({ampBalance:0})});
   by('.wa-scroll').addEventListener('scroll',()=>rows(),{passive:true});
   const deck=by('.wa-screen'),album=by('.wa-cover');
   for(const zone of [deck,album,by('.wa-credits')]){
    zone.addEventListener('pointerdown',e=>{
      if(!e.isPrimary||e.target.closest('input,.wa-dials'))return;
      down=[e.clientX,e.clientY];
      if(phone&&settings.swipe&&(e.pointerType!=='mouse'||e.buttons===1))
        (e.target.closest('button')||zone).setPointerCapture?.(e.pointerId);
    });
    zone.addEventListener('pointerup',e=>{
      if(!down)return;
      const dx=e.clientX-down[0],dy=e.clientY-down[1];down=null;
      if(Math.max(Math.abs(dx),Math.abs(dy))<46||!phone||!settings.swipe)return;
      const cancelTap=ev=>{ev.preventDefault();ev.stopPropagation()};
      zone.addEventListener('click',cancelTap,{once:true,capture:true});
      setTimeout(()=>zone.removeEventListener('click',cancelTap,true),45);
      if(Math.abs(dx)>Math.abs(dy))send(dx<0?'next':'prev');
      else if(dy>0)minimizePlayer();else showQueue();
    });
   }
   if(window.ResizeObserver){
    observer=new ResizeObserver(()=>{if(host!==node)return;if(!node.isConnected){leave();return}measureLabel();rows()});
    observer.observe(node);observer.observe(by('.wa-scroll'));observer.observe(by('.wa-strip'));
   }
   layout();
 }
 function sync(position){
   const node=document.querySelector('.amp');if(!node){leave();return}
   const t=song();if(!t)return;
   const first=host!==node;
   if(first)mount(node);
   const p=phone?state:player,o=opt(),n=index(),changed=nowId!==t.id||n!==prevIndex;
   const token=[t.id,t.title,t.artist,t.album,t.art].join('|');
   if(changed||token!==lastTrack){
     if(nowId!==t.id)clip=null;
     nowId=t.id;prevIndex=n;lastTrack=token;seekAt=null;sel=-1;selecting=false;title(t,n);
   }
   const signature=[o.ampOn,o.ampPre,o.ampVolume,o.volume,o.ampBalance,o.ampBands].join('/');
   if(signature!==lastOpts){lastOpts=signature;readEQ()}
   const go=!!playing(),dj=phone?p.live||p.holding:p.voice||p.manualPending;
   const repeat=phone?queue.repeat:p.repeat;
   const credits=by('.wa-credits'),live=phone&&p.live&&p.speech;
   if(live||credits.classList.contains('wa-talking')){
     credits.classList.toggle('wa-talking',!!live);
     txt(credits.querySelector('b'),live?'DJ al micrófono':t.title);
     txt(credits.querySelector('small'),live?p.speech:[t.artist,t.album].filter(Boolean).join(' · '));
     credits.setAttribute('aria-label',live?'Leer intervención del DJ':'Opciones de canción');
   }
   pressed('shuffle',phone?queue.shuffle:p.shuffle);pressed('repeat',repeat>0);
   txt(by('.wa-repeat sup'),repeat===2?'1':'');
   action('repeat').title=['Repetición desactivada','Repetir cola','Repetir canción'][repeat]||'Repetición';
   action('shuffle').disabled=action('repeat').disabled=fixed();
   pressed('fav',phone?fav(t.id):p.favs.includes(t.id));
   pressed('dj',dj||o.enabled);
   txt(by('[data-amp=dj] span'),dj?'CORTAR':fixed()?'VIAJE':'MI DJ');
   action('dj').setAttribute('aria-label',dj?'Interrumpir voz':fixed()?'Ver sesión':o.enabled?'Llamar al DJ':'Opciones del DJ');
   pressed('beats',o.beatMix);
   txt(by('[data-amp=beats] span'),p.bpm>0?Math.round(p.bpm)+' BPM':'MEZCLA');
   const mix=phone?p:player.mixFrame?.(),next=mix?.mixing&&item(ids()[mix.mixIndex]);
   if(next){
     const pc=clamp(mix.mixProgress||0,0,1);
     const label=by('.wa-strip span');label.classList.remove('wa-scrolltext');
     txt(label,Math.round(pc*100)+'% > '+textTitle(next));
     by('.wa-song').style.setProperty('--mix',pc*100+'%');host.classList.add('wa-mixing');
   }else if(host.classList.contains('wa-mixing')){
     host.classList.remove('wa-mixing');title(t,n)
   }
   const mark=phone?p.loading:!p.ready;
   by('.wa-flag').dataset.kind=mark?'wait':go?'play':time()?'pause':'stop';
   if(first||go!==wasPlaying)by('.wa-shade .wa-metal').innerHTML=go?glyph('pause'):glyph('play');
   paint(seekAt??(typeof position==='number'?position:time()));sampleTime=performance.now();
   spec();queueState(changed);if(changed||go!==wasPlaying||first||!meterTimer)visual();wasPlaying=go;
 }
 function mix(frame){
   if(!host?.isConnected||!phone||!frame?.mixing)return;
   const t=item(ids()[frame.mixIndex]);if(!t||frame.mixTo!==t.id)return;
   const label=by('.wa-strip span'),pc=clamp(frame.mixProgress||0,0,1);
   txt(label,Math.round(pc*100)+'% > '+textTitle(t));label.classList.remove('wa-scrolltext');
   by('.wa-song').style.setProperty('--mix',pc*100+'%');host.classList.add('wa-mixing');
 }
 document.addEventListener('visibilitychange',()=>{visible();visual()});
 document.addEventListener('keydown',e=>{
   if(!host?.isConnected||e.altKey||e.ctrlKey||e.metaKey||e.repeat||e.target.closest('select,input,textarea,[contenteditable=true]')||document.querySelector('dialog[open],#overlay:not([hidden]),#lyricView:not([hidden])'))return;
   const name=({z:'prev',x:'play',c:'pause',v:'stop',b:'next',j:'focus'})[e.key.toLowerCase()];
   if(name){e.preventDefault();action(name)?.click()}
 });
 return {html,sync,leave,frames,preview,mix,focusRow};
})();
