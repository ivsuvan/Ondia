'use strict';
// Cada columna mantiene la proporción del centro. Sólo adaptamos los bordes
// cuando el espacio de la carátula es panorámico.
window.OndiaWings=(ctx,img,w,n,left,skin)=>{
 const extra=w-n;
 if(extra<=1){ctx.drawImage(img,0,0,w,n);return}
 const pixel=skin==='pixel';
 const extent=Math.max(0,Math.min(extra*.41,n*(pixel?.025:skin==='brisa'?.145:.09)));
 const scale=(n+2*extent)/n;
 const out=n+extent*2;
 const margin=(w-out)/2;
 const zone=Math.floor(n*(pixel?.08:.21));
 const span=margin+zone*scale;
 ctx.imageSmoothingEnabled=!pixel;
 ctx.drawImage(img,zone,0,n-2*zone,n,span-1,-extent,w-span*2+2,out);
 // Curva suave de ampliación en los extremos. Se evita repetir la imagen.
 for(let side=0;side<2;side++){
   ctx.save();
   if(side){ctx.translate(w,0);ctx.scale(-1,1)}
   for(let x=0;x<span;x++){
     const u=x/span;
     const sx=(x-margin*(1-(1-u)*(1-u)))/scale;
     const source=Math.max(0,Math.min(zone,(sx<0||margin>span/2)?zone*Math.pow(u,span/(zone*scale)):sx));
     const from=side?n-1-source:source;
     ctx.drawImage(img,from,0,1,n,x,-extent,1,out);
   }
   ctx.restore();
 }
};
