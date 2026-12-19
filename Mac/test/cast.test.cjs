'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {EventEmitter}=require('node:events');
const {setTimeout:delay}=require('node:timers/promises');
const {createCast,discover}=require('../cast.cjs');
const receiver=require('./cast-receiver.cjs');

test('Descubrimiento Cast limitado a la subred, sin direcciones propuestas por terceros',async()=>{
  const socket=new EventEmitter();
  let closed=0;
  socket.query=()=>{};socket.destroy=()=>closed++;
  const nics=[{address:'192.168.1.10',netmask:'255.255.255.0',family:'IPv4'}];
  const job=new AbortController();
  const found=discover(job.signal,{socket:()=>socket,nics,delay:25});
  const name='Sala._googlecast._tcp.local';
  const send=(address,type,data)=>socket.emit('response',{answers:[{name,type,data,ttl:120}],additionals:[]},{address});
  for(const host of ['192.168.1.15','192.168.2.21','127.0.0.1','192.168.1.10','8.8.8.8']){
    send(host,'SRV',{port:8009,target:'other.example'});
    send(host,'TXT',[Buffer.from('fn=Salón')]);
  }
  assert.deepEqual(await found,[{host:'192.168.1.15',name:'Salón',port:8009}]);
  assert.equal(closed,1);
});

test('Cast v2, audio MP3 en vivo, cambio de título sin recarga, URL temporal y cierre', {timeout:14000},async t=>{
  const box=await receiver({icy:true,direct:true});
  const events=[];
  const cast=createCast({find:async()=>[box.device],emit:(name,p)=>events.push({name,...p})});
  t.after(()=>{cast.close();box.close()});
  const devices=await cast.search();
  assert.deepEqual(Object.keys(devices[0]).sort(),['id','name']);
  const opts={session:'s1',rate:48000};
  const track={id:'A',title:'Primera',artist:'Ana'};
  assert.throws(()=>cast.start({...opts,id:'192.168.1.11'},track),/buscar/);
  const cancelled=cast.start({...opts,session:'old',id:devices[0].id},track);
  await cast.stop('old');
  assert.equal(await cancelled,false);
  const start=cast.start({...opts,id:devices[0].id},track);
  const timer=setInterval(()=>{
    const pcm=Int16Array.from({length:9216},(_,i)=>Math.round(14000*Math.sin(2*Math.PI*500*i/48000)));
    cast.audio({session:opts.session,pcm});
  },70);
  t.after(()=>clearInterval(timer));
  assert.equal(await start,true);
  const media=box.loads[0].media;
  assert.equal(media.streamType,'LIVE');
  assert.equal(media.metadata.title,track.title);
  assert.equal(box.headers['content-type'],'audio/mpeg');
  assert.equal(box.headers['icy-metaint'],'16384');
  assert.equal(box.chunks[0][0],255);
  const url=media.contentId;
  assert.equal((await fetch(url+'/otra')).status,404);
  assert.equal((await fetch(url,{method:'HEAD'})).status,200);
  cast.update({id:'B',title:'Segunda',artist:'Andrés'});
  for(let i=0;i<35&&!Buffer.concat(box.chunks).includes('Segunda');i++)await delay(90);
  assert.match(Buffer.concat(box.chunks).toString(),/Andrés — Segunda/);
  assert.equal(box.loads.length,1);
  assert.deepEqual(events,[]);
  await cast.stop('s1');
  assert.ok(box.packets.includes('STOP'));
  await assert.rejects(fetch(url,{method:'HEAD'}));
  const second=cast.start({...opts,id:devices[0].id},track);
  assert.equal(await second,true);
  assert.notEqual(box.loads[1].media.contentId,url);
  box.pause();
  await delay(300);
  assert.equal(events[0]?.name,'castLost');
  assert.deepEqual(box.failures,[]);
});
