/* Detección local de canto. Entrada mono a 16 kHz. Véase VOCAL.md.
 * Ventanas de 1,04 s cada 512 ms. Se conservan solo 64 espectros.
 * Los coeficientes del perceptrón están en vocal-weights.js (float32 LE). */
(function(root){
  'use strict';
  const N=512, H=256, F=64, SIZE=16640, R=8192;
  const edge=[2,4,6,8,10,12,14,16,19,22,25,28,32,36,41,46,52,59,67,76,86,98,111,125,141,159,179,201,226,257];
  const ranges=[2,9,20,38,76,138,226],B=edge.length-1;
  if(typeof importScripts==='function')importScripts('vocal-weights.js');
  const raw=typeof module!=='undefined'&&typeof require==='function'?require('./vocal-weights.js'):root.ondiaCueWeights;
  const w=new Float32Array(Uint8Array.from(atob(raw),c=>c.charCodeAt(0)).buffer);
  if(w.length!==11349)throw new Error('Faltan datos del detector de voz.');
  const rev=new Int32Array(N),win=new Float64Array(N),cos=new Float64Array(H),sin=new Float64Array(H);
  for(let i=0;i<N;i++){
    rev[i]=(rev[i>>1]>>1)|((i&1)<<8);
    win[i]=.5-.5*Math.cos(2*Math.PI*i/(N-1));
    if(i<H){cos[i]=Math.cos(-i*Math.PI/H);sin[i]=Math.sin(-i*Math.PI/H)}
  }
  function frame(signal,off,j,re,im,q,u,shape){
    im.fill(0);
    for(let i=0;i<N;i++)re[rev[i]]=signal[off+i]*win[i];
    for(let step=1;step<N;step*=2){
      const delta=H/step;
      for(let base=0;base<N;base+=step*2){
        for(let l=0;l<step;l++){
          const a=base+l,b=a+step,t=delta*l;
          const rx=re[b]*cos[t]-im[b]*sin[t],ix=re[b]*sin[t]+im[b]*cos[t];
          re[b]=re[a]-rx;im[b]=im[a]-ix;re[a]+=rx;im[a]+=ix;
        }
      }
    }
    const start=j*B;
    let total=0,avg=0;
    for(let i=0;i<B;i++){
      let v=0;
      for(let k=edge[i];k<edge[i+1];k++){
        const pow=re[k]*re[k]+im[k]*im[k];
        q[j*257+k]=Math.sqrt(pow+1e-8);
        v+=pow;
      }
      total+=v;u[start+i]=v;
    }
    const bias=1e-6*total+1e-9;
    for(let i=start;i<start+B;i++){
      u[i]=Math.log(u[i]+bias);avg+=u[i];
    }
    avg/=B;
    for(let i=start;i<start+B;i++)shape[i]=u[i]-avg;
  }
  const sd=(s,s2,n)=>Math.sqrt(Math.max(0,s2/n-(s/n)**2));
  function features(pos,q,u,shape,x){
    for(let k=0;k<B;k++){
      let s=0,s2=0,v=0,v2=0,a=0,b=0,c=0;
      for(let t=0;t<F;t++){
        const j=(pos+t)&63,i=j*B+k;
        const y=shape[i],z=u[i];
        s+=y;s2+=y*y;v+=z;v2+=z*z;
        if(t>=1)a+=Math.abs(y-shape[((j-1)&63)*B+k]);
        if(t>=6)b+=Math.abs(y-shape[((j-6)&63)*B+k]);
        if(t>=16)c+=Math.abs(y-shape[((j-16)&63)*B+k]);
      }
      x[k]=s/F;x[B+k]=sd(s,s2,F);x[2*B+k]=sd(v,v2,F);
      x[3*B+k]=a/63;x[4*B+k]=b/58;x[5*B+k]=c/48;
    }
    let at=6*B;
    for(const d of [1,5,14]){
      for(let j=0;j<6;j++){
        let s=0,s2=0;
        for(let t=d;t<F;t++){
          const cur=((pos+t)&63)*257,prev=((pos+t-d)&63)*257;
          let n=0,r=1e-9;
          for(let k=ranges[j];k<ranges[j+1];k++){
            const l=q[cur+k],m=q[prev+k];
            n+=(l-m)*(l-m);r+=l*l+m*m;
          }
          const f=n/r;s+=f;s2+=f*f;
        }
        x[at++]=s/(F-d);x[at++]=sd(s,s2,F-d);
      }
    }
  }
  function infer(x){
    let idx=420;
    for(let i=0;i<210;i++)x[i]=Math.max(-5,Math.min(5,(x[i]-w[i])/w[210+i]));
    for(const n of [48,16,1]){
      const res=new Float64Array(n),bias=idx+n*x.length;
      for(let i=0;i<n;i++){
        let s=w[bias+i];
        for(let j=0;j<x.length;j++)s+=x[j]*w[idx++];
        res[i]=n===1?s:Math.max(0,s);
      }
      idx+=n;x=res;
    }
    return Number.isFinite(x[0])?1/(1+Math.exp(-x[0])):0;
  }
  function predict(pcm){
    const re=new Float64Array(N),im=new Float64Array(N),q=new Float64Array(257*F);
    const u=new Float64Array(B*F),shape=new Float64Array(B*F),x=new Float64Array(210);
    const result=[];
    for(let off=0,j=0;off+SIZE<=Math.min(pcm.length,480000);off+=R){
      for(;j<off/H+F;j++)frame(pcm,j*H,j&63,re,im,q,u,shape);
      let energy=0;
      for(let k=off;k<off+SIZE;k++)energy+=pcm[k]*pcm[k];
      if(!(energy/SIZE>=1e-6)){result.push(0);continue}
      features(j&63,q,u,shape,x);result.push(infer(x));
    }
    return result;
  }
  function onset(p){
    if(p.length<3)return -1;
    if(p.slice(0,5).some(v=>v>=.95)||p.slice(0,5).filter(v=>v>=.3).length>=2)return 0;
    for(let i=0;i+1<p.length;i++){
      if(p[i]>=.80&&(p[i+1]>=.80||p[i+2]>=.80)){
        const candidate=p.findIndex(v=>v>=.7);
        let first=candidate;
        while(first>0&&candidate-first<2&&p[first-1]>=.35)first--;
        return first*512<3500?0:first*512;
      }
    }
    return -1;
  }
  const api=Object.freeze({detect:pcm=>onset(predict(pcm)),predict,onset});
  if(typeof module!=='undefined'&&typeof require==='function')module.exports=api;
  root.VocalCue=api;
})(globalThis);

