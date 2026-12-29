package local.questmixer;

import android.content.*;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import java.lang.reflect.Proxy;
import java.io.*;
import java.util.*;

// 在独立进程用测试目录渲染原生控件，完全不连接正在使用的调音服务。
public final class MixerHomeTest {
    static final File dir=new File("/data/local/tmp/local.questmixer.menucheck");
    static final Map<String,Integer> values=new HashMap<>();
    static int closed;
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void draw(View root,int w,int h,String name)throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
        root.jumpDrawablesToCurrentState();
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xff0a0f13);root.draw(canvas);
        try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        bitmap.recycle();
    }
    public static void main(String[] args)throws Exception{
        Looper.prepareMainLooper();
        if(Typeface.DEFAULT==null)Typeface.class.getMethod("loadPreinstalledSystemFontMap").invoke(null);
        Class<?> cls=Class.forName("android.app.ActivityThread");
        Object thread=cls.getMethod("systemMain").invoke(null);
        Context sys=(Context)cls.getMethod("getSystemContext").invoke(thread);
        Display display=sys.getSystemService(DisplayManager.class).getDisplay(0);
        SharedPreferences.Editor edit=(SharedPreferences.Editor)Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),
            new Class<?>[]{SharedPreferences.Editor.class},(obj,m,a)->{
                if("putInt".equals(m.getName())){values.put((String)a[0],(Integer)a[1]);return obj;}
                if("apply".equals(m.getName()))return null;
                throw new AssertionError(m.getName());
            });
        Context shell=sys.createPackageContext("com.android.shell",Context.CONTEXT_RESTRICTED);
        Context theme=new ContextThemeWrapper(shell.createDisplayContext(display),android.R.style.Theme_Material_NoActionBar){
            @Override public File getExternalFilesDir(String ignored){return dir;}
            @Override public SharedPreferences getSharedPreferences(String name,int mode){
                return (SharedPreferences)Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                    new Class<?>[]{SharedPreferences.class},(p,m,a)->{
                        if("getInt".equals(m.getName()))return values.getOrDefault((String)a[0],(Integer)a[1]);
                        if("edit".equals(m.getName()))return edit;
                        throw new AssertionError("unexpected "+m.getName());
                    });
            }
        };
        check(dir.mkdir(),"test dir");
        File keys=new File(dir,"keys.v4");
        String sample="OK;1,com.netease.cloudmusic,10,play;2,VirtualDesktop.Android,100,play";
        Console c=new Console(theme,false,()->closed++);
        c.render(sample);
        MixerHome home=c.home;
        check(home!=null&&home.page==0,"launcher defaults to settings");
        draw(c.root(),605,723,"settings");
        check(home.settings.getHeight()<=home.scroll.getHeight(),"settings footer must fit");
        System.out.println("size="+home.settings.getHeight()+" viewport="+home.scroll.getHeight()+" density="+c.getResources().getDisplayMetrics().density);
        draw(c.root(),445,430,"compact");
        home.keys.performClick();check("system".equals(Bridge.read(keys)),"key off");
        home.keys.performClick();check("mixer".equals(Bridge.read(keys)),"key on");
        check(home.auto.isChecked(),"auto default");
        home.auto.performClick();check(!LocalStart.enabled(c),"auto opt-out");
        values.put("auto",1);
        home.sync();check(home.auto.isChecked(),"auto restored");
        home.appsTab.performClick();check(home.page==1,"volume tab");
        draw(c.root(),605,723,"apps");
        home.settingsTab.performClick();home.mute.performClick();home.times[0].performClick();
        check(values.get("timeout")==3&&values.get("tapMute")==0,"preference buttons");
        Console q=new Console(theme,true,()->closed++);
        q.render(sample);
        check(q.home==null&&!q.tapMute&&!q.rows.get(1).icon.isClickable(),"quick isolation");
        draw(q.root(),330,115,"quick");
        Region two=q.hitArea();
        check(!two.contains(1,1)&&!two.contains(22,28),"empty margin and mute disabled");
        check(two.contains(155,27)&&two.contains(155,88),"both sliders");
        check(!two.contains(155,57),"gap excluded");
        int[] layouts={0};
        q.cards.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){
            public void onChildViewAdded(View parent,View child){layouts[0]++;}
            public void onChildViewRemoved(View parent,View child){layouts[0]++;}
        });
        for(int i=0;i<1000;i++)q.render(sample.replace(",10,play",","+i%100+",play"));
        check(layouts[0]==0,"gain-only replies must not recreate rows");
        q.render("OK;1,com.netease.cloudmusic,10,play");
        draw(q.root(),330,115,"single");
        Region one=q.hitArea();
        check(one.contains(155,57)&&!one.contains(155,20)&&!one.contains(155,94),"centered single row only");
        q.render(sample+";3,tv.danmaku.bilibilihd,37,play");
        draw(q.root(),330,115,"three");
        check(q.root().canScrollVertically(1),"third app reachable");
        q.root().scrollTo(0,200);
        check(q.hitArea().contains(155,90)&&q.hitArea().getBounds().bottom<=115,"clipped while scrolling");
        q.destroy();
        home.mute.performClick();home.times[1].performClick();
        // 在隔离目录延迟回复，模拟服务繁忙。先连续拖动，再在第二次试听未回复时松手。
        Console drag=new Console(theme,false,()->closed++);
        drag.render(sample);
        Console.Row row=drag.rows.get(1);
        row.dragging=true;
        row.change(11,false);row.flush(true);
        for(int i=0;i<100;i++)row.change(12+i%60,false);
        row.flush(true);
        row.change(68,false);
        check(drag.version==1&&row.waiting&&row.pending==null,"one preview in flight");
        File req=new File(dir,"request2"),resp=new File(dir,"response2");
        c.main.postDelayed(new Runnable(){
            int step;
            String previous="";
            final String[] expected={"preview 1 11","preview 1 68","set 1 33"};
            public void run(){
                try{
                    String line=Bridge.read(req);
                    if(!line.equals(previous)){
                        previous=line;
                        int split=line.indexOf(' ');
                        check(step<expected.length&&line.substring(split+1).equals(expected[step]),"unexpected request "+line);
                        if(step==1){
                            check(row.level==68,"stale reply rolled back slider");
                            row.change(28,false);row.flush(true);
                            row.change(33,false);row.dragging=false;row.commit();
                        }
                        int n=new int[]{11,68,33}[step++];
                        Bridge.write(resp,line.substring(0,split+1)+sample.replace(",10,play",","+n+",play"));
                    }
                    if(step<expected.length||drag.checking){c.main.postDelayed(this,100);return;}
                    check(drag.version==3&&row.level==33&&!row.waiting&&!row.previewed,"final value");
                    check(drag.rows.get(2).level==100,"unrelated slider");
                    drag.destroy();
                    System.out.println("PASS delayed replies, latest preview and final value");
                }catch(IOException e){throw new AssertionError(e);}
            }
        },250);
        c.main.postDelayed(()->{
            check(closed==0,"manual settings must stay open");
            check(drag.isDestroyed(),"preview test did not finish");
            c.destroy();System.out.println("PASS tabs, settings, persistence, compact quick UI, hit regions and scroll");
            System.exit(0);
        },5300);
        Looper.loop();
    }
}
