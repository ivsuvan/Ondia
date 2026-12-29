'use strict';
window.Collection24=(function(){
 let visit=null,stamp=0,cursor=0,written=0,flight=null,retryAfter=0,warning='',migration;
 const pending=new Map();
 function migrate(){
  if(!migration)migration=(async()=>{
   if(await api.call('historyNeedsMigration'))await api.call('historyMigrate',{rows:await legacyHistory()});
   warning='';
  })().catch(()=>{
   warning='No se ha podido leer el historial anterior. Se conserva el original. Vuelve a abrir Estadísticas para reintentar.';
   migration=null;
  });
  return migration;
 }
 window.addEventListener('DOMContentLoaded',migrate);
 function queueVisit(){
  if(visit&&visit.ms>=1000&&visit.ms>written)pending.set(visit.visit,{...visit});
 }
 async function drain(){
  if(flight)return flight;
  if(!pending.size)return;
  flight=(async()=>{
   while(pending.size){
    const rows=[...pending.values()].slice(0,200);
    await api.call('historyWrite',{rows});
    for(const row of rows){
      if(pending.get(row.visit)===row)pending.delete(row.visit);
      if(visit?.visit===row.visit)written=Math.max(written,row.ms);
    }
    retryAfter=0;
   }
  })().finally(()=>{flight=null});
  return flight;
 }
 function flush(){
  queueVisit();
  if(pending.size&&!flight&&performance.now()>=retryAfter)drain().catch(()=>{
    if(!retryAfter)toast('No se pudo guardar una escucha. Ondia volverá a intentarlo.');
    retryAfter=performance.now()+5000;
  });
 }
 async function saveHistory(){
  await migrate();
  queueVisit();
  await drain();
 }
 function advance(){
   flush();stamp=written=0;visit=null;
 }
 function meter(){
   if(!p.ready)return;
   if(pending.size&&!flight)flush();
   if(p.isPlaying&&active)stop();
   if(!p.isPlaying||p.castVoice||!p.track||p.voice&&!p.voice.overlap){
    if(stamp){stamp=0;flush()}return;
   }
   const t=p.track,now=performance.now(),pos=p.songMs;
   if(visit?.id!==t.id){
    advance();
    visit={id:t.id,visit:crypto.randomUUID(),title:t.title||'Sin título',artist:t.artist||'Artista desconocido',genre:style(t),at:Date.now(),ms:0};
   }
   const elapsed=now-stamp,delta=pos-cursor;
   if(stamp&&elapsed>0&&elapsed<5500&&delta>0&&delta<=elapsed*2.5+300)visit.ms+=Math.round(Math.min(elapsed,delta*2));
   cursor=pos;stamp=now;
   if(!written&&visit.ms>=1000||visit.ms-written>=5000)flush()
 }
 setInterval(meter,500);
 window.addEventListener('beforeunload',()=>{
   queueVisit();
   if(pending.size)api.flushHistory([...pending.values()]);
 });
 async function query({mode,page,request,clear}){
  try{
   await saveHistory();
   if(clear){
     advance();
     await api.call('historyClear');
     pending.clear();
     await new Promise((ok,no)=>{
       const req=indexedDB.deleteDatabase('ondia-escuchas');
       req.onsuccess=ok;req.onerror=req.onblocked=()=>no(Error('No se pudo quitar la copia de la versión anterior. Cierra las demás ventanas de Ondia.'));
     });
     warning='';
   }
   const {rows:all,sync}=await api.call('historyRead');
   all.sort((a,b)=>b.at-a.at);
   const answer={request,page,mode,sync,warning,totals:{n:all.length,first:all.at(-1)?.at,ms:all.reduce((a,b)=>a+b.ms,0)}};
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
  }catch(e){Listening24.stats({request,error:e.message||'No se ha podido abrir el historial en este Mac.'})}
 }
 const favorites=()=>p.stations||[];
 const save=x=>{p.stations=x;p.save();Tuner.refresh()};
 let radio,active=null,status='',timeout;
 function refresh(){
   document.documentElement.classList.toggle('radioLive',!!active);
   Listening24.update();Tuner.refresh()
 }
 function disconnect(){
   clearTimeout(timeout);
   if(!radio)return;
   const audio=radio;radio=null;
   audio.onended=audio.onerror=audio.onplaying=audio.onwaiting=null;
   audio.pause();audio.removeAttribute('src');audio.load();
 }
 function stop(){
   if(!active)return;
   disconnect();active=null;status='';refresh();
 }
 function volume(){
   if(radio)radio.volume=o().volume??.8;
   const control=$('#fmVolume');
   if(control){control.value=o().volume;paintRange(control)}
 }
 // Al reanudar se conecta a la emisión en directo, sin reproducir audio atrasado.
 function toggle(){
   if(!active)return;
   if(!radio)return play(active);
   disconnect();status='En pausa';refresh()
 }
 function play(row){
   if(!Tuner.valid(row))return;
   disconnect();p.pause();active=row;
   const audio=radio=new Audio();
   audio.preload='none';volume();
   status='Conectando…';refresh();
   const fail=()=>{
     if(audio!==radio)return;
     stop();toast('No se ha podido sintonizar la emisora. Prueba otro enlace de audio.');
   };
   let heard=false;
   audio.onplaying=()=>{
     if(audio!==radio)return;
     clearTimeout(timeout);
     if(!heard){
       heard=true;
       p.recentStations=Tuner.recent(p.recentStations,row);p.save()
     }
     status='En directo';refresh()
   };
   audio.onwaiting=()=>{
     if(audio!==radio||status==='Conectando…')return;
     status='Conectando…';refresh();timeout=setTimeout(fail,25000)
   };
   audio.onended=audio.onerror=fail;
   timeout=setTimeout(fail,25000);
   audio.src=row.url;audio.play().catch(fail)
 }
 async function search(payload){
   try{Listening24.stations({request:payload.request,rows:await api.call('stationSearch',payload)})}
   catch{Listening24.stations({request:payload.request,error:'No se ha podido consultar el directorio. Puedes abrir una URL o tus favoritas.'})}
 }
 return {query,saveHistory,advance,play,stop,search,favorites,save,toggle,volume,
   isRadio:()=>active?.name||'',get active(){return active},get status(){return status}}
})();
