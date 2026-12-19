'use strict';
// El worklet no codifica ni espera a la red. Entrega dos canales de 4
// tramas MP3 por bloque y deja en silencio su salida de monitorización.
class CastTap extends AudioWorkletProcessor {
  constructor(){
    super();
    this.active=true;
    this.port.onmessage=()=>{this.active=false};
    this.pcm=new Int16Array(9216);
    this.offset=0;
  }
  process(inputs,outputs){
    if(!this.active)return false;
    const [left,right=left]=inputs[0];
    const frames=outputs[0][0].length;
    for(let i=0;i<frames;i++){
      const j=this.offset++;
      if(left){
        this.pcm[j]=Math.max(-32768,Math.min(32767,left[i]*32768));
        this.pcm[j+4608]=Math.max(-32768,Math.min(32767,right[i]*32768));
      }
      if(this.offset===4608){
        this.port.postMessage(this.pcm,[this.pcm.buffer]);
        this.pcm=new Int16Array(9216);
        this.offset=0;
      }
    }
    return true;
  }
}
registerProcessor('ondia-cast',CastTap);
