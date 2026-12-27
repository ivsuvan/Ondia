'use strict';
// Integración opcional con Playwright y Electron. Simula el resultado del
// descubrimiento y la síntesis, sin utilizar claves ni altavoces reales.
const {_electron}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const receiver=require('./track-receiver.cjs');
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
      const sample=require('node:fs').readFileSync(${JSON.stringify(path.join(source,'ui/voces/alex.wav'))});
      require(${JSON.stringify(path.join(source,'speech.cjs'))}).render=async ({script})=>({script,data:sample,mime:'audio/wav'});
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
    const wait=async(test,message)=>{
      for(let i=0;i<130;i++){
        if(test())return;
        await win.waitForTimeout(50);
      }
      assert.fail(message);
    };
    const file=async(i,name)=>{
      await wait(()=>!!box.data[i],name+' no llegó al receptor');
      assert.equal(box.loads[i].media.streamType,'BUFFERED');
      assert.ok(box.data[i].bytes.equals(fs.readFileSync(path.join(source,'ui',name))));
    };
    await win.locator('#sendAudio').click();
    await win.locator('#castModes [data-mode=dj]').click();
    await win.evaluate(async()=>{
      window.audioPlays=[];
      const proto=HTMLMediaElement.prototype,original=proto.play;
      proto.play=function(){window.audioPlays.push(this);return original.call(this)};
      await player.play()
    });
    await win.waitForFunction(()=>player.ms>200);
    await win.locator('#castResults button').click();
    await win.waitForFunction(()=>CastAudio.status().state==='connected');
    await file(0,'demo/1.mp3');
    assert.ok(box.loads[0].currentTime>=.2);
    assert.ok(await win.evaluate(()=>window.audioPlays.every(a=>a.paused)));
    await win.evaluate(()=>player.pause());
    await wait(()=>box.packets.some(m=>m.type==='PAUSE'),'Falta PAUSE');
    await win.evaluate(()=>player.seek(14000));
    await wait(()=>box.packets.some(m=>m.type==='SEEK'&&m.currentTime===14),'Falta SEEK');
    await win.evaluate(()=>player.play());
    await wait(()=>box.packets.some(m=>m.type==='PLAY'),'Falta PLAY');
    await win.waitForFunction(()=>player.ms>14040);
    await win.evaluate(()=>player.speak());
    await file(1,'voces/alex.wav');
    await win.waitForFunction(()=>player.castVoice&&player.ms>10);
    box.finish();
    await file(2,'demo/1.mp3');
    assert.ok(box.loads[2].currentTime>=14);
    await win.evaluate(()=>player.update({enabled:true,mode:'fixed',interval:1}));
    await win.waitForFunction(()=>player.studio.startsWith('Locución preparada'));
    box.finish();
    await file(3,'voces/alex.wav');
    await win.waitForFunction(()=>player.castVoice&&player.track.id==='d2'&&player.ms>10);
    await win.evaluate(()=>player.next());
    await file(4,'demo/2.mp3');
    await win.waitForFunction(()=>!player.castVoice&&player.ms>100);
    assert.equal(await win.evaluate(()=>window.audioPlays.length),1);
    assert.deepEqual(box.failures,[]);
    await win.locator('#castStop').click();
    await win.waitForFunction(()=>CastAudio.status().state==='idle'&&window.audioPlays.some(a=>!a.paused));
    assert.equal(await win.evaluate(()=>player.track.id),'d2');
    assert.equal(await win.evaluate(()=>player.options.castMode),'dj');
    await win.locator('#sendAudio').click();
    assert.equal(await win.locator('#castModes [data-mode=dj]').getAttribute('aria-pressed'),'true');
    await win.locator('#castResults button').click();
    await file(5,'demo/2.mp3');
    await win.waitForFunction(()=>CastAudio.status().state==='connected'&&player.ms>100);
    box.close();
    await win.waitForFunction(()=>CastAudio.status().state==='error'&&player.paused);
    assert.ok(await win.evaluate(()=>window.audioPlays.every(a=>a.paused)));
    assert.deepEqual(errors,[]);
    console.log('OK · DJ por pistas, órdenes Cast, archivos íntegros, intervención manual, cola, salto y retorno local.');
  }finally{
    await app?.close();box.close();fs.rmSync(home,{recursive:true,force:true});
  }
}
main().catch(e=>{console.error(e);process.exitCode=1});
