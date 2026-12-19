'use strict';
// Integración aislada en Electron con WAV, voz y servidor de rangos de prueba.
const fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict');
function tone(hz,len,quiet=0){
 const rate=16000,b=Buffer.alloc(44+len*rate*2);
 b.write('RIFF');b.writeUInt32LE(b.length-8,4);b.write('WAVEfmt ',8);
 b.writeUInt32LE(16,16);b.writeUInt16LE(1,20);b.writeUInt16LE(1,22);
 b.writeUInt32LE(rate,24);b.writeUInt32LE(rate*2,28);b.writeUInt16LE(2,32);
 b.writeUInt16LE(16,34);b.write('data',36);b.writeUInt32LE(b.length-44,40);
 for(let i=0;i<rate*(len-quiet);i++)b.writeInt16LE(Math.round(4000*Math.sin(2*Math.PI*hz*i/rate)),44+2*i);
 return b
}
async function host(){
 const {app,protocol,BrowserWindow}=require('electron');
 protocol.registerSchemesAsPrivileged([{scheme:'ondia',privileges:{standard:true,secure:true,stream:true,supportFetchAPI:true,corsEnabled:true}}]);
 await app.whenReady();
 const data={'audio/a':tone(440,12,4),'audio/b':tone(260,12),'voice':tone(1240,4)};
 const scripts=['dj.js','beats.js','player.js','analyze.js'];
 protocol.handle('ondia',req=>{
  const route=new URL(req.url).pathname.slice(1);
  if(route==='index.html')
    return new Response(`<script>
     window.api={call:async(method,req)=>{if(method==='render')return {data:await (await fetch('voice')).arrayBuffer(),script:req.script}}};
     window.decks=[];window.Audio=class extends Audio{constructor(){super();decks.push(this)}}
    </script>`+scripts.map(s=>'<script src="'+s+'"></script>').join(''),{headers:{'content-type':'text/html; charset=utf-8'}});
  if(scripts.includes(route))return new Response(fs.readFileSync(path.join(__dirname,'../ui',route)),{headers:{'content-type':'text/javascript; charset=utf-8'}});
  const b=data[route];if(!b)return new Response(null,{status:404});
  const range=/^bytes=(\d+)-(\d*)$/.exec(req.headers.get('range'));
  const start=range?+range[1]:0,end=range?.[2]?Math.min(b.length,+range[2]+1):b.length;
  const h={'content-type':'audio/wav','content-length':String(end-start),'accept-ranges':'bytes'};
  if(range)h['content-range']='bytes '+start+'-'+(end-1)+'/'+b.length;
  return new Response(b.subarray(start,end),{status:range?206:200,headers:h});
 });
 const win=new BrowserWindow({show:false,webPreferences:{backgroundThrottling:false,contextIsolation:true,sandbox:true}});
 await win.loadURL('ondia://desk/index.html')
}
async function run(){
 const {_electron}=require('playwright');
 const profile=fs.mkdtempSync(path.join(require('node:os').tmpdir(),'ondia-test-outro-'));
 let app;
 try{
  app=await _electron.launch({executablePath:process.env.ELECTRON_BIN||require('electron'),args:[
    '--disable-gpu','--autoplay-policy=no-user-gesture-required','--mute-audio',
    '--disable-background-networking','--ozone-platform=headless','--password-store=basic',
    '--user-data-dir='+profile,__filename],timeout:18000});
  const page=await app.firstWindow(),errors=[];
  page.on('pageerror',e=>errors.push(e.message));page.on('console',e=>{if(e.type()==='error')console.log(e.text())});
  const wait=fn=>page.waitForFunction(fn,null,{timeout:6000});
  await wait(()=>window.player&&window.Analyze&&window.Beats);
  await page.evaluate(async()=>{
    player.setup([{id:'a',title:'Salida',artist:'Primero',src:'subsonic',duration:12000},{id:'b',title:'Entrada',artist:'Segundo',src:'local',duration:12000}],
      {options:{enabled:true,mode:'fixed',interval:1,beatMix:false,talkIntro:true,fade:0,backing:'off'},repeat:0});
    player.lyricIntro.b=10000;
    await player.play();
    const {master,ctx}=player.castSource(),meter=ctx.createAnalyser();
    meter.fftSize=2048;meter.smoothingTimeConstant=0;master.connect(meter);
    const data=new Float32Array(meter.frequencyBinCount);
    window.levels=()=>{
      meter.getFloatFrequencyData(data);
      return [440,1240,260].map(hz=>Math.round(data[Math.round(hz*meter.fftSize/ctx.sampleRate)]));
    };
  });
  const sample=()=>page.evaluate(()=>({levels:levels(),song:player.index,spoken:player.history.length,
    time:decks.slice(0,3).map(d=>Math.round(d.currentTime*100)/100),playing:decks.slice(0,3).map(d=>!d.paused)}));
  await wait(()=>player.ms>900);
  await page.evaluate(()=>player.seek(5750));
  await wait(()=>player.ms>6100);
  const first=await sample();console.log('Antes',first);
  await wait(()=>decks[2].currentTime>.34);
  const middle=await sample();console.log('Fundido',middle);
  assert.deepEqual(middle.playing,[true,false,true]);
  assert(middle.time[0]<8&&middle.time[0]>6.6);
  assert(middle.levels[0]<first.levels[0]-8&&middle.levels[0]>-65&&middle.levels[1]>-40);
  await page.evaluate(()=>player.pause());
  await page.waitForTimeout(1400);
  const paused=await sample();assert.deepEqual(paused.playing,[false,false,false]);assert.equal(paused.song,0);
  await page.evaluate(()=>player.play());
  await wait(()=>player.index===1&&decks[1].currentTime>.3);
  const next=await sample();console.log('Intro',next);
  assert.deepEqual(next.playing,[false,true,true]);assert(next.levels[2]>-60&&next.levels[1]>-40);
  await wait(()=>!player.voice);
  const end=await sample();console.log('Continuidad',end);
  assert.deepEqual(end.playing,[false,true,false]);assert.equal(end.spoken,1);assert(end.time[1]>2);
  assert.deepEqual(errors,[]);
  console.log('OK · Silencio medido en WAV remoto, fundido, pausa, intro y locución única')
 }finally{
  await app?.close();fs.rmSync(profile,{recursive:true,force:true})
 }
}
(process.versions.electron?host():run()).catch(e=>{console.error(e);process.exit(1)});
