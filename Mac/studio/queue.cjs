'use strict';

// There is only one resident model. An interrupted preload keeps its original
// promise and its place, unless the player has already skipped that song.
class VoiceQueue{
 constructor(){this.active=null;this.pending=[]}
 submit(fn,signal,interactive=false){
  return new Promise((resolve,reject)=>{
   signal?.throwIfAborted();
   if(this.pending.length>=7&&!interactive)throw Error('Hay varias locuciones en preparación. Vuelve a intentarlo en un momento.');
   if(this.pending.length>=10)throw Error('Hay varias pruebas en curso.');
   const item={fn,signal,interactive,resolve,reject};
   item.cancel=()=>{
    if(this.active===item)item.controller.abort(signal.reason);
    else{
     const i=this.pending.indexOf(item);
     if(i>=0)this.pending.splice(i,1);
    }
    reject(signal.reason);
   };
   signal?.addEventListener('abort',item.cancel,{once:true});
   this.pending.push(item);
   if(interactive&&this.active&&!this.active.interactive&&!this.active.controller.signal.aborted){
    this.active.resume=true;
    this.active.controller.abort();
   }
   this.pump();
  });
 }
 async pump(){
  if(this.active||!this.pending.length)return;
  const idx=this.pending.findIndex(i=>i.interactive);
  const [item]=this.pending.splice(Math.max(idx,0),1);
  this.active=item;
  const controller=item.controller=new AbortController();
  item.resume=false;
  let value,error;
  try{
   item.signal?.throwIfAborted();
   value=await item.fn(controller.signal);
  }catch(e){error=e}
  finally{
   this.active=null;
   if(item.resume&&!item.signal?.aborted&&!item.stopped){
    this.pending.unshift(item);
   }else{
    item.signal?.removeEventListener('abort',item.cancel);
    const failure=controller.signal.reason||error;
    if(failure)item.reject(failure);
    else item.resolve(value);
   }
   void this.pump();
  }
 }
 stop(){
  const error=Error('Se ha detenido el motor de voz.');
  for(const item of this.pending.splice(0)){
   item.signal?.removeEventListener('abort',item.cancel);
   item.reject(error);
  }
  if(this.active){
   this.active.stopped=true;
   this.active.controller.abort(error);
   this.active.reject(error);
  }
 }
}
module.exports={VoiceQueue};
