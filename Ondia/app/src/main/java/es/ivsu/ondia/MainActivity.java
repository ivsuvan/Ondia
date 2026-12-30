package es.ivsu.ondia;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.inputmethod.EditorInfo;
import org.json.*;
import java.util.*;
import java.io.*;

public final class MainActivity extends Activity implements ServiceConnection {
    static final String ORIGIN="https://ondia.invalid/";
    private volatile RadioService service;
    private WebView web;
    private android.widget.TextView splash;
    private boolean painted,light,lastSystemLight;
    private FrameLayout root;
    private AlertDialog subsonicDialog,studioDialog;
    private final OmniImport omniImport=new OmniImport(this,this::omniChanged);
    private final Backups backups=new Backups();
    private String lyricPickerId;
    private boolean systemLight(){
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES;
    }
    private JSONObject appearance(){
        return CollectionStore.parse(getSharedPreferences("radio",MODE_PRIVATE).getString("options","{}"));
    }
    void applyTheme(JSONObject options){
        lastSystemLight=systemLight();
        light=PlayerLook.light(options,getResources().getConfiguration().uiMode);
        PlayerLook look=PlayerLook.find(options.optString("skinId"));
        int bg=look.background(light);
        int bottom=look==PlayerLook.CLASSIC?(light?0xffffffff:0xff121214):bg;
        Window w=getWindow();
        w.setStatusBarColor(bg);w.setNavigationBarColor(bottom);
        if(root!=null)root.setBackgroundColor(bg);
        if(splash!=null){
            splash.setBackgroundColor(bg);
            splash.setTextColor(look.accent(light,options.optString("accent")));
        }
        if(web!=null)web.setBackgroundColor(bg);
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=w.getInsetsController();
            int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(c!=null)c.setSystemBarsAppearance(light?mask:0,mask);
        }else{
            View decor=w.getDecorView();
            int flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            int old=decor.getSystemUiVisibility();
            decor.setSystemUiVisibility(light?old|flags:old&~flags);
        }
    }
    private Context dialogContext(){
        return new ContextThemeWrapper(this,light?android.R.style.Theme_Material_Light_Dialog_Alert:android.R.style.Theme_Material_Dialog_Alert);
    }
    @Override public void onConfigurationChanged(Configuration next){
        super.onConfigurationChanged(next);
        // Al girar o desplegar el móvil, conservar el documento y el foco.
        // Los márgenes del teclado, la cámara y las barras pueden haber cambiado de lado.
        if(root!=null)root.requestApplyInsets();
        if(web!=null){web.requestLayout();web.invalidate();}
        if(lastSystemLight!=systemLight()){
            applyTheme(appearance());emit("systemLight",lastSystemLight);
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putString("lyricPicker",lyricPickerId);
    }
    private void retryScreen(){
        if(isDestroyed() || isFinishing() || splash==null)return;
        splash.setTextSize(17);
        splash.setText("Ondia está tardando en abrirse.\n\nComprueba que Android System WebView está actualizado.\n\nToca aquí para reintentar.");
        splash.setOnClickListener(v->recreate());
        splash.setVisibility(View.VISIBLE);
    }
    private boolean ready, visible, bound, updateVoices;
    private Uri pairing;
    private final Handler ui=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if(b!=null)lyricPickerId=b.getString("lyricPicker");
        root=new FrameLayout(this);
        if(Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,i)->{
                android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(in.left,in.top,in.right,in.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        splash=new android.widget.TextView(this);
        splash.setText("ondia");splash.setTextSize(36);
        splash.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        splash.setGravity(Gravity.CENTER);splash.setPadding(45,34,45,34);
        splash.setTextColor(Color.rgb(255,133,94));splash.setBackgroundColor(Color.rgb(17,17,19));
        root.addView(splash,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        try{web=new WebView(this);}catch(RuntimeException unsupported){retryScreen();return;}
        root.addView(web,0,new FrameLayout.LayoutParams(-1,-1));
        ui.postDelayed(()->{if(!painted)retryScreen();},18000);
        applyTheme(appearance());
        WebSettings settings=web.getSettings();
        if(Build.VERSION.SDK_INT>=33)settings.setAlgorithmicDarkeningAllowed(false);
        else if(Build.VERSION.SDK_INT>=29)settings.setForceDark(WebSettings.FORCE_DARK_OFF);
        settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(false);
        settings.setTextZoom(100);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest req) {
                Uri u=req.getUrl();
                String key=u.getPath();
                try {
                    if(u.toString().startsWith(ORIGIN) && key!=null) {
                        if(key.matches("/art/[a-zA-Z0-9_-]+")) {
                            RadioService srv=service;
                            byte[] data=srv==null?null:srv.cover(key.substring(5));
                            if(data!=null) return new WebResourceResponse("image/jpeg",null,new ByteArrayInputStream(data));
                        } else if(key.matches("/((ediciones24|classicwheel|collection24|listening24|dial)\\.(js|css)|booth/groove\\.mp3|wide\\.js|wide(-player|-library|-dialog)?\\.css|tempo\\.js|amp\\.css|amp-shell\\.css|amp-pill\\.css|amp\\.js|index\\.html|app\\.js|styles\\.css|lyrics\\.css|lyrics\\.js|personal\\.css|layout\\.css|skins\\.css|scenes\\.css|scenes\\.js|gestures\\.css|gestures\\.js|world\\.css|Elder\\.ttf|Volt\\.ttf|Sora\\.ttf|Chip\\.ttf|Cloud\\.ttf|editions\\.css|press\\.js|wings\\.js|sleeves\\.js|sleeves\\.css|Billb\\.ttf|Billr\\.ttf|Cinemab\\.ttf|Cinemar\\.ttf|Foliob\\.ttf|Folioi\\.ttf|Folior\\.ttf|Panelr\\.ttf|Stationb\\.ttf|air\\.css|air\\.js|collections\\.css|desk\\.css|fitting\\.css|frame\\.css|identity\\.css|vinyl\\.js|vinyl\\.css|roller\\.css|roller\\.js|titles\\.css|titles\\.js|dm\\.ttf|demo/covers\\.png)")) {
                            String type=key.endsWith("mp3")?"audio/mpeg":key.endsWith("css")?"text/css":key.endsWith("js")?"application/javascript":key.endsWith("ttf")?"font/ttf":key.endsWith("webp")?"image/webp":key.endsWith("png")?"image/png":"text/html";
                            return new WebResourceResponse(type,type.startsWith("text") || key.endsWith("js")?"UTF-8":null,getAssets().open(key.substring(1)));
                        }
                    }
                }catch(Exception ignored){}
                return new WebResourceResponse("text/plain","utf-8",404,"Not found",null,new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView w,String url){
                if(!url.equals(ORIGIN+"index.html"))return;
                w.evaluateJavascript("typeof window.receive==='function'",ok->{
                    if(w!=web || isDestroyed())return;
                    if(!"true".equals(ok)){retryScreen();return;}
                    ready=true;hello();
                });
            }
            @Override public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail detail){
                if(web==w){
                    ready=false;web=null;painted=false;
                    if(service!=null)service.detach(MainActivity.this);
                    root.removeView(w);w.destroy();retryScreen();
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(),"Ondia");
        bound=bindService(new Intent(this,RadioService.class),this,BIND_AUTO_CREATE);
        web.loadUrl(ORIGIN+"index.html");
        checkPair(getIntent());
    }
    private void about(){
        new AlertDialog.Builder(dialogContext()).setTitle("Ondia 2.4.7")
            .setMessage("Emisora personal para Android · es.ivsu.ondia\nMotor de audio · "+(OndiaEngine.available()?"Rust 2.0":"Compatibilidad")+"\n\nEl reproductor combina tu música local con servidores Subsonic y Ondia. Los guiones y las voces sintéticas pueden generarse en el móvil o con los servicios de IA que elijas.\n\nLetras de tu servidor Subsonic, LRCLIB, Unison y lyrics.ovh. Puedes gestionar las descargas en Ajustes → Letras sin conexión.\n\nVoces de Kokoro y Piper con sherpa-onnx. OmniVoice local opcional y Estudio de voces para conectar con el Mac o VoiceStudio. Tipografía DM Sans. Emisión MP3 con Jump3r (LAME, LGPL 2.1 o posterior).")
            .setPositiveButton("Cerrar",null).show();
    }
    private void checkPair(Intent i){
        Uri u=i.getData();
        if(u!=null && "ondia://about".equals(u.toString())){
            i.setData(null);about();return;
        }
        if(u!=null && "ondia".equals(u.getScheme()) && "pair".equals(u.getHost()) && u.getEncodedFragment()!=null) {
            pairing=Uri.parse("https://ondia.invalid/?"+u.getEncodedFragment());
            i.setData(null);
            if(ready && service!=null)showPair();
        }
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);checkPair(i);}
    void showPair(){
        if(pairing==null)return;
        Uri p=pairing;pairing=null;
        try{
            String address=Net.base(p.getQueryParameter("url")), token=p.getQueryParameter("token");
            if(token==null || token.isEmpty() || token.length()>512)throw new IOException();
            new AlertDialog.Builder(dialogContext()).setTitle("Enlazar con Ondia")
              .setMessage("Comprueba que esta dirección es la que ves en tu ordenador.\n\n"+address+
              (address.startsWith("http:")?"\n\nConexión sin cifrar. Úsala solo en tu red de confianza.":"")+
              "\n\nSi tenías otro servidor, se sustituirá al conectar. Si el DJ usaba la voz del servidor anterior, tendrás que volver a elegirla.")
              .setNegativeButton("Cancelar",null).setPositiveButton("Enlazar",(d,i)->{if(service!=null)service.pair(address,token);}).show();
        }catch(Exception e){emit("msg","El enlace de Ondia no es válido.");}
    }
    public final class Bridge {
        // El idioma del WebView puede corresponder al navegador o a la página
        // en español. Android distingue preferencias de app y sistema desde 13.
        @JavascriptInterface public String lyricsLanguage(){
            if(Build.VERSION.SDK_INT>=33){
                LocaleManager manager=getSystemService(LocaleManager.class);
                if(manager!=null){
                    LocaleList app=manager.getApplicationLocales();
                    LocaleList device=manager.getSystemLocales();
                    return WriterLyrics.language(app.isEmpty()?null:app.get(0),device.isEmpty()?null:device.get(0),Locale.getDefault());
                }
            }
            LocaleList locales=getResources().getConfiguration().getLocales();
            return WriterLyrics.language(locales.isEmpty()?null:locales.get(0),Locale.getDefault());
        }
        @JavascriptInterface public void send(String raw){
            ui.post(()->{
                if(service==null || !ready || isDestroyed())return;
                try{
                    JSONObject in=new JSONObject(raw);String action=in.getString("action");
                    if("translateLyrics".equals(action)&&!lyricsLanguage().equals(in.optString("language"))){
                        emit("writerResult",new JSONObject().put("kind",action).put("request",in.optString("request"))
                            .put("id",in.optString("id")).put("error","Ha cambiado el idioma. Vuelve a pedir la traducción."));
                        return;
                    }
                    if("storyAudio".equals(action)){service.storyCommand(MainActivity.this,in);return;}
                    if("shareStory".equals(action)){if(active())StoryProvider.share(MainActivity.this,in.optString("png"));return;}
                    if("universal".equals(action)){
                        String op=in.optString("op");
                        if(!active() && !"close".equals(op))return;
                        if("permission".equals(op)){
                            if(!UniversalAccess.open(MainActivity.this))emit("msg","En Ajustes de Android, busca «Acceso a notificaciones» y activa Ondia.");
                        }else service.universalCommand(MainActivity.this,op,in.optString("id"));
                    }
                    else if("pick".equals(action))pick(in.optBoolean("tree"));
                    else if("pickLyrics".equals(action)){
                        lyricPickerId=in.optString("id");
                        Intent file=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                            .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivityForResult(file,16);
                    }
                    else if("importPack".equals(action) || "importHD".equals(action)){
                        Intent file=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                            .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivityForResult(file,"importHD".equals(action)?15:12);
                    }
                    else if("showPanel".equals(action))startActivity(PanelActivity.intent(MainActivity.this));
                    else if("audioOutput".equals(action))AudioOutput.show(MainActivity.this);
                    else if("bluetoothOutput".equals(action))AudioOutput.bluetooth(MainActivity.this);
                    else if("playerMode".equals(action)||"restorePlayer".equals(action)){
                        if(!service.unifiedPlayer())return;
                        String mode="restorePlayer".equals(action)?"":in.optString("mode");
                        service.playerMode(mode);
                        if(!"system".equals(mode)&&Build.VERSION.SDK_INT>=33&&
                                checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},18);
                    }
                    else if("chipOn".equals(action)){
                        if(service.unifiedPlayer())service.chipPermission(true);
                        else if(Build.VERSION.SDK_INT<36)emit("msg","Esta función requiere Android 16 o posterior.");
                        else if(checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},13);
                        else service.chipPermission(true);
                    }else if("permissions".equals(action))notificationSettings(in.optString("type"));
                    else if("device".equals(action)){
                        String permission=Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_AUDIO":"android.permission.READ_EXTERNAL_STORAGE";
                        if(checkSelfPermission(permission)==android.content.pm.PackageManager.PERMISSION_GRANTED)service.device();
                        else requestPermissions(new String[]{permission},7);
                    }
                    else if("about".equals(action))about();
                    else if("backupExport".equals(action)||"backupImport".equals(action))backups.start("backupExport".equals(action));
                    else if("subSetup".equals(action))subSetup();
                    else if("studioSetup".equals(action))studioSetup();
                    else if("omniSetup".equals(action))OmniVoice.configure(MainActivity.this,MainActivity.this::omniChanged);
                    else if("personal".equals(action)) personal(in.optString("provider","openai"),in.optBoolean("activate",true));
                    else if("unison".equals(action)){
                        String link=in.optString("url","");
                        if(link.matches("https://unison\\.betterlyrics\\.org/(?:song|curator)/[A-Za-z0-9_-]{1,128}"))
                            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(link)));
                    }
                    else if("elevenVoices".equals(action))startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://elevenlabs.io/app/voice-library")));
                    else if("tts".equals(action)){
                        updateVoices=true;
                        try{startActivity(new Intent("com.android.settings.TTS_SETTINGS"));}
                        catch(ActivityNotFoundException e){startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                    }
                    else if("exit".equals(action))moveTaskToBack(true);
                    else service.handle(in);
                }catch(Exception e){emit("msg","No se pudo completar esa acción.");}
            });
        }
    }
    private void notificationSettings(String type){
        String screen=android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS;
        if(Build.VERSION.SDK_INT>=36 && "promotion".equals(type))screen=android.provider.Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS;
        if("channel".equals(type))screen=android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS;
        try{
            startActivity(new Intent(screen).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,service!=null?service.playerChannel():LivePlay.CHANNEL));
        }catch(Exception noScreen){
            try{startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));}
            catch(Exception unavailable){emit("msg","Abre los ajustes de notificaciones de Ondia en Android.");}
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==18){
            if(service!=null)service.refreshPlayer();
            if(results.length==0 || results[0]!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                emit("msg","Para ver la tarjeta de Ondia, permite las notificaciones en Android.");
            return;
        }
        if(code==13){
            if(results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){
                if(service!=null)service.chipPermission(true);
            }else emit("msg","Para mostrar la píldora, permite las notificaciones de Ondia.");
            return;
        }
        if(code==7 && results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){
            if(service!=null)service.device();
        }else if(code==7)emit("msg","Puedes elegir archivos o carpetas concretas sin dar acceso general.");
    }
    private void omniChanged(){
        if(service!=null)service.omniChanged();
    }
    private void studioSetup(){
        if(studioDialog!=null && studioDialog.isShowing())return;
        studioDialog=new StudioDialog(dialogContext(),light,splash.getCurrentTextColor())
            .show(service.studioAddress(),client->{
                if(service!=null)service.connectStudio(client,true);
                else emit("msg","Vuelve a intentarlo cuando se inicie el reproductor.");
            });
    }
    private void subSetup(){
        if(subsonicDialog!=null && subsonicDialog.isShowing())return;
        subsonicDialog=new SubsonicDialog(dialogContext(), light, splash.getCurrentTextColor())
            .show(service.subConfig(), client->{
                if(service!=null)service.connectSub(client);
                else emit("msg","Vuelve a intentarlo cuando se inicie el reproductor.");
            });
    }
    private void personal(String provider,boolean activate){
        boolean mag="magnific".equals(provider);
        String name=DJKeys.name(provider);
        if(name==null)return;
        boolean use=activate&&(mag||"openai".equals(provider));
        android.widget.EditText field=new android.widget.EditText(dialogContext());
        field.setHint("Clave personal de la API");
        field.setSingleLine(true);field.setSaveEnabled(false);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        field.setLongClickable(true);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING |
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        int px=(int)(getResources().getDisplayMetrics().density*22);
        FrameLayout panel=new FrameLayout(this);panel.setPadding(px,px/2,px,0);panel.addView(field,new FrameLayout.LayoutParams(-1,-2));
        String purpose="eleven".equals(provider)?
            "Al guardar, Ondia consultará tus voces de ElevenLabs. La clave necesita permiso de lectura de voces para verlas. La consulta no genera audio. Cuando actives una voz, ElevenLabs recibirá el texto del DJ y podrá cobrar las locuciones y pruebas.":
            ("gemini".equals(provider)||"grok".equals(provider))?
            "Si eliges guion, "+name+" recibirá datos de las canciones cercanas, preferencias y locuciones recientes. Si eliges voz, recibirá el texto. Las pruebas y las intervenciones pueden tener coste.":
            mag?
            "Usa la clave de Magnific para las voces de ElevenLabs. A Magnific le llegará el texto del DJ. Las pruebas y las locuciones preparadas consumen créditos.":
            "OpenAI recibirá los datos de las canciones cercanas, tus preferencias y las últimas locuciones al generar guiones. La API cobra por las peticiones y las pruebas de voz.";
        AlertDialog d=new AlertDialog.Builder(dialogContext()).setTitle("Clave de "+name)
            .setMessage(purpose+"\n\nSe guarda cifrada en este móvil y se conserva al actualizar. Puedes borrarla en Ajustes → Claves de API.")
            .setView(panel).setNegativeButton("Cancelar",null).setPositiveButton(use?"Guardar y activar":"Guardar",null).create();
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.setOnDismissListener(x->field.getText().clear());
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String key=field.getText().toString().trim();
            if("eleven".equals(provider)){
                key=DJKeys.elevenInput(key);
                if(!DJKeys.validElevenInput(key)){
                    field.setError("Pega solo la clave de la API de ElevenLabs.");return;
                }
            }else if("openai".equals(provider)?!key.matches("sk-[A-Za-z0-9_-]{16,509}"):!key.matches("[!-~]{12,512}")){
                field.setError("Revisa la clave de "+name+".");return;
            }
            if(service==null){field.setError("Espera a que se conecte el reproductor.");return;}
            service.saveKey(provider,key,use);
            d.dismiss();
        }));
        d.show();
    }
    // El puente web solo abre el flujo. Ni la contraseña ni los datos
    // descifrados ni la dirección del documento pasan por JavaScript.
    private interface BackupTask { Runnable run() throws Exception; }
    private final class Backups {
        private static final int EXPORT=310, IMPORT=311;
        private AlertDialog dialog;
        private byte[] encrypted;
        private boolean selecting;

        void start(boolean exporting){
            if(selecting || dialog!=null || isFinishing())return;
            if(exporting)password(null);
            else choose(IMPORT);
        }
        void close(){
            if(dialog!=null)dialog.dismiss();
            if(encrypted!=null)Arrays.fill(encrypted,(byte)0);
            encrypted=null;
        }
        private void show(AlertDialog d,Runnable cleanup){
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            d.setOnDismissListener(ignored->{
                if(dialog==d)dialog=null;
                if(cleanup!=null)cleanup.run();
            });
            dialog=d;
            d.show();
            View confirm=d.getButton(AlertDialog.BUTTON_POSITIVE);
            if(confirm!=null)confirm.setFilterTouchesWhenObscured(true);
        }
        private void error(String text){
            show(new AlertDialog.Builder(dialogContext()).setTitle("Copia de seguridad")
                .setMessage(text).setPositiveButton("Cerrar",null).create(),null);
        }
        private void choose(int code){
            boolean save=code==EXPORT;
            Intent picker=new Intent(save?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType(save?"application/octet-stream":"*/*");
            picker.addFlags(save?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(save){
                String date=new java.text.SimpleDateFormat("yyyy-MM-dd-HHmm",Locale.ROOT).format(new Date());
                picker.putExtra(Intent.EXTRA_TITLE,"Ondia-"+date+".ondia");
            }
            selecting=true;
            try{startActivityForResult(picker,code);}
            catch(ActivityNotFoundException|SecurityException e){
                selecting=false;
                close();
                error("No se pudo abrir el selector de archivos de Android.");
            }
        }
        boolean result(int code,int result,Intent data){
            if(code!=EXPORT && code!=IMPORT)return false;
            selecting=false;
            Uri uri=data==null?null:data.getData();
            if(result!=RESULT_OK){close();return true;}
            if(uri==null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())){
                close();error("Elige otro archivo o ubicación.");return true;
            }
            if(code==IMPORT)password(uri);
            else if(encrypted==null)error("La sesión de exportación caducó. Vuelve a crear la copia.");
            else{
                byte[] bytes=encrypted;
                encrypted=null;
                work("Guardando la copia…","No se pudo guardar la copia. Comprueba el espacio disponible.",()->{
                    try(OutputStream out=getContentResolver().openOutputStream(uri,"w")){
                        if(out==null)throw new IOException();
                        out.write(bytes);
                    }finally{Arrays.fill(bytes,(byte)0);}
                    return ()->emit("msg","Copia cifrada guardada.");
                });
            }
            return true;
        }
        private EditText field(Context c,String hint,boolean next){
            EditText f=new EditText(c);
            f.setHint(hint);
            f.setSingleLine(true);
            f.setSaveEnabled(false);
            f.setFilterTouchesWhenObscured(true);
            f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            f.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD|
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            f.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|
                (next?EditorInfo.IME_ACTION_NEXT:EditorInfo.IME_ACTION_DONE));
            return f;
        }
        private void password(Uri source){
            boolean exporting=source==null;
            Context c=dialogContext();
            ScrollView scroll=new ScrollView(c);
            LinearLayout panel=new LinearLayout(c);
            panel.setOrientation(LinearLayout.VERTICAL);
            int pad=(int)(getResources().getDisplayMetrics().density*22);
            panel.setPadding(pad,pad/2,pad,0);
            scroll.addView(panel);
            TextView notice=new TextView(c);
            notice.setText(exporting?
                "Elige al menos 8 caracteres. Guarda la contraseña en un lugar seguro. Si la pierdes, Ondia no podrá recuperar la copia.":
                "Escribe la contraseña de la copia .ondia para revisar el contenido antes de importarlo.");
            panel.addView(notice);
            EditText first=field(c,"Contraseña",exporting);
            EditText second=exporting?field(c,"Repite la contraseña",false):null;
            panel.addView(first);
            CheckBox history=exporting?new CheckBox(c):null;
            if(exporting){
                panel.addView(second);
                history.setText("Incluir historial de escucha y estadísticas");
                history.setSaveEnabled(false);
                history.setFilterTouchesWhenObscured(true);
                panel.addView(history);
            }
            AlertDialog d=new AlertDialog.Builder(c).setTitle(exporting?"Exportar copia":"Importar copia")
                .setView(scroll).setNegativeButton("Cancelar",null)
                .setPositiveButton(exporting?"Continuar":"Revisar",null).create();
            show(d,()->{
                first.getText().clear();
                if(second!=null)second.getText().clear();
            });
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                int n=first.length();
                if(n<8 || n>1024){
                    first.requestFocus();first.setError("Usa entre 8 y 1024 caracteres.");return;
                }
                if(second!=null && !android.text.TextUtils.equals(first.getText(),second.getText())){
                    second.requestFocus();second.setError("Las contraseñas no coinciden.");return;
                }
                RadioService owner=service;
                if(owner==null){first.setError("Espera a que se conecte el reproductor.");return;}
                char[] pw=new char[n];
                first.getText().getChars(0,n,pw,0);
                boolean includeHistory=exporting&&history.isChecked();
                d.dismiss();
                work(exporting?"Cifrando la copia…":"Abriendo la copia…",
                    exporting?"No se pudo crear la copia.":"No se pudo abrir el archivo. Elige una copia .ondia de hasta 32 MB.",()->{
                        byte[] bytes=null;
                        try{
                            if(exporting){
                                byte[] file=owner.exportBackup(pw,includeHistory);
                                return ()->{encrypted=file;choose(EXPORT);};
                            }
                            bytes=read(source);
                            try{
                                BackupPlan plan=owner.inspectBackup(bytes,pw);
                                return ()->review(owner,plan);
                            }catch(BackupPlan.Failure failed){
                                String reason=failed.getMessage();
                                return ()->show(new AlertDialog.Builder(dialogContext()).setTitle("Importar copia")
                                    .setMessage(reason).setNegativeButton("Cancelar",null)
                                    .setPositiveButton("Reintentar",(dialog,button)->password(source)).create(),null);
                            }
                        }finally{
                            Arrays.fill(pw,'\0');
                            if(bytes!=null)Arrays.fill(bytes,(byte)0);
                        }
                    });
            });
            (exporting?second:first).setOnEditorActionListener((field,action,event)->{
                if(action!=EditorInfo.IME_ACTION_DONE)return false;
                d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                return true;
            });
        }
        private byte[] read(Uri source) throws IOException {
            try(InputStream in=getContentResolver().openInputStream(source)){
                if(in==null)throw new IOException();
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                byte[] chunk=new byte[16384];
                for(int n;(n=in.read(chunk))!=-1;){
                    if(n>BackupCodec.MAX_BYTES-data.size())throw new IOException();
                    data.write(chunk,0,n);
                }
                return data.toByteArray();
            }
        }
        private void review(RadioService owner,BackupPlan plan){
            show(new AlertDialog.Builder(dialogContext()).setTitle("Restaurar copia")
                .setMessage("Importa solo copias tuyas. Se aplicarán los ajustes y conexiones de este archivo.\n\n"+plan.summary())
                .setNegativeButton("Cancelar",null).setPositiveButton("Restaurar",(d,button)->{
                    if(owner!=service){error("Se interrumpió la sesión. Vuelve a abrir la copia.");return;}
                    work("Restaurando la copia…","No se pudo restaurar la copia.",()->{
                        plan.apply();
                        return ()->emit("msg","Copia restaurada.");
                    });
                }).create(),null);
        }
        private void work(String title,String fallback,BackupTask task){
            AlertDialog progress=new AlertDialog.Builder(dialogContext()).setMessage(title).setCancelable(false).create();
            show(progress,null);
            new Thread(()->{
                Runnable result;
                try{result=task.run();}
                catch(Exception e){
                    String message=e instanceof BackupPlan.Failure?e.getMessage():fallback;
                    result=()->error(message);
                }
                Runnable finish=result;
                runOnUiThread(()->{
                    if(isDestroyed() || isFinishing() || dialog!=progress)return;
                    dialog=null;
                    progress.dismiss();
                    finish.run();
                });
            },"Ondia-backup").start();
        }
    }
    void pick(boolean tree){
        Intent i=new Intent(tree?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        if(!tree){i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("audio/*");i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);}
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i,tree?2:1);
    }
    private String googleProject="";
    void connectGoogle(){
        EditText project=new EditText(this);
        project.setHint("ID del proyecto en Google Cloud");
        project.setSingleLine();
        new AlertDialog.Builder(dialogContext()).setTitle("Autorizar Gemini con Google")
            .setMessage("Requiere Gemini API habilitada y un cliente OAuth de Android para esta firma de Ondia. Google solicitará acceso a Cloud y puede facturar al proyecto. Si no administras un proyecto, usa una clave de AI Studio.")
            .setView(project).setNegativeButton("Cancelar",null).setPositiveButton("Elegir cuenta",(dialog,which)->{
                googleProject=project.getText().toString().trim();
                if(!googleProject.matches("[a-z][a-z0-9-]{4,28}[a-z0-9]")){
                    googleError("Revisa el ID del proyecto en Google Cloud.");return;
                }
                try{
                    startActivityForResult(android.accounts.AccountManager.newChooseAccountIntent(
                            null,null,new String[]{"com.google"},null,null,null,null),70);
                }catch(Exception e){googleError("No hay selector de cuentas de Google. Usa una clave de AI Studio.");}
            }).show();
    }
    private void googleError(String message){
        android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show();
    }
    private void authorizeGoogle(String name){
        if(name==null||name.isEmpty()||googleProject.isEmpty())return;
        String project=googleProject;
        googleProject="";
        try{
            android.accounts.Account account=new android.accounts.Account(name,"com.google");
            android.accounts.AccountManager.get(this).getAuthToken(account,CloudAccounts.GOOGLE_SCOPE,null,this,future->{
                try{
                    String token=future.getResult().getString(android.accounts.AccountManager.KEY_AUTHTOKEN);
                    if(service!=null)service.googleLogin(name,project,token);
                }catch(Exception ex){googleError("Google no autorizó el proyecto. Revisa el cliente OAuth o usa AI Studio.");}
            },null);
        }catch(Exception e){googleError("No se pudo iniciar sesión. Revisa Google Play o usa AI Studio.");}
    }
    @Override protected void onActivityResult(int code,int result,Intent i){
        super.onActivityResult(code,result,i);
        if(backups.result(code,result,i))return;
        if(omniImport.onActivityResult(code,result,i))return;
        if(result!=RESULT_OK || i==null)return;
        if(code==70){
            if("com.google".equals(i.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_TYPE)))
                authorizeGoogle(i.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME));
            return;
        }
        if(code==12 || code==15){if(service!=null)service.importPack(i.getData(),code==15);return;}
        if(code==16){
            if(service!=null)service.importLyrics(lyricPickerId,i.getData());
            lyricPickerId=null;return;
        }
        if(code!=1 && code!=2)return;
        ArrayList<Uri> uris=new ArrayList<>();
        if(i.getClipData()!=null){
            for(int j=0;j<i.getClipData().getItemCount();j++)uris.add(i.getClipData().getItemAt(j).getUri());
        }else if(i.getData()!=null)uris.add(i.getData());
        for(Uri u:uris)try{getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
        if(service!=null)service.scan(uris,code==2);
    }
    void library(String json){if(ready && web!=null)web.evaluateJavascript("window.receive(\"tracks\","+json+")",null);}
    void emit(String event,Object val){
        if(!ready || web==null || isDestroyed())return;
        String value=val instanceof String?JSONObject.quote((String)val):String.valueOf(val);
        String js="window.receive("+JSONObject.quote(event)+","+value+")";
        web.evaluateJavascript(js.replace("\u2028","\\u2028").replace("\u2029","\\u2029"),null);
        if("state".equals(event) && !painted){
            // La vista de una emisión también es una primera pantalla válida.
            // Solo la portada de arranque debe mantener el logo nativo.
            web.evaluateJavascript("!!document.querySelector('#main > :not(.opening)')",shown->{
                if(web!=null && !isDestroyed() && "true".equals(shown)){painted=true;splash.setVisibility(View.GONE);}
            });
        }
    }
    void hello(){if(ready && service!=null){emit("systemLight",systemLight());service.attach(this);showPair();}}
    public void onServiceConnected(ComponentName cn,IBinder binder){service=((RadioService.Local)binder).service();hello();}
    public void onServiceDisconnected(ComponentName cn){service=null;}
    @Override public void onBackPressed(){if(ready)web.evaluateJavascript("window.goBack()",null);else super.onBackPressed();}
    @Override public void onResume(){super.onResume();visible=true;if(updateVoices && service!=null){updateVoices=false;service.refreshVoices();}hello();}
    @Override public void onPause(){visible=false;omniImport.stop();if(service!=null){service.cancelLara();service.hidden(this);}super.onPause();}
    boolean active(){
        // En Android 8 y 9 la mitad visible que pierde el foco se queda en onPause.
        return ready && (visible || isInMultiWindowMode() && web!=null && web.getWindowVisibility()==View.VISIBLE);
    }
    @Override public void onDestroy(){
        backups.close();
        omniImport.close();
        if(subsonicDialog!=null)subsonicDialog.dismiss();
        if(studioDialog!=null)studioDialog.dismiss();
        if(service!=null)service.detach(this);
        if(bound)unbindService(this);
        ready=false;service=null;
        ui.removeCallbacksAndMessages(null);
        if(web!=null){
        ((ViewGroup)web.getParent()).removeView(web);
        web.removeJavascriptInterface("Ondia");web.destroy();web=null;}
        super.onDestroy();
    }
}
