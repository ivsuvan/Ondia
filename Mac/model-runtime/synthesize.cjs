'use strict';
// Esta unidad corre en un proceso de utilidad de Electron, nunca en el hilo de
// la interfaz. Se recicla al cambiar de modelo o al cancelar una locución.
const path = require('node:path');
const os = require('node:os');
const engine = require('./sherpa-onnx.node');
const {join} = path;
const port = process.parentPort;
const post = data => port ? port.postMessage(data) : process.send(data);
const clamp = (n,low,high) => Math.min(high,Math.max(low,n));
let voiceModel;

function load(root, hd) {
  const definition = {
    model: join(root, hd ? 'model.onnx':'es_ES-sharvard-medium.onnx'),
    tokens: join(root,'tokens.txt'),
    dataDir: join(root,'espeak-ng-data')
  };
  if (hd) Object.assign(definition, {voices: join(root,'voices.bin'), lang:'es'});
  const model = {
    [hd?'kokoro':'vits']: definition,
    provider:'cpu', debug:false, numThreads:hd ? clamp(Math.floor(os.availableParallelism()/2),2,4):2
  };
  const handle = engine.createOfflineTts({model,maxNumSentences:1,silenceScale:0.82});
  const sampleRate = engine.getOfflineTtsSampleRate(handle);
  if (sampleRate !== (hd?24000:22050) || engine.getOfflineTtsNumSpeakers(handle) < (hd?54:2)) throw Error('modelo');
  return {handle,sampleRate};
}

// Conservar títulos entrecomillados y abreviaturas al dividir intervenciones.
function segments(text) {
  const list=[];
  let start=0,depth=0,quotes=false;
  for(let i=0;i<text.length-2;i++){
    const c=text[i];
    if(c==='"')quotes=!quotes;
    if('«“(['.includes(c))depth++;
    if('»”)]'.includes(c))depth=Math.max(0,depth-1);
    if(text[i+1]!==' ')continue;
    const end='»”") ]'.includes(c)?text[i-1]:c;
    if(i-start<192 && (depth || quotes || !'.!?…'.includes(end) || !/[\p{Lu}\p{N}¿¡«“"(]/u.test(text[i+2])))continue;
    const part=text.slice(start,i+1);
    if(end==='.' && /(?:^|\s)(?:(?:\p{L}\.){1,4}|(?:mr|mrs|ms|dr|dra|sr|sra|srta|prof|dña|feat|ft|vol|op|st|vs|prod|núm|nº|pág|ej|art|av|ee|uu|jr)\.)$/iu.test(part))continue;
    if(/[\p{L}\p{N}]/u.test(part))list.push(part);
    start=i+2;
  }
  if(/[\p{L}\p{N}]/u.test(text.slice(start)))list.push(text.slice(start));
  return list;
}
function pronounce(text) {
  return text.replace(/\bDJ\b/gi,'diyéi').replace(/\bheavy metal\b/gi,'jevi métal')
    .replace(/\bheavy\b/gi,'jevi').replace(/\bjazz\b/gi,'yas').replace(/…| · /g,', ')
    .replace(/ & /g,' y ').replace(/[«»“”]/g,'').trim();
}
function synth({root,engine:kind,sid,rate,script}) {
  const {handle,sampleRate:sr}=voiceModel ||= load(root,kind==='kokoro');
  const chunks=segments(script);
  if(!chunks.length || chunks.length>28)throw Error('guion');
  const output=new Float32Array(sr*85);
  let length=0,peak=0,tail=0;
  for(let i=0;i<chunks.length;i++){
    const raw=chunks[i],prev=chunks[i-1]||'';
    const closing=i>0 && i===chunks.length-1, punch=closing && raw.length<=32 && prev.length>=25;
    const question=raw.includes('¿') || raw.endsWith('?');
    const pace=question?.978:punch?.958:raw.endsWith('!')?1.023:raw.endsWith('…')?.969:closing?.987:raw.length>=64?1.016:1;
    const gap=prev.endsWith('…')?425:prev.endsWith('?')?(punch?408:344):punch?330:prev.endsWith('!')?170:prev.length<20?164:prev.length>=72?307:200+prev.length;
    const pause=i?Math.round((gap+(question&&!prev.endsWith('?')?35:0))*clamp(1+(1-rate)*.48,.9,1.12)):0;
    // Electron usa el sandbox de memoria de V8. Node debe copiar los datos a un ArrayBuffer propio.
    const {samples,sampleRate}=engine.offlineTtsGenerate(handle,{
      text:pronounce(raw), sid, speed:clamp(pace*rate,.78,1.28), enableExternalBuffer:false
    });
    if(!samples || sampleRate!==sr)throw Error('audio');
    let first=0,last=samples.length;
    while(first<last && Math.abs(samples[first])<.00085)first++;
    while(last>first && Math.abs(samples[last-1])<.00085)last--;
    if(first>=last)throw Error('silencio');
    const lead=Math.min(first,Math.floor(sr*.05));
    const gapFrames=Math.max(0,Math.floor(pause*sr/1000)-tail-lead);
    tail=Math.min(samples.length-last,Math.floor(sr*.095));
    const fragment=samples.subarray(first-lead,last+tail);
    if(length+gapFrames+fragment.length>output.length)throw Error('duración');
    length+=gapFrames;
    const ramp=Math.min(Math.floor(sr*.003),Math.floor(fragment.length/2));
    for(let n=0;n<fragment.length;n++){
      const v=fragment[n]*(ramp?Math.min(1,(n+1)/ramp,(fragment.length-n)/ramp):1);
      peak=Math.max(peak,Math.abs(v));
      output[length++]=v;
    }
  }
  if(!(peak>=.01) || !Number.isFinite(peak) || length<sr/6)throw Error('silencio');
  const size=length*2;
  const wav=Buffer.alloc(44+size);
  wav.write('RIFF',0);wav.writeUInt32LE(36+size,4);wav.write('WAVEfmt ',8);
  wav.writeUInt32LE(16,16);wav.writeUInt16LE(1,20);wav.writeUInt16LE(1,22);
  wav.writeUInt32LE(sr,24);wav.writeUInt32LE(2*sr,28);wav.writeUInt16LE(2,32);wav.writeUInt16LE(16,34);
  wav.write('data',36);wav.writeUInt32LE(size,40);
  const gain=Math.min(2.5,.91/peak)*32767;
  for(let i=0;i<length;i++)wav.writeInt16LE(Math.round(gain*output[i]),44+2*i);
  return wav;
}
function generate(message) {
  try{post({id:message.id,data:synth(message)});}
  catch{post({id:message.id,failed:true});}
}
if(port)port.on('message',e=>generate(e.data));
else process.on('message',generate);
