'use strict';
// Una sola ventana circular estéreo del audio que decodifica el reproductor.
// Mientras el usuario agarra el disco, el lector continúa llenando la parte
// derecha de la ventana sin sonar directamente en los altavoces.
class Groove extends AudioWorkletProcessor {
  constructor(){
    super();
    this.size=Math.ceil(sampleRate*17);
    this.left=new Float32Array(this.size);
    this.right=new Float32Array(this.size);
    this.clear();
    this.port.onmessage=e=>this.command(e.data);
  }
  clear(){
    this.head=this.low=this.high=this.cursor=this.target=this.anchor=0;
    this.velocity=this.volume=0;
    this.record=false;this.held=false;this.speed=1;
  }
  command(m){
    switch(m.cmd){
      case 'drop':this.dead=true;break;
      case 'reset':this.clear();break;
      case 'record':this.record=m.active;this.speed=m.speed;break;
      case 'hold':
        this.held=true;this.target=this.anchor=this.cursor=this.head;
        this.speed=m.speed;this.velocity=this.volume=0;
        break;
      case 'move':
        if(this.held)this.target=this.anchor+m.delta*sampleRate/1000;
        break;
      case 'cue':{
        const pos=this.anchor+m.delta*sampleRate/1000;
        this.held=this.record=false;
        if(pos<this.low||pos>this.high)this.clear();
        else this.head=Math.floor(pos);
        break;
      }
    }
  }
  process(inputs,outputs){
    if(this.dead)return false;
    const left=inputs[0][0],right=inputs[0][1]||left;
    const L=outputs[0][0],R=outputs[0][1],n=this.size;
    if(this.record&&left){
      const end=Math.min(this.held?this.anchor+sampleRate*8.25:Infinity,this.head+left.length*this.speed);
      // El número de muestras almacenadas representa tiempo de grabación,
      // incluso al girar el motor más rápido durante la lectura anticipada.
      for(let j=Math.ceil(this.head);j<end;j++){
        const t=(j-this.head)/this.speed,k=Math.floor(t),b=Math.min(left.length-1,k+1),f=t-k;
        this.left[j%n]=left[k]+f*(left[b]-left[k]);
        this.right[j%n]=right[k]+f*(right[b]-right[k]);
      }
      this.head=end;this.high=Math.max(this.high,Math.ceil(end));this.low=Math.max(0,this.high-n);
    }
    if(!this.held)return true;
    // El cabezal sigue la posición marcada, no un bucle. La velocidad cambia
    // de signo al cambiar de sentido y tiende a cero al detener la mano.
    const lo=this.low,hi=this.high-2;
    if(hi<=lo)return true;
    const target=Math.min(hi,Math.max(lo,this.target));
    const slew=1-Math.exp(-1/(sampleRate*.005)),ramp=1-Math.exp(-1/(sampleRate*.003));
    for(let j=0;j<L.length;j++){
      const speed=Math.max(-6,Math.min(6,(target-this.cursor)/(sampleRate*.021)));
      this.velocity+=(speed-this.velocity)*slew;
      this.cursor=Math.max(lo,Math.min(hi,this.cursor+this.velocity));
      this.volume+=(Math.min(1,Math.abs(this.velocity)*9)-this.volume)*ramp;
      const i=Math.floor(this.cursor),a=i%n,b=(i+1)%n,k=this.cursor-i;
      L[j]=(this.left[a]+k*(this.left[b]-this.left[a]))*this.volume;
      R[j]=(this.right[a]+k*(this.right[b]-this.right[a]))*this.volume;
    }
    return true;
  }
}
registerProcessor('ondia-groove',Groove);
