package es.ivsu.ondia;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.ImageButton;
import android.widget.TextView;

/** Acabado del panel de Ondia al abrir la actividad multimedia. */
final class AmpPanel {
    static final int FACE=0xff3b3b58, EDGE=0xff10101b, RIM=0xff787892, LIGHT=0xffe2e4ed,
            LED=0xff00ff00, GOLD=0xffffd642, BLACK=0xff000000, KEY=0xffb9becb, INK=0xff252639;
    private AmpPanel(){}

    static TextView header(Context c,int unit){
        TextView caption=new TextView(c){
            private final Paint lines=new Paint();
            @Override protected void onDraw(Canvas canvas){
                int y=(getHeight()-9*unit)/2;
                int left=(getWidth()-(int)Math.ceil(getPaint().measureText(getText().toString())))/2-7*unit;
                if(left>0)for(int i=0;i<3;i++){
                    int top=y+i*4*unit;
                    lines.setColor(0xfffce4a0);
                    canvas.drawRect(0,top,left,top+unit,lines);
                    canvas.drawRect(getWidth()-left,top,getWidth(),top+unit,lines);
                    lines.setColor(0xffc48f35);
                    canvas.drawRect(0,top+unit,left,top+unit*2,lines);
                    canvas.drawRect(getWidth()-left,top+unit,getWidth(),top+unit*2,lines);
                }
                super.onDraw(canvas);
            }
        };
        caption.setText("ONDIA");
        caption.setGravity(Gravity.CENTER);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_DIP,12);
        caption.setTextColor(LIGHT);
        caption.setTypeface(Typeface.DEFAULT_BOLD);
        caption.setIncludeFontPadding(false);
        caption.setLetterSpacing(.15f);
        caption.setShadowLayer(unit,unit,unit,EDGE);
        return caption;
    }

    private static void relief(Canvas c,Paint brush,float x,float y,float right,float bottom,
                               int face,int shine,int shadow,int unit){
        brush.setColor(shine);c.drawRect(x,y,right,bottom,brush);
        brush.setColor(shadow);c.drawRect(x+unit,y+unit,right,bottom,brush);
        brush.setColor(face);c.drawRect(x+unit,y+unit,right-unit,bottom-unit,brush);
    }

    static Drawable bevel(int face,int shine,int shadow,int unit){
        return new Drawable(){
            private final Paint brush=new Paint();
            private int opacity=255;
            @Override public void draw(Canvas canvas){
                Rect b=getBounds();
                if(opacity<255)canvas.saveLayerAlpha(b.left,b.top,b.right,b.bottom,opacity);
                relief(canvas,brush,b.left,b.top,b.right,b.bottom,face,shine,shadow,unit);
                if(opacity<255)canvas.restore();
            }
            @Override public int getOpacity(){return opacity==255?PixelFormat.OPAQUE:PixelFormat.TRANSLUCENT;}
            @Override public void setAlpha(int alpha){opacity=alpha;invalidateSelf();}
            @Override public void setColorFilter(ColorFilter filter){brush.setColorFilter(filter);invalidateSelf();}
        };
    }

    static void key(ImageButton button,int pad,int edge){
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected,android.R.attr.state_pressed},bevel(INK,BLACK,EDGE,edge));
        states.addState(new int[]{android.R.attr.state_selected,android.R.attr.state_focused},bevel(EDGE,GOLD,GOLD,edge));
        states.addState(new int[]{android.R.attr.state_pressed},bevel(0xff969cac,EDGE,LIGHT,edge));
        states.addState(new int[]{android.R.attr.state_focused},bevel(KEY,GOLD,GOLD,edge));
        states.addState(new int[]{android.R.attr.state_selected},bevel(EDGE,BLACK,RIM,edge));
        states.addState(new int[0],bevel(KEY,0xfff8fbff,0xff55576e,edge));
        button.setBackground(new InsetDrawable(states,0,pad,0,pad));
        button.setColorFilter(INK);
    }

    static void position(Canvas c,Paint p,float w,float y,float f,int u,boolean pressed,boolean enabled){
        relief(c,p,0,y-7*u,w,y+7*u,EDGE,BLACK,RIM,u);
        if(!enabled)return;
        float width=Math.min(w,26*u),left=Math.round((w-width)*f);
        relief(c,p,left,y-6*u,left+width,y+6*u,pressed?0xffdb991e:GOLD,0xfffff0ac,0xff866220,u);
        p.setColor(0xff654b19);
        if(width>=12*u)for(int i=-1;i<2;i++){
            float x=left+width/2+i*3*u;
            c.drawRect(x,y-3*u,x+u,y+3*u,p);
        }
    }
}
