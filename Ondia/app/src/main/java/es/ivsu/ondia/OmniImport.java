package es.ivsu.ondia;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.media.*;
import android.net.Uri;
import android.text.InputFilter;
import android.widget.*;
import java.io.IOException;
import java.util.Locale;

/** Importación local vinculada a la actividad. Solo el botón de guardar escribe en disco. */
final class OmniImport {
    private final Activity owner;
    private final Runnable changed;
    private AlertDialog dialog;
    private Thread analysis;
    private AudioTrack track;
    private AudioFocusRequest focus;
    private Button play;
    private final Runnable endOfClip=this::stop;

    OmniImport(Activity owner,Runnable changed){this.owner=owner;this.changed=changed;}

    boolean onActivityResult(int code,int result,Intent data){
        if(code!=OmniVoice.PICK)return false;
        if(result!=Activity.RESULT_OK || data==null || data.getData()==null || !OmniVoice.alive(owner))return true;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){
            OmniVoice.notify(owner,"Elige un archivo de audio de este móvil.");return true;
        }
        close();
        AlertDialog loading=new AlertDialog.Builder(OmniVoice.themed(owner)).setTitle("Tu voz de referencia")
                .setMessage("Buscando un fragmento de voz en la grabación…")
                .setNegativeButton("Cancelar",null).show();
        dialog=loading;
        loading.setOnDismissListener(d->{if(dialog==loading)close();});
        Context app=owner.getApplicationContext();
        analysis=new Thread(()->{
            try{
                OmniReference.Clip[] clips=OmniReference.fromAudio(app,uri);
                owner.runOnUiThread(()->complete(loading,clips,null));
            }catch(Exception|OutOfMemoryError ex){
                String reason=ex.getMessage();
                String error=OmniReference.LENGTH.equals(reason) || OmniReference.SILENCE.equals(reason) || OmniSlice.NO_AUDIO.equals(reason)?
                        reason:OmniReference.BAD;
                owner.runOnUiThread(()->complete(loading,null,error));
            }
        },"Ondia-ImportarVoz");
        analysis.start();
        return true;
    }
    private void complete(AlertDialog loading,OmniReference.Clip[] clips,String error){
        if(dialog!=loading || !loading.isShowing() || !OmniVoice.alive(owner))return;
        analysis=null;
        dialog=null;
        loading.dismiss();
        if(error!=null){OmniVoice.notify(owner,error);return;}
        review(clips);
    }
    private static String time(int samples){
        int tenths=Math.round(samples*10f/OmniReference.RATE);
        return String.format(Locale.ROOT,"%d:%02d,%d",tenths/600,tenths/10%60,tenths%10);
    }
    private void review(OmniReference.Clip[] clips){
        Context c=OmniVoice.themed(owner);
        LinearLayout form=new LinearLayout(c);form.setOrientation(LinearLayout.VERTICAL);
        int h=Math.round(owner.getResources().getDisplayMetrics().density*22);
        form.setPadding(h,h/2,h,0);
        TextView interval=new TextView(c);
        play=new Button(c);play.setText("Escuchar fragmento");
        Button next=new Button(c);next.setText("Otro fragmento");
        TextView prompt=new TextView(c);prompt.setText("Transcribe solo las palabras que oigas en este fragmento.");
        prompt.setPadding(0,h/2,0,0);
        EditText text=new EditText(c);text.setMinLines(2);text.setMaxLines(5);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(225)});
        text.setHint("Escribe aquí la transcripción");
        CheckBox consent=new CheckBox(c);consent.setText("Es mi voz o tengo permiso para reproducirla.");
        form.addView(interval);form.addView(play);
        if(clips.length>1)form.addView(next);
        form.addView(prompt);form.addView(text);form.addView(consent);
        ScrollView scroll=new ScrollView(c);scroll.addView(form);
        String action=OmniVoice.hasReference(owner)?"Sustituir voz":"Guardar voz";
        AlertDialog editor=new AlertDialog.Builder(c).setTitle("Tu fragmento de voz").setView(scroll)
                .setPositiveButton(action,null).setNegativeButton("Cancelar",null).show();
        dialog=editor;
        editor.setOnDismissListener(d->{if(dialog==editor)close();});
        class Selection {
            int index;
            final String[] drafts=new String[clips.length];
            void show(){
                OmniReference.Clip clip=clips[index];
                String count=clips.length>1?" · "+(index+1)+" de "+clips.length:"";
                interval.setText(time(clip.start)+" – "+time(clip.start+clip.pcm.length)+count);
                text.setText(drafts[index]);text.setError(null);
                consent.setChecked(false);
            }
            void next(){
                stop();
                drafts[index]=text.getText().toString();
                index=(index+1)%clips.length;
                show();
            }
            void save(){
                OmniReference.Clip clip=clips[index];
                String words;
                try{words=clip.transcript(text.getText().toString());}
                catch(IOException ex){text.setError(ex.getMessage());text.requestFocus();return;}
                if(!consent.isChecked()){OmniVoice.notify(owner,"Confirma el permiso para reproducir la voz.");return;}
                close();
                OmniVoice.save(owner,changed,clip,words);
            }
        }
        Selection choice=new Selection();
        choice.show();
        play.setOnClickListener(v->toggle(clips[choice.index].pcm));
        next.setOnClickListener(v->choice.next());
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->choice.save());
    }

    private void toggle(short[] pcm){
        if(track!=null){stop();return;}
        try{
            AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            AudioFormat format=new AudioFormat.Builder().setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(OmniReference.RATE).build();
            AudioTrack source=new AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length*2).build();
            track=source;
            if(source.write(pcm,0,pcm.length)!=pcm.length)throw new IOException();
            focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(change->{if(change<0 && track==source)stop();}).build();
            AudioManager manager=owner.getSystemService(AudioManager.class);
            if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IOException();
            source.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener(){
                public void onPeriodicNotification(AudioTrack ignored){}
                public void onMarkerReached(AudioTrack audio){
                    if(track==audio)stop();
                }
            });
            source.setNotificationMarkerPosition(pcm.length);
            source.play();
            play.setText("Detener fragmento");
            // Algunos dispositivos no notifican el marcador al final de un búfer estático.
            play.postDelayed(endOfClip,1000+1000L*pcm.length/OmniReference.RATE);
        }catch(IOException|RuntimeException ex){
            stop();
            OmniVoice.notify(owner,"No se pudo reproducir el fragmento. Vuelve a intentarlo.");
        }
    }
    void stop(){
        if(track!=null){
            play.removeCallbacks(endOfClip);
            track.release();
            track=null;
            play.setText("Escuchar fragmento");
        }
        if(focus!=null){
            owner.getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
            focus=null;
        }
    }
    void close(){
        stop();
        play=null;
        if(analysis!=null){analysis.interrupt();analysis=null;}
        AlertDialog previous=dialog;
        dialog=null;
        if(previous!=null && previous.isShowing())previous.dismiss();
    }
}
