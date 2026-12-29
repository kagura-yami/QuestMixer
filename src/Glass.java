package local.questmixer;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;

// 控件只有图标和音量条。边缘明暗双线保证在透视与暗色场景里都能看清。
final class Glass {
    static final int TEXT=0xfffafbff;
    static int dp(Context c,int v){return Math.round(v*c.getResources().getDisplayMetrics().density);}
    static final class AppIcon extends ImageButton {
        final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float u;
        boolean muted;
        AppIcon(Context c){
            super(c);
            u=getResources().getDisplayMetrics().density;
            setBackground(null);setPadding(0,0,0,0);
            setScaleType(ScaleType.FIT_CENTER);setFocusable(true);
            setOutlineProvider(new ViewOutlineProvider(){
                @Override public void getOutline(View view,Outline out){
                    out.setRoundRect(0,0,view.getWidth(),view.getHeight(),13*u);
                }
            });
            setClipToOutline(true);
        }
        void muted(boolean m){muted=m;invalidate();}
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float r=13*u,w=getWidth(),h=getHeight();
            if(muted||isPressed()){
                edge.setStyle(Paint.Style.FILL);
                edge.setColor(muted?0x8f09121f:0x55071625);c.drawRoundRect(0,0,w,h,r,r,edge);
            }
            edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(u*1.5f);
            edge.setColor(isHovered()||isFocused()?0xe6ffffff:0x3affffff);
            c.drawRoundRect(.7f*u,.7f*u,w-.7f*u,h-.7f*u,r,r,edge);
            if(muted){
                edge.setStrokeCap(Paint.Cap.ROUND);edge.setStrokeWidth(u*3);edge.setColor(Color.WHITE);
                c.drawLine(w*.3f,h*.7f,w*.7f,h*.3f,edge);
            }
        }
    }

    static final class Fader extends SeekBar {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float u;
        Shader track,fill;
        Fader(Context c,String label){
            super(c);u=getResources().getDisplayMetrics().density;
            setMax(1000);setKeyProgressIncrement(10);setContentDescription(label);
            setSplitTrack(false);setPadding(dp(c,18),0,dp(c,18),0);
            setBackground(null);setThumb(null);setProgressDrawable(null);setFocusable(true);
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);
            float m=h*.5f;
            track=new LinearGradient(0,m-14*u,0,m+14*u,0xb658606d,0xb72f3543,Shader.TileMode.CLAMP);
            fill=new LinearGradient(0,m-14*u,0,m+14*u,0xffffffff,0xf1dfebf8,Shader.TileMode.CLAMP);
        }
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override protected synchronized void onDraw(Canvas c){
            float m=getHeight()*.5f,r=14*u,a=getPaddingLeft(),b=getWidth()-getPaddingRight();
            float x=a+(b-a)*getProgress()/1000f,l=a-r,h=b+r;
            p.setStyle(Paint.Style.FILL);p.setColor(0x4005101c);
            c.drawRoundRect(l-u,m-r,h+u,m+r+2*u,r+u,r+u,p);
            p.setColor(Color.WHITE);p.setShader(track);c.drawRoundRect(l,m-r,h,m+r,r,r,p);
            if(getProgress()>0){p.setShader(fill);c.drawRoundRect(l,m-r,x+r,m+r,r,r,p);}
            p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1*u);
            p.setColor(isFocused()||isHovered()?0xe8ffffff:0x74ffffff);
            c.drawRoundRect(l,m-r,h,m+r,r,r,p);
            float thumb=(isPressed()?16.5f:14.5f)*u;
            p.setStyle(Paint.Style.FILL);p.setColor(0x37091725);c.drawCircle(x,m+u,thumb+u,p);
            p.setColor(0xffffffff);c.drawCircle(x,m,thumb,p);
            p.setColor(0x30465770);p.setStyle(Paint.Style.STROKE);c.drawCircle(x,m,thumb-.5f*u,p);
        }
    }
}
