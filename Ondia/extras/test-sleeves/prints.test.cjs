'use strict';
// Comprobar la misma ruta de procesamiento en primer plano y en el trabajador.
const fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const assert=require('node:assert/strict'),test=require('node:test');
const dir=path.resolve(__dirname,'../../app/src/main/assets');
const src=fs.readFileSync(path.join(dir,'press.js'),'utf8'),win={document:{},window:{}},thread={self:{}};
vm.runInNewContext(src,win);vm.runInNewContext(src,thread);
test('Cada portada depende de la imagen y del diseño, incluso sin Worker',()=>{
 const n=80, a=new Uint8ClampedArray(n*n*4),b=new Uint8ClampedArray(a.length),unique=new Set();
 for(let i=0;i<n*n;i++){
   const x=i%n,y=Math.floor(i/n);
   a.set([x*3,y*3,98,255],4*i);b.set([y*3,98,x*3,255],4*i);
 }
 for(const skin of ['cyber','brisa','pixel','linde']){
   const apply=data=>win.window.OndiaPress({skin,n,pixels:data.slice()});
   const result=apply(a);
   assert.notDeepEqual(result,a);assert.notDeepEqual(result,apply(b));
   thread.self.postMessage=v=>assert.deepEqual(result,v);
   thread.self.onmessage({data:{skin,n,pixels:a.slice()}});
   const colors=new Set(new Uint32Array(result.buffer));
   if(skin==='pixel'){
     // 24 tintas de la nueva edición, con tramado. La muestra debe usar 19.
     const palette=new Set([...src.match(/const palette=\[([^\]]+)/)[1].matchAll(/0x[0-9a-f]{6}/g)].map(m=>Number(m[0])));
     assert.equal(palette.size,24);assert.equal(colors.size,19);
     for(let i=0;i<result.length;i+=4)assert.ok(palette.has((result[i]<<16)+(result[i+1]<<8)+result[i+2]));
   }
   else assert.ok(colors.size>10);
   unique.add(Buffer.from(result).toString('base64'));
 }
 assert.equal(unique.size,4)
});
