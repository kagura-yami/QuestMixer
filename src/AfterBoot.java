package local.questmixer;

import android.content.*;
import android.util.Log;

// 只响应系统已解锁的开机广播。不会拉起设置页或占用 VD 焦点。
public final class AfterBoot extends BroadcastReceiver {
    @Override public void onReceive(Context ctx,Intent intent){
        if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || !LocalStart.enabled(ctx)
           || !WirelessStart.granted(ctx))return;
        try{ctx.startForegroundService(new Intent(ctx,StartMixer.class));}
        catch(RuntimeException e){Log.w(WirelessStart.TAG,"system blocked startup "+e.getClass().getSimpleName());}
    }
}
