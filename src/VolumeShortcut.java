package local.questmixer;

import android.os.SystemClock;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import java.io.*;
import java.nio.*;
import java.util.regex.*;

// 只接受两个独立的机身音量按键，拒绝键盘、手柄、电源和混合输入设备。
final class VolumeShortcut {
    private final int user;
    private final File dir;
    private volatile boolean alive=true;
    private Thread input;
    private volatile ParcelFileDescriptor cancel;
    VolumeShortcut(int user,File dir){this.user=user;this.dir=dir;}
    interface Adjust { void step(int direction)throws Exception; }

    static String[] findButtons() throws Exception {
        String[] result=new String[2];
        Process p=new ProcessBuilder("/system/bin/getevent","-pl").start();
        String text;
        try(InputStream in=p.getInputStream()){text=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}
        if(p.waitFor()!=0)throw new IOException("音量键不可用");
        Pattern header=Pattern.compile("^add device \\d+: (/dev/input/event\\d+)\\s+name:\\s*\"(gpio-keys|pmic_resin)\"");
        for(String d:text.split("(?m)(?=^add device )")){
            Matcher m=header.matcher(d);
            if(!m.find())continue;
            int i="gpio-keys".equals(m.group(2))?0:1;
            String key=i==0?"KEY_VOLUMEUP":"KEY_VOLUMEDOWN";
            if(!Pattern.compile("(?s)events:\\s*KEY\\s*\\(0001\\):\\s*"+key+"\\s*input props:").matcher(d).find())continue;
            result[i]=m.group(1);
        }
        if(result[0]==null||result[1]==null)throw new IOException("缺少独立音量键");
        return result;
    }
    void start(){
        FileInputStream[] pair=null;
        try{
            VolumeKeyGuard volume=new VolumeKeyGuard();
            pair=VolumeKeyGuard.acquire();
            FileInputStream[] keys=pair;
            input=new Thread(()->{
                try{listen(keys,volume::step);}
                catch(Exception e){alive=false;}
                finally{
                    VolumeKeyGuard.release(keys);
                    guardStatus("system");status("system");
                }
            },"QM-volume");
            input.setDaemon(true);
            guardStatus("exclusive");status("ready");
            input.start();
        }catch(Exception failed){
            if(pair!=null)VolumeKeyGuard.release(pair);
            alive=false;guardStatus("system");status("not-available");
        }
    }
    // 同一个线程按序处理两个节点。先读待处理事件，再执行到期的单键连发。
    void listen(FileInputStream[] keys,Adjust adjust)throws Exception{
        // 第三个描述符只负责唤醒退出。无按键、无计时任务时可以一直休眠。
        ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
        try(ParcelFileDescriptor read=pipe[0];ParcelFileDescriptor write=pipe[1]){
            cancel=write;
            if(alive)pollKeys(keys,adjust,read.getFileDescriptor());
        }finally{cancel=null;}
    }
    private void pollKeys(FileInputStream[] keys,Adjust adjust,FileDescriptor stop)throws Exception{
        PopupTiming.Buttons buttons=new PopupTiming.Buttons();
        StructPollfd[] fds={new StructPollfd(),new StructPollfd(),new StructPollfd()};
        fds[2].fd=stop;fds[2].events=(short)OsConstants.POLLIN;
        for(int i=0;i<2;i++){
            fds[i].fd=keys[i].getFD();
            fds[i].events=(short)OsConstants.POLLIN;
        }
        byte[] data=new byte[24];
        ByteBuffer packet=ByteBuffer.wrap(data).order(ByteOrder.nativeOrder());
        while(alive){
            long delay=buttons.waitMs(SystemClock.uptimeMillis());
            int n=Os.poll(fds,delay<0?-1:(int)Math.min(Integer.MAX_VALUE,delay));
            if(!alive||fds[2].revents!=0)break;
            if(n>0){
                for(int i=0;i<2;i++){
                    int ready=fds[i].revents;
                    if(ready==0)continue;
                    if((ready&OsConstants.POLLIN)==0||keys[i].read(data)!=data.length)
                        throw new IOException("音量键设备断开");
                    int type=packet.getShort(16),code=packet.getShort(18),value=packet.getInt(20);
                    if(type==0&&code==3)throw new IOException("按键状态丢失");
                    if(type!=1||code!=(i==0?115:114)||(value!=0&&value!=1))continue;
                    int step=buttons.key(1<<i,value==1,SystemClock.uptimeMillis());
                    if(alive&&step!=0)adjust.step(step);
                }
                continue;
            }
            long now=SystemClock.uptimeMillis();
            int step=buttons.repeat(now);
            if(alive&&step!=0)adjust.step(step);
            if(alive&&buttons.chord.fire(now)){
                Thread popup=new Thread(()->{
                    try{if(alive)open();}catch(Exception e){if(alive)status("launch-error");}
                },"QM-popup");
                popup.setDaemon(true);popup.start();
            }
        }
    }
    void guardStatus(String value){
        try{Bridge.write(new File(dir,"guard.v3"),value);}catch(IOException ignored){}
    }
    void status(String msg){try{Bridge.write(new File(dir,"shortcut.v3"),msg);}catch(IOException ignored){}}
    void open()throws Exception{
        ProcessBuilder launch=new ProcessBuilder("/system/bin/am","start",
                "--user",Integer.toString(user),"-n","local.questmixer/.QuickMixer");
        Process p=launch.redirectErrorStream(true).start();
        String result;
        try(InputStream in=p.getInputStream()){result=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}
        boolean ok=p.waitFor()==0&&!result.contains("Error")&&!result.contains("Exception");
        if(alive)status(ok?"triggered":"launch-error");
    }
    void close(){
        alive=false;
        ParcelFileDescriptor writer=cancel;
        if(writer!=null)try{writer.close();}catch(IOException ignored){}
        if(input!=null&&input!=Thread.currentThread())try{input.join(1000);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
