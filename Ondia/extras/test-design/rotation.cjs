// Ejecutar con node y Playwright. CHROMIUM_BIN permite elegir otro navegador.
const {chromium}=require('playwright'),fs=require('fs'),path=require('path'),assert=require('assert/strict');
const dir=path.resolve(process.argv[2]||path.join(__dirname,'../../app/src/main/assets'));
const tracks=JSON.parse(fs.readFileSync(dir+'/demo/tracks.json'));
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROMIUM_BIN||undefined,args:['--no-sandbox','--disable-gpu']});
 try{
 const p=await b.newPage({viewport:{width:390,height:820},hasTouch:true,isMobile:true,deviceScaleFactor:1}),errors=[];
 p.setDefaultTimeout(2800);p.on('pageerror',e=>{errors.push(e.message);console.log(e)});p.on('requestfailed',r=>errors.push(r.url()));
 await p.route('**/*',r=>{const fname=new URL(r.request().url()).pathname.slice(1);return fname==='favicon.ico'?r.fulfill({status:204}):r.fulfill({path:path.join(dir,fname)})});
 await p.goto('https://ondia.invalid/index.html');
 await p.evaluate(t=>{
  window.calls=[];window.Ondia={send:c=>calls.push(JSON.parse(c))};receive('tracks',t);
  receive('boot',{options:{skinId:'winamp',theme:'dark',accent:'auto',enabled:true,beatMix:true,ampVolume:76,ampOn:true,ampBands:[6,4,-3,-5,-2,3,6,7,7,6]},credentials:{},shelves:{},styles:{},voices:[],chip:{enabled:true,supported:true}});
  window.q={index:0,ids:t.map(t=>t.id),shuffle:true,blocks:{},sessionMood:'Apertura',repeat:1};
  window.testState={playing:true,index:0,id:'d1',bpm:84,nextBpm:122,mixStatus:'Preparado',sessionMood:'Apertura',duration:60000,position:22370};
  receive('queue',q);receive('state',testState);
 },tracks);
 await p.evaluate(()=>document.fonts.ready);
 const sizes=[[280,674],[306,785],[360,800],[480,320],[500,320],[560,306],[640,320],[684,805],[722,722],[820,408],[884,1090],[1024,1366],[1480,875],[393,760]];
 const resize=async ([width,height])=>{
   await p.setViewportSize({width,height});
   await p.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));
 };
 let warnings=[];
 const skins=['winamp','classic','surco','prisma','brisa','cinta','pixel','linde','pulso','cyber'];
 for(const sk of skins){
   await p.evaluate(sk=>{settings.skinId=sk;skin();render();changePage('radio');window.samePlayer=document.querySelector('#main').firstElementChild},sk);
   for(const size of sizes){
     await resize(size);
     const stats=await p.evaluate(()=>{
       const main=document.querySelector('#main'), nav=document.querySelector('#nav');
       const player=main.firstElementChild,btn=player.querySelector('.wa-play,[data-a=toggle]');
       const summary={same:player===window.samePlayer,id:state.id,time:state.position};
       const bad=[];
       const test=(e,str,axis='xy')=>{if(e?.offsetWidth&&(axis.includes('x')&&e.scrollWidth-e.clientWidth>2||axis.includes('y')&&e.scrollHeight-e.clientHeight>2))bad.push([str,e.scrollWidth-e.clientWidth,e.scrollHeight-e.clientHeight]);};
       test(main,'main');test(nav,'nav');test(player,'player');
       const b=btn.getBoundingClientRect();
       if(b.left<0||b.right>innerWidth||b.bottom>main.getBoundingClientRect().bottom+2||b.top<0)bad.push(['play',Math.round(b.top),Math.round(b.bottom)]);
       nav.querySelectorAll('button').forEach(e=>test(e,e.textContent,'x'));
       if(document.querySelector('.amp')){
         const ul=document.querySelector('.wa-pl'),aux=document.querySelector('.wa-aux');
         if(ul.getBoundingClientRect().bottom>aux.getBoundingClientRect().top+3)bad.push(['playlist']);
         document.querySelectorAll('.wa-win,.wa-transport,.wa-foot,.wa-spec,.wa-read,.wa-tools,.wa-faders,.wa-rail').forEach(e=>test(e,e.className));
       }
       return {summary,bad};
     });
     assert.deepEqual(stats.summary,{same:true,id:'d1',time:22370});
     if(stats.bad.length)warnings.push([sk,size,stats.bad]);
   }
   await p.evaluate(()=>{showQueue();window.sameSheet=document.querySelector('#sheet').firstElementChild;});
   for(const size of [[812,372],[718,718],[960,1280],[320,760]]){
     await resize(size);
     assert.equal(await p.evaluate(()=>!document.querySelector('#overlay').hidden&&document.querySelector('#sheet').firstElementChild===window.sameSheet&&state.position===22370),true);
   }
   await p.evaluate(()=>hide());
 }
 console.log('Rotación en vivo',skins.length,'diseños,',sizes.length,'tamaños y 4 con la cola abierta.');
 console.log('Avisos',warnings.length);for(const w of warnings)console.log(JSON.stringify(w));
 assert.deepEqual(errors,[]);assert.deepEqual(warnings,[]);
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
