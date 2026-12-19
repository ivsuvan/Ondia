'use strict';
// Prueba de integración opcional. Requiere Playwright y Electron. Usa un
// perfil efímero y una copia de los MP3 de muestra en un servidor de loopback.
const { _electron }=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),os=require('node:os');
async function run(){
 const data=[1,2,3].map(i=>fs.readFileSync(path.join(__dirname,'../ui/demo/'+i+'.mp3')));
 const tracks=Array.from({length:7},(_,i)=>({id:String(i),title:'Corte '+i,artist:'Cabina de pruebas',duration:60000}));
 const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-stream-'));
 const calls=[],errors=[];
 const server=http.createServer((req,res)=>{
   if(req.headers.authorization!=='Bearer token-demo'){res.writeHead(401);res.end();return}
   if(req.url==='/v1/library'){res.setHeader('Content-Type','application/json');res.end(JSON.stringify({tracks}));return}
   const row=/^\/v1\/audio\/(\d+)$/.exec(req.url);
   if(!row){res.writeHead(404);res.end();return}
   const id=Number(row[1]);
   calls.push(id);
   const mp3=data[id%3];
   res.setHeader('Content-Type','audio/mpeg');
   res.setHeader('Content-Length',mp3.length);
   res.write(mp3.subarray(0,16384));setTimeout(()=>res.end(mp3.subarray(16384)),55);
 });
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 let app;
 try{
   fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({repeat:0,options:{
     enabled:false,tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,beatMix:false,streamCache:4
   }}));
   app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
     executablePath:process.env.ELECTRON_BIN||require('electron'),timeout:20000,
     args:['--ozone-platform=headless','--mute-audio','--disable-gpu','--disable-background-networking','--autoplay-policy=no-user-gesture-required','--password-store=basic','--user-data-dir='+home,path.resolve(__dirname,'..')]});
   const win=await app.firstWindow();
   win.on('pageerror',error=>errors.push(error.message));win.setDefaultTimeout(6000);
   await win.waitForFunction(()=>window.player?.ready);
   await win.evaluate(async url=>{
     window.progressLog=[];window.api.on('streamCache',data=>progressLog.push(data));
     await window.api.call('lyricMode',{mode:'off'});
     await window.api.call('scan',{kind:'remote',config:{url,token:'token-demo'}});
   },'http://127.0.0.1:'+server.address().port);
   await win.waitForFunction(()=>player.track?.src==='remote');
   await win.evaluate(()=>player.play());
   await win.waitForFunction(()=>player.ms>100&&progressLog.at(-1)?.ready===4);
   assert.deepEqual(calls.filter(i=>i>0),[1,2,3,4]);
   server.closeAllConnections();server.close();
   await win.evaluate(()=>{player.pause();progressLog.length=0;player.move(3,1);});
   await win.waitForFunction(()=>player.queue[1].endsWith('_3')&&progressLog.at(-1)?.ready===4);
   await win.evaluate(async()=>{await player.play();player.next();});
   await win.waitForFunction(()=>player.track.title==='Corte 3'&&player.ms>200);
   await win.evaluate(()=>player.jump(4));
   await win.waitForFunction(()=>player.track.title==='Corte 4'&&player.ms>200);
   await win.evaluate(()=>player.seek(27000));
   await win.waitForFunction(()=>player.ms>27200);
   await win.evaluate(()=>player.update({streamCache:0}));
   await win.waitForFunction(()=>progressLog.at(-1)?.total===0);
   assert.deepEqual(calls.filter(i=>i>0),[1,2,3,4]);
   assert.deepEqual(errors,[]);
   console.log('OK · Una descarga por pista, reordenación en pausa, cambio, salto y búsqueda sin servidor.');
 }finally{
   await app?.close();server.closeAllConnections();server.close();fs.rmSync(home,{recursive:true,force:true});
 }
}
run().catch(e=>{console.error(e);process.exitCode=1;});
