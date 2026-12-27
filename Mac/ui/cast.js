'use strict';
window.CastAudio=(()=>{
  const {api}=window;
  let receivers=[],current=null,state={state:'idle'},closing;
  const modules=new WeakMap();
  function change(status){
    state=status;window.dispatchEvent(new Event('castchange'));
  }
  async function scan(){
    receivers=await api.call('castSearch');
    return receivers.map(r=>({...r}));
  }
  function release(s,error){
    if(current!==s)return;
    current=null;
    const {node,ctx,master,session}=s;
    if(s.tracks){
      // Antes de volver al Mac hay que retirar el archivo del receptor.
      // Una pérdida de red no debe arrancar el altavoz local por sorpresa.
      return closing=api.call('castStop',{session}).catch(()=>{}).then(()=>{
        window.player.disconnectTracks(session,!!error);
        closing=null;
        change(error?{state:'error',error}:{state:'idle'});
      });
    }
    if(s.remote&&ctx.state!=='closed')master.connect(ctx.destination);
    if(node){
      node.port.onmessage=null;node.onprocessorerror=null;
      node.port.postMessage('stop');node.port.close();
      try{master.disconnect(node)}catch{}
      node.disconnect();
    }
    change(error?{state:'error',error}:{state:'idle'});
    return api.call('castStop',{session}).catch(()=>{});
  }
  async function start(id){
    const device=receivers.find(d=>d.id===id);
    if(!device)throw Error('Busca de nuevo el dispositivo.');
    if(current||closing)await stop();
    const session=crypto.randomUUID();
    const s=current={session,name:device.name,tracks:window.player.options.castMode==='dj'};
    change({state:'connecting',name:s.name});
    try{
      if(s.tracks){
        const connected=await api.call('castStart',{id,session,mode:'tracks'});
        if(current!==s)return false;
        if(!connected){await release(s);return false}
        window.player.connectTracks(session);
        change({state:'connected',name:s.name,mode:'dj'});
        return true;
      }
      const {master,ctx}=window.player.castSource();
      Object.assign(s,{master,ctx});
      let module=modules.get(ctx);
      if(!module){
        module=ctx.audioWorklet.addModule('cast-tap.js').catch(()=>{
          modules.delete(ctx);throw Error('No se pudo preparar el envío de audio.');
        });
        modules.set(ctx,module);
      }
      await module;
      if(current!==s)return false;
      const node=s.node=new AudioWorkletNode(ctx,'ondia-cast',{
        channelCount:2,channelCountMode:'explicit',outputChannelCount:[2]
      });
      node.onprocessorerror=()=>release(s,'Se ha detenido el envío. El audio ha vuelto al Mac.');
      node.port.onmessage=({data:pcm})=>{
        if(current===s)api.call('castAudio',{session,pcm}).catch(()=>release(s,'Se ha interrumpido el envío.'));
      };
      master.connect(node);node.connect(ctx.destination);
      const connected=await api.call('castStart',{id,session,rate:ctx.sampleRate});
      if(current!==s)return false;
      if(!connected){release(s);return false}
      // Mantener la escucha local hasta que el receptor descargue audio y
      // confirme PLAYING. La toma de monitorización sigue activa en pausa.
      master.disconnect(ctx.destination);s.remote=true;
      change({state:'connected',name:s.name});
      return true;
    }catch(e){
      if(current!==s)return false;
      await release(s,e.message||'No se pudo iniciar la emisión.');
      throw e;
    }
  }
  async function stop(){
    if(current)await release(current);
    else if(closing)await closing;
    else if(state.state!=='idle')change({state:'idle'});
  }
  api.on('castTrack',event=>{
    if(current?.tracks&&current.session===event.session)window.player.trackState(event);
  });
  api.on('castLost',({session,error})=>{
    if(current?.session===session)release(current,error);
  });
  window.addEventListener('pagehide',()=>void stop());
  return {scan,start,stop,status:()=>({...state})};
})();
