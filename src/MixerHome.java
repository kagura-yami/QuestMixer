package local.questmixer;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.*;

// 应用库入口的管理页。快捷调音只包含图标和滑块。
final class MixerHome {
    static final int MINT=0xff93efdb,WHITE=0xfff6f8ff,SOFT=0xffb8c6d4,
        BLOCK=0x15ffffff,LINE=0x1dffffff,ACTIVE=0xff385a5e;
    final Console c;
    final SharedPreferences prefs;
    final LinearLayout root,settings,apps;
    final ScrollView scroll;
    final FrameLayout pages;
    final TextView status,settingsTab,appsTab;
    final Toggle keys,auto,mute;
    final TextView[] times=new TextView[3];
    final int[] seconds={3,5,8};
    int page;
    // 图形开关保留 56 × 48 的点选区，在不同系统主题下使用相同的轨道和焦点轮廓。
    static final class Toggle extends View implements Checkable {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float unit;
        private boolean checked;
        Toggle(Context context,String label,Runnable change){
            super(context);unit=getResources().getDisplayMetrics().density;
            setContentDescription(label);setFocusable(true);
            setOnClickListener(v->change.run());
        }
        public boolean isChecked(){return checked;}
        public void toggle(){performClick();}
        public void setChecked(boolean on){checked=on;setStateDescription(on?"开启":"关闭");invalidate();}
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Switch");info.setCheckable(true);info.setChecked(checked);
        }
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override protected void onDraw(Canvas canvas){
            float x=getWidth()/2f,y=getHeight()/2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(checked?0xff38bd9e:0xff677381);
            canvas.drawRoundRect(x-unit*25,y-unit*15,x+unit*25,y+unit*15,unit*15,unit*15,paint);
            paint.setColor(WHITE);canvas.drawCircle(x+(checked?10:-10)*unit,y,(isPressed()?11:12)*unit,paint);
            if(isHovered()||isFocused()){
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*unit);
                canvas.drawRoundRect(x-unit*27,y-unit*17,x+unit*27,y+unit*17,unit*17,unit*17,paint);
            }
        }
    }
    MixerHome(Console c,ScrollView list){
        this.c=c;prefs=c.getPreferences(Context.MODE_PRIVATE);
        root=c.box(true);c.pad(root,20,16);
        GradientDrawable backdrop=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xf223343e,0xf019202e,0xf0151924});
        backdrop.setCornerRadius(c.d(24));backdrop.setStroke(c.d(1),0x38ffffff);
        root.setBackground(backdrop);
        LinearLayout header=c.box(false),titles=c.box(true);
        View mark=new View(c){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            final int[] bars={8,19,29,15,7};
            @Override protected void onDraw(Canvas canvas){
                p.setColor(MINT);p.setStrokeWidth(c.d(3));p.setStrokeCap(Paint.Cap.ROUND);
                for(int i=0;i<bars.length;i++){
                    float x=getWidth()/2f+(i-2)*c.d(6),m=getHeight()/2f,h=c.d(bars[i])/2f;
                    canvas.drawLine(x,m-h,x,m+h,p);
                }
            }
        };
        mark.setBackground(shape(0x2093efdb,14));
        c.add(header,mark,46,46,0,0,0);
        TextView title=c.text("独立音量",22,WHITE,true);
        title.setAccessibilityHeading(true);
        status=c.text("连接中…",13,SOFT,false);
        status.setSingleLine(true);status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.add(titles,title,-1,-2,0,0,0);c.add(titles,status,-1,-2,0,0,0);
        c.add(header,titles,0,-2,1,0,12);
        c.add(header,action("收起",MINT,c::finishAndRemoveTask),76,48,0,0,8);
        c.add(root,header,-1,-2,0,0,0);
        LinearLayout tabs=c.box(false);tabs.setBackground(shape(0x4403050c,17));c.pad(tabs,4,4);
        settingsTab=action("设置",WHITE,()->showPage(0));
        appsTab=action("应用音量",WHITE,()->showPage(1));
        c.add(tabs,settingsTab,0,48,1,0,0);c.add(tabs,appsTab,0,48,1,0,8);
        c.add(root,tabs,-1,-2,0,14,0);
        pages=new FrameLayout(c);
        c.add(root,pages,-1,0,1,14,0);
        scroll=new ScrollView(c);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        settings=c.box(true);scroll.addView(settings);pages.addView(scroll);
        LinearLayout group=group(settings,0);
        keys=toggle(group,"双键呼出","同时按住音量＋和－ 0.5 秒",()->{
            if(save("keys.v4",keysEnabled()?"system":"mixer"))sync();
        });
        line(group);
        auto=toggle(group,"开机自启","解锁并连上 Wi-Fi 后启动",()->{
            boolean enabled=LocalStart.enabled(c);
            if(!enabled&&!WirelessStart.granted(c)){notice("请先授予写入安全设置权限");return;}
            prefs.edit().putInt("auto",enabled?0:1).apply();sync();
        });
        line(group);
        mute=toggle(group,"点按图标静音","仅影响快捷调音",()->{
            prefs.edit().putInt("tapMute",prefs.getInt("tapMute",1)==1?0:1).apply();sync();
        });
        LinearLayout quick=group(settings,12);
        LinearLayout row=c.box(false);c.pad(row,12,6);
        c.add(row,c.text("自动收起",17,WHITE,true),0,-2,1,0,0);
        for(int i=0;i<seconds.length;i++){
            final int sec=seconds[i];
            times[i]=action(sec+" 秒",WHITE,()->{prefs.edit().putInt("timeout",sec).apply();sync();});
            c.add(row,times[i],54,48,0,0,8);
        }
        c.add(quick,row,-1,-2,0,0,0);
        LinearLayout actions=c.box(false);
        c.add(actions,action("使用说明",SOFT,this::help),0,48,1,0,0);
        c.add(actions,action("更多选项",SOFT,this::more),0,48,1,0,10);
        c.add(settings,actions,-1,-2,0,12,0);

        apps=c.box(true);pages.addView(apps);list.setBackground(shape(BLOCK,18));
        c.add(apps,list,-1,0,1,0,0);
        TextView refresh=action("刷新应用列表",MINT,()->{if(c.online)c.send("refresh");else c.start();});
        c.add(apps,refresh,-1,48,0,8,0);

        sync();showPage(0);
    }
    GradientDrawable shape(int color,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(c.d(r));return g;
    }
    StateListDrawable background(int color,int r){
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},shape(0xff4a7174,r));
        GradientDrawable focus=shape(0xff364958,r);focus.setStroke(c.d(2),MINT);
        bg.addState(new int[]{android.R.attr.state_focused},focus);
        bg.addState(new int[]{android.R.attr.state_hovered},shape(0xff415866,r));
        bg.addState(new int[0],shape(color,r));return bg;
    }
    TextView action(String label,int color,Runnable click){
        Button b=new Button(c);b.setText(label);b.setContentDescription(label);b.setTextSize(16);
        b.setAllCaps(false);b.setTextColor(color);b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setMinWidth(0);b.setMinHeight(0);b.setMinimumWidth(0);b.setMinimumHeight(0);
        b.setStateListAnimator(null);b.setElevation(0);c.pad(b,2,0);
        b.setBackground(background(BLOCK,13));b.setOnClickListener(v->click.run());return b;
    }
    void select(TextView v,boolean active){
        v.setSelected(active);v.setTextColor(active?MINT:SOFT);v.setBackground(background(active?ACTIVE:0x00ffffff,13));
    }
    LinearLayout group(LinearLayout root,int top){
        LinearLayout group=c.box(true);group.setBackground(shape(BLOCK,18));c.pad(group,4,3);
        c.add(root,group,-1,-2,0,top,0);return group;
    }
    void line(LinearLayout group){
        View divider=new View(c);divider.setBackgroundColor(LINE);
        c.add(group,divider,-1,1,0,0,12);
    }
    Toggle toggle(LinearLayout group,String name,String detail,Runnable change){
        LinearLayout item=c.box(false),labels=c.box(true);
        c.pad(item,12,8);item.setMinimumHeight(c.d(62));
        c.add(labels,c.text(name,17,WHITE,true),-1,-2,0,0,0);
        c.add(labels,c.text(detail,13,SOFT,false),-1,-2,0,1,0);
        c.add(item,labels,0,-2,1,0,0);
        Toggle sw=new Toggle(c,name,change);
        c.add(item,sw,56,48,0,0,12);item.setBackground(background(0,14));
        item.setOnClickListener(v->{if(sw.isEnabled())sw.performClick();});item.setFocusable(false);
        c.add(group,item,-1,-2,0,0,0);return sw;
    }
    void showPage(int next){
        page=next;
        for(int i=0;i<pages.getChildCount();i++)pages.getChildAt(i).setVisibility(next==i?View.VISIBLE:View.GONE);
        select(settingsTab,next!=1);select(appsTab,next==1);
        if(next==0)scroll.scrollTo(0,0);
        if(next==1&&c.visible&&c.online)c.send("refresh");
    }
    void status(){
        String label=c.starting?"正在连接…":c.ended?"已停止":c.online?"已连接 · "+c.rows.size()+" 个应用":"未连接";
        status.setText(label);status.setTextColor(c.online?MINT:SOFT);
        if(!c.online&&!c.starting)showPage(1);
    }
    String read(String name){
        if(c.dir==null)return "";
        try{return Bridge.read(new File(c.dir,name)).trim();}catch(IOException ignored){return "";}
    }
    boolean save(String name,String value){
        if(c.dir!=null)try{Bridge.write(new File(c.dir,name),value);return true;}catch(IOException ignored){}
        notice("保存失败，请重新打开应用");sync();return false;
    }
    boolean keysEnabled(){return !"system".equals(read("keys.v4"));}
    void sync(){
        keys.setChecked(keysEnabled());
        auto.setChecked(LocalStart.enabled(c));
        mute.setChecked(prefs.getInt("tapMute",1)==1);
        for(int i=0;i<seconds.length;i++)select(times[i],prefs.getInt("timeout",5)==seconds[i]);
    }
    void notice(String msg){Toast.makeText(c,msg,Toast.LENGTH_SHORT).show();}
    void help(){
        new AlertDialog.Builder(c).setTitle("快捷调音").setMessage(
            "同时按住音量＋和－半秒，拖动图标旁的滑块。超过两行时上下滚动。单键轻点调一格，按住可连调。\n\n小窗可拖动，空闲后连同边框一起关闭。下次打开的位置由 Quest 安排。收起窗口后仍会保持各应用音量。\n\n启动时可能需要确认 Wi-Fi 调试，连接后会关闭由本工具开启的无线调试。")
            .setPositiveButton("知道了",null).show();
    }
    void more(){
        new AlertDialog.Builder(c).setTitle("更多选项").setItems(
            new String[]{"刷新应用列表","恢复全部音量并停止…"},(dialog,i)->{
                if(!c.online||i==0){showPage(1);return;}
                new AlertDialog.Builder(c).setTitle("恢复原音量并停止？")
                    .setMessage("请先调低头显总音量。停止后音量键会交还系统，下次启动时仍会使用记住的设置。")
                    .setNegativeButton("取消",null).setPositiveButton("恢复并停止",(d,j)->c.send("stop")).show();
            }).setNegativeButton("取消",null).show();
    }
}
