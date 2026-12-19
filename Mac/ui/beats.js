'use strict';
// Rejilla de pulso de los bordes de una grabación. El trabajador solo
// recibe muestras PCM y devuelve un tempo y un ancla en segundos.
(()=>{
 const mod=(x,n)=>x-n*Math.floor(x/n);
 const clamp=(n,lo,hi)=>Math.max(lo,Math.min(hi,n));
 function peaks(channels,rate){
   const hop=Math.round(rate*.005),length=Math.floor(channels[0].length/hop);
   const env=new Float32Array(length),floor=[1e-4,1e-4,1e-4];
   const alpha=1-Math.exp(-2*Math.PI*145/rate);
   let last=0,bass=0;
   for(let frame=0;frame<length;frame++){
     let low=0,all=0,high=0;
     for(let j=frame*hop;j<(frame+1)*hop;j++){
       const x=channels.length>1 ? .5*(channels[0][j]+channels[1][j]) : channels[0][j];
       bass+=alpha*(x-bass);
       low+=bass*bass;all+=x*x;high+=(x-last)*(x-last);
       last=x;
     }
     // El logaritmo permite encontrar ataques también en una salida que
     // pierde nivel. Las tres bandas no tienen por qué acentuar la misma nota.
     const band=[low,all,high];
     for(let k=0;k<band.length;k++){
       const power=band[k]/hop;
       const rise=Math.log1p(2*power/(1e-6+floor[k]))-Math.log(3);
       env[frame]+=Math.max(0,rise)*(k===0?1.25:k===1?1:.62);
       floor[k]+=(power-floor[k])*(power>floor[k] ? .4 : .07);
     }
   }
   const ticks=[];
   for(let i=0;i<env.length;i++){
     if(env[i]<.24)continue;
     let peak=true,level=0;
     const a=Math.max(0,i-18),b=Math.min(env.length,i+19);
     for(let j=a;j<b;j++){
       level+=env[j];
       if(env[j]>env[i]||j<i&&env[j]===env[i]){peak=false;break}
     }
     if(!peak||env[i]<level*2.15/(b-a))continue;
     ticks.push({time:i*hop/rate,weight:Math.sqrt(env[i])});
   }
   if(!ticks.length)return [];
   const weights=ticks.map(e=>e.weight).sort((a,b)=>a-b);
   const typical=weights[Math.floor(weights.length*.84)];
   return ticks.filter(e=>e.weight>typical*.23).map(e=>({...e,weight:Math.min(1.45,e.weight/typical)}));
 }
 function detect(channels,rate,tail=false){
   const duration=channels[0].length/rate;
   if(duration<5||duration>31||rate!==16000)return null;
   const ticks=peaks(channels,rate);
   if(ticks.length<8 || ticks.at(-1).time-ticks[0].time<4)return null;
   const interval=ticks.at(-1).time-ticks[0].time;
   const total=ticks.reduce((n,t)=>n+t.weight,0);
   let best=null;
   // Ajustar periodo y fase a la vez. Premiar tanto la cobertura de la
   // rejilla como la proporción de ataques que caen sobre sus pulsos.
   function score(period,origin,tolerance){
     let sum=0,count=0;
     for(const e of ticks){
       const error=Math.abs((e.time-origin)-Math.round((e.time-origin)/period)*period);
       if(error>=tolerance)continue;
       const fit=1-(error/tolerance)**2;
       sum+=e.weight*fit;
       if(fit>.4)count++;
     }
     const coverage=clamp(count/(1+interval/period),0,1);
     const precision=sum/total;
     const quality=Math.sqrt(coverage*precision);
     if(!best||quality>best.quality)best={period,origin,coverage,precision,quality,count};
   }
   const anchors=[...ticks].sort((a,b)=>b.weight-a.weight).slice(0,14);
   for(let step=320;step<=972;step+=2){
     const period=step/1000;
     for(const t of anchors)score(period,t.time,.049);
   }
   if(!best||best.quality<.41)return null;
   const coarse=best;best=null;
   for(let j=-22;j<=22;j++)for(let k=-15;k<=15;k++)
      score(coarse.period+j*.0001,coarse.origin+k*.002,.033);
   if(best.quality<.48||best.precision<.23||best.coverage<.54||best.count<8)return null;
   // Distinguir subdivisiones de golpes igualmente marcados. La potencia
   // relativa antes y después de cada ataque evita comprimir los acentos.
   const bpm=60/best.period;
   const pulse=mod(best.origin,best.period),reference=tail?duration:0;
   const contrast=alternation(channels,rate,pulse,best.period);
   const accent=pulse+(contrast<0?best.period:0);
   const halfPhase=mod(accent-reference,2*best.period);
   if(bpm>=120 && Math.abs(contrast)>=.19+Math.max(0,160-bpm)*.006)
      return {bpm:bpm*.5,phase:halfPhase,confidence:best.quality};
   return {bpm,phase:mod(pulse-reference,best.period),confidence:best.quality,halfPhase};
 }
 function alternation(channels,rate,origin,period){
   const attack=t=>{
     const at=Math.round(t*rate);
     let energy=0;
     for(const samples of channels){
       let before=0,hit=0;
       for(let i=at-.12*rate;i<at-.04*rate;i++)before+=samples[i]*samples[i];
       for(let i=at-.03*rate;i<at+.08*rate;i++)hit+=samples[i]*samples[i];
       energy+=Math.max(0,hit-1.375*before)+.12*hit;
     }
     return Math.sqrt(energy/rate);
   };
   let pairs=0,even=0,odd=0,sum=0,groups=0;
   const bar=[],downbeat=new Uint8Array(8);
   for(let at=origin;at+period+.08<channels[0].length/rate;at+=period*2){
     if(at<.12)continue;
     const a=attack(at),b=attack(at+period);
     bar.push(a,b);
     if(bar.length===8){
       const power=bar.reduce((v,n)=>v+n*n,0),peak=bar.indexOf(Math.max(...bar));
       if(power>1e-11){
         groups++;
         if(bar[peak]**2>.42*power&&bar[peak]>1.65*bar[peak^4])downbeat[peak]++;
       }
       bar.length=0;
     }
     if(a+b<1e-6)continue;
     const contrast=(a-b)/(a+b);
     if(contrast>.1)even++;
     if(contrast<-.1)odd++;
     sum+=contrast;pairs++;
   }
   if(pairs>=6&&Math.max(even,odd)>=.70*pairs&&Math.abs(sum/pairs)>=.19)return sum/pairs;
   // En una figura sincopada, distinguir el retorno del primer tiempo cada
   // ocho ataques de un mismo acento que se repite cada cuatro.
   if(groups>=3)for(let i=0;i<8;i++)
     if(downbeat[i]>=3&&downbeat[i]>=.66*groups)return i%2?-.25:.25;
   return 0;
 }
 // Los bordes sirven para alinear los platos. La cifra de la biblioteca se
 // decide en el cuerpo sin promediar dos pulsos de octavas distintas.
 function consensus(readings){
   const usable=readings.filter(x=>x&&Number.isFinite(x.bpm)&&x.bpm>=35&&x.bpm<=300&&x.confidence>=.48);
   if(!usable.length)return null;
   const groups=usable.map(candidate=>{
     let weight=0,center=0,hits=0;
     for(const r of usable){
       if(Math.abs(r.bpm/candidate.bpm-1)>.03)continue;
       center+=r.confidence*r.bpm;weight+=r.confidence;hits++
     }
     return {bpm:center/weight,hits,weight}
   });
   groups.sort((a,b)=>b.hits-a.hits||b.weight-a.weight);
   const best=groups[0];
   if(best.hits*2<=usable.length)return null;
   if(best.hits===1&&best.weight<=.50)return null;
   return {bpm:Math.round(best.bpm*10)/10,segments:best.hits}
 }
 function measure(windows,rate){
   const readings=windows.map(channels=>detect(channels,rate));
   return consensus(readings)
 }
 function plan(outgoing,incoming,options){
   const speed=Number(options.speed)||1;
   const span=[4,8,12,16].includes(+options.mixSeconds)?+options.mixSeconds:8;
   const limit=([4,8,12].includes(+options.mixLimit)?+options.mixLimit:8)/100;
   const basic={ratio:1,span:span*speed,sync:false,reason:'Fundido suave · Pulso incierto'};
   const valid=g=>g&&Number.isFinite(g.phase)&&(g.scale?g.bpm>=35&&g.bpm<=300:g.bpm>=60&&g.bpm<=190)&&g.confidence>=.48;
   if(!valid(incoming)||!valid(outgoing))return basic;
   const raw=outgoing.bpm/incoming.bpm;
   const ratio=[raw,raw*2,raw/2].sort((a,b)=>Math.abs(a-1)-Math.abs(b-1))[0];
   if(Math.abs(ratio-1)>limit+.00001){
     if(!options.wideMix)return {...basic,reason:'Fundido suave · Tempos alejados'};
     // Evitar estirar una canción un 30 o un 50 %. Buscamos una figura
     // sencilla: por ejemplo, tres golpes de la entrante por cada dos de
     // la saliente. Si ni siquiera así cabe en el margen, enlazar un único
     // acento sin variar el tempo. No se omite la entrada de la canción.
     const figures=[[3,2],[2,3],[4,3],[3,4],[5,4],[4,5],[5,3],[3,5]];
     const figure=figures.find(([a,b])=>Math.abs(raw*a/b-1)<=limit+.00001);
     const ratio=figure?raw*figure[0]/figure[1]:1;
     const label=figure?'Cruce '+figure.join('∶'):'Relevo al pulso';
     const wide={outPeriod:60/outgoing.bpm,outPhase:outgoing.phase,
       inPeriod:60/incoming.bpm/ratio,inPhase:incoming.phase/ratio,figure,label};
     const point=anchor(wide,span*speed);
     return {...point,ratio,sync:true,wide,period:wide.outPeriod,reason:label};
   }
   // Si un analizador oyó el doble de pulsos, hacer coincidir uno de
   // cada dos. El segundo cero del audio entrante se oye entero.
   const period=Math.min(60/outgoing.bpm,60/incoming.bpm/ratio);
   const offset=incoming.phase/ratio-outgoing.phase;
   const duration=span*speed;
   const aligned=duration-mod(duration-offset+1e-8,period)+1e-8;
   return {ratio,span:aligned,sync:true,period,reason:'Pulsos sincronizados'};
 }
 // Tomar un ataque entrante próximo al centro y mover el inicio del
 // solape hasta que coincida con un ataque saliente. Si el oyente salta
 // al final, se vuelve a calcular sobre el tiempo realmente disponible.
 function anchor({outPeriod,outPhase,inPeriod,inPhase},limit){
   let best,loss=Infinity;
   const first=Math.max(0,Math.floor((limit*.5-inPhase)/inPeriod)-2);
   for(let i=first;i<=first+5;i++){
     const at=inPhase+i*inPeriod;
     const span=limit-mod(limit+outPhase-at+1e-8,outPeriod)+1e-8;
     if(at<.2||span-at<.2)continue;
     const score=2*Math.abs(at-span*.5)+(limit-span);
     if(score<loss){loss=score;best={at,span}}
   }
   return best||{at:0,span:0};
 }
 function windowFor(plan,limit){
   if(limit>=plan.span)return {span:plan.span,at:plan.at??plan.span*.5};
   if(plan.wide)return anchor(plan.wide,limit);
   const span=plan.sync?plan.span-Math.ceil((plan.span-limit)/plan.period)*plan.period:limit;
   return {span,at:span*.5};
 }
 function boundedSpan(plan,limit){return windowFor(plan,limit).span}
 // Una sola batería debe dominar salvo alrededor del pulso común. Esta
 // función recorre el ángulo del fundido de potencia constante y deja
 // silencio en los extremos solo en el plato que todavía no toca.
 function crossPosition(plan,span,at,time){
   if(!plan.wide)return clamp(time/span,0,1);
   const {figure,outPeriod,inPeriod}=plan.wide;
   const width=Math.min(at,span-at,Math.max(outPeriod,inPeriod)*(figure?1.6:.72));
   if(!width)return clamp(time/span,0,1);
   const progress=clamp((time-at+width)/(2*width),0,1);
   const tail=time<=at ? .5*time/at : .5+.5*(time-at)/(span-at);
   return .18*clamp(tail,0,1)+.82*progress*progress*(3-2*progress);
 }
 // Una corrección pequeña de tempo recupera el retraso del decodificador
 // sin amputar el primer ataque ni superar el margen seleccionado.
 function compensate(ratio,error,budget,limit){
   if(budget<.5||Math.abs(error)<.028)return ratio;
   const cap=([4,8,12].includes(+limit)?+limit:8)/100;
   return clamp(ratio+clamp(error/budget,-.025,.025),1-cap,1+cap)
 }
 const api=Object.freeze({detect,measure,consensus,plan,boundedSpan,windowFor,crossPosition,compensate});
 if(typeof module!=='undefined'&&module.exports)module.exports=api;
 else if(typeof window!=='undefined')window.Beats=api;
 else self.onmessage=({data})=>{
   try{self.postMessage(data.windows?measure(data.windows,16000):detect(data.samples,16000,data.tail))}
   catch{self.postMessage(null)}
 };
})();

