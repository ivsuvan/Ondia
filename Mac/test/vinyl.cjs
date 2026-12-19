const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {_electron}=require('playwright'),assert=require('node:assert/strict');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-vinyl-'));
const base=path.resolve(__dirname,'..');
// Verificación determinista de la dirección y los dos canales. Usamos
// rampas opuestas para distinguir la lectura inversa de un mero cambio de tono.
function needle(){
  let Processor;
  const context={sampleRate:8000,AudioWorkletProcessor:class{constructor(){this.port={}}},
    registerProcessor:(_,P)=>{Processor=P}};
  require('node:vm').runInNewContext(fs.readFileSync(path.join(base,'ui/groove-processor.js'),'utf8'),context);
  const groove=new Processor();
  const post=(cmd,params={})=>groove.port.onmessage({data:{cmd,...params}});
  let frame=0;
  const process=()=>{
    const input=Float32Array.from({length:128},()=>++frame/20000);
    const output=[new Float32Array(128),new Float32Array(128)];
    groove.process([[input,input.map(x=>-x)]],[output]);
    output[0].forEach((v,i)=>assert(Math.abs(v+output[1][i])<1e-7));
    return output[0]
  };
  post('record',{active:true,speed:1});
  for(let i=0;i<70;i++)assert(process().every(v=>v===0));
  post('hold',{speed:1});
  for(let i=0;i<34;i++)assert(process().every(v=>v===0));
  post('move',{delta:-400});process();
  const rev=process();
  assert(rev.at(-1)<rev[0]&&rev[0]>0);
  post('move',{delta:150});process();process();
  const fwd=process();
  assert(fwd.at(-1)>fwd[0]&&fwd[0]>0);
  post('cue',{delta:150});
  assert(process().every(v=>v===0));
}
needle();
(async()=>{
 let app;
 try{
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{theme:'dark',tray:false,skinId:'surco',autoAnalyse:false,beatMix:false,mixSeconds:8,mixLimit:8,wideMix:true,fade:0,levelMusic:false,talkIntro:false,enabled:false},shuffle:false,queue:['d1','d3','d2']}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--autoplay-policy=no-user-gesture-required','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,base]});
  const w=await app.firstWindow(),errors=[];
  w.on('pageerror',e=>errors.push(e.message));
  w.on('response',res=>{if(res.status()>=400)console.log(res.status(),res.url())});
  await w.locator('.mainart').waitFor();
  // Observar la salida de la ruta normal y la del cabezal sin enviar audio al exterior.
  await w.evaluate(()=>{
    const connect=AudioNode.prototype.connect;
    window.listen={};
    AudioNode.prototype.connect=function(target,...args){
      const result=connect.call(this,target,...args);
      if(this instanceof MediaElementAudioSourceNode){
        const audio=this.mediaElement;
        if(audio.src.endsWith('/d1'))listen.main=audio;
      }
      if(this instanceof AudioWorkletNode){
        const meter=this.context.createAnalyser();
        meter.fftSize=1024;
        connect.call(this,meter);
        const pcm=new Float32Array(meter.fftSize);
        listen.peak=()=>{meter.getFloatTimeDomainData(pcm);return Math.max(...pcm.map(Math.abs))};
      }
      return result
    };
    window.testDisc=(phase,delta=0,rate=0,id='d1')=>player.vinyl({id,phase,delta,rate});
  });
  await w.locator('#transport button[data-act=toggle]').click();
  await w.waitForFunction(()=>player.ms>1300&&listen.peak&&listen.main,null,{timeout:6000});
  const hold=await w.evaluate(()=>[testDisc('hold'),player.ms]);
  assert.equal(hold[0],true);
  await w.waitForTimeout(180);
  assert.equal(await w.evaluate(()=>player.ms),hold[1]);
  const signal=await w.evaluate(async()=>{
    const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms));
    async function sweep(sign,base){
      let max=0;
      for(let j=1;j<=9;j++){
        testDisc('move',base+sign*j*45,sign*1.8);
        await wait(25);
        max=Math.max(max,listen.peak())
      }
      return max
    }
    const back=await sweep(-1,0),forward=await sweep(1,-405);
    await wait(285);
    return {back,forward,still:listen.peak(),pos:player.ms}
  });
  console.log(signal);
  assert.ok(signal.back>.0003&&signal.forward>.0003&&signal.still<.0001);
  assert.equal(signal.pos,hold[1]);
  const speed=await w.evaluate(()=>[testDisc('release',375,1.9),listen.main.playbackRate,player.ms]);
  console.log('Impulso',speed);
  assert.equal(speed[0],true);assert(speed[1]>1.5);
  assert(Math.abs(speed[2]-hold[1]-375)<75);
  await w.waitForTimeout(970);
  assert.equal(await w.evaluate(()=>listen.main.playbackRate),1);
  const cancel=await w.evaluate(()=>{
    const anchor=player.ms;
    testDisc('hold');testDisc('move',-350,-1);testDisc('cancel');
    return Math.abs(anchor-player.ms)
  });
  assert(cancel<45);
  await w.waitForTimeout(300);
  assert.equal(await w.evaluate(()=>{testDisc('hold');player.pause();return testDisc('release',1000,2)}),false);
  assert(await w.evaluate(()=>player.paused&&listen.main.paused));
  await w.evaluate(()=>player.play());
  await w.waitForTimeout(280);
  assert.equal(await w.evaluate(()=>{testDisc('hold');player.next();return testDisc('release',900,1.8)}),false);
  await w.waitForFunction(()=>player.track.id==='d3'&&player.ms>250);
  assert.equal(await w.evaluate(()=>testDisc('hold',0,0,'d1')),false);
  await w.evaluate(()=>player.update({skinId:'classic'}));
  assert.equal(await w.evaluate(()=>testDisc('hold',0,0,'d3')),false);
  await w.evaluate(()=>{player.update({skinId:'surco',speed:1.2});player.seek(12500)});
  await w.waitForTimeout(420);
  assert.equal(await w.evaluate(()=>testDisc('hold',0,0,'d3')),true);
  await w.evaluate(()=>player.seek(27000));
  await w.waitForFunction(()=>player.ms>27100);
  assert(await w.evaluate(()=>player.isPlaying&&player.ms<30000));
  assert.equal(await w.evaluate(()=>testDisc('release',500,1.8,'d3')),false);
  await w.evaluate(()=>player.seek(56400));
  await w.waitForTimeout(140);
  const last=await w.evaluate(()=>[player.ms,testDisc('hold',0,0,'d3')]);
  assert.equal(last[1],true);
  await w.waitForTimeout(600);
  assert.deepEqual(await w.evaluate(()=>[player.ms,player.track.id]),[last[0],'d3']);
  await w.evaluate(()=>testDisc('release',-5000,0,'d3'));
  await w.waitForFunction(()=>player.ms>51900&&player.ms<54000);
  assert.equal(await w.evaluate(()=>player.track.id),'d3');
  assert.deepEqual(errors,[]);
  console.log('Freno, scratch estéreo, impulso, cancelación, pausa y salto correctos.');
 }finally{
   if(app)await app.close().catch(()=>{});
   fs.rmSync(home,{recursive:true,force:true});
 }
})().catch(e=>{console.error(e);process.exitCode=1});
