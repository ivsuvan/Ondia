'use strict';
// El lector funciona tanto en la ventana principal como en el perfil aislado
// de la recuperación. Nunca se escribe en la base original.
async function legacyHistory(){
  if(!(await indexedDB.databases()).some(db=>db.name==='ondia-escuchas'))return [];
  const db=await new Promise((ok,no)=>{
    const req=indexedDB.open('ondia-escuchas');
    req.onupgradeneeded=()=>req.transaction.abort();
    req.onsuccess=()=>ok(req.result);
    req.onerror=()=>no(req.error);
  });
  try{
    const rows=await new Promise((ok,no)=>{
      const tx=db.transaction('visits','readonly'),req=tx.objectStore('visits').getAll(null,150001);
      tx.oncomplete=()=>ok(req.result);
      tx.onabort=()=>no(tx.error);
    });
    return rows.map(({key,id,title,artist,genre,at,ms})=>({visit:key,id,title,artist,genre:genre??'',at,ms}));
  }finally{db.close()}
}
if(typeof module!=='undefined')module.exports=legacyHistory;
