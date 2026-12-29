'use strict';
const {contextBridge,ipcRenderer,webUtils}=require('electron');
const events=new Map();
ipcRenderer.on('event',(_,name,payload)=>{for(const cb of events.get(name)||[])cb(payload)});
contextBridge.exposeInMainWorld('api',{
  flushHistory:rows=>ipcRenderer.sendSync('history-final',rows),
  async call(name,args={}){
    const r=await ipcRenderer.invoke('call',name,args);
    if(r.error)throw new Error(r.error);
    return r.data
  },
  on(name,cb){if(!events.has(name))events.set(name,new Set());events.get(name).add(cb);return ()=>events.get(name)?.delete(cb)}
});
if(location.pathname==='/index.html'){
 window.addEventListener('dragover',e=>{if(e.dataTransfer?.types.includes('Files'))e.preventDefault()});
 window.addEventListener('drop',e=>{
   const f=[...e.dataTransfer.files].map(o=>webUtils.getPathForFile(o)).filter(Boolean);
   if(f.length){e.preventDefault();ipcRenderer.send('drop',f)}
 })
}
