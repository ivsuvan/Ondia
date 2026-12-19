'use strict';
// Ensayo de Electron con el WebAudio real, un catálogo temporal y un servidor
// local de prueba. No hace falta ninguna canción ni credencial del usuario.
const { _electron }=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {createHash}=require('node:crypto'),http=require('node:http');
function pulse(){
 const rate=16000,samples=rate*90,bytes=samples*2,buf=Buffer.alloc(44+bytes);
 buf.write('RIFF');buf.writeUInt32LE(36+bytes,4);buf.write('WAVEfmt ',8);
 buf.writeUInt32LE(16,16);buf.writeUInt16LE(1,20);buf.writeUInt16LE(1,22);
 buf.writeUInt32LE(rate,24);buf.writeUInt32LE(rate*2,28);buf.writeUInt16LE(2,32);
 buf.writeUInt16LE(16,34);buf.write('data',36);buf.writeUInt32LE(bytes,40);
 for(let b=0;b*60/162<90;b++){
   const t=b*60/162;
   const amp=(b%2&&(t<35||t>55))?.50:1;
   for(let i=0;i<800;i++){
     const n=Math.round(t*rate)+i;
     if(n<samples)buf.writeInt16LE(Math.round(30000*amp*Math.exp(-i/130)*Math.sin(i*.07)),44+2*n);
   }
 }
 return buf;
}
async function run(){
 const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-test-tempo-')),audio=pulse();
 const filename=path.join(home,'acento.wav');
 fs.writeFileSync(filename,audio);
 const id='l'+createHash('sha256').update(filename).digest('hex').slice(0,32);
 const track={id,src:'local',title:'Acento',artist:'Prueba',bpm:275,duration:90000,
   path:filename,size:audio.length,stamp:fs.statSync(filename).mtimeMs};
 const remote={id:'w',title:'Ondas',artist:'Prueba',bpm:240,duration:90000,size:audio.length};
 const demos=JSON.parse(fs.readFileSync(path.join(__dirname,'../ui/demo/tracks.json')));
 const requests=[],errors=[];
 const server=http.createServer((req,res)=>{
   if(req.headers.authorization!=='Bearer token-demo'){res.writeHead(401);res.end();return}
   if(req.url==='/v1/library'){res.setHeader('Content-Type','application/json');res.end(JSON.stringify({tracks:[remote]}));return}
   if(req.url!=='/v1/audio/w'){res.writeHead(404);res.end();return}
   const range=/^bytes=(\d+)-(\d*)$/.exec(req.headers.range||'');
   const start=Number(range?.[1]||0),end=Math.min(audio.length-1,Number(range?.[2]||audio.length-1));
   requests.push([start,end]);
   res.setHeader('Content-Type','audio/wav');res.setHeader('Content-Length',end+1-start);
   if(range){res.statusCode=206;res.setHeader('Content-Range','bytes '+start+'-'+end+'/'+audio.length)}
   res.end(audio.subarray(start,end+1));
 });
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 let app;
 try{
   fs.writeFileSync(path.join(home,'music.json'),JSON.stringify({tracks:[...demos,track],links:{},locations:[]}));
   fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({repeat:0,options:{
     enabled:false,tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,beatMix:false,streamCache:0
   }}));
   app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
     executablePath:process.env.ELECTRON_BIN||require('electron'),timeout:20000,
     args:['--ozone-platform=headless','--mute-audio','--disable-gpu','--disable-background-networking','--password-store=basic','--user-data-dir='+home,path.resolve(__dirname,'..')]});
   const win=await app.firstWindow();
   win.on('pageerror',error=>errors.push(error.message));win.setDefaultTimeout(6000);
   await win.waitForFunction(()=>window.player?.ready);
   await win.evaluate(()=>window.api.call('lyricMode',{mode:'off'}));
   const demoReadings=await win.evaluate(async()=>{
     const values=[];
     for(const id of ['d1','d2','d3'])values.push(await player.measureTempo(id));
     return values;
   });
   console.log('MP3 de demostración',demoReadings.map(r=>r.error||r.bpm));
   assert.ok(demoReadings.some(r=>r.bpm>0));
   const local=await win.evaluate(async id=>{
     const initial=player.tempoFor(player.tracks.get(id));
     const first=await player.measureTempo(id);
     const adjusted=await player.tempoChoice(id,2);
     const again=await player.measureTempo(id,true);
     player.saveNow();
     return {initial,first,adjusted,again};
   },id);
   assert.equal(local.initial,0);assert.equal(local.first.bpm,81,JSON.stringify(local));
   assert.equal(local.adjusted.bpm,162);assert.equal(local.adjusted.cached,true);
   assert.equal(local.again.beatManual,true);assert.equal(local.again.cached,false);
   await win.reload();await win.waitForFunction(()=>window.player?.ready);
   const reading=await win.evaluate(id=>player.measureTempo(id),id);
   assert.equal(reading.cached,true);assert.equal(reading.bpm,162);
   await win.evaluate(url=>window.api.call('scan',{kind:'remote',config:{url,token:'token-demo'}}),'http://127.0.0.1:'+server.address().port);
   await win.waitForFunction(()=>player.library.some(t=>t.src==='remote'));
   const measure=()=>win.evaluate(()=>player.measureTempo(player.library.find(t=>t.src==='remote').id));
   const streamed=await measure();
   assert.equal(streamed.bpm,81,JSON.stringify(streamed));assert.equal(streamed.cached,false);
   assert.ok(requests.filter(([a,b])=>a!==0&&b-a+1===640000).length>=3);
   const before=requests.length;
   assert.equal((await measure()).cached,true);assert.equal(requests.length,before);
   assert.deepEqual(errors,[]);
   console.log('OK · WAV 81/162/81, ajuste por dos, recálculo, caché tras recarga y tres ventanas de streaming sin repetir descarga.');
 }finally{await app?.close();server.closeAllConnections();server.close();fs.rmSync(home,{recursive:true,force:true})}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
