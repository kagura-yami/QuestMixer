package local.questmixer;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static local.questmixer.Glass.*;

final class Console extends ContextWrapper {
    private final boolean quick;
    private final Runnable dismiss;
    private final PopupTiming.Idle idle;
    private boolean destroyed,armed;
    final MixerHome home;
    final boolean tapMute;
    private final ScrollView sc;
    private final Runnable hide=()->expire();
    private void expire(){
        if(!quick||!armed||destroyed)return;
        long ms=idle.waitMs(SystemClock.uptimeMillis());
        if(ms==0){armed=false;dismiss.run();}
        else if(ms>0)main.postDelayed(hide,ms);
    }
    void extend(){
        if(!quick)return;
        idle.activity(SystemClock.uptimeMillis());
        if(!armed){armed=true;main.postDelayed(hide,idle.delay);}
    }
    void press(boolean pressed){
        if(!quick)return;
        idle.press(pressed,SystemClock.uptimeMillis());
        main.removeCallbacks(hide);
        if(!pressed&&armed)main.postDelayed(hide,idle.delay);
    }
    void hover(MotionEvent e){
        int type=e.getActionMasked();
        if(type==MotionEvent.ACTION_HOVER_EXIT){idle.leave();return;}
        if(type==MotionEvent.ACTION_HOVER_MOVE||type==MotionEvent.ACTION_HOVER_ENTER)
            idle.hover(e.getX(),e.getY(),d(5),SystemClock.uptimeMillis());
    }
    boolean isDestroyed(){return destroyed;}
    void finishAndRemoveTask(){dismiss.run();}
    android.content.SharedPreferences getPreferences(int mode){
        return getSharedPreferences("Mixer",mode);
    }
    View root(){return home==null?sc:home.root;}

    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final Map<Integer,Row> rows=new LinkedHashMap<>();
    LinearLayout cards;
    TextView tip,retry;
    boolean visible,online,starting,ended,checking;
    String rendered="";
    int version;
    File dir;
    int d(int i){return dp(this,i);}
    void pad(View v,int x,int y){v.setPadding(d(x),d(y),d(x),d(y));}
    LinearLayout box(boolean col){
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(col?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!col)v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    void add(LinearLayout parent,View view,int w,int h,float weight,int top,int left){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w>0?d(w):w,h>0?d(h):h,weight);
        p.leftMargin=d(left);p.topMargin=d(top);parent.addView(view,p);
    }
    TextView text(String str,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setTextSize(size);v.setText(str);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setIncludeFontPadding(true);return v;
    }
    Console(Context context,boolean quick,Runnable dismiss){
        super(context);
        this.quick=quick;this.dismiss=dismiss;
        dir=getExternalFilesDir(null);
        idle=new PopupTiming.Idle(getPreferences(MODE_PRIVATE).getInt("timeout",5)*1000L);
        tapMute=!quick||getPreferences(MODE_PRIVATE).getInt("tapMute",1)==1;
        sc=new ScrollView(this){
            @Override public boolean dispatchTouchEvent(MotionEvent e){
                int type=e.getActionMasked();
                if(type==MotionEvent.ACTION_DOWN)press(true);
                if(type==MotionEvent.ACTION_UP||type==MotionEvent.ACTION_CANCEL)press(false);
                return super.dispatchTouchEvent(e);
            }
            @Override public boolean dispatchHoverEvent(MotionEvent e){
                hover(e);return super.dispatchHoverEvent(e);
            }
            @Override public boolean dispatchGenericMotionEvent(MotionEvent e){
                hover(e);
                if(e.getActionMasked()==MotionEvent.ACTION_SCROLL)extend();
                return super.dispatchGenericMotionEvent(e);
            }
        };
        sc.setFillViewport(true);sc.setClipToPadding(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.setVerticalScrollBarEnabled(false);
        sc.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout root=box(true);pad(root,quick?4:12,quick?1:10);root.setGravity(quick?Gravity.CENTER_VERTICAL:Gravity.TOP);sc.addView(root);
        cards=box(true);root.addView(cards);
        tip=text("正在连接…",16,TEXT,false);tip.setShadowLayer(6,0,1,0xff0b1422);
        tip.setGravity(Gravity.CENTER);pad(tip,6,6);
        add(root,tip,-1,-2,0,0,0);
        retry=text("重新连接",17,TEXT,true);retry.setGravity(Gravity.CENTER);
        retry.setOnClickListener(v->start());retry.setFocusable(true);
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(d(26));bg.setColor(0xba343e50);bg.setStroke(d(1),0x66ffffff);
        retry.setBackground(bg);retry.setVisibility(View.GONE);
        add(root,retry,-1,52,0,14,0);
        home=quick?null:new MixerHome(this,sc);
        if(quick && Build.VERSION.SDK_INT>=33){
            sc.getViewTreeObserver().addOnGlobalLayoutListener(this::updateHitArea);
            sc.setOnScrollChangeListener((v,x,y,oldX,oldY)->updateHitArea());
        }
    }
    // 只接受可见的滑块和可用图标。滚动时按视口裁剪，不让透明留白截走指针。
    Region hitArea(){
        Region zone=new Region();
        Rect box=new Rect();
        boolean scrollable=sc.canScrollVertically(1)||sc.canScrollVertically(-1);
        for(Row row:rows.values()){
            if(row.icon.isClickable())include(zone,box,row.icon);
            if(row.bar.isEnabled()||scrollable)include(zone,box,row.bar);
        }
        return zone;
    }
    private void include(Region zone,Rect rect,View view){
        if(view.getWidth()<=0||view.getHeight()<=0)return;
        rect.set(0,0,view.getWidth(),view.getHeight());
        sc.offsetDescendantRectToMyCoords(view,rect);
        rect.offset(-sc.getScrollX(),-sc.getScrollY());
        if(rect.intersect(0,0,sc.getWidth(),sc.getHeight()))zone.union(rect);
    }
    private void resizeHitArea(){
        if(quick&&Build.VERSION.SDK_INT>=33&&sc.isAttachedToWindow())sc.post(this::updateHitArea);
    }
    private void updateHitArea(){
        if(!quick||destroyed||!sc.isAttachedToWindow()||Build.VERSION.SDK_INT<33)return;
        AttachedSurfaceControl surface=sc.getRootSurfaceControl();
        if(surface==null)return;
        Region zone=hitArea();
        int[] origin=new int[2];sc.getLocationInWindow(origin);
        zone.translate(origin[0],origin[1]);
        surface.setTouchableRegion(zone);
    }
    final class Row {
        final int uid;
        final String pkg,name;
        final LinearLayout card=box(false);
        final Fader bar;
        final AppIcon icon;
        final TextView number;
        boolean dragging,previewed,waiting;
        int level=-1,previous=-1;
        Runnable pending;
        Row(int id,String app){
            uid=id;pkg=app;
            PackageManager pm=getPackageManager();
            String title=pkg;Drawable image;
            try {
                android.content.pm.ApplicationInfo info=pm.getApplicationInfo(pkg,0);
                title=pm.getApplicationLabel(info).toString();image=pm.getApplicationIcon(info);
            }catch(Exception ignored){image=pm.getDefaultActivityIcon();}
            name=Bridge.MUSIC.equals(pkg)?"网易云音乐":"VirtualDesktop.Android".equals(pkg)?"Virtual Desktop":title;
            pad(card,0,2);
            icon=new AppIcon(Console.this);icon.setImageDrawable(image);
            if(tapMute)icon.setOnClickListener(v->change(level==0?(previous<1?7:previous):0,true));
            else {icon.setFocusable(false);icon.setClickable(false);}
            add(card,icon,quick?36:48,quick?36:48,0,0,0);
            bar=new Fader(Console.this,name+"音量");
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar s){dragging=true;press(true);}
                public void onStopTrackingTouch(SeekBar s){dragging=false;press(false);commit();}
                public void onProgressChanged(SeekBar s,int p,boolean user){
                    bar.invalidate();
                    // 低音量区展开到更大的手柄拖动范围。
                    if(user)change(Math.round(p*p/10000f),false);
                }
            });
            if(quick){number=null;add(card,bar,0,40,1,0,4);}
            else{
                LinearLayout column=box(true),line=box(false);
                TextView label=text(name,16,TEXT,true);label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                number=text("",15,MixerHome.MINT,true);
                add(line,label,0,-2,1,0,0);add(line,number,-2,-2,0,0,8);
                pad(line,5,0);
                add(column,line,-1,-2,0,0,0);add(column,bar,-1,48,0,0,0);
                add(card,column,0,-2,1,0,12);pad(card,4,9);
            }
            previous=getPreferences(MODE_PRIVATE).getInt("prior."+pkg,-1);
        }
        void show(int n,boolean move){
            if(move)bar.setProgress((int)Math.round(Math.sqrt(n)*100));
            if(n==level)return;
            if(level<0||(level==0)!=(n==0)){
                icon.muted(n==0);
                icon.setContentDescription(tapMute?name+(n==0?" 恢复声音":" 静音"):name);
            }
            level=n;
            String percent=n+"%";
            bar.setStateDescription(percent);
            if(number!=null)number.setText(percent);
        }
        void change(int value,boolean move){
            idle.activity(SystemClock.uptimeMillis());
            int n=Math.max(0,Math.min(value,100));
            if(n==level)return;
            if(n==0&&level>0){
                previous=level;
                getPreferences(MODE_PRIVATE).edit().putInt("prior."+pkg,level).apply();
            }
            show(n,move);
            if(pending==null&&!waiting){
                pending=()->flush(dragging);main.postDelayed(pending,75);
            }
        }
        void commit(){flush(false);}
        void detach(){
            if(pending!=null)main.removeCallbacks(pending);
            pending=null;
            waiting=previewed=false;
            cards.removeView(card);
        }
        void flush(boolean preview){
            if(pending==null&&!previewed&&!waiting)return;
            if(pending!=null)main.removeCallbacks(pending);
            pending=null;
            // 试听最多有一条在途。期间只更新滑块，收到回复后直接送最新值。
            // 松手、失焦和关闭时的最终值始终排队提交。
            waiting=preview&&checking;
            if(waiting)return;
            previewed=preview;
            send((preview?"preview ":"set ")+uid+" "+level);
        }
        void apply(String[] f){
            if(dragging||pending!=null||waiting)return;
            boolean supported=!"native".equals(f[3])&&!"error".equals(f[3]);
            if(bar.isEnabled()!=supported)resizeHitArea();
            bar.setEnabled(supported);icon.setClickable(supported&&tapMute);
            card.setAlpha(!supported?.34f:"paused".equals(f[3])?.65f:1f);
            show(Integer.parseInt(f[2]),true);
        }
    }
    void render(String state){render(state,false);}
    void render(String state,boolean confirm){
        if(!online)extend();
        online=true;
        if(!confirm&&state.equals(rendered))return;
        retry.setVisibility(View.GONE);
        boolean resize=rendered.isEmpty();
        rendered=state;
        String[] parts=state.split(";");Set<Integer> now=new HashSet<>();
        for(int i=1;i<parts.length;i++){
            String[] f=parts[i].split(",");if(f.length!=4)continue;
            int id=Integer.parseInt(f[0]);now.add(id);
            Row r=rows.get(id);
            if(r==null || !r.pkg.equals(f[1])){
                resize=true;
                if(r!=null)r.detach();
                r=new Row(id,f[1]);rows.put(id,r);add(cards,r.card,-1,-2,0,0,0);
                if(Bridge.MUSIC.equals(r.pkg)){cards.removeView(r.card);cards.addView(r.card,0);}
            }
            r.apply(f);
        }
        for(int id:new ArrayList<>(rows.keySet()))if(!now.contains(id)){
            resize=true;
            rows.remove(id).detach();
        }
        if(resize){
            if(rows.isEmpty()){tip.setText("等待播放");tip.setVisibility(View.VISIBLE);}
            else tip.setVisibility(View.GONE);
            if(home!=null)home.status();
        }
    }
    void disconnected(String message){
        if(quick){dismiss.run();return;}
        online=false;rendered="";cards.removeAllViews();rows.clear();
        tip.setVisibility(View.VISIBLE);
        tip.setText(message);retry.setVisibility(View.VISIBLE);
        retry.setText(ended?"重新启动":"重新连接");
        if(home!=null)home.status();
    }
    void start(){
        if(starting||dir==null){if(dir==null) disconnected("请解锁头显后重新打开应用。");return;}
        ended=false;starting=true;online=false;++version;
        retry.setVisibility(View.GONE);tip.setVisibility(View.VISIBLE);
        tip.setText("连接中…");
        if(home!=null)home.status();
        io.execute(()->{
            String data=null,err=null;
            try{
                File state=new File(dir,"response2");
                if(quick&&state.exists()){
                    String response=Bridge.read(state);
                    if(response.contains(" OK"))data=response.substring(response.indexOf(' ')+1);
                }
                if(data==null&&state.exists())try{data=Bridge.request(dir,"refresh");}catch(IOException ignored){}
                if(!quick&&(data==null || !data.startsWith("OK"))){
                    err=LocalStart.launch(getApplicationContext(),()->main.post(()->{
                        if(starting)tip.setText("正在连接头显本机。若系统询问，请确认调试授权和当前 Wi-Fi。");
                    }));
                    if(err==null){
                        for(int j=0;j<32&&!state.exists();j++)SystemClock.sleep(90);
                        data=Bridge.request(dir,"refresh");
                    }
                }
            }catch(Exception e){err="未能启动音量控制，请重新连接或用 USB 启动。";}
            final String result=data,msg=err;
            main.post(()->{
                if(isDestroyed())return;
                starting=false;checking=false;
                if(result!=null&&result.startsWith("OK"))render(result);
                else disconnected(msg==null?LocalStart.OFF:msg);
            });
        });
    }
    void send(String cmd){
        if(!online||ended||io.isShutdown())return;
        int tag=++version;checking=true;
        io.execute(()->{
            String state;
            try{state=Bridge.request(dir,cmd);}catch(Exception e){state=null;}
            final String result=state;
            main.post(()->{
                if(isDestroyed()||tag!=version)return;
                checking=false;
                if(result==null){disconnected("音量服务已断开，请重新连接。");return;}
                if(result.startsWith("ERR")){
                    rendered="";
                    for(Row row:rows.values())if(row.waiting){row.waiting=false;row.previewed=true;}
                    Toast.makeText(this,"音轨已变化，请重试",Toast.LENGTH_SHORT).show();return;
                }
                if(result.equals("STOP")){ended=true;disconnected("已恢复原音量。下次启动会使用记住的设置。");return;}
                // 最终确认必须覆盖拖动中的预览，即使两次返回的音量相同。
                render(result,cmd.startsWith("set "));
                for(Row row:rows.values())if(row.waiting){row.flush(row.dragging);break;}
            });
        });
    }
    final Runnable poll=new Runnable(){
        public void run(){if(visible){
            if(online&&!checking&&!starting&&!ended)send("peek");
            main.postDelayed(this,1150);
        }}
    };
    void resume(){
        visible=true;
        if(home!=null)home.sync();
        if(!online&&!starting&&!ended)start();
        else if(online&&!checking)send("refresh");
        main.removeCallbacks(poll);poll.run();
    }
    void pause(){
        visible=false;main.removeCallbacks(poll);
        // 切到别的窗口时可能收不到抬起事件，恢复超时，避免留下常驻小窗。
        if(quick&&armed&&idle.waitMs(SystemClock.uptimeMillis())<0)press(false);
        for(Row row:rows.values()){row.dragging=false;row.commit();}
    }
    void destroy(){
        pause();destroyed=true;main.removeCallbacksAndMessages(null);io.shutdown();
    }
}
