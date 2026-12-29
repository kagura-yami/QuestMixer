package local.questmixer;

import android.media.AudioPlaybackConfiguration;
import android.media.AudioAttributes;
import android.os.IBinder;
import java.util.List;
import java.lang.reflect.Method;
import java.util.ArrayList;

final class Players {
    private final Object audio;
    private final Method list;
    private static final Class<?> PC = AudioPlaybackConfiguration.class;
    private static final Method UID = getter("getClientUid"), ID = getter("getPlayerInterfaceId"),
        PROXY = getter("getPlayerProxy"), STATE = getter("getPlayerState"), TYPE = getter("getPlayerType");
    static Method getter(String name) {
        try { return PC.getMethod(name); } catch(Exception ex) { throw new IllegalStateException(ex); }
    }
    Players() throws Exception {
        Object binder = Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"audio");
        audio = Class.forName("android.media.IAudioService$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
        list = Class.forName("android.media.IAudioService").getMethod("getActivePlaybackConfigurations");
    }
    static final class Track {
        final int uid,id,state;
        final Object proxy;
        // 只有辅助进程的调音线程访问。不保留具体播放器实例。
        private static Method setVolume;
        Track(AudioPlaybackConfiguration c,int uid,int state) throws Exception {
            this.uid=uid;
            id = (int) ID.invoke(c);
            this.state=state;
            int type=(int)TYPE.invoke(c);
            boolean supported=type==1||type==2||type==3||type==11||type==12||type==13;
            proxy=supported?PROXY.invoke(c):null;
        }
        boolean adjustable() { return proxy!=null; }
        void volume(int percent) throws Exception {
            if(!adjustable() || percent<0 || percent>100) throw new IllegalArgumentException();
            if(setVolume==null||!setVolume.getDeclaringClass().isInstance(proxy))
                setVolume=proxy.getClass().getMethod("setVolume",float.class);
            setVolume.invoke(proxy, percent*0.01f);
        }
    }
    List<Track> scan() throws Exception {
        List<Track> result = new ArrayList<>();
        for (Object c : (List<?>) list.invoke(audio)) {
            // 停用的串流播放器可能有数十个，无需逐一获取控制对象。
            int state=(int)STATE.invoke(c);
            if(state!=2 && state!=3)continue;
            AudioPlaybackConfiguration config=(AudioPlaybackConfiguration)c;
            int usage=config.getAudioAttributes().getUsage();
            if(usage!=AudioAttributes.USAGE_MEDIA&&usage!=AudioAttributes.USAGE_GAME)continue;
            int uid=(int)UID.invoke(c);
            if(uid%100000>=10000)result.add(new Track(config,uid,state));
        }
        return result;
    }
}
