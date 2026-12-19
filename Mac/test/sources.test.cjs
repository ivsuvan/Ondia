'use strict';
// Todas las credenciales de este ensayo son ficticias. Los servidores solo escuchan en loopback.
const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs/promises');
const os=require('node:os');
const path=require('node:path');
const http=require('node:http');
const {createHash}=require('node:crypto');
const {scanLocal,scanSub,scanRemote,publicTrack,media,art,lyrics,close}=require('../sources.cjs');

const route='/nextcloud/index.php/apps/music/subsonic';
test('El enlace de Music usa el dominio y el puerto elegidos sin incorporar credenciales',()=>{
  const {musicPage}=require('../sources.cjs');
  assert.equal(musicPage({url:'music.example.org'+route+'/'}),'https://music.example.org/nextcloud/index.php/apps/music/');
  assert.equal(musicPage({url:'https://music.example.org:8000'+route,port:'9443'}),'https://music.example.org:9443/nextcloud/index.php/apps/music/');
  for(const url of ['', 'https://music.example.org', 'https://user:pass@music.example.org'+route,
     'file:///apps/music/subsonic','https://music.example.org'+route+'?token=demo'])assert.throws(()=>musicPage({url}));
});
const sample=path.resolve(__dirname,'../ui/demo/1.mp3');
const cover=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO0hxpkAAAAASUVORK5CYII=','base64');
const audio=Buffer.from(Array.from({length:65537},(_,i)=>(i*31+5)%256));
const song={id:'Mus+1%',artist:'Artista',album:'El disco',title:'Temazo',track:'03/11',genre:'Rock',duration:81.21,
  bpm:95,year:2025,coverArt:'cover1',isDir:false,contentType:'audio/mpeg',suffix:'mp3',path:'secreto-local'};
const secret='músic A +#%/1',user='Música + 20',token='clave-ondia-fixture';
const req=(range='',method='GET',signal)=>new Request('ondia://desk/audio/id',{method,signal,headers:range?{range}:{}});
const bytes=async response=>Buffer.from(await response.arrayBuffer());
const persisted=x=>JSON.parse(JSON.stringify(x));
async function start(t,handler) {
  const calls=[];
  const server=http.createServer(async (request,response)=>{
    const chunks=[];
    for await(const chunk of request) chunks.push(chunk);
    const url=new URL(request.url,'http://127.0.0.1');
    const params=new URLSearchParams(request.method==='POST'?Buffer.concat(chunks).toString():url.search);
    const op=url.pathname.split('/').pop().replace(/\.view$/,'');
    const data={url,op,headers:request.headers,method:request.method,params:Object.fromEntries(params)};
    calls.push(data);
    const send=(value={},code=200,headers={})=>{
      if (response.destroyed) return;
      if (typeof value==='object' && !Buffer.isBuffer(value)) {
        const json=url.pathname.startsWith('/v1/') ? value : {'subsonic-response':{
          status:value.error?'failed':'ok', type:'nextcloud music',version:'1.16.1',...value}};
        value=JSON.stringify(json);
        headers['Content-Type']='application/json';
      }
      if (headers['Transfer-Encoding']==='chunked') response.writeHead(code,headers);
      else response.writeHead(code,{'Content-Length':Buffer.byteLength(value),...headers});
      response.end(value);
    };
    handler(data,send);
  });
  await new Promise((ok,fail)=>server.once('error',fail).listen(0,'127.0.0.1',ok));
  t.after(()=>{server.closeAllConnections();server.close();close();});
  const port=String(server.address().port);
  const base='http://127.0.0.1:'+port;
  return {calls,port,base,sub:{url:'http://127.0.0.1'+route+'/rest/ping.view/',port,mode:'key',secret}};
}
const result=songs=>({searchResult3:{song:songs}});
function defaults({op,params},send) {
  if (op==='tokenInfo') return send({tokenInfo:{username:user}});
  if (op==='search3') return send(result(params.songOffset==='0'?[song]:[]));
  if (op==='getCoverArt') return send(cover,200,{'Content-Type':'image/png'});
  if (op==='stream') return send(audio,200,{'Content-Type':'audio/mpeg'});
  send({});
}
test('Archivos, carpetas, portadas, letras, deduplicación, cancelación y rangos locales',async t=>{
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'ondia-test-'));
  t.after(()=>fs.rm(dir,{force:true,recursive:true}));
  const folder=path.join(dir,'Sonidos');
  await fs.mkdir(folder);
  const file=path.join(folder,'Canción.MP3');
  await fs.copyFile(sample,file);
  await fs.writeFile(path.join(folder,'Cover.PNG'),cover);
  await fs.writeFile(path.join(folder,'CANCIÓN.LrC'),'\ufeff[00:04.25]¡Prueba!\r\n');
  await fs.writeFile(path.join(folder,'Canción.txt'),'Texto de reserva');
  await fs.copyFile(file,path.join(folder,'._copia.mp3'));
  await fs.symlink(file,path.join(folder,'alias.mp3'));
  await fs.symlink(dir,path.join(folder,'ciclo'));
  const progress=[];
  const tracks=await scanLocal([dir,file],n=>progress.push(n));
  assert.equal(tracks.length,1);
  assert.deepEqual(progress,[1]);
  const track=persisted(tracks[0]);
  assert.equal(track.title,'La luz del patio');assert.equal(track.artist,'Sira Nilo');
  assert.equal(track.album,'Domingo de miel');assert.ok(track.duration>59000 && track.duration<62000);
  assert.equal(track.genre,'Neo soul');assert.equal(track.trackNumber,1);
  assert.equal(track.id,(await scanLocal([file]))[0].id);
  assert.ok(!JSON.stringify(publicTrack(track)).includes(dir));
  assert.equal(await lyrics(track,null),'[00:04.25]¡Prueba!');
  assert.deepEqual(await bytes(await art(track)),cover);
  const fileBytes=await fs.readFile(file);
  for (const [range,expected,status] of [
    ['',fileBytes,200],['bytes=0-63',fileBytes.subarray(0,64),206],
    ['bytes=703-',fileBytes.subarray(703),206],['bytes=-99',fileBytes.subarray(-99),206],
    ['bytes=0-99999999',fileBytes,206],['bytes=0-0',fileBytes.subarray(0,1),206]
  ]) {
    const res=await media(track,null,req(range));
    assert.equal(res.status,status);
    assert.equal(+res.headers.get('content-length'),expected.length);
    assert.equal(res.headers.get('content-type'),'audio/mpeg');
    assert.deepEqual(await bytes(res),expected);
  }
  for(const range of ['bytes=123-45','bytes=99123456-','bytes=3-4,9-20','bytes=-0','bytes=-','xyz']) {
    const res=await media(track,null,req(range));assert.equal(res.status,416);
    assert.equal(res.headers.get('Content-Range'),'bytes */'+fileBytes.length);
  }
  const head=await media(track,null,req('bytes=18-40','HEAD'));
  assert.equal(head.status,206);assert.equal(head.body,null);assert.equal(head.headers.get('content-length'),'23');
  const ctrl=new AbortController();
  await assert.rejects(scanLocal([file],()=>ctrl.abort(),ctrl.signal),{name:'AbortError'});
  await fs.unlink(file);await fs.symlink(sample,file);
  assert.notEqual((await media(track,null,req())).status,200);
});
test('Identificadores de muestra acotados a las tres grabaciones que incluye la app',async ()=>{
  const res=await media({id:'d1',src:'local',path:sample},null,req('bytes=23-55'));
  assert.equal(res.status,206);assert.deepEqual(await bytes(res),(await fs.readFile(sample)).subarray(23,56));
  assert.equal((await media({id:'d1',src:'local',path:'/tmp/otra.mp3'},null,req())).status,502);
});
test('Subsonic. Páginas recortadas, tres métodos de autenticación y datos públicos',async t=>{
  const {calls,sub,base,port}=await start(t,(d,send)=>{
    if (d.op==='search3') {
      const n=Number(d.params.songOffset);
      if (n===0) return send(result([song,{id:5,isVideo:true}]));
      if (n===2) return send(result([{...song,id:4,title:'B',genre:undefined,genres:[{name:'Metal'}]}]));
      return send({searchResult3:[]});
    }
    defaults(d,send);
  });
  const progress=[];
  const {config,tracks}=persisted(await scanSub(sub,n=>progress.push(n)));
  assert.equal(config.url,'http://127.0.0.1'+route);assert.equal(config.port,port);
  assert.deepEqual(progress,[1,2]);assert.equal(tracks.length,2);
  assert.equal(tracks[0].duration,81210);assert.equal(tracks[0].trackNumber,3);
  assert.equal(tracks[0].bpm,95);assert.equal(tracks[1].genre,'Metal');
  assert.deepEqual(calls.map(c=>c.op),['ping','tokenInfo','search3','search3','search3']);
  assert.deepEqual(calls.slice(2).map(c=>c.params.songOffset),['0','2','3']);
  for (const c of calls) {
    assert.equal(c.method,'POST');assert.equal(c.url.search,'');
    assert.equal(c.url.pathname,route+'/rest/'+c.op+'.view');
    assert.equal(c.params.apiKey,secret);assert.ok(!('u' in c.params));
    assert.match(c.headers['content-type'],/^application\/x-www-form-urlencoded/);
  }
  for (const t of tracks) {
    assert.ok(!JSON.stringify(t).includes(secret));assert.ok(!JSON.stringify(t).includes('secreto-local'));
    for (const privateKey of ['path','scope','subId','secret','type','cover','user']) assert.ok(!(privateKey in publicTrack(t)));
  }
  const first=tracks[0];
  const renamed=await scanSub({...config,secret:'otra clave'});
  assert.equal(renamed.tracks[0].id,first.id);
  const different=await scanSub({url:base+'/test',secret,mode:'key'});
  assert.notEqual(different.tracks[0].id,first.id);
  const count=calls.length;
  assert.equal((await media(first,different.config,req())).status,502);
  await assert.rejects(lyrics(first,different.config));
  assert.equal(calls.length,count);
  calls.length=0;
  const legacy=await scanSub({url:base+route,user,mode:'music',secret});
  assert.equal(legacy.tracks[0].id,first.id);
  for (const c of calls) {
    assert.equal(c.method,'POST');assert.equal(c.url.search,'');
    assert.equal(c.params.u,user);assert.equal(c.params.p,'enc:'+Buffer.from(secret).toString('hex'));
    assert.ok(!c.params.apiKey);
  }
  calls.length=0;
  const classic=await scanSub({url:base+route,user,mode:'token',secret});
  assert.equal(classic.tracks[0].id,first.id);
  for (const c of calls) {
    assert.equal(c.method,'GET');assert.ok(!c.params.p && !c.params.apiKey);
    assert.equal(c.params.u,user);
    assert.equal(c.params.t,createHash('md5').update(secret+c.params.s).digest('hex'));
  }
  assert.equal(new Set(calls.map(c=>c.params.s)).size,calls.length);
});
test('Subsonic. Alternativas por álbum y por carpetas cíclicas',async t=>{
  let album=true;
  const {sub}=await start(t,({op,params},send)=>{
    if (op==='search3') return send({error:{code:70}});
    if (op==='getAlbumList2') return send({albumList2:{album:album&&params.offset==='0'?[{id:'a',songCount:1}]:[]}});
    if (op==='getAlbum') return send({album:{name:'Disco',artist:'Grupo',coverArt:'a',song:[{id:'s',title:'Tema'}]}});
    if (op==='getIndexes') return send({indexes:{index:{artist:[{id:'a'}]}}});
    if (op==='getMusicDirectory') return send({directory:{child:[{isDir:true,id:'a'},song]}});
    send({});
  });
  const viaAlbum=(await scanSub(sub)).tracks[0];
  assert.equal(viaAlbum.album,'Disco');assert.equal(viaAlbum.artist,'Grupo');assert.ok(viaAlbum.art);
  album=false;
  const viaFolder=(await scanSub(sub)).tracks;
  assert.equal(viaFolder.length,1);assert.equal(viaFolder[0].title,song.title);
});
test('Subsonic. Analizar bordes exige rangos reales y acotados, sin alterar la reproducción',async t=>{
  let ranged=true;
  const {sub,calls}=await start(t,(d,send)=>{
    if(d.op==='stream'&&ranged){
      assert.equal(d.headers.range,'bytes=12-99');
      return send(audio.subarray(12,100),206,{'Content-Type':'audio/mpeg','Content-Range':'bytes 12-99/'+audio.length});
    }
    return defaults(d,send);
  });
  const {tracks,config}=await scanSub(sub);
  const request=range=>new Request('ondia://desk/audio/id?beats=1',{headers:{range}});
  const edge=range=>media(tracks[0],config,request(range));
  const count=calls.length;
  for(const range of ['bytes=0-','bytes=1-4500000','bytes=-22'])
    assert.equal((await edge(range)).status,416);
  assert.equal(calls.length,count);
  assert.deepEqual(await bytes(await edge('bytes=12-99')),audio.subarray(12,100));
  ranged=false;
  assert.equal((await edge('bytes=12-99')).status,416);
  assert.deepEqual(await bytes(await media(tracks[0],config,req('bytes=12-99'))),audio.subarray(12,100));
});
test('Subsonic. Rangos 206, fallback 200, saltos, portadas y letras mejoradas por bytes UTF-8',async t=>{
  let ranged=true;
  const {sub,calls}=await start(t,(d,send)=>{
    if (d.op==='stream' && ranged) {
      assert.equal(d.params.id,song.id);assert.equal(d.headers.range,'bytes=12-99');
      return send(audio.subarray(12,100),206,{'Content-Type':'application/octet-stream',
        'Content-Range':'bytes 12-99/'+audio.length,'Set-Cookie':'no-reenviar=true'});
    }
    if (d.op==='getLyricsBySongId') return send({lyricsList:{structuredLyrics:[{synced:true,lang:'spa',offset:120,
      line:[{start:500,value:'Árbol azul'}],cueLine:[{index:0,value:'Árbol azul',cue:[
        {byteStart:0,byteEnd:5,value:'Árbol',start:500},{byteStart:7,byteEnd:10,value:'azul',start:1450}]}]}]}});
    defaults(d,send);
  });
  const {tracks:[track],config}=persisted(await scanSub(sub));
  const res=await media(track,config,req('bytes=12-99'));
  assert.equal(res.status,206);assert.equal(res.headers.get('content-range'),'bytes 12-99/'+audio.length);
  assert.equal(res.headers.get('content-type'),'audio/mpeg');
  assert.equal(res.headers.get('set-cookie'),null);assert.deepEqual(await bytes(res),audio.subarray(12,100));
  ranged=false;
  for (const [range,want] of [['',audio],['bytes=-10',audio.subarray(-10)],['bytes=16000-',audio.subarray(16000)],['bytes=0-7',audio.subarray(0,8)]]) {
    const response=await media(track,config,req(range));assert.equal(response.status,range?206:200);
    assert.deepEqual(await bytes(response),want);
  }
  assert.equal((await media(track,config,req('bytes=999999-'))).status,416);
  const images=await Promise.all([art(track,config),art(track,config),art(track,config)]);
  assert.equal(calls.filter(c=>c.op==='getCoverArt').length,1);
  for(const response of images) assert.deepEqual(await bytes(response),cover);
  assert.equal(await lyrics(track,config),'[offset:120]\n[00:00.500]<00:00.500>Árbol <00:01.450>azul');
});
test('Servidor de Ondia. Ignorar enlaces externos de fichas remotas, audio, LRC y portada',async t=>{
  const {base,calls}=await start(t,({url},send)=>{
    switch(url.pathname) {
      case '/v1/library':return send({tracks:[{...song,id:'abc',cover:'https://otro/abc',stream:'https://otro/',
        duration:81210,lyrics:'/v1/lyrics/abc',trackNumber:7}],ai:true});
      case '/v1/audio/abc':return send(audio,200,{'Content-Type':'audio/flac'});
      case '/v1/cover/abc':return send(cover,200,{'Content-Type':'image/png'});
      case '/v1/lyrics/abc':return send('[00:01]Línea de prueba');
      default:return send('',404);
    }
  });
  const {tracks:[track],config}=persisted(await scanRemote({url:base+'/',token}));
  assert.equal(config.url,base);assert.equal(config.ai,true);assert.equal(track.duration,81210);
  assert.equal(track.trackNumber,7);assert.equal(track.src,'remote');
  assert.ok(!JSON.stringify(track).includes('https://'));
  const stream=await media(track,config,req('bytes=300-799'));
  assert.equal(stream.status,206);assert.equal(stream.headers.get('content-type'),'audio/flac');
  assert.deepEqual(await bytes(stream),audio.subarray(300,800));
  assert.deepEqual(await bytes(await art(track,config)),cover);
  assert.equal(await lyrics(track,config),'[00:01]Línea de prueba');
  for (const call of calls) assert.equal(call.headers.authorization,'Bearer '+token);
});
test('Validación de rutas, cancelación, no seguir redirecciones ni publicar páginas incompletas',async t=>{
  let status='redirect';
  const {sub,calls}=await start(t,(d,send)=>{
    if (status==='redirect') return send('',302,{Location:'/no-seguir'});
    if (status==='key') return send({error:{code:44,message:secret}});
    if (status==='cancel') return;
    if (d.op==='search3' && status==='repeat') return send(result([song]));
    if (d.op==='search3' && d.params.songOffset!=='0') return send({error:{code:429}});
    defaults(d,send);
  });
  for (const url of ['https://x@y/','https://x?z=1','https://x/#abc','http://127.0.0.1:0','https://x/a/../b',
    'https://x/a/%2e%2e/b','http://192.168.3.8/music','https://x/ab%2fcc','https://x/a\\b']) await assert.rejects(scanSub({...sub,url}));
  for (const port of ['-2','0','65536','80abc']) await assert.rejects(scanSub({...sub,port}));
  assert.equal(calls.length,0);
  await assert.rejects(scanSub(sub),/redirigir/);assert.equal(calls.length,1);
  status='key';await assert.rejects(scanSub(sub),e=>e.code===44 && !e.message.includes(secret));
  status='repeat';await assert.rejects(scanSub(sub),/repitió/);
  status='partial';await assert.rejects(scanSub(sub),e=>e.code===429);
  status='cancel';
  const control=new AbortController();const job=scanSub(sub,()=>{},control.signal);
  setTimeout(()=>control.abort(),25);
  await assert.rejects(job,{name:'AbortError'});
});


test('Lectura de APIC y USLT embebidos sin duplicar imágenes o letras en el catálogo',async t=>{
  const dir=await fs.mkdtemp(path.join(os.tmpdir(),'ondia-test-'));
  t.after(()=>{close();return fs.rm(dir,{force:true,recursive:true});});
  const mp3=await fs.readFile(sample);
  const old=mp3.subarray(6,10).reduce((n,b)=>n*128+b,0);
  const frame=(id,body)=>{
    const h=Buffer.alloc(10);h.write(id);h.writeUInt32BE(body.length,4);return Buffer.concat([h,body]);
  };
  const apic=frame('APIC',Buffer.concat([Buffer.from('\0image/png\0\x03\0'),cover]));
  const uslt=frame('USLT',Buffer.from('\0spa\0[00:02.30]Letra del archivo'));
  const tags=Buffer.concat([apic,uslt,mp3.subarray(10,10+old)]);
  const header=Buffer.from(mp3.subarray(0,10));
  for (let n=0;n<4;n++) header[9-n]=(tags.length>>>(7*n))&127;
  const file=path.join(dir,'Etiquetas.mp3');
  await fs.writeFile(file,Buffer.concat([header,tags,mp3.subarray(old+10)]));
  const [track]=await scanLocal([file]);
  assert.ok(track.embedded && track.art);
  assert.deepEqual(await bytes(await art(track)),cover);
  assert.equal(await lyrics(track),'[00:02.30]Letra del archivo');
  assert.ok(!JSON.stringify(track).includes('Letra del archivo'));
});
test('Texto de Subsonic clásico y rechazo de una edición que no coincide',async t=>{
  let mismatch=false;
  const {sub,calls}=await start(t,(d,send)=>{
    if (d.op==='getLyricsBySongId') return send({error:{code:0}});
    if (d.op==='getLyrics') return send({lyrics:{artist:song.artist,title:mismatch?'Otra obra':song.title,value:'[01:12]Llegar al mar'}});
    defaults(d,send);
  });
  const {tracks:[track],config}=await scanSub({...sub,user,mode:'token'});
  assert.equal(await lyrics(track,config),'[01:12]Llegar al mar');
  mismatch=true;
  assert.equal(await lyrics(track,config),'');
  assert.equal(calls.filter(d=>d.op==='getLyricsBySongId').length,1);
});
test('Nunca se presentan errores JSON de acceso como audio, HTML o SVG como carátula, ni tramos mal alineados',async t=>{
  let malformedRange=false;
  const {sub}=await start(t,(d,send)=>{
    if (d.op==='stream' && malformedRange) return send(audio.subarray(0,100),206,{'Content-Type':'audio/mpeg','Content-Range':'bytes 0-99/'+audio.length});
    if (d.op==='stream') return send({error:{code:44}});
    if (d.op==='getCoverArt') return send('<svg><script>alert()</script></svg>',200,{'Content-Type':'image/png'});
    defaults(d,send);
  });
  const {tracks:[track],config}=await scanSub(sub);
  assert.equal((await media(track,config,req())).status,502);
  assert.equal((await art(track,config)).status,404);
  malformedRange=true;
  assert.equal((await media(track,config,req('bytes=10-109'))).status,502);
});


test('Saltos en servidores que ignoran Range y no anuncian la longitud',async t=>{
  const {sub}=await start(t,(d,send)=>{
    if (d.op==='stream') return send(audio,200,{'Content-Type':'audio/mpeg','Transfer-Encoding':'chunked'});
    defaults(d,send);
  });
  const {tracks:[track],config}=await scanSub(sub);
  for (const [range,want] of [['',audio],['bytes=0-',audio],['bytes=-99',audio.subarray(-99)],
    ['bytes=4999-5000',audio.subarray(4999,5001)],['bytes=45000-',audio.subarray(45000)],
    ['bytes=0-100',audio.subarray(0,101)],['bytes=-99500',audio]]) {
    const res=await media(track,config,req(range));
    assert.equal(res.status,range && range!=='bytes=0-' ? 206 : 200);
    assert.deepEqual(await bytes(res),want);
  }
  assert.equal((await media(track,config,req('bytes=99999-'))).status,416);
});

