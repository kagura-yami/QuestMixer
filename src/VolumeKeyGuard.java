package local.questmixer;

import android.os.IBinder;
import android.media.AudioManager;
import android.system.Os;
import java.io.*;
import java.lang.reflect.Method;

// 仅面向本机两个独立音量按键。任一节点不可用时立即释放另一个，交还系统处理。
final class VolumeKeyGuard {
    private static final int EVIOCGRAB=0x40044590;
    private final Object audio;
    private final Method adjust;
    VolumeKeyGuard()throws Exception{
        Object binder=Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"audio");
        audio=Class.forName("android.media.IAudioService$Stub").getMethod("asInterface",IBinder.class).invoke(null,binder);
        adjust=Class.forName("android.media.IAudioService").getMethod("adjustStreamVolume",
                int.class,int.class,int.class,String.class);
        if(audio==null)throw new IOException("媒体音量服务不可用");
    }
    void step(int direction)throws Exception{
        if(direction!=AudioManager.ADJUST_LOWER&&direction!=AudioManager.ADJUST_RAISE)
            throw new IllegalArgumentException("仅允许单格调节");
        adjust.invoke(audio,AudioManager.STREAM_MUSIC,direction,AudioManager.FLAG_SHOW_UI,"com.android.shell");
    }
    static FileInputStream[] acquire()throws Exception{
        if(!android.os.Process.is64Bit())throw new IOException("不支持的系统架构");
        String[] nodes=VolumeShortcut.findButtons();
        Method claim=Os.class.getMethod("ioctlInt",FileDescriptor.class,int.class);
        FileInputStream[] pair=new FileInputStream[2];
        try{
            for(int i=0;i<2;i++)pair[i]=new FileInputStream(nodes[i]);
            for(FileInputStream s:pair)claim.invoke(null,s.getFD(),EVIOCGRAB);
            return pair;
        }catch(Exception e){release(pair);throw e;}
    }
    static void release(FileInputStream[] pair){
        for(FileInputStream s:pair)if(s!=null)try{s.close();}catch(IOException ignored){}
    }
}
