'use strict';
const {pcmInfo}=require('./engine.cjs');
const fs=require('node:fs/promises');
const RATE=16000, FRAME=320, HZ=RATE/FRAME, LIMIT=120, MAX=15*HZ;
const tooLong='La grabación supera los 2 minutos. Elige otra más corta.';
const noSpeech='No se oye una voz clara. Prueba con otra grabación sin música ni ruido.';

// Standalone PCM file. Never carry tags, private metadata or other samples
// from the source into the saved profile or its exported reference.
function wave(pcm){
 const out=Buffer.alloc(44+pcm.length);
 out.write('RIFF');out.writeUInt32LE(out.length-8,4);out.write('WAVEfmt ',8);
 out.writeUInt32LE(16,16);out.writeUInt16LE(1,20);out.writeUInt16LE(1,22);
 out.writeUInt32LE(RATE,24);out.writeUInt32LE(RATE*2,28);
 out.writeUInt16LE(2,32);out.writeUInt16LE(16,34);
 out.write('data',36);out.writeUInt32LE(pcm.length,40);pcm.copy(out,44);
 return out;
}

// Estimates in 20 ms frames. Prefer voiced sounds with pauses at the
// boundaries over hiss, clipping, DC, rumble or a lone loud transient.
function measure(pcm){
 const rows=[],levels=[];
 for(let pos=0;pos<pcm.length;pos+=2*FRAME){
  const count=Math.min(FRAME,(pcm.length-pos)/2);
  let sum=0,power=0,steps=0,clips=0,cross=0,prev=pcm.readInt16LE(pos),peak=0;
  for(let i=0;i<count;i++){
   const x=pcm.readInt16LE(pos+2*i);
   sum+=x;power+=x*x;steps+=(x-prev)**2;
   if((x<0)!==(prev<0))cross++;
   if(Math.abs(x)>32440)clips++;
   peak=Math.max(peak,Math.abs(x));prev=x;
  }
  const variance=Math.max(0,power/count-(sum/count)**2),rms=Math.sqrt(variance);
  const tilt=steps/(count*variance+1);
  const voiced=count>=FRAME/2&&peak>=80&&rms>=24&&tilt>.0005&&tilt<1.05&&cross/count<.36;
  if(voiced)levels.push(rms);
  rows.push({rms,voiced,penalty:Math.min(1,clips*12/count)});
 }
 if(levels.length<8)throw Error(noSpeech);
 levels.sort((a,b)=>a-b);
 const ref=levels[Math.floor(levels.length*.8)];
 // A loud preamble shouldn't mask a quieter speaker later in the file.
 const gate=Math.max(24,Math.min(ref*.065,levels[Math.floor(levels.length*.25)]*.7,220));
 let good=0;
 const sums=[0];
 for(let i=0;i<rows.length;i++){
  const row=rows[i];
  row.active=row.voiced&&row.rms>=gate;
  if(row.active)good++;
  // Syllabic modulation favours speech over a sustained chord or hum.
  let low=row.rms,high=row.rms;
  for(let j=Math.max(0,i-7);j<=Math.min(rows.length-1,i+7);j++){
   low=Math.min(low,rows[j].rms);high=Math.max(high,rows[j].rms);
  }
  const steady=high?Math.max(0,2*low/high-1):0;
  const weight=row.active?1-row.penalty*1.6-.81*steady:row.rms<gate?-.37:-.57;
  sums.push(sums.at(-1)+weight);
 }
 if(good<8)throw Error(noSpeech);
 return {rows,sums,gate};
}

// M4A's movie duration accounts for the edit list, unlike the duration
// of the encoded packets. Only read fixed-size box headers, never mdat.
async function movieSeconds(path){
 const src=await fs.open(path,'r');
 try{
  const head=Buffer.alloc(48);
  let end=(await src.stat()).size,pos=0,inMovie=false;
  for(let i=0;i<128&&pos+8<=end;i++){
   const {bytesRead}=await src.read(head,0,head.length,pos);
   if(bytesRead<8)return null;
   const type=head.toString('latin1',4,8);
   let size=head.readUInt32BE(),len=8;
   if(size===1){
    if(bytesRead<16)return null;
    size=Number(head.readBigUInt64BE(8));len=16;
   }
   if(!size)size=end-pos;
   if(size<len||!Number.isSafeInteger(pos+size)||pos+size>end)return null;
   if(type==='moov'&&!inMovie){inMovie=true;end=pos+size;pos+=len;continue}
   if(type==='mvhd'&&inMovie){
    const version=head[len],p=len+(version===1?20:12);
    if(version>1||Math.min(bytesRead,size)<p+(version===1?12:8))return null;
    const scale=head.readUInt32BE(p);
    const ticks=version===1?Number(head.readBigUInt64BE(p+4)):head.readUInt32BE(p+4);
    return scale?ticks/scale:null;
   }
   pos+=size;
  }
 }finally{await src.close()}
 return null;
}

async function importedSlices(buf,source){
 const {duration,rate,offset}=pcmInfo(buf);
 if(duration>LIMIT&&duration<=LIMIT+.065&&/\.m4a$/i.test(source)){
  const declared=await movieSeconds(source).catch(()=>null);
  // Only ignore a short AAC tail if the actual presentation fits.
  if(declared>0&&declared<=LIMIT&&duration-declared<=.065){
   const end=offset+Math.round(rate*declared)*2;
   if(rate===RATE)return slices(wave(buf.subarray(offset,end)));
  }
 }
 return slices(buf);
}

function slices(buf){
 const {rate,duration,offset,size}=pcmInfo(buf);
 if(duration>LIMIT)throw Error(tooLong);
 if(rate!==RATE)throw Error('No se pudo convertir el audio a 16 kHz.');
 if(duration<.5)throw Error('La muestra es demasiado breve. Elige una grabación con una frase completa.');
 const pcm=buf.subarray(offset,offset+size);
 const {rows,sums,gate}=measure(pcm);
 const n=rows.length,choices=[];
 // Keep the entire take when it already fits, apart from long blank edges.
 let from=0,to=n;
 while(from<n&&!rows[from].active)from++;
 while(to>from&&!rows[to-1].active)to--;
 if(to-from<9)throw Error(noSpeech);
 from=from<22?0:from-7;
 to=n-to<22?n:to+7;
 if(to-from<26){from=Math.max(0,to-26);to=Math.min(n,from+26)}
 if(to-from<=MAX){
  choices.push({a:from,b:to});
 }else{
  const cost=i=>i<=from||i>=to?0:Math.min(1,Math.min(rows[i-1].rms,rows[i].rms)/(gate*2));
  // Prefix sums make it cheap to evaluate every possible starting point.
  // Keep the best endpoint per start, then offer substantially different takes.
  const ranked=[];
  for(let a=from;a<=to-26;a++){
   if(!rows[Math.min(a+6,to-1)].active&&!rows[a].active)continue;
   let best=null;
   const last=Math.min(to,a+MAX);
   for(let b=Math.min(a+50,last);;b=Math.min(last,b+5)){
    const len=b-a,total=sums[b]-sums[a];
    if(total>0){
     const score=total/len*.65+Math.min(total/(10*HZ),1)*.52
       -.033*Math.abs(len/HZ-10)-.095*(cost(a)+cost(b));
     if(!best||best.score<score)best={a,b,score};
    }
    if(b===last)break;
   }
   if(best)ranked.push(best);
  }
  ranked.sort((a,b)=>b.score-a.score);
  for(const item of ranked){
   if(choices.some(c=>Math.min(c.b,item.b)-Math.max(c.a,item.a)>.32*Math.min(c.b-c.a,item.b-item.a)))continue;
   if(choices.length&&item.score<Math.max(.06,choices[0].score*.45))continue;
   choices.push(item);if(choices.length===5)break;
  }
  if(!choices.length)throw Error(noSpeech);
 }
 return choices.map(({a,b})=>{
  const part=pcm.subarray(a*FRAME*2,b*FRAME*2);
  return {start:a/HZ,duration:part.length/(2*RATE),sourceDuration:duration,data:wave(part)};
 });
}
module.exports={slices,importedSlices,tooLong,LIMIT,RATE};
