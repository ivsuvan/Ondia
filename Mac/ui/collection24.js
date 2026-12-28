'use strict';
window.Collection24=(function(){
 let openDB,visit=null,stamp=0,cursor=0,written=0,storeFailed=false;
 function db(){
  return openDB||=new Promise((resolve,reject)=>{
    const req=indexedDB.open('ondia-escuchas',1);
    req.onupgradeneeded=()=>req.result.createObjectStore('visits',{keyPath:'key'});
    req.onsuccess=()=>resolve(req.result);
    req.onerror=()=>reject(req.error);
  });
 }
 function flush(){
  if(visit&&visit.ms>=1000&&visit.ms!==written){
   written=visit.ms;
   const val={...visit};
   db().then(d=>{
    const tx=d.transaction('visits','readwrite');
    tx.onabort=()=>{storeFailed=true};
    tx.objectStore('visits').put(val);
   }).catch(()=>{storeFailed=true});
  }
 }
 function advance(){
   flush();stamp=written=0;visit=null;
 }
 function meter(){
   if(!p.ready)return;
   if(p.isPlaying&&radio)stop();
   if(!p.isPlaying||p.castVoice||!p.track||p.voice&&!p.voice.overlap){
    if(stamp){stamp=0;flush()}return;
   }
   const t=p.track,now=performance.now(),pos=p.songMs;
   if(visit?.id!==t.id){
    advance();
    visit={id:t.id,key:crypto.randomUUID(),title:t.title,artist:t.artist||'Artista desconocido',genre:style(t),at:Date.now(),ms:0,n:1};
   }
   const elapsed=now-stamp,delta=pos-cursor;
   if(stamp&&elapsed>0&&elapsed<5500&&delta>0&&delta<=elapsed*2.5+300)visit.ms+=Math.round(Math.min(elapsed,delta*2));
   cursor=pos;stamp=now;
   if(visit.ms-written>=6000)flush()
 }
 setInterval(meter,500);window.addEventListener('beforeunload',flush);
 async function query({mode,page,request,clear}){
  try{
   flush();const d=await db();
   if(clear){advance();d.transaction('visits','readwrite').objectStore('visits').clear();storeFailed=false}
   if(storeFailed)throw Error();
   const all=await new Promise((ok,no)=>{
    const r=d.transaction('visits').objectStore('visits').getAll();
    r.onsuccess=()=>ok(r.result);r.onerror=no
   });
   all.sort((a,b)=>b.at-a.at);
   const answer={request,page,mode,totals:{n:all.length,first:all.at(-1)?.at,ms:all.reduce((a,b)=>a+b.ms,0)}};
   let items=all;
   for(const [key,name] of [['id','songs'],['artist','artists'],['genre','genres']]){
    const map=new Map();
    for(const entry of all){
     let item=map.get(entry[key]);
     if(!item){item={title:key==='id'?entry.title:entry[key],artist:key==='id'?entry.artist:'',at:entry.at,n:0,ms:0};map.set(entry[key],item)}
     item.n++;item.ms+=entry.ms;
    }
    const ranking=[...map.values()].sort((a,b)=>b.n-a.n||b.ms-a.ms||b.at-a.at);
    answer.totals[name]=ranking.length;answer[key]=ranking.slice(0,5);
    if(mode===key)items=ranking
   }
   answer.rows=items.slice(page*50,page*50+50);answer.more=items.length>page*50+50;
   Listening24.stats(answer);
  }catch{Listening24.stats({request,error:'No se ha podido abrir el historial en este Mac.'})}
 }
 const favorites=()=>p.stations||[];
 const save=x=>{p.stations=x;p.save()};
 let radio,name='';
 function stop(){
   if(!radio)return;
   const audio=radio;radio=null;name='';
   audio.onended=audio.onerror=audio.onplaying=null;
   audio.pause();audio.removeAttribute('src');audio.load();
   document.getElementById('liveDock')?.remove();
   document.documentElement.classList.remove('radioLive');
   Listening24.update();
 }
 function play(row){
   if(!row.url.startsWith('https://'))return;
   stop();p.pause();name=row.name;
   const audio=radio=new Audio();
   audio.volume=o().volume??.8;
   audio.preload='none';
   const dock=document.createElement('div');dock.id='liveDock';
   dock.innerHTML=`${I('radio',24)}<div class="grow"><b class="ell">${esc(name)}</b><small>Conectando…</small></div><button id="livePick">Emisoras</button><button id="liveOff">Detener</button>`;
   $('#shell').appendChild(dock);
   $('#livePick').onclick=Listening24.radio;$('#liveOff').onclick=stop;
   document.documentElement.classList.add('radioLive');Listening24.update();
   const fail=()=>{
    if(audio!==radio)return;
    stop();const note='No se ha podido sintonizar la emisora. Prueba otro enlace de audio.';
    if($('#onAir24'))$('#onAir24').textContent=note;else toast(note);
   };
   audio.onplaying=()=>{if(audio===radio)$('#liveDock small').textContent='En directo'};
   audio.onended=audio.onerror=fail;
   audio.src=row.url;audio.play().catch(fail);
   setTimeout(()=>{if(audio===radio&&audio.readyState<2)fail()},25000)
 }
 async function search(payload){
   try{Listening24.stations({request:payload.request,rows:await api.call('stationSearch',payload)})}
   catch{Listening24.stations({request:payload.request,error:'No se ha podido consultar el directorio. Puedes abrir una URL o tus favoritas.'})}
 }
 return {query,advance,play,stop,search,favorites,save,isRadio:()=>name}
})();
