package es.ivsu.ondia;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.function.Consumer;

/** Los campos de acceso del estudio no forman parte del DOM. */
final class StudioDialog {
    private final Context ctx;
    private final int ink,muted,accent,field,panel;
    private final Typeface type;
    private final LinearLayout box;
    StudioDialog(Context ctx,boolean light,int accent){
        this.ctx=ctx;this.accent=accent;
        type=Typeface.createFromAsset(ctx.getAssets(),"dm.ttf");
        panel=light?0xffffffff:0xff1d1d21;field=light?0xfff4f3f1:0xff2a2a30;
        ink=light?0xff212124:0xfffaf8f6;muted=light?0xff61616a:0xffbbb9c0;
        box=new LinearLayout(ctx);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(10),dp(20),dp(8));
    }
    private int dp(int px){return Math.round(px*ctx.getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView line(String message,int size,boolean bold){
        TextView t=new TextView(ctx);
        t.setText(message);t.setTextColor(bold?ink:muted);t.setTextSize(size);t.setTypeface(type,bold?Typeface.BOLD:Typeface.NORMAL);
        t.setPadding(0,dp(9),0,dp(4));box.addView(t,-1,-2);return t;
    }
    private EditText input(String title,String hint,int kind,int limit,boolean secret){
        TextView label=line(title,14,true);
        EditText e=new EditText(ctx);e.setId(View.generateViewId());label.setLabelFor(e.getId());
        e.setSingleLine(true);e.setInputType(kind);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        e.setTextSize(15);e.setTypeface(type);e.setTextColor(ink);e.setHintTextColor(muted);e.setHint(hint);
        e.setBackground(shape(field,12));e.setPadding(dp(11),dp(10),dp(11),dp(10));e.setMinHeight(dp(48));
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_ACTION_NEXT);
        if(secret)e.setTransformationMethod(PasswordTransformationMethod.getInstance());
        box.addView(e,-1,-2);
        return e;
    }
    AlertDialog show(String saved,Consumer<StudioVoice> connect){
        ScrollView scroll=new ScrollView(ctx);scroll.addView(box,-1,-2);
        line("Estudio de voces",23,true);
        line("Copia la dirección y el acceso de Ondia en el Mac o de tu servidor VoiceStudio. Usa HTTP solo en tu red de confianza. La conexión va sin cifrar.",14,false);
        EditText address=input("URL del estudio, con puerto","http://192.168.1.23:3976",
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,512,false);
        if(!saved.isEmpty()){address.setText(saved);address.setSelectAllOnFocus(true);}
        EditText token=input("Clave de enlace o API","Si la pide tu servidor",
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,2048,true);
        EditText pin=input("PIN de VoiceStudio","Solo si has activado el PIN",
                InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD,6,true);
        pin.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_ACTION_DONE);
        line((saved.isEmpty()?"":"Vuelve a escribir el acceso. ")+
             "Al comprobar el catálogo se guardará la conexión cifrada en este móvil y se activará esta voz. El estudio recibirá el texto de cada intervención.",13,false);
        AlertDialog dialog=new AlertDialog.Builder(ctx).setView(scroll).setNegativeButton("Cancelar",null)
                .setPositiveButton("Conectar y usar",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getWindow().setBackgroundDrawable(shape(panel,24));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        dialog.setOnDismissListener(x->{token.getText().clear();pin.getText().clear();});
        dialog.show();
        Button cancel=dialog.getButton(AlertDialog.BUTTON_NEGATIVE),ok=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        cancel.setTextColor(muted);cancel.setAllCaps(false);ok.setTextColor(accent);ok.setAllCaps(false);
        ok.setOnClickListener(v->{
            try{
                StudioVoice studio=new StudioVoice(address.getText().toString(),token.getText().toString().trim(),
                        pin.getText().toString().trim(),false);
                dialog.dismiss();connect.accept(studio);
            }catch(StudioVoice.Failure issue){Toast.makeText(ctx,issue.getMessage(),Toast.LENGTH_LONG).show();}
        });
        pin.setOnEditorActionListener((v,id,event)->id==EditorInfo.IME_ACTION_DONE && ok.performClick());
        return dialog;
    }
}
