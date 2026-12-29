package local.questmixer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.WindowManager;

// 管理页和快捷窗分属独立的 Android 任务。
public class Mixer extends Activity {
    Console controls;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        controls=new Console(this,this instanceof QuickMixer,this::close);
        setContentView(controls.root());
    }
    private void close(){
        if(isFinishing()||isDestroyed())return;
        // Horizon OS 在内容不可见时仍可保留能抢焦点的系统边框，必须结束整个独立任务。
        finishAndRemoveTask();
        overridePendingTransition(0,0);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(controls!=null){
            if(controls.home!=null)controls.home.showPage(0);
            else if(controls.online)controls.extend();
        }
    }
    @Override public void onBackPressed(){
        if(controls!=null&&controls.home!=null&&controls.home.page!=0)controls.home.showPage(0);
        else close();
    }
    @Override protected void onResume(){super.onResume();controls.resume();}
    @Override protected void onPause(){if(controls!=null)controls.pause();super.onPause();}
    @Override protected void onDestroy(){
        if(controls!=null)controls.destroy();
        super.onDestroy();
    }
}
