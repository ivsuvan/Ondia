// Pantalla real con puente simulado. No abre sesiones, ni accede a proveedores.
const {chromium}=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const dir=path.resolve(__dirname,'../../app/src/main/assets');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||undefined,args:['--no-sandbox','--disable-gpu']});
 const errors=[];
 try{
  for(const [width,height,skinId] of [[320,568,'classic'],[390,820,'surco'],[844,390,'cinta']]){
   const page=await browser.newPage({viewport:{width,height},isMobile:true,hasTouch:true,reducedMotion:'reduce'});
   page.on('pageerror',e=>errors.push(e.message));
   page.setDefaultTimeout(3000);
   await page.addInitScript(()=>{window.calls=[];window.Ondia={send:s=>calls.push(JSON.parse(s))}});
   await page.goto('file://'+dir+'/index.html');
   await page.evaluate(skinId=>{
    receive('tracks',[{id:'d1',src:'demo',title:'El sueño',artist:'Ondia',album:'A',duration:200000}]);
    receive('boot',{options:{skinId,enabled:true},credentials:{},voices:[]});
    receive('state',{playing:false,index:-1,position:0});
   },skinId);
   const tap=sel=>page.click(sel);
   const last=action=>page.evaluate(a=>calls.filter(c=>c.action===a).at(-1),action);
   const overflow=async()=>assert.equal(await page.evaluate(()=>document.querySelector('#sheet').scrollWidth>document.querySelector('#sheet').clientWidth),false);
   const creds=async accounts=>page.evaluate(a=>receive('credentials',{accounts:a,gemini:true,grok:true,openai:true}),accounts);
   await tap('#nav [data-page="mic"]');
   await tap('#main [data-a="accounts"]');
   assert.equal((await last('account')).op,'status');
   assert.equal(await page.locator('.aiRow').count(),4);await overflow();
   await tap('[data-a="account"][data-value=chatgpt]');
   await tap('[data-a=aiAction][data-value=login]');
   assert.deepEqual(await last('account'),{action:'account',id:'chatgpt',op:'login'});
   const info={plan:true,chat:'Cuenta de prueba',chatgpt:{requests:3,scripts:2,errors:1,cap:5,remaining:9}};
   await creds(info);
   assert.match(await page.textContent('#sheet'),/2 guiones/);
   assert.match(await page.textContent('#sheet'),/9 solicitudes/);
   await overflow();
   await page.fill('#aiLimit','12');
   await tap('[data-a=aiAction][data-value=limit]');
   assert.equal((await last('account')).value,12);
   await tap('#sheet [data-a=accounts]');
   await tap('[data-a="account"][data-value=grok]');
   await tap('[data-a=aiAction][data-value=key]');
   assert.deepEqual(await last('personal'),{action:'personal',provider:'grok',activate:false});
   assert.equal(await last('config'),undefined);
   await overflow();
   await tap('#sheet [data-a=close]');
   await tap('[data-a=djPart][data-value=script]');
   for(const [writer,name] of [['grok','Grok'],['gemini','Gemini'],['chatgpt','ChatGPT']]){
    await page.selectOption('#cfg-djWriter',writer);
    const info=await page.evaluate(()=>Collection24.writerInfo());
    assert.equal(info.name,name);assert.ok(info.ready);
   }
   assert.equal((await last('config')).value.djWriter,'chatgpt');
   for(const variant of ['save','balanced','auto','fresh']){
    await page.selectOption('#cfg-scriptVariety',variant);
    assert.equal((await last('config')).value.scriptVariety,variant);
   }
   await tap('[data-a=djPart][data-value=voice]');
   for(const [id,n,voice] of [['gemini',30,'Leda'],['grok',28,'luna']]){
    await tap('[data-a=choice][data-key=engine][data-value='+id+']');
    assert.equal(await page.locator('#cfg-voice option').count(),n);
    await page.selectOption('#cfg-voice',voice);
    const opts=(await last('config')).value;
    assert.equal(opts.engine,id);assert.equal(opts.voice,voice);assert.equal(opts.djWriter,'chatgpt');
    assert.ok(!JSON.stringify(opts).includes('Cuenta de prueba'));
   }
   assert.equal(await page.locator('[data-a=choice][data-key=engine][data-value=chatgpt]').count(),0);
   await tap('[data-a=choice][data-key=engine][data-value=gemini]');
   assert.equal((await last('config')).value.voice,'Leda');
   assert.equal(await last('preview'),undefined);
   await page.close();
  }
  assert.deepEqual(errors,[]);
  console.log('Cuentas OK · 3 tamaños, guion y voz separados, cuotas, selección y conservación de voces');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
