'use strict';
// Integración opcional con Playwright y Electron. La única sustitución es
// el resultado del descubrimiento. El receptor y el audio son de loopback.
const {_electron}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const receiver=require('./cast-receiver.cjs');
async function main(){
  const box=await receiver(),home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-cast-'));
  const errors=[];
  let app;
  try{
    const source=path.resolve(__dirname,'..');
    const entry=path.join(home,'start.cjs');
    fs.writeFileSync(entry,`
      const mod=require(${JSON.stringify(path.join(source,'cast.cjs'))}),factory=mod.createCast;
      mod.createCast=options=>factory({...options,find:async()=>[${JSON.stringify(box.device)}]});
      require(${JSON.stringify(path.join(source,'main.cjs'))});
    `);
    fs.mkdirSync(path.join(home,'lyrics','lyrics-v1'),{recursive:true});
    fs.writeFileSync(path.join(home,'lyrics','lyrics-v1','settings.json'),JSON.stringify({mode:'off'}));
    fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({queue:['d1','d2','d3'],options:{
      enabled:false,tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,beatMix:false,volume:.7
    }}));
    app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
      executablePath:process.env.ELECTRON_BIN||require('electron'),timeout:20000,
      args:['--ozone-platform=headless','--mute-audio','--disable-gpu','--disable-background-networking','--host-resolver-rules=MAP * ~NOTFOUND','--password-store=basic','--user-data-dir='+home,entry]});
    const win=await app.firstWindow();
    win.on('pageerror',e=>errors.push(e.message));win.setDefaultTimeout(7000);
    await win.waitForFunction(()=>window.player?.ready);
    await win.evaluate(()=>window.api.call('lyricMode',{mode:'off'}));
    assert.equal((await win.evaluate(()=>CastAudio.status())).state,'idle');
    assert.equal(box.packets.length,0);
    await win.locator('#sendAudio').click();
    assert.equal(await win.locator('#castResults button span').first().textContent(),'Salón');
    await win.evaluate(async()=>{await player.play()});
    await win.waitForFunction(()=>player.ms>200);
    await win.locator('#castResults button').click();
    await win.waitForFunction(()=>CastAudio.status().state!=='connecting');
    assert.deepEqual(await win.evaluate(()=>CastAudio.status()),{state:'connected',name:'Salón'});
    await win.waitForTimeout(900);
    const bytes=Buffer.concat(box.chunks);
    assert.ok(bytes.length>9500);
    const energy=bytes=>win.evaluate(async b64=>{
      const bytes=Uint8Array.from(atob(b64),x=>x.charCodeAt(0));
      const buffer=await player.castSource().ctx.decodeAudioData(bytes.buffer);
      return buffer.getChannelData(0).reduce((sum,x)=>sum+x*x,0)/buffer.length;
    },bytes.toString('base64'));
    assert.ok(await energy(bytes)>1e-6,'Se recibió silencio');
    // Una locución de prueba no lleva música de fondo. Permite verificar
    // por separado voz, pausa, reanudación y continuidad del mismo stream.
    await win.evaluate(()=>player.pause());
    await win.waitForTimeout(450);
    const paused=box.chunks.length;
    await win.waitForTimeout(530);
    assert.ok(await energy(Buffer.concat(box.chunks.slice(paused)))<1e-8);
    const voice=box.chunks.length;
    await win.evaluate(()=>player.speak(true,'alex'));
    await win.waitForFunction(()=>!!player.voice);
    await win.waitForTimeout(1100);
    assert.ok(await energy(Buffer.concat(box.chunks.slice(voice)))>1e-6,'No se oyó la voz del DJ');
    await win.evaluate(async()=>{player.silence();await player.play()});
    await win.evaluate(()=>player.next());
    await win.waitForFunction(()=>player.track.id==='d2'&&player.ms>200);
    assert.equal(box.loads.length,1);
    assert.ok(Buffer.concat(box.chunks).length>bytes.length);
    await win.locator('#castStop').click();
    await win.waitForFunction(()=>CastAudio.status().state==='idle'&&!document.querySelector('#audioPicker').open);
    const pos=await win.evaluate(()=>player.ms);
    await win.waitForFunction(p=>player.ms>p+200,pos);
    await win.locator('#sendAudio').click();
    await win.locator('#castResults button').click();
    await win.waitForFunction(()=>CastAudio.status().state==='connected');
    box.close();
    await win.waitForFunction(()=>CastAudio.status().state==='error');
    const then=await win.evaluate(()=>player.ms);
    await win.waitForFunction(p=>player.ms>p+200,then);
    assert.deepEqual(errors,[]);
    console.log('OK · Selector, música, pausa, voz del DJ decodificada, cambio de pista, salida, reconexión y retorno local al perder la red.');
  }finally{
    await app?.close();box.close();fs.rmSync(home,{recursive:true,force:true});
  }
}
main().catch(e=>{console.error(e);process.exitCode=1});
