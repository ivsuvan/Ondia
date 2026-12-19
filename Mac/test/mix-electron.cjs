// Desde Mac: NODE_PATH=... node test/mix-electron.cjs con Playwright y Electron.
// Solo habla con un protocolo local de ensayo, sin la cuenta de Ondia.
'use strict';
const fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict');

function click(tempo,phase){
 const rate=16000,pcm=Buffer.alloc(rate*18*2+44);
 pcm.write('RIFF');pcm.writeUInt32LE(pcm.length-8,4);pcm.write('WAVEfmt ',8);
 pcm.writeUInt32LE(16,16);pcm.writeUInt16LE(1,20);pcm.writeUInt16LE(1,22);
 pcm.writeUInt32LE(rate,24);pcm.writeUInt32LE(rate*2,28);pcm.writeUInt16LE(2,32);
 pcm.writeUInt16LE(16,34);pcm.write('data',36);pcm.writeUInt32LE(pcm.length-44,40);
 for(let s=phase;s<18;s+=60/tempo)for(let i=0;i<800;i++){
   const off=44+2*(Math.round(s*rate)+i);
   if(off<pcm.length)pcm.writeInt16LE(Math.round(1800*Math.exp(-i/130)*Math.sin(i*.07)),off);
 }
 return pcm
}
async function host(){
 const {app,protocol,BrowserWindow}=require('electron');
 protocol.registerSchemesAsPrivileged([{scheme:'ondia',privileges:{standard:true,secure:true,stream:true,supportFetchAPI:true,corsEnabled:true}}]);
 await app.whenReady();
 const data=[click(120,.17),click(114,.31)];
 const demos=[1,2,3].map(id=>fs.readFileSync(path.join(__dirname,'../ui/demo/'+id+'.mp3')));
 const scripts=['dj.js','ondia-engine.js','beats.js','player.js','analyze.js'];
 protocol.handle('ondia',async req=>{
    const route=new URL(req.url).pathname.slice(1);
    if(route==='index.html')
     return new Response('<script>window.api={call:async()=>{}};window.decks=[];window.Audio=class extends Audio{constructor(){super();decks.push(this)}}</script>'+
        scripts.map(s=>'<script src="'+s+'"></script>').join(''),{headers:{'content-type':'text/html; charset=utf-8'}});
    if(scripts.includes(route))return new Response(fs.readFileSync(path.join(__dirname,'../ui',route)),{headers:{'content-type':'text/javascript; charset=utf-8'}});
    const demo=/^audio\/d([1-3])$/.exec(route);
    const bytes=demo?demos[Number(demo[1])-1]:data[route==='audio/t0'?0:1];
    if(!demo&&!/^audio\/t[01]$/.test(route))return new Response(null,{status:404});
    const range=/^bytes=(\d+)-(\d*)$/.exec(req.headers.get('range'));
    const a=range?+range[1]:0,b=range?.[2]?Math.min(bytes.length,+range[2]+1):bytes.length;
    const h={'content-type':demo?'audio/mpeg':'audio/wav','content-length':String(b-a),'accept-ranges':'bytes'};
    if(range)h['content-range']='bytes '+a+'-'+(b-1)+'/'+bytes.length;
    return new Response(bytes.subarray(a,b),{status:range?206:200,headers:h});
 });
 const win=new BrowserWindow({show:false,webPreferences:{backgroundThrottling:false,contextIsolation:true,sandbox:true}});
 await win.loadURL('ondia://desk/index.html')
}
async function run(){
 const {_electron}=require('playwright');
 const profile=fs.mkdtempSync(path.join(require('node:os').tmpdir(),'ondia-test-mix-'));
 let app;
 try{
   app=await _electron.launch({executablePath:process.env.ELECTRON_BIN||require('electron'),args:[
     '--disable-gpu','--autoplay-policy=no-user-gesture-required','--mute-audio',
     '--disable-background-networking','--ozone-platform=headless','--password-store=basic',
     '--user-data-dir='+profile,__filename],timeout:18000});
   const win=await app.firstWindow(),errors=[];
   win.on('pageerror',e=>errors.push(e.message));
   win.on('console',e=>{if(e.type()==='error')console.log(e.text())});
   await win.waitForFunction(()=>window.player&&window.Analyze&&window.Beats);
   await win.evaluate(async()=>{
     window.log=[];
     window.addEventListener('mix',()=>log.push([player.mixStatus,player.bpm,player.nextBpm,player.ms]));
     player.setup([0,1].map(i=>({id:'t'+i,src:'local',duration:18000,title:'Clic '+i})),{
       options:{beatMix:true,mixSeconds:4,mixLimit:8,enabled:false,fade:0},repeat:0});
     await player.play()
   });
   const sample=()=>win.evaluate(()=>({status:player.mixStatus,log,index:player.index,time:player.ms,
     decks:decks.slice(0,2).map(d=>[d.currentTime,d.playbackRate,d.paused,d.readyState,d.preservesPitch])}));
   const wait=async(test,timeout=6500)=>{
     try{await win.waitForFunction(test,null,{timeout})}
     catch(err){console.log('Error de espera',await sample(),errors);throw err}
   };
   await wait(()=>player.bpm&&player.nextBpm);
   const goals=await win.evaluate(()=>[player.bpm,player.nextBpm]);
   assert.deepEqual(goals,[120,114]);
   await win.evaluate(()=>player.seek(12500));
   await wait(()=>player.mixing&&decks[1].currentTime>.42);
   const cross=await sample();console.log('Cruce',cross);
   assert(cross.decks.every(d=>!d[2]&&d[4]));
   assert(Math.abs(cross.decks[1][1]-120/114)<.003);
   const phase=(cross.decks[0][0]-.17)*2-(cross.decks[1][0]-.31)*114/60;
   const delta=Math.abs(phase-Math.round(phase))*.5;
   console.log('Desfase estimado',Math.round(delta*1000),'ms');assert(delta<.065);
   await win.evaluate(()=>player.pause());
   assert((await sample()).decks.every(d=>d[2]));
   await win.evaluate(()=>player.play());
   await wait(()=>player.index===1);
   const handoff=await sample();console.log('Cambio',handoff);
   assert(handoff.time>3050&&handoff.time<5200);
   assert(handoff.decks[0][2]&&!handoff.decks[1][2]);
   assert(handoff.decks[1][1]>1.03);
   await wait(()=>decks[1].playbackRate===1);
   await win.evaluate(()=>player.pause());
   const bpm=await win.evaluate(async()=>{
     const results=[];
     for(const [i,duration] of [60000,55556,57049].entries()){
       const track={id:'d'+(i+1),src:'subsonic',duration};
       for(const tail of [false,true]){
          const edge=await Analyze.beatEdge(track,tail,AbortSignal.timeout(6000));
          results.push(Math.round(edge?.bpm||0));
       }
     }
     return results
   });
   console.log('Bordes MP3',bpm);
   assert.deepEqual(bpm,[84,84,108,108,122,122]);
   await win.evaluate(()=>{
     player.reload([{id:'d1',src:'demo',duration:60000},{id:'d3',src:'demo',duration:57049}]);
     player.update({wideMix:true,mixLimit:8,mixSeconds:8});
     player.start(['d1','d3'])
   });
   await wait(()=>player.bpm===84&&player.nextBpm===122);
   await win.evaluate(()=>player.seek(50500));
   await wait(()=>player.mixing&&decks.slice(0,2).every(d=>!d.paused&&d.currentTime>1));
   const wide=await sample();
   console.log('Cruce de tempo amplio',wide);
   assert.equal(wide.status,'Cruce 3∶2');
   const incoming=wide.decks.find(d=>d[0]<20);
   assert.ok(incoming[4]&&Math.abs(incoming[1]-1.5*84/122)<.03);
   await wait(()=>player.index===1,9400);
   const after=await sample();
   assert(after.time>6300&&after.time<9400);
   await win.evaluate(()=>player.pause());
   assert.deepEqual(errors,[]);
   console.log('OK · Pausa, reanudación, cambio sin reinicio y retorno al tempo original')
 }finally{
   await app?.close();
   fs.rmSync(profile,{recursive:true,force:true})
 }
}
(process.versions.electron?host():run()).catch(e=>{console.error(e);process.exit(1)});

