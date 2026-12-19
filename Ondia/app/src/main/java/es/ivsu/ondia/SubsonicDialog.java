package es.ivsu.ondia;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.*;
import android.text.method.PasswordTransformationMethod;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.function.Consumer;

/** Configuración nativa. La clave nunca se envía al puente de la WebView. */
final class SubsonicDialog {
    private static final String[] MODES={"key","music","token"};
    private static final String[] NAMES={"Clave API de Music","Usuario y clave de Music","Subsonic estándar"};
    private String musicPage="";
    private final Context ctx;
    private final int ink,muted,accent,field,panel;
    private final Typeface type;
    private final boolean light;
    private EditText url,port,secret;
    private LinearLayout identity;
    private Spinner method;
    private Button open;
    private TextView help,credential;

    SubsonicDialog(Context context,boolean light,int accent){
        ctx=context;this.light=light;this.accent=accent;
        panel=light?0xffffffff:0xff1d1d21;
        ink=light?0xff212124:0xfffaf8f6;
        muted=light?0xff61616a:0xffbbb9c0;
        field=light?0xfff4f3f1:0xff2a2a30;
        type=Typeface.createFromAsset(ctx.getAssets(),"dm.ttf");
    }

    private int dp(int value){return Math.round(value*ctx.getResources().getDisplayMetrics().density);}
    private GradientDrawable box(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(dp(radius));return bg;
    }
    private LinearLayout column(){
        LinearLayout l=new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    private TextView label(LinearLayout parent,String name,View target){
        TextView t=new TextView(ctx);
        t.setText(name);t.setTextColor(muted);t.setTextSize(13);t.setTypeface(type,Typeface.BOLD);
        t.setPadding(0,dp(12),0,dp(5));
        target.setId(View.generateViewId());t.setLabelFor(target.getId());
        parent.addView(t,-1,-2);parent.addView(target,-1,-2);return t;
    }
    private EditText edit(int input){
        EditText e=new EditText(ctx);
        e.setSingleLine(true);e.setInputType(input);
        e.setTextSize(15);e.setTypeface(type);e.setTextColor(ink);e.setHintTextColor(muted);
        e.setBackground(box(field,13));e.setPadding(dp(12),dp(10),dp(12),dp(10));e.setMinHeight(dp(48));
        e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|
            EditorInfo.IME_ACTION_NEXT);
        e.setOnFocusChangeListener((v,focus)->{
            GradientDrawable bg=box(field,13);
            if(focus)bg.setStroke(dp(1),accent);
            v.setBackground(bg);
        });
        return e;
    }
    private void update(){
        int mode=method.getSelectedItemPosition();
        String s=url.getText().toString().trim();
        int embedded=-1;
        boolean http=false;
        try{
            java.net.URI uri=new java.net.URI(s.contains("://")?s:"https://"+s);
            embedded=uri.getPort();
            http="http".equalsIgnoreCase(uri.getScheme());
        }catch(java.net.URISyntaxException editing){/* Se valida al pulsar Conectar. */}
        port.setHint(embedded>0?Integer.toString(embedded):http?"80":"443");
        identity.setVisibility(mode==0?View.GONE:View.VISIBLE);
        musicPage="";
        if(mode!=2 && !s.isEmpty()){
            try{musicPage=new SubsonicClient.Endpoint(s,port.getText().toString()).musicPage();}
            catch(IllegalArgumentException editing){/* Revalidar la dirección al pulsar Conectar. */}
        }
        open.setVisibility(musicPage.isEmpty()?View.GONE:View.VISIBLE);
        credential.setText(mode==2?"Contraseña":"Clave de API");
        secret.setHint(mode==2?"Contraseña de Subsonic":"Pega la clave de Music");
        help.setText(mode==2?
            "Usa las credenciales de tu servidor Subsonic."+(http?" La conexión HTTP no está cifrada.":""):
            "Copia la URL de Subsonic de los ajustes de Nextcloud Music. En «Ampache o Subsonic», pulsa «Generar contraseña para la API» y pega aquí la clave.");
    }

    AlertDialog show(SubsonicClient saved,Consumer<SubsonicClient> connect){
        ScrollView scroll=new ScrollView(ctx);
        LinearLayout body=column();
        body.setPadding(dp(22),dp(18),dp(22),dp(8));scroll.addView(body,-1,-2);
        TextView title=new TextView(ctx);
        title.setText("Subsonic");title.setTextColor(ink);title.setTextSize(24);title.setTypeface(type,Typeface.BOLD);
        body.addView(title);

        LinearLayout address=new LinearLayout(ctx);
        address.setBaselineAligned(false);
        LinearLayout endpoint=column(),number=column();
        endpoint.setPadding(0,0,dp(10),0);
        address.addView(endpoint,new LinearLayout.LayoutParams(0,-2,1));
        address.addView(number,dp(80),-2);
        url=edit(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        url.setHint("https://music.example.org");
        if(saved!=null)url.setText(saved.url);
        url.setSelectAllOnFocus(true);
        port=edit(InputType.TYPE_CLASS_NUMBER);
        if(saved!=null)port.setText(saved.port);
        label(endpoint,"URL del servidor",url);label(number,"Puerto",port);body.addView(address,-1,-2);

        method=new Spinner(ctx,Spinner.MODE_DIALOG);
        method.setPrompt("Acceso al servidor");
        method.setAdapter(new ArrayAdapter<String>(ctx,android.R.layout.simple_spinner_dropdown_item,NAMES){
            @Override public View getView(int pos,View recycled,ViewGroup parent){
                TextView t=new TextView(ctx);
                t.setText(NAMES[pos]);t.setTextColor(ink);t.setTextSize(15);t.setTypeface(type);
                t.setMinHeight(dp(48));t.setGravity(Gravity.CENTER_VERTICAL);return t;
            }
        });
        method.setSelection(saved==null?0:"token".equals(saved.mode)?2:"music".equals(saved.mode)?1:0);
        label(body,"Acceso",method);
        identity=column();
        EditText user=edit(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if(saved!=null && !"key".equals(saved.mode))user.setText(saved.user);
        label(identity,"Usuario",user);body.addView(identity,-1,-2);
        secret=edit(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        secret.setTransformationMethod(PasswordTransformationMethod.getInstance());
        secret.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|
            EditorInfo.IME_ACTION_DONE);
        credential=label(body,"Clave de API",secret);
        help=new TextView(ctx);help.setTextSize(14);help.setTextColor(muted);help.setTypeface(type);
        help.setPadding(0,dp(10),0,0);body.addView(help,-1,-2);
        open=new Button(ctx,null,android.R.attr.borderlessButtonStyle);
        open.setText("Abrir Music");open.setTextColor(accent);open.setAllCaps(false);open.setTypeface(type,Typeface.BOLD);
        open.setOnClickListener(v->{
            if(musicPage.isEmpty())return;
            try{ctx.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(musicPage)));}
            catch(RuntimeException unavailable){Toast.makeText(ctx,"Abre Music en el navegador.",Toast.LENGTH_SHORT).show();}
        });
        body.addView(open,-2,-2);
        TextView note=new TextView(ctx);note.setTextSize(13);note.setTextColor(muted);note.setTypeface(type);
        note.setText(saved==null?"La clave se guarda cifrada en este móvil al conectar.":
            "Vuelve a escribir la clave. Solo se sustituirá la conexión anterior si se completa la sincronización.");
        body.addView(note,-1,-2);
        update();
        method.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onNothingSelected(AdapterView<?> a){}
            @Override public void onItemSelected(AdapterView<?> a,View v,int pos,long id){update();}
        });
        TextWatcher endpointWatcher=new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
            @Override public void afterTextChanged(Editable s){update();}
        };
        url.addTextChangedListener(endpointWatcher);
        port.addTextChangedListener(endpointWatcher);
        AlertDialog dialog=new AlertDialog.Builder(ctx).setView(scroll).setNegativeButton("Cancelar",null)
            .setPositiveButton("Conectar",null).create();
        Window window=dialog.getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        window.setBackgroundDrawable(box(panel,24));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        dialog.setOnDismissListener(x->secret.getText().clear());
        dialog.show();
        Button cancel=dialog.getButton(AlertDialog.BUTTON_NEGATIVE),ok=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        cancel.setTextColor(muted);cancel.setAllCaps(false);cancel.setTypeface(type,Typeface.BOLD);
        ok.setBackground(box(accent,22));ok.setPadding(dp(18),0,dp(18),0);ok.setMinHeight(dp(46));
        ok.setTextColor(light?0xffffffff:0xff171312);ok.setAllCaps(false);ok.setTypeface(type,Typeface.BOLD);
        ok.setOnClickListener(v->{
            int pos=method.getSelectedItemPosition();
            if(url.getText().toString().trim().isEmpty()){
                url.requestFocus();url.setError("Escribe la URL de tu servidor Subsonic.");return;
            }
            if(pos!=0 && user.getText().toString().trim().isEmpty()){
                user.requestFocus();user.setError("Escribe tu usuario.");return;
            }
            if(secret.length()==0){
                secret.requestFocus();secret.setError(pos==2?"Escribe la contraseña.":"Pega tu clave de API.");return;
            }
            SubsonicClient client;
            try{
                client=new SubsonicClient(url.getText().toString(),port.getText().toString(),MODES[pos],
                    pos==0?"":user.getText().toString().trim(),pos==2?secret.getText().toString():secret.getText().toString().trim());
            }catch(IllegalArgumentException ex){
                Toast.makeText(ctx,ex.getMessage(),Toast.LENGTH_LONG).show();return;
            }
            dialog.dismiss();connect.accept(client);
        });
        secret.setOnEditorActionListener((v,action,event)->action==EditorInfo.IME_ACTION_DONE && ok.performClick());
        return dialog;
    }
}
