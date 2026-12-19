'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
const source=fs.readFileSync(require.resolve('../ui/beats.js'),'utf8');
const generated=path.join(__dirname,'../ui/ondia-engine.js');
const rate=16000;

function player(OndiaEngine){
  const context={window:{},OndiaEngine};
  vm.runInNewContext(source,context);
  return context.window.Beats;
}

test('El trabajador de mezcla carga el motor una vez y traduce las fases de la cola',()=>{
  const imports=[],jobs=[];
  let grid;
  const worker={postMessage(value){grid=value},importScripts(file){
    imports.push(file);
    worker.OndiaEngine={detect(pcm,hz,offset){
      jobs.push([pcm.length,pcm[0],hz,offset]);
      return [120,175,.8,675];
    }};
  }};
  worker.self=worker;
  vm.runInNewContext(source,worker);
  const samples=[new Float32Array(9*rate).fill(.25),new Float32Array(9*rate).fill(.75)];
  for(const tail of [false,true])worker.onmessage({data:{samples,tail}});
  assert.deepEqual(imports,['ondia-engine.js']);
  assert.deepEqual(jobs,[[9*rate,.5,rate,0],[9*rate,.5,rate,-9000]]);
  assert.deepEqual({...grid},{bpm:120,phase:.175,confidence:.8,halfPhase:.675});
});

test('Un fallo del motor conserva el cruce al pulso y evita errores repetidos en la curva',()=>{
  let calls=0;
  const broken=player({mac_plan(){calls++;throw Error('Módulo no disponible')}});
  const classic=player(null);
  const args=[{bpm:84,phase:.175,confidence:.8},{bpm:122,phase:.082,confidence:.9},{wideMix:true,mixLimit:4}];
  for(let i=0;i<2;i++){
    const plan=broken.plan(...args);
    assert.deepEqual(structuredClone(plan),structuredClone(classic.plan(...args)));
    assert.equal(broken.crossPosition(plan,plan.span,plan.at,plan.at),.5);
  }
  assert.equal(calls,1);
});

test('Rust y el motor de reserva coinciden al cambiar de tempo, acortar y corregir el cruce',
  {skip:!fs.existsSync(generated)&&'Falta generar el módulo WebAssembly'},()=>{
  const engine=require(generated);
  const methods=['detect','mac_plan','mac_window','mac_cross','mac_compensate'];
  const executed=new Set();
  const rust=player(Object.fromEntries(methods.map(name=>[name,(...args)=>{
    const result=engine[name](...args);
    executed.add(name);
    return result;
  }])));
  const classic=player(null);
  const close=(a,b)=>assert.ok(Math.abs(a-b)<1e-8,`${a} y ${b}`);
  const pulse=new Float32Array(12*rate);
  for(let n=0;n<24;n++)for(let i=0;i<800;i++)
    pulse[2700+n*rate/2+i]=Math.exp(-i/130)*Math.sin(i*.07);
  const direct=engine.detect(pulse,rate,-12000);
  assert.ok(direct&&direct[2]>=.48);
  close(rust.detect([pulse],rate,true).phase,direct[1]/1000);
  assert.equal(rust.measure([[pulse],[pulse]],rate).bpm,120);
  const grid=(bpm,phase)=>({bpm,phase,confidence:.85});
  const pairs=[[84,122],[120,80],[128,96],[100,125],[150,90],[60,185],[81,162],[175,88],[124,127]];
  for(const [a,b] of pairs)for(const speed of [.75,1,1.25])for(const mixLimit of [4,8,12])
  for(const wideMix of [true,false]){
    const args=[grid(a,.175),grid(b,.082),{wideMix,mixLimit,mixSeconds:12,speed}];
    const x=rust.plan(...args),y=classic.plan(...args);
    assert.equal(x.reason,y.reason);
    assert.equal(x.sync,y.sync);
    close(x.ratio,y.ratio);
    close(x.span,y.span);
    for(const limit of [3.8,7.19,16]){
      const {span,at}=rust.windowFor(x,limit),reference=classic.windowFor(y,limit);
      close(span,reference.span);
      close(at,reference.at);
      for(const t of [0,.17,.5,.75,1])close(rust.crossPosition(x,span,at,t*span),
        classic.crossPosition(y,reference.span,reference.at,t*reference.span));
      for(const lag of [-.09,.02,.08])close(rust.compensate(x.ratio,lag,at,mixLimit),
        classic.compensate(y.ratio,lag,reference.at,mixLimit));
    }
  }
  assert.deepEqual(executed,new Set(methods));
});

test('El nivelador, la entrada del DJ y el limitador de Cast trabajan incluso tras ampliar memoria',
  {skip:!fs.existsSync(generated)&&'Falta generar el módulo WebAssembly'},()=>{
    const engine=require(generated);
    assert.equal(engine.version,'2.0.0');
    assert.equal(engine.gain([.01,.01,1e-5],.5),2);
    assert.equal(engine.window(3500,180000,1),2000);
    assert.equal(engine.window(3499,180000,1),-1);
    assert.equal(engine.remaining(8000,7300,1),0);
    for(const n of [0,20,31]){
      if(n)assert.equal(engine.detect(new Float32Array(rate*n),rate),null);
      const shape=engine.shape();
      assert.equal(shape.length,65537);
      assert.equal(shape[32768],0);
      assert.ok(Math.abs(shape.at(-1)-.98)<1e-6);
      const planes=new Int16Array(9216);
      planes[0]=-32768;planes[4608]=16384;
      const scale=engine.limit(planes,1,48000);
      assert.ok(scale<1&&scale>.95);
      assert.ok(Math.abs(planes[0]+2*planes[4608])<=1);
      const quiet=new Int16Array(9216);
      assert.ok(engine.limit(quiet,scale,48000)>scale);
    }
});
