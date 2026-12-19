'use strict';
// Trabajador y alternativa local para WebView. Se conserva el canal alfa
// y se trabaja únicamente sobre la copia que va a verse en pantalla.
(()=>{
 const sat=x=>x<0?0:x>1?1:x;
 const luma=(r,g,b)=>(72*r+148*g+36*b)>>8;
 const lcd=[0x112f2a,0x245149,0x44735a,0x70985e,0x9fbd74,0xc3db95];
 const bayer=[0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5];

 // La pantalla de seis tintas aprovecha su rango también en fotos oscuras.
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
 function handheld(p,n,gray){
   const [lo,hi]=levels(gray);
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const h=gray[x?k-1:k]+gray[x<n-1?k+1:k],v=gray[y?k-n:k]+gray[y<n-1?k+n:k];
     const ink=gray[k]+(4*gray[k]-h-v)*.115;
     const offset=(bayer[(x&3)|((y&3)<<2)]-7.5)*.044;
     const level=Math.round(5*sat((ink-lo)/(hi-lo))+offset);
     const c=lcd[level],j=k*4;
     p[j]=c>>16;p[j+1]=(c>>8)&255;p[j+2]=c&255;
   }
 }

 // Trama a 26,6 grados. El pequeño desfase del rojo reproduce la huella
 // del borde a un lado y una pérdida de tinta al otro, sin recolorear la foto.
 function poster(p,n,gray){
   const [lo,hi]=levels(gray),scale=255/(hi-lo);
   const detail=n>=160,dx=Math.max(1,Math.round(n/130)),dy=detail?1:0;
   const period=Math.max(8,Math.round(n/38)),wave=new Float32Array(period);
   for(let a=0;a<period;a++)wave[a]=Math.cos(a*2*Math.PI/period);
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const j=k*4,raw=gray[k],l=sat((raw*.52+(raw-lo)*scale*.48)/255);
     const shifted=gray[(x>=dx?k-dx:k)+(y+dy<n?dy*n:0)];
     const register=sat((shifted-raw-9)/129),shadow=sat((raw-shifted-12)/148);
     const dot=detail?(wave[(x*2+y)%period]+wave[(n*2+x-y*2)%period])*.5:0;
     const screen=detail?(sat(.5+(l-.5+dot*.47)*5)-l)*60:0;
     const ink=l*(1-l)*(2*l-1)*167;
     const base=8+l*232+ink+screen-35*shadow;
     const chroma=.75+.17*l;
     p[j]=base*1.024+(p[j]-raw)*chroma+89*register+3;
     p[j+1]=base+(p[j+1]-raw)*chroma-14*register;
     p[j+2]=base*.965+(p[j+2]-raw)*chroma-14*register+1;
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
     const shade=(Math.round(v/24)*24-v)*.61;
     const wash=13+v*.92+shade+grain+l*(1-l)*25;
     const ink=outline*.43;
     p[j]=(wash+(p[j]-v)*.99+5*l)*(1-ink)+ink*19;
     p[j+1]=(wash+(p[j+1]-v)*.99+6)*(1-ink)+ink*43;
     p[j+2]=(wash+(p[j+2]-v)*.97+15-18*l)*(1-ink)+ink*65;
   }
 }

 // Vidriera. Las juntas oscuras acompañan los límites de la imagen.
 // Las facetas y el reflejo de oro son más visibles en el perímetro.
 function glass(p,n,gray){
   const bend=new Float32Array(n);
   for(let i=0;i<n;i++)bend[i]=Math.sin(i*17/n)*.126+Math.sin(i*31/n)*.04;
   for(let y=0,k=0;y<n;y++)for(let x=0;x<n;x++,k++){
     const j=k*4,v=gray[k],l=v/255;
     const h=gray[x?k-1:k]-gray[x<n-1?k+1:k],d=gray[y?k-n:k]-gray[y<n-1?k+n:k];
     const edge=sat((Math.abs(h)+Math.abs(d)-26)/155);
     const X=x/n-.5,Y=y/n-.5,rim=sat((X*X+Y*Y)*4.7);
     const u=6.3*X+5.4*Y+bend[y],w=5.8*X-6.5*Y+bend[x];
     const a=u-Math.floor(u),b=w-Math.floor(w);
     const seam=Math.min(a,b,1-a,1-b);
     const lead=n>144?sat(1-seam*n/8.6):0;
     const gleam=n>144?sat(1-Math.abs(seam*n-14)/8):0;
     const pane=(a+b-1)*rim*18;
     const ink=1-.38*edge-rim*(.43*lead+.10);
     const gold=gleam*rim*22+.27*Math.max(0,h+d-75)*l;
     const low=(1-l)*(1-l),high=l*l*l;
     const tone=16+l*218+l*(1-l)*(2*l-1)*83+pane;
     const chroma=.86+.7*l*(1-l);
     p[j]=(tone+(p[j]-v)*chroma+22*low+23*high+gold)*ink+27*(1-ink);
     p[j+1]=(tone+(p[j+1]-v)*chroma+3*low+7*high+gold*.77)*ink+12*(1-ink);
     p[j+2]=(tone+(p[j+2]-v)*chroma+25*low-13*high+gold*.25)*ink+39*(1-ink);
   }
 }
 function print({pixels:p,n,skin}){
   const gray=new Uint8Array(n*n);
   for(let j=0,i=0;i<gray.length;j+=4,i++)gray[i]=luma(p[j],p[j+1],p[j+2]);
   if(skin==='pixel')handheld(p,n,gray);
   if(skin==='cyber')poster(p,n,gray);
   if(skin==='brisa')cel(p,n,gray);
   if(skin==='linde')glass(p,n,gray);
   return p;
 }
 if(typeof document==='undefined'){
   self.onmessage=({data})=>{
     const pixels=print(data);
     self.postMessage(pixels,[pixels.buffer]);
   };
 }else window.OndiaPress=print;
})();
