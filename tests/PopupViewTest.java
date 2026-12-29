package local.questmixer;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import java.io.File;
import java.lang.reflect.Proxy;

// 在头显的独立 shell 进程里布局真实控件。没有屏幕窗口、真实应用音轨或全局输入事件。
public final class PopupViewTest {
    static long released;
    static int closed;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void touch(View v,int type,float x,float y,long down){
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),type,x,y,0);
        try{check(v.dispatchTouchEvent(e),"event "+type);}finally{e.recycle();}
    }
    public static void main(String[] args)throws Exception {
        Looper.prepareMainLooper();
        // 独立 app_process 不会继承启动器预加载的字体。
        if(android.graphics.Typeface.DEFAULT==null){
            android.graphics.Typeface.class.getMethod("loadPreinstalledSystemFontMap").invoke(null);
        }
        Class<?> cls=Class.forName("android.app.ActivityThread");
        Object thread=cls.getMethod("systemMain").invoke(null);
        Context sys=(Context)cls.getMethod("getSystemContext").invoke(thread);
        Display display=sys.getSystemService(DisplayManager.class).getDisplay(0);
        Context theme=new ContextThemeWrapper(sys.createDisplayContext(display),android.R.style.Theme_Material_NoActionBar){
            @Override public File getExternalFilesDir(String ignored){return null;}
            @Override public SharedPreferences getSharedPreferences(String name,int mode){
                return (SharedPreferences)Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                    new Class<?>[]{SharedPreferences.class},(p,m,a)->{
                        if("getInt".equals(m.getName()))return a[1];
                        throw new AssertionError("unexpected preference operation");
                    });
            }
        };
        Console c=new Console(theme,true,()->closed++);
        c.render("OK;1,android,16,play;2,android,79,play");
        c.online=false; // 禁止向调音服务发出任何请求
        View root=c.root();
        root.measure(View.MeasureSpec.makeMeasureSpec(330,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(115,View.MeasureSpec.EXACTLY));
        root.layout(0,0,root.getMeasuredWidth(),root.getMeasuredHeight());
        Console.Row row=c.rows.get(1);
        int y=root.getHeight()/4;
        System.out.println("view="+root.getWidth()+"x"+root.getHeight()+" initial="+row.level);
        check(c.hitArea().contains(22,y)&&c.hitArea().contains(143,y),"icon and slider");
        check(!c.hitArea().contains(52,y)&&!c.hitArea().contains(0,0),"gap and border");
        long down=SystemClock.uptimeMillis();
        touch(root,MotionEvent.ACTION_DOWN,138,y,down);
        touch(root,MotionEvent.ACTION_MOVE,199,y,down);
        touch(root,MotionEvent.ACTION_MOVE,241,y,down);
        check(row.dragging&&row.level>16,"drag failed");
        c.main.postDelayed(()->{
            check(closed==0&&row.dragging,"early dismissal during drag");
            touch(root,MotionEvent.ACTION_UP,241,y,down);
            released=SystemClock.uptimeMillis();
            check(!row.dragging&&row.level>16&&c.rows.get(2).level==79,"unexpected change");
            System.out.println("drag result="+row.level+" untouched="+c.rows.get(2).level);
            // 第二次按下后失焦，模拟系统没有送来松手或取消事件。
            touch(root,MotionEvent.ACTION_DOWN,241,y,released);
            c.pause();
            check(!row.dragging&&closed==0,"interrupted pointer");
            released=SystemClock.uptimeMillis();
        },5300);
        c.main.postDelayed(new Runnable(){
            public void run(){
                long after=SystemClock.uptimeMillis()-released;
                if(closed==0&&after<5450){c.main.postDelayed(this,5);return;}
                c.destroy();
                check(closed==1&&after>=4990&&after<5450,"idle timeout "+after);
                System.out.println("PASS idle after interrupted press="+after+"ms");
                System.exit(0);
            }
        },10180);
        Looper.loop();
    }
}
