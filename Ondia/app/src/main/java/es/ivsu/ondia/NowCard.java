package es.ivsu.ondia;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import org.json.JSONObject;

/** Controles de la pista al abrir la notificación o tocar la vista previa. */
final class NowCard extends LinearLayout {
    interface Actions {void run(String action,int value);}
    static final class Frame {
        final String id,title,artist;
        final Bitmap art;
        final boolean playing,holding,liked,shuffle;
        final int position,duration;
        Frame(String id,String title,String artist,Bitmap art,boolean playing,boolean holding,
              boolean liked,boolean shuffle,int position,int duration){
            this.id=id;this.title=title;this.artist=artist;this.art=art;
            this.playing=playing;this.holding=holding;this.liked=liked;this.shuffle=shuffle;
            this.position=position;this.duration=duration;
        }
    }

    private final Actions controls;
    private final int white=0xffffffff;
    private final float scale;
    private final PlayerLook look;
    private final boolean light;
    private final int foreground,muted,base;
    private final Paint scenePaint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap backdrop;
    private final RectF crop=new RectF();
    private final LinearLayout names;
    private ImageView outgoing;
    private final ImageView picture;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader left,right;
    private int secondary=0xff81322d,primary=0xff972e46,accent=0xffffa37b;
    private TextView title,artist,elapsed,total;
    private ImageButton like,toggle,shuffle;
    private Timeline line;
    private Frame last;
    private boolean tracking;
    private String seekId="";
    private float downX,downY;
    private boolean lifted;

    static String time(int ms){
        int s=Math.max(0,ms)/1000;
        return s<3600?String.format(Locale.ROOT,"%d:%02d",s/60,s%60)
                :String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60);
    }

    NowCard(Context c,Actions handler){
        super(c);
        controls=handler;
        scale=c.getResources().getDisplayMetrics().density;
        JSONObject options=CollectionStore.parse(c.getSharedPreferences("radio",Context.MODE_PRIVATE)
                .getString("options","{}"));
        look=PlayerLook.find(options.optString("skinId"));
        light=PlayerLook.light(options,c.getResources().getConfiguration().uiMode);
        base=look.background(light);
        foreground=look.text(light);
        muted=light?0xff384140:0xffdce0e0;
        accent=look.accent(light,options.optString("accent"));
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setBackground(shape(0xff030304,27));setClipToOutline(true);
        setWillNotDraw(false);setElevation(dp(8));
        picture=new ImageView(c);picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackground(shape(0xff351818,9));picture.setClipToOutline(true);
        picture.setImageResource(R.drawable.icon);
        if(look==PlayerLook.WINAMP){
            setPadding(dp(10),dp(3),dp(10),dp(5));
            addView(AmpPanel.header(c,Math.max(1,dp(1))),lp(-1,23));
        }else setPadding(dp(17),dp(19),dp(17),dp(9));
        LinearLayout row=row();addView(row,lp(-1,55));
        FrameLayout art=new FrameLayout(c);
        art.addView(picture,new FrameLayout.LayoutParams(dp(51),dp(51),Gravity.CENTER_VERTICAL|Gravity.LEFT));
        ImageView mark=new ImageView(c);mark.setBackground(shape(white,6));mark.setImageResource(look.icon);
        mark.setColorFilter(0xfff54327);mark.setPadding(dp(1),dp(1),dp(1),dp(1));
        art.addView(mark,new FrameLayout.LayoutParams(dp(16),dp(16),Gravity.BOTTOM|Gravity.RIGHT));
        art.setContentDescription("Abrir Ondia");art.setOnClickListener(v->action("open"));art.setFocusable(true);
        row.addView(art,lp(54,54));
        names=new LinearLayout(c);names.setOrientation(VERTICAL);names.setGravity(Gravity.CENTER_VERTICAL);
        names.setPadding(dp(12),0,dp(2),0);
        title=text(16,foreground,true);
        title.setHorizontallyScrolling(true);title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);title.setSelected(true);
        artist=text(13.5f,muted,false);artist.setPadding(0,dp(3),0,0);
        names.addView(title,lp(-1,-2));names.addView(artist,lp(-1,-2));row.addView(names,weight(54));
        names.setOnClickListener(v->action("open"));names.setFocusable(true);
        ImageButton output=icon("output",R.drawable.panel_output,"Salida de audio",22);
        output.setColorFilter(muted);
        row.addView(output,lp(look==PlayerLook.WINAMP?48:43,48));

        int seekHeight=look==PlayerLook.WINAMP?44:32;
        LinearLayout times=row();addView(times,lp(-1,seekHeight));
        elapsed=text(11.5f,muted,false);total=text(11.5f,muted,false);
        elapsed.setFontFeatureSettings("tnum");total.setFontFeatureSettings("tnum");
        line=new Timeline(c);line.setContentDescription("Posición en la canción");
        LayoutParams rail=weight(seekHeight);rail.setMargins(dp(6),0,dp(6),0);
        times.addView(elapsed,lp(-2,-2));times.addView(line,rail);times.addView(total,lp(-2,-2));
        line.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){tracking=true;seekId=last==null?"":last.id;}
            public void onProgressChanged(SeekBar s,int progress,boolean user){
                if(user){
                    elapsed.setText(time(progress));
                    if(!tracking)controls.run("seek",progress);
                }
            }
            public void onStopTrackingTouch(SeekBar s){
                tracking=false;
                if(last!=null && last.id.equals(seekId))controls.run("seek",s.getProgress());
            }
        });
        LinearLayout buttons=row();addView(buttons,lp(-1,49));
        like=icon("like",R.drawable.panel_like,"Añadir a favoritas",23);
        toggle=icon("toggle",R.drawable.panel_play,"Reproducir",28);
        shuffle=icon("shuffle",R.drawable.panel_shuffle,"Mezclar",21);
        buttons.addView(like,weight(48));
        buttons.addView(icon("prev",R.drawable.panel_prev,"Anterior",23),weight(48));
        buttons.addView(toggle,weight(48));
        buttons.addView(icon("next",R.drawable.panel_next,"Siguiente",23),weight(48));
        buttons.addView(shuffle,weight(48));
        if(look==PlayerLook.WINAMP)styleAmp(mark,buttons,output);
        else style(mark,buttons);
        setOnClickListener(v->action("collapse"));
    }

    private void styleAmp(ImageView mark,LinearLayout buttons,ImageButton output){
        int edge=Math.max(1,dp(1));
        setBackground(AmpPanel.bevel(AmpPanel.FACE,AmpPanel.RIM,AmpPanel.EDGE,dp(2)));
        picture.setBackgroundColor(AmpPanel.BLACK);
        mark.setBackgroundColor(AmpPanel.EDGE);
        mark.setColorFilter(AmpPanel.GOLD);
        names.setBackground(AmpPanel.bevel(AmpPanel.BLACK,AmpPanel.EDGE,AmpPanel.RIM,edge));
        LayoutParams margins=(LayoutParams)names.getLayoutParams();
        margins.setMargins(dp(6),0,dp(6),0);
        names.setPadding(dp(6),0,dp(6),0);
        title.setAllCaps(true);title.setTextColor(AmpPanel.LED);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP,14);
        try{title.setTypeface(Typeface.createFromAsset(getContext().getAssets(),"Chip.ttf"));}
        catch(RuntimeException missing){title.setTypeface(Typeface.MONOSPACE);}
        artist.setTextSize(TypedValue.COMPLEX_UNIT_DIP,13);
        artist.setHorizontallyScrolling(true);artist.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        artist.setMarqueeRepeatLimit(-1);artist.setSelected(true);
        for(TextView t:new TextView[]{elapsed,total}){
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP,13);t.setTypeface(Typeface.MONOSPACE);
            t.setTextColor(AmpPanel.LED);t.setPadding(dp(4),dp(2),dp(4),dp(2));
            t.setBackground(AmpPanel.bevel(AmpPanel.BLACK,AmpPanel.EDGE,AmpPanel.RIM,edge));
        }
        AmpPanel.key(output,dp(3),dp(2));
        for(int i=0;i<buttons.getChildCount();i++){
            ImageButton button=(ImageButton)buttons.getChildAt(i);
            AmpPanel.key(button,dp(3),dp(2));
            button.setPadding(dp(7),dp(13),dp(7),dp(13));
        }
    }

    private void style(ImageView mark,LinearLayout buttons){
        int radius=27,corner=9,key=-1;
        String font="Stationb.ttf";
        float size=17;
        switch(look){
            case IPOD:
                radius=15;corner=2;key=25;font="";size=16;
                GradientDrawable display=shape(0xffffffff,3);
                display.setStroke(dp(2),0xff17191d);
                ((LayoutParams)names.getLayoutParams()).leftMargin=dp(6);
                names.setBackground(display);names.setPadding(dp(9),0,dp(7),0);
                title.setTextColor(0xff11171e);
                break;
            case SURCO:
                radius=21;corner=26;key=25;font="Folior.ttf";size=19;break;
            case CINTA:
                radius=12;corner=4;key=4;font="Panelr.ttf";size=15;
                title.setTextColor(light?0xff144224:0xffd4ffbd);break;
            case PULSO:
                radius=6;corner=1;key=0;font="Billb.ttf";size=21;title.setAllCaps(true);break;
            case PRISMA:
                radius=28;corner=26;key=25;font="Cinemar.ttf";size=20;break;
            case CYBER:
                radius=3;corner=0;key=1;font="Volt.ttf";size=23;break;
            case BRISA:
                radius=20;corner=8;key=24;font="Folioi.ttf";size=19;break;
            case PIXEL:
                radius=20;corner=2;key=23;font="Chip.ttf";size=14;
                title.setAllCaps(true);title.setTextColor(0xff112f2a);
                GradientDrawable lcd=shape(0xffc3db95,5);
                lcd.setStroke(dp(2),0xff303737);
                ((LayoutParams)names.getLayoutParams()).leftMargin=dp(6);
                names.setBackground(lcd);names.setPadding(dp(9),0,dp(7),0);
                break;
            case LINDE:
                radius=16;corner=26;key=25;font="Elder.ttf";size=21;
                GradientDrawable rim=shape(0,26);rim.setStroke(dp(1),accent);
                picture.setForeground(rim);break;
            default:break;
        }
        setBackground(shape(base,radius));
        picture.setBackground(shape(base,corner));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size);
        try{title.setTypeface(font.isEmpty()?Typeface.DEFAULT_BOLD:Typeface.createFromAsset(getContext().getAssets(),font));}
        catch(RuntimeException unavailable){title.setTypeface(Typeface.DEFAULT_BOLD);}
        if(look==PlayerLook.CINTA||look==PlayerLook.PIXEL||look==PlayerLook.CYBER){
            elapsed.setTypeface(Typeface.MONOSPACE);total.setTypeface(Typeface.MONOSPACE);
        }
        if(look!=PlayerLook.CLASSIC){
            mark.setBackground(shape(accent,Math.min(corner,8)));mark.setColorFilter(base);
        }
        if(key>=0){
            GradientDrawable face=shape(accent,key);
            if(look==PlayerLook.LINDE||look==PlayerLook.SURCO){
                face.setStroke(dp(1),accent);
                face.setColor(base);
                toggle.setColorFilter(accent);
            }else toggle.setColorFilter(base);
            toggle.setBackground(new RippleDrawable(ColorStateList.valueOf(0x46808080),
                    new InsetDrawable(face,dp(3),dp(4),dp(3),dp(4)),null));
            toggle.setPadding(dp(6),dp(11),dp(6),dp(11));
        }
        if(look==PlayerLook.CINTA||look==PlayerLook.PIXEL){
            for(int i=0;i<buttons.getChildCount();i++){
                View button=buttons.getChildAt(i);if(button==toggle)continue;
                GradientDrawable face=shape(light?0x1f020610:0x21ffffff,key);
                button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x46808080),
                        new InsetDrawable(face,dp(2),dp(4),dp(2),dp(4)),null));
                button.setPadding(dp(6),dp(13),dp(6),dp(13));
            }
        }
        if(AlbumPrint.enabled(look)){
            scenePaint.setFilterBitmap(look!=PlayerLook.PIXEL);
            scenePaint.setAlpha(look==PlayerLook.PIXEL?22:light?51:64);
        }
    }

    private void frameBackdrop(){
        if(backdrop==null || getWidth()<=0 || getHeight()<=0)return;
        float w=backdrop.getWidth(),h=backdrop.getHeight();
        float ratio=Math.max(getWidth()/w,getHeight()/h);
        float x=(getWidth()-ratio*w)*.5f,y=(getHeight()-ratio*h)*.5f;
        crop.set(x,y,x+ratio*w,y+ratio*h);
    }
    private int dp(float v){return Math.round(v*scale);}
    private LayoutParams lp(int w,int h){return new LayoutParams(w<=0?w:dp(w),h<=0?h:dp(h));}
    private LayoutParams weight(int height){return new LayoutParams(0,dp(height),1);}
    private LinearLayout row(){
        LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(HORIZONTAL);return row;
    }
    private void action(String value){controls.run(value,0);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView text(float size,int color,boolean bold){
        TextView t=new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size);t.setTextColor(color);
        t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(false);return t;
    }
    private ImageButton icon(String key,int res,String desc,int size){
        ImageButton b=new ImageButton(getContext());
        b.setImageResource(res);b.setColorFilter(foreground);b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int dy=dp((48-size)/2f);b.setPadding(dp(6),dy,dp(6),dy);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(light?0x23000000:0x3cffffff),null,shape(white,27)));
        b.setContentDescription(desc);b.setOnClickListener(v->action(key));return b;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_OUTSIDE){action("collapse");return false;}
        if(a==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();lifted=false;}
        if(lifted)return true;
        float dy=downY-e.getRawY();
        if(a==MotionEvent.ACTION_MOVE && !tracking && dy>dp(30) && dy>Math.abs(downX-e.getRawX())){
            lifted=true;
            MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);cancel.recycle();action("collapse");return true;
        }
        return super.dispatchTouchEvent(e);
    }
    void show(Frame s){
        if(s==null)return;
        Frame p=last;last=s;
        boolean track=p==null||!p.id.equals(s.id), image=track||p.art!=s.art;
        if(image){
            boolean moving=p!=null&&track&&isShown()&&android.animation.ValueAnimator.areAnimatorsEnabled();
            if(moving&&look==PlayerLook.CLASSIC)slidePrevious();
            if(s.art==null||s.art.isRecycled())picture.setImageResource(R.drawable.icon);
            else {
                picture.setImageBitmap(s.art);
                if(look==PlayerLook.PIXEL)picture.getDrawable().setFilterBitmap(false);
            }
            if(look!=PlayerLook.WINAMP && AlbumPrint.enabled(look)){
                backdrop=s.art==null||s.art.isRecycled()?null:s.art;
                frameBackdrop();
            }
            colors(s.art);glow();
            if(moving)changeTrack();
        }
        if(track || s.holding!=p.holding || !s.title.equals(p.title)||!s.artist.equals(p.artist)||image){
            title.setText(s.title);
            artist.setText(s.holding?"DJ al micrófono":s.artist);
            if(look==PlayerLook.WINAMP)artist.setTextColor(s.holding?AmpPanel.GOLD:AmpPanel.LIGHT);
            else if(look==PlayerLook.IPOD)artist.setTextColor(s.holding?0xff095dbc:0xff34475c);
            else artist.setTextColor(look==PlayerLook.PIXEL?0xff245149:s.holding?accent:muted);
        }
        if(track||s.playing!=p.playing){
            toggle.setImageResource(s.playing?R.drawable.panel_pause:R.drawable.panel_play);
            toggle.setContentDescription(s.playing?"Pausa":"Reproducir");
        }
        if(image||s.liked!=p.liked||s.shuffle!=p.shuffle){
            like.setImageResource(s.liked?R.drawable.panel_liked:R.drawable.panel_like);
            if(look==PlayerLook.WINAMP){
                like.setSelected(s.liked);shuffle.setSelected(s.shuffle);
                like.setColorFilter(s.liked?AmpPanel.LED:AmpPanel.INK);
                shuffle.setColorFilter(s.shuffle?AmpPanel.LED:AmpPanel.INK);
            }else{
                like.setColorFilter(s.liked?accent:foreground);
                shuffle.setColorFilter(s.shuffle?accent:foreground);
            }
            like.setContentDescription(s.liked?"Quitar de favoritas":"Añadir a favoritas");
            shuffle.setContentDescription(s.shuffle?"Desactivar mezcla":"Mezclar");
        }
        if(track||p.duration!=s.duration||s.holding!=p.holding){
            total.setText(s.duration>0?time(s.duration):"–:––");
            line.setEnabled(s.duration>0 && !s.holding);
            line.setMax(Math.max(1,s.duration));
        }
        if(!tracking){
            elapsed.setText(time(s.position));line.setProgress(s.position);
        }
    }

    // Solo se captura la fila ya dibujada, sin los botones que permanecen activos.
    private void slidePrevious(){
        View row=(View)names.getParent();
        int w=names.getRight(),h=row.getHeight();
        if(w<=0||h<=0||(long)w*h>1000000)return;
        removePrevious();
        Bitmap text=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{row.draw(new Canvas(text));}catch(RuntimeException hardwareOnly){return;}
        ImageView old=new ImageView(getContext());
        old.setImageBitmap(text);
        old.layout(row.getLeft(),row.getTop(),row.getLeft()+w,row.getBottom());
        old.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        getOverlay().add(old);outgoing=old;
        if(android.os.Build.VERSION.SDK_INT>=31)Blur.apply(old,dp(1.2f));
        old.animate().alpha(0).translationX(-w*.58f).setDuration(205)
                .withEndAction(()->{if(outgoing==old)removePrevious();}).start();
    }
    @android.annotation.TargetApi(31)
    private static final class Blur {
        static void apply(View v,int radius){
            v.setRenderEffect(RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.DECAL));
        }
    }
    private void removePrevious(){
        ImageView old=outgoing;
        if(old==null)return;
        outgoing=null;
        old.animate().cancel();
        getOverlay().remove(old);
        old.setImageDrawable(null);
    }
    @Override protected void onDetachedFromWindow(){
        removePrevious();
        super.onDetachedFromWindow();
    }
    private void changeTrack(){
        picture.animate().cancel();names.animate().cancel();
        title.animate().cancel();artist.animate().cancel();
        picture.setAlpha(.16f);names.setAlpha(.12f);
        int ms=280;float slide=0;
        switch(look){
            case SURCO:picture.setRotation(-115);names.setTranslationY(dp(6));ms=370;break;
            case CINTA:picture.setRotationX(70);names.setRotationX(65);break;
            case PULSO:picture.setTranslationY(dp(21));slide=dp(17);ms=200;break;
            case PRISMA:picture.setScaleX(1.2f);picture.setScaleY(1.2f);ms=410;break;
            case CYBER:picture.setTranslationX(dp(-6));slide=dp(9);ms=170;break;
            case BRISA:picture.setTranslationY(dp(11));names.setTranslationY(dp(9));ms=390;break;
            case PIXEL:picture.setScaleX(.75f);picture.setScaleY(.75f);ms=155;break;
            case LINDE:picture.setRotationY(72);slide=dp(5);ms=345;break;
            case IPOD:picture.setRotationY(-35);slide=dp(18);ms=245;break;
            case WINAMP:picture.setScaleY(.12f);ms=115;break;
            default:picture.setTranslationX(dp(45));slide=names.getWidth()*.48f;break;
        }
        picture.animate().alpha(1).translationX(0).translationY(0).scaleX(1).scaleY(1)
                .rotation(0).rotationX(0).rotationY(0).setDuration(ms).start();
        names.animate().alpha(1).translationY(0).rotationX(0).setDuration(ms).start();
        if(slide!=0){
            title.setTranslationX(slide);artist.setTranslationX(slide);
            title.animate().translationX(0).setDuration(ms).start();
            artist.animate().translationX(0).setDuration(ms).start();
        }
    }
    private void colors(Bitmap art){
        switch(look){
            case SURCO:primary=0xff714128;secondary=0xff553722;return;
            case CINTA:primary=0xff293c33;secondary=0xff45302a;return;
            case PULSO:primary=0xff39451b;secondary=0xff202414;return;
            case PRISMA:primary=0xff533c78;secondary=0xff293f5d;return;
            case CLASSIC:
                CoverColors tone=CoverColors.from(art);
                primary=tone.dark;secondary=tone.shade;
                accent=light?0xffa03819:tone.light;return;
            default:primary=secondary=base;
        }
    }
    private void glow(){
        if(look==PlayerLook.WINAMP||look==PlayerLook.IPOD)return;
        int w=getWidth(),h=getHeight();
        if(w>0 && h>0){
            left=new RadialGradient(.12f*w,1.3f*h,.98f*h,secondary,secondary&0x00ffffff,Shader.TileMode.CLAMP);
            right=new RadialGradient(.92f*w,1.28f*h,1.16f*h,primary,primary&0x00ffffff,Shader.TileMode.CLAMP);
        }
        invalidate();
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);frameBackdrop();glow();}
    @Override protected void onDraw(Canvas canvas){
        if(backdrop!=null){
            canvas.drawBitmap(backdrop,null,crop,scenePaint);
        }else if(right!=null){
            ink.setAlpha(light?45:210);
            ink.setShader(left);canvas.drawRect(0,0,getWidth(),getHeight(),ink);
            ink.setShader(right);canvas.drawRect(0,0,getWidth(),getHeight(),ink);
        }
        if(look==PlayerLook.CYBER){
            ink.setShader(null);ink.setColor(accent);
            canvas.drawRect(0,0,dp(6),getHeight(),ink);
        }
        super.onDraw(canvas);
    }
    void reveal(){
        if(!android.animation.ValueAnimator.areAnimatorsEnabled())return;
        setPivotY(0);setScaleX(.88f);setScaleY(.72f);setAlpha(0f);
        animate().scaleX(1).scaleY(1).alpha(1).setDuration(205).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    private final class Timeline extends SeekBar {
        private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        Timeline(Context context){
            super(context);setThumb(null);setBackground(null);setPadding(0,0,0,0);
            setSplitTrack(false);
        }
        @Override protected synchronized void onDraw(Canvas c){
            float y=getHeight()/2f,x=dp(3),w=getWidth()-2*x;
            float fraction=getProgress()/(float)Math.max(1,getMax());
            int trackColor=light?0x42141718:0x48ffffff;
            if(w<=0)return;
            if(look==PlayerLook.WINAMP){
                AmpPanel.position(c,brush,getWidth(),y,fraction,Math.max(1,dp(1)),isPressed(),isEnabled());
                return;
            }else if(look==PlayerLook.IPOD){
                float half=dp(isPressed()?7:5);
                brush.setColor(light?0xffaeb9ca:0xff101318);
                c.drawRoundRect(x,y-half,x+w,y+half,dp(3),dp(3),brush);
                c.save();c.clipRect(x,y-half,x+w*fraction,y+half);
                brush.setColor(accent);c.drawRoundRect(x,y-half,x+w,y+half,dp(3),dp(3),brush);
                c.restore();
                brush.setColor(0x43ffffff);c.drawRoundRect(x+1,y-half+1,x+w-1,y,dp(2),dp(2),brush);
                return;
            }else if(look==PlayerLook.PIXEL){
                int units=Math.max(1,(int)(w/dp(9)));
                for(int i=0;i<units;i++){
                    brush.setColor(i<Math.round(units*fraction)?accent:trackColor);
                    c.drawRect(x+i*w/units,y-dp(3),x+(i+1)*w/units-dp(2),y+dp(3),brush);
                }
            }else if(look==PlayerLook.BRISA){
                // Una única cresta suave; la posición permanece lineal al arrastrar.
                path.rewind();path.moveTo(x,y);
                path.cubicTo(x+w*.3f,y-dp(10),x+w*.7f,y+dp(10),x+w,y);
                brush.setStyle(Paint.Style.STROKE);brush.setStrokeCap(Paint.Cap.ROUND);
                brush.setStrokeWidth(dp(isPressed()?5:3));
                brush.setColor(trackColor);c.drawPath(path,brush);
                c.save();c.clipRect(0,0,x+w*fraction,getHeight());
                brush.setColor(accent);if(fraction>0)c.drawPath(path,brush);
                c.restore();brush.setStyle(Paint.Style.FILL);
                y+=dp(10)*3*fraction*(1-fraction)*(2*fraction-1);
            }else{
                boolean square=look==PlayerLook.PULSO||look==PlayerLook.CYBER||look==PlayerLook.CINTA;
                brush.setStrokeCap(square?Paint.Cap.BUTT:Paint.Cap.ROUND);
                brush.setStrokeWidth(dp(isPressed()?5:square?4:3));
                brush.setColor(trackColor);c.drawLine(x,y,x+w,y,brush);
                brush.setColor(look==PlayerLook.CLASSIC?foreground:accent);
                if(fraction>0)c.drawLine(x,y,x+fraction*w,y,brush);
                if(look==PlayerLook.CYBER || look==PlayerLook.SURCO){
                    brush.setStrokeWidth(dp(1));
                    for(int i=0;i<=20;i++){
                        float t=x+i*w/20;
                        brush.setColor(i<=20*fraction?accent:trackColor);
                        c.drawLine(t,y-dp(4),t,y-dp(i%5==0?9:6),brush);
                    }
                }
            }
            brush.setColor(accent);
            if(isPressed())c.drawCircle(x+fraction*w,y,dp(5),brush);
            else if(look==PlayerLook.LINDE){
                float t=x+fraction*w;
                path.rewind();path.moveTo(t,y-dp(6));path.lineTo(t+dp(3),y);
                path.lineTo(t,y+dp(6));path.lineTo(t-dp(3),y);path.close();
                c.drawPath(path,brush);
            }
        }
    }
}
