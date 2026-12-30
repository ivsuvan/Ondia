// SPDX-License-Identifier: GPL-3.0-only
'use strict';
// Solo en el proceso principal. Ni las URL de autorización ni las respuestas
// de identidad pasan por la página de Ondia, el historial o sus copias.
const crypto=require('node:crypto');
const http=require('node:http');
const {setTimeout:delay}=require('node:timers/promises');
const resource='https://api.openai.com/v1', direct='chatgpt.tokens.use.direct';
const cloud='https://www.googleapis.com/auth/cloud-platform';
const providers={
 chatgpt:{auth:'https://auth.openai.com/api/accounts/authorize', token:'https://auth.openai.com/api/accounts/oauth/token',
  jwks:'https://auth.openai.com/.well-known/jwks.json',issuer:['https://auth.openai.com'],permission:direct,
  scope:'openid profile email offline_access resource.invoke '+direct, revoke:'https://auth.openai.com/api/accounts/oauth/revoke'},
 google:{auth:'https://accounts.google.com/o/oauth2/v2/auth',token:'https://oauth2.googleapis.com/token',
  jwks:'https://www.googleapis.com/oauth2/v3/certs',issuer:['https://accounts.google.com','accounts.google.com'],permission:cloud,
  scope:'openid email '+cloud,revoke:'https://oauth2.googleapis.com/revoke'}
};
class LoginError extends Error {}
function check(ok,message='No se ha podido validar la identidad de la cuenta.'){if(!ok)throw new LoginError(message)}
function fresh(){return crypto.randomBytes(32).toString('base64url')}
function secret(s){return typeof s==='string'&&/^[\x21-\x7e]{1,32768}$/.test(s)}
function config(id){check(Object.hasOwn(providers,id));return providers[id]}
function attempt(id,account,callback){
 const c=config(id),nonce=fresh(),state=fresh(),verifier=fresh();
 const params={response_type:'code',redirect_uri:callback,scope:c.scope,state,nonce,
  code_challenge_method:'S256',code_challenge:crypto.createHash('sha256').update(verifier).digest('base64url')};
 if(id==='chatgpt'){
  params.resource=resource;
  params.client_id=account.client||'dynamic_agent_client';
  params.ext_agent_host_id=account.host;
  if(!account.client)params.agent_name_hint='Ondia';
  if(account.client&&account.denied)params.prompt='consent';
 }else{
  params.client_id=account.client;params.access_type='offline';params.prompt='consent select_account';
 }
 return {url:c.auth+'?'+new URLSearchParams(params),state,nonce,verifier,callback};
}
function callbackResult(id,a,old,q){
 const one=k=>q.getAll(k).length===1?q.get(k):'';
 check(one('state')===a.state,'Respuesta de inicio de sesión no válida.');
 check(!q.has('error'),'No se concedió el acceso.');
 if(q.has('iss'))check(config(id).issuer.includes(one('iss')));
 const client=old.client||one('client_id');
 check(secret(client)&&client.length<=512&&client!=='dynamic_agent_client'&&(!q.has('client_id')||one('client_id')===client),
       'Registro incompleto. Repite la conexión.');
 const code=one('code');check(secret(code));
 return {client,form:{grant_type:'authorization_code',code,code_verifier:a.verifier,client_id:client,redirect_uri:a.callback,
    ...extra(id,old)}};
}
function extra(id,s){return id==='chatgpt'?{resource}:s.clientSecret?{client_secret:s.clientSecret}:{}}
async function browser(id,s,launch,signal){
 let a,authority;
 const server=http.createServer({maxHeaderSize:16384,requestTimeout:7000,headersTimeout:5000});
 try{
  return await new Promise((resolve,reject)=>{
   const fail=()=>reject(new LoginError('No se pudo completar el inicio de sesión. Inténtalo otra vez.'));
   server.on('error',fail);
   signal.addEventListener('abort',()=>reject(new LoginError('Inicio de sesión cancelado o caducado.')),{once:true});
   server.on('request',(req,res)=>{
    const done=(code,note)=>{res.writeHead(code,{'Content-Type':'text/plain; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer','Connection':'close'});res.end(note)};
    if(!a||req.method!=='GET'||req.headers.host!==authority||!req.url.startsWith('/auth/callback?'))return done(404,'');
    const q=new URLSearchParams(req.url.slice(req.url.indexOf('?')+1));
    if(q.getAll('state').length!==1||q.get('state')!==a.state)return done(400,'Solicitud no válida.');
    try{
     const result=callbackResult(id,a,s,q);
     done(200,'Vuelve a Ondia para terminar de conectar tu cuenta.');
     resolve({...result,nonce:a.nonce});
    }catch(e){done(400,'No se concedió el acceso. Vuelve a Ondia.');reject(e)}
   });
   server.listen(0,'127.0.0.1',()=>{
    authority='127.0.0.1:'+server.address().port;
    a=attempt(id,s,'http://'+authority+'/auth/callback');
    Promise.resolve().then(()=>launch(a.url)).catch(fail);
   });
  });
 }finally{server.close();server.closeIdleConnections()}
}
async function json(url,signal,post){
 const r=await fetch(url,{redirect:'error',cache:'no-store',signal:AbortSignal.any([signal,AbortSignal.timeout(15000)]),
  ...(post?{method:'POST',body:new URLSearchParams(post)}:{})});
 let body='';
 for await(const chunk of r.body||[]){check(body.length+chunk.length<=256*1024);body+=Buffer.from(chunk).toString()}
 const data=JSON.parse(body);
 if(!r.ok){
  const err=new LoginError('No se pudo autorizar la cuenta. Revisa los permisos y vuelve a conectarla.');
  err.expired=['invalid_grant','invalid_refresh_token','token_expired','refresh_token_expired','refresh_token_invalidated','refresh_token_reused'].includes(data.error);
  throw err;
 }
 return data;
}
async function identity(id,token,client,nonce,signal){
 const c=config(id);
 check(secret(token));
 const parts=token.split('.');check(parts.length===3&&parts.every(v=>/^[\w-]+$/.test(v)));
 const decode=s=>JSON.parse(Buffer.from(s,'base64url').toString('utf8'));
 const h=decode(parts[0]);
 check(h.alg==='RS256'&&secret(h.kid));
 const {keys}=await json(c.jwks,signal);
 const jwk=keys.find(k=>k.kid===h.kid&&k.kty==='RSA'&&(!k.use||k.use==='sig')&&(!k.alg||k.alg==='RS256'));
 check(jwk&&crypto.verify('RSA-SHA256',Buffer.from(parts[0]+'.'+parts[1]),crypto.createPublicKey({key:jwk,format:'jwk'}),Buffer.from(parts[2],'base64url')));
 const claims=decode(parts[1]),now=Date.now()/1000;
 const audiences=Array.isArray(claims.aud)?claims.aud:[claims.aud];
 check(c.issuer.includes(claims.iss)&&audiences.includes(client)&&secret(claims.sub)&&
   (claims.azp?claims.azp===client:audiences.length===1)&&
   Number.isFinite(claims.exp)&&claims.exp>now&&(!claims.nbf||claims.nbf<=now+60)&&
   (!claims.iat||claims.iat<=now+60)&&(!nonce||claims.nonce===nonce));
 return claims;
}
async function accept(id,account,result,nonce,signal){
 const c=config(id);
 const claims=nonce||result.id_token?await identity(id,result.id_token,account.client,nonce,signal):null;
 if(account.sub&&claims)check(account.sub===claims.sub,'Se ha elegido otra cuenta. Usa la opción de cambiar de cuenta.');
 const granted=result.scope===undefined&&!nonce?account.granted:String(result.scope||'').split(/\s+/).includes(c.permission);
 const email=claims?.email_verified!==false&&typeof claims?.email==='string'?claims.email.slice(0,254):account.email;
 const row={...account,sub:claims?.sub||account.sub,email,denied:!granted,granted};
 check(secret(result.access_token)&&Number.isFinite(result.expires_in)&&result.expires_in>0);
 if(!granted)return offline(row);
 const refresh=result.refresh_token||(!nonce&&account.refresh);
 check(secret(refresh),'La sesión no admite renovación. Vuelve a autorizar el acceso.');
 return {...row,access:result.access_token,refresh,expires:Date.now()+result.expires_in*1000};
}
function offline(row){const {access,refresh,expires,...registration}=row;return registration}
function sessions({read,save,seal,unseal,open}){
 const rows=new Map(), refreshing=new Map(), sealed=read('account-sessions.json',{}),locked=new Set();
 const controllers=new Map();
 let login;
 let host=read('chatgpt-host.json',{}).id;
 if(!/^urn:uuid:[0-9a-f-]{36}$/.test(host||'')){host='urn:uuid:'+crypto.randomUUID();save('chatgpt-host.json',{id:host})}
 async function load(){
  for(const id of Object.keys(providers))if(sealed[id]){
   try{rows.set(id,await unseal(sealed[id]))}catch{locked.add(id)}
  }
 }
 async function write(id,value,expected){
  const data=await seal(value);
  check(rows.get(id)===expected,'La cuenta ha cambiado.');
  const next={...sealed,[id]:data};
  save('account-sessions.json',next);sealed[id]=data;rows.set(id,value);locked.delete(id);
 }
 function invalidate(id){
  controllers.get(id)?.abort();controllers.set(id,new AbortController());
 }
 function signal(id){if(!controllers.has(id))invalidate(id);return controllers.get(id).signal}
 function summary(id){
  config(id);const row=rows.get(id);
  return {connected:!!row?.access,registered:!!row?.client,email:row?.email||'',project:row?.project||'',denied:!!row?.denied,locked:locked.has(id)};
 }
 async function start(id,{another=false,client='',clientSecret='',project=''}={}){
  config(id);check(!login,'Termina el inicio de sesión pendiente.');
  check(!locked.has(id),'Desbloquea el llavero y abre Ondia de nuevo.');
  const prev=rows.get(id);
  let profile=another?{}:offline(prev||{});
  if(id==='chatgpt')profile.host=host;
  else if(!profile.client||client){
   check(/^[\w-]{4,250}\.apps\.googleusercontent\.com$/.test(client)&&/^[a-z][a-z0-9-]{4,28}[a-z0-9]$/.test(project)&&(!clientSecret||secret(clientSecret)),'Revisa el cliente OAuth de escritorio y el ID del proyecto.');
   profile={client,project,clientSecret};
  }
  login=new AbortController();
  const stop=AbortSignal.any([login.signal,AbortSignal.timeout(180000)]);
  try{
   const {client:issued,form,nonce}=await browser(id,profile,open,stop);
   const grant=await json(config(id).token,stop,form);
   const row=await accept(id,{...profile,client:issued},grant,nonce,stop);
   stop.throwIfAborted();
   await write(id,row,prev);invalidate(id);
   return summary(id);
  }catch(e){if(e instanceof LoginError)throw e;throw new LoginError('No se pudo verificar el acceso. Comprueba la conexión e inténtalo otra vez.')}
  finally{login=null}
 }
 async function renew(id,prev){
  const c=config(id);
  try{
   const stop=signal(id);
   const r=await json(c.token,stop,{grant_type:'refresh_token',client_id:prev.client,refresh_token:prev.refresh,...extra(id,prev)});
   const row=await accept(id,prev,r,null,stop);
   await write(id,row,prev);
   check(row.access,'Faltan permisos. Autoriza la cuenta de nuevo.');
   return row;
  }catch(e){
   if(e.expired&&rows.get(id)===prev)await write(id,offline(prev),prev);
   throw new LoginError(e.expired?'La sesión ha caducado. Vuelve a conectar tu cuenta.':'No se pudo renovar la sesión. Comprueba el acceso.');
  }
 }
 async function headers(id){
  let row=rows.get(id);
  check(row?.access,'Conecta la cuenta en Mi DJ.');
  if(row.expires<=Date.now()+90000){
   if(!refreshing.has(id))refreshing.set(id,renew(id,row).finally(()=>refreshing.delete(id)));
   row=await refreshing.get(id);
  }
  return {Authorization:'Bearer '+row.access,...(id==='google'?{'x-goog-user-project':row.project}:{})};
 }
 async function logout(id,forget=false){
  const c=config(id);check(!login,'Cancela primero el inicio de sesión.');
  invalidate(id);
  await refreshing.get(id)?.catch(()=>{});
  const old=rows.get(id);
  if(!old)return true;
  if(forget){
   const next={...sealed};delete next[id];save('account-sessions.json',next);delete sealed[id];rows.delete(id);
  }else await write(id,offline(old),old);
  if(!old.refresh)return true;
  // Revocar Google también revocaría otros permisos de ese proyecto.
  // Al desconectar Google solo se cierra la sesión de este Mac.
  if(id==='google')return true;
  for(let n=0;n<2;n++)try{
   if(n)await delay(400);
   const r=await fetch(c.revoke,{method:'POST',body:new URLSearchParams({client_id:old.client,token:old.refresh,token_type_hint:'refresh_token'}),
    redirect:'error',signal:AbortSignal.timeout(5000)});
   await r.body?.cancel();
   if(r.ok)return true;
   if(r.status<500)break;
  }catch{}
  return false;
 }
 return {load,start,headers,summary,logout,signal,cancel(){login?.abort()}};
}
module.exports={sessions,attempt,callbackResult,identity,accept,LoginError};
