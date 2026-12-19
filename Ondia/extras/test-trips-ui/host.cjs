const {app,BrowserWindow,session}=require('electron');
let w;
app.whenReady().then(()=>{
 session.defaultSession.webRequest.onBeforeRequest((d,cb)=>cb({cancel:/^https?:/.test(d.url)}));
 w=new BrowserWindow({width:360,height:800,webPreferences:{offscreen:true,backgroundThrottling:false}});
 w.loadFile(process.env.ANDROID_VIEW_FILE);
});
