'use strict';
// Trabajador y alternativa local para WebView. Se conserva el canal alfa
// y se trabaja únicamente sobre la copia que va a verse en pantalla.
(()=>{
 const sat=x=>x<0?0:x>1?1:x;
 const luma=(r,g,b)=>(72*r+148*g+36*b)>>8;
 const palette=[0x151333,0x282057,0x474191,0x6666bc,0xc6b6ff,0xfef5dc,0x9e91b4,
   0x7d2c68,0xbf3866,0xf6596b,0xff85a8,0xffc7b1,0x904537,0xe37542,0xffad48,
   0xffdd66,0x12507b,0x248aba,0x66daf6,0x205d60,0x1ba287,0x71edc6,0x89ae54,0xc4e676];
 const bayer=[0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5];

 // La pantalla de color aprovecha su rango también en fotos oscuras.
 // Se dejan holguras para que el blanco o negro de una funda casi lisa
 // no amplifique los artefactos de compresión.
 function levels(gray){
   const count=new Uint32Array(256);
   for(let i=0;i<gray.length;i++)count[gray[i]]++;
   const cut=gray.length*.016;
   let lo=0,hi=255;
   for(let a=0;lo<104&&a<cut;lo++)a+=count[lo];
   for(let a=0;hi>151&&a<cut;hi--)a+=count[hi];
   return [lo*.71,255-(255-hi)*.71];
 }
 // Paleta de 24 colores. Trama ordenada, estable en reproducciones sucesivas.
 function handheld(p,n){
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const j=k*4,d=(bayer[(x&3)|((y&3)<<2)]-7.5)*2;
     const r=p[j]+d,g=p[j+1]+d,b=p[j+2]+d;
     let min=Infinity,chosen=0;
     for(let i=0;i<palette.length;i++){
       const c=palette[i],a=r-(c>>16),z=g-((c>>8)&255),v=b-(c&255);
       const score=a*a*2+z*z*3+v*v;
       if(score<min){min=score;chosen=c}
     }
     p[j]=chosen>>16;p[j+1]=(chosen>>8)&255;p[j+2]=chosen&255;
   }
 }
 // Barrido de fósforo con un pequeño desfase horizontal en los contornos.
 function phosphor(p,n,gray){
   const [lo,hi]=levels(gray),dx=Math.max(1,n>>7);
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const j=k*4,l=sat((gray[k]-lo)/(hi-lo)),edge=Math.max(0,gray[x>=dx?k-dx:k]-gray[k]);
     const shade=n>144&&y%5===0?.73:1;
     p[j]=(9+l*l*l*217+edge*.94)*shade;
     p[j+1]=(14+l*270)*shade;
     p[j+2]=(16+l*323-l*l*l*174)*shade;
   }
 }

 // Pinceles separables. La distancia de color impide que los azules del cielo
 // invadan siluetas o que el grano de una foto se convierta en un contorno.
 function brush(src,dst,n,step,stride){
   for(let y=0;y<n;y++)for(let x=0;x<n;x++){
     const axis=stride===1?x:y,j=(y*n+x)*4;
     let r=src[j]*6,g=src[j+1]*6,b=src[j+2]*6,sum=6;
     for(let offset=-2;offset<=2;offset++){
       if(!offset||axis+offset*step<0||axis+offset*step>=n)continue;
       const k=j+offset*step*stride*4;
       const d=Math.abs(src[k]-src[j])+Math.abs(src[k+1]-src[j+1])+Math.abs(src[k+2]-src[j+2]);
       if(d>=170)continue;
       const weight=(Math.abs(offset)===1?5:3)*(1-d/170);
       r+=src[k]*weight;g+=src[k+1]*weight;b+=src[k+2]*weight;sum+=weight;
     }
     dst[j]=r/sum;dst[j+1]=g/sum;dst[j+2]=b/sum;
   }
 }
 function cel(p,n,gray){
   const t=new Uint8ClampedArray(p.length),s=Math.max(1,Math.round(n/170));
   brush(p,t,n,1,1);brush(t,p,n,1,n);
   if(n>144){brush(p,t,n,s,1);brush(t,p,n,Math.max(1,s-1),n)}
   for(let j=0,k=0;k<gray.length;j+=4,k++)gray[k]=luma(p[j],p[j+1],p[j+2]);
   let seed=7643;
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const j=k*4,v=gray[k],l=v/255;
     const h=gray[x?k-1:k]-gray[x<n-1?k+1:k],d=gray[y?k-n:k]-gray[y<n-1?k+n:k];
     const outline=sat((Math.abs(h)+Math.abs(d)-21)/160);
     seed=Math.imul(seed,1664525)+1013904223|0;
     const grain=n>144?seed/2147483648*3.6:0;
     const shade=(Math.round(v/32)*32-v)*.69;
     const wash=21+v*.89+shade+grain+l*(1-l)*41;
     const ink=outline*.54;
     p[j]=(wash+(p[j]-v)*.99+5*l)*(1-ink)+ink*19;
     p[j+1]=(wash+(p[j+1]-v)*.99+6)*(1-ink)+ink*43;
     p[j+2]=(wash+(p[j+2]-v)*.97+15-18*l)*(1-ink)+ink*65;
   }
 }

 // Entintado verde y pan de oro. La trama cruzada se reserva para el
 // formato grande, donde los trazos pueden verse sin enturbiar miniaturas.
 function etch(p,n,gray){
   const [lo,hi]=levels(gray);
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const j=k*4,v=gray[k],l=sat((v-lo)/(hi-lo));
     const edge=Math.abs(gray[x?k-1:k]-v)+Math.abs(gray[y?k-n:k]-v);
     const ink=n>144&&((x+y)%7===0||(l<.47&&(n+x-y)%6===1))?.16:0;
     const tone=sat(l-ink*(1-l*l)-sat((edge-22)/220)*.51);
     p[j]=10+241*tone+(p[j]-v)*.27;
     p[j+1]=35+195*tone+(p[j+1]-v)*.27;
     p[j+2]=35+117*tone+(p[j+2]-v)*.27;
   }
 }
 function print({pixels:p,n,skin}){
   const gray=new Uint8Array(n*n);
   for(let j=0,i=0;i<gray.length;j+=4,i++)gray[i]=luma(p[j],p[j+1],p[j+2]);
   if(skin==='pixel')handheld(p,n);
   if(skin==='cyber')phosphor(p,n,gray);
   if(skin==='brisa')cel(p,n,gray);
   if(skin==='linde')etch(p,n,gray);
   return p;
 }
 if(typeof document==='undefined'){
   self.onmessage=({data})=>{
     const pixels=print(data);
     self.postMessage(pixels,[pixels.buffer]);
   };
 }else window.OndiaPress=print;
})();
