package local.questmixer;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.Log;
import java.io.*;

// 启动时等待当前 Wi-Fi 就绪，随后退出。仅本应用或持有 DUMP 的调试端可启动。
public final class StartMixer extends Service {
    private Thread worker;
    public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        NotificationChannel ch=new NotificationChannel("mixer_init","启动独立音量",NotificationManager.IMPORTANCE_LOW);
        ch.setSound(null,null);ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        Notification.Builder n=new Notification.Builder(this,ch.getId()).setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("正在启动独立音量").setOnlyAlertOnce(true);
        if(Build.VERSION.SDK_INT>=31)n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED);
        if(Build.VERSION.SDK_INT>=34)startForeground(72,n.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        else startForeground(72,n.build());
        if(worker==null){
            worker=new Thread(this::startOnce,"MixerInit");
            worker.start();
        }
        return START_NOT_STICKY;
    }
    private boolean online(File dir){
        try{return dir!=null && new File(dir,"response2").isFile() && Bridge.request(dir,"list").startsWith("OK");}
        catch(IOException e){return false;}
    }
    private void startOnce(){
        try{
            if(!LocalStart.enabled(this)||!WirelessStart.granted(this))return;
            long until=SystemClock.elapsedRealtime()+63000;
            File dir=getExternalFilesDir(null);
            if(online(dir)){Log.i(WirelessStart.TAG,"already online");return;}
            while(dir==null||!WirelessStart.connected(this)){
                if(SystemClock.elapsedRealtime()>=until){Log.w(WirelessStart.TAG,"waiting for Wi-Fi timed out");return;}
                Thread.sleep(1500);dir=getExternalFilesDir(null);
            }
            if(!LocalStart.enabled(this))return;
            String error=LocalStart.launch(this,()->Log.i(WirelessStart.TAG,"starting on headset"));
            boolean ok=error==null && online(dir);
            Log.i(WirelessStart.TAG,ok?"mixer online":error==null?"no bridge response":error);
        }catch(Exception|LinkageError e){Log.w(WirelessStart.TAG,"init error "+e.getClass().getSimpleName());}
        finally{stopSelf();}
    }
    @Override public void onDestroy(){
        if(worker!=null && worker!=Thread.currentThread())worker.interrupt();
        super.onDestroy();
    }
}
