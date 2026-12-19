'use strict';
// Un único módulo de nuestra compilación, empaquetado con la app. Sin red,
// importaciones de JavaScript o acceso a archivos del usuario.
(()=>{
  function init(){
    const payload='__ONDIA_WASM__';
    const bytes=Uint8Array.from(atob(payload),c=>c.charCodeAt(0));
    const {exports:e}=new WebAssembly.Instance(new WebAssembly.Module(bytes),{});
    if(e.abi()!==200)throw Error('Versión del motor incompatible');
    const values=n=>new Float64Array(e.memory.buffer,e.values(),n);
    const blocks=new Int16Array(e.memory.buffer,e.pcm16(),9216);
    let pcm=blocks;
    return Object.freeze({
      version:'2.0.0', backend:'Rust · WebAssembly',
      detect(mono,rate,start=0){
        if(!mono?.length||mono.length>31*48000||!Number.isInteger(rate))return null;
        const ptr=e.samples(mono.length);
        if(!ptr)return null;
        new Float32Array(e.memory.buffer,ptr,mono.length).set(mono);
        return e.detect(rate,start)?Array.from(values(4)):null;
      },
      consensus(groups){
        if(!groups.length||groups.length>128)return 0;
        const a=values(4*groups.length);
        for(let i=0;i<groups.length;i++){
          const g=groups[i];
          if(!g||g.length!==4)return 0;
          a.set(g,i*4);
        }
        return e.consensus(groups.length);
      },
      gain(power,peak){
        if(power.length>512)return NaN;
        values(power.length).set(power);
        return e.gain(power.length,peak);
      },
      limit(data,previous,rate){
        if(data.length!==9216)return previous;
        if(!pcm.length)pcm=new Int16Array(e.memory.buffer,e.pcm16(),9216);
        pcm.set(data);
        const scale=e.limit(previous,rate);
        if(scale<1)data.set(pcm);
        return scale;
      },
      shape(){
        const ptr=e.shape();
        return new Float32Array(e.memory.buffer,ptr,65537).slice();
      },
      window:e.window,remaining:e.remaining,
      mac_plan(...args){e.mac_plan(...args);return Array.from(values(5))},
      mac_window(...args){e.mac_window(...args);return Array.from(values(2))},
      mac_cross:e.mac_cross,mac_compensate:e.mac_compensate
    });
  }
  let core=null;
  try{core=init()}catch{ /* El motor de compatibilidad permanece disponible. */ }
  if(typeof module==='object'&&module.exports&&typeof require==='function')module.exports=core;
  else globalThis.OndiaEngine=core;
})();
