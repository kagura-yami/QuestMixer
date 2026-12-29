package local.questmixer;

import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

// 用两条匿名管道代替真实按钮。单键动作只记在测试进程的内存里，绝不写入总音量。
public final class PopupShortcutTest {
    static void write(OutputStream out,int key,int value)throws IOException {
        ByteBuffer packet=ByteBuffer.allocate(24).order(ByteOrder.nativeOrder());
        packet.position(16);
        packet.putShort((short)1).putShort((short)key).putInt(value);
        out.write(packet.array());
    }
    public static void main(String[] args)throws Exception{
        File temp=new File("/data/local/tmp/local.questmixer.pipecheck");
        if(!temp.mkdir())throw new IOException("private test directory unavailable");
        File result=new File(temp,"shortcut.v3");
        VolumeShortcut shortcut=new VolumeShortcut(0,temp);
        FileInputStream[] lines=new FileInputStream[2];
        OutputStream[] writers=new OutputStream[2];
        try{
            for(int i=0;i<2;i++){
                ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
                lines[i]=new ParcelFileDescriptor.AutoCloseInputStream(pipe[0]);
                writers[i]=new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]);
            }
            List<Integer> steps=Collections.synchronizedList(new ArrayList<>());
            AtomicReference<Exception> failure=new AtomicReference<>();
            Thread t=new Thread(()->{
                try{shortcut.listen(lines,steps::add);}catch(Exception e){failure.set(e);}
            });
            t.setDaemon(true);t.start();
            write(writers[0],115,1);
            SystemClock.sleep(18);
            write(writers[0],115,0);
            SystemClock.sleep(60);
            write(writers[1],114,1);
            SystemClock.sleep(22);
            write(writers[1],114,0);
            SystemClock.sleep(90);
            if(!steps.equals(Arrays.asList(1,-1)))throw new AssertionError("single keys "+steps+" "+failure.get());
            System.out.println("PASS single taps="+steps);
            steps.clear();
            write(writers[1],114,1);
            SystemClock.sleep(610);
            write(writers[1],114,0);
            SystemClock.sleep(80);
            if(!steps.equals(Arrays.asList(-1,-1)))throw new AssertionError("repeat "+steps);
            System.out.println("PASS single hold="+steps);
            steps.clear();
            write(writers[1],114,1);
            SystemClock.sleep(48);
            long start=SystemClock.uptimeMillis();
            write(writers[0],115,1);
            do{
                if(result.isFile())break;
                SystemClock.sleep(10);
            }while(SystemClock.uptimeMillis()-start<2700);
            long elapsed=SystemClock.uptimeMillis()-start;
            for(int i=0;i<6;i++){write(writers[0],115,2);SystemClock.sleep(50);}
            write(writers[0],115,0);
            SystemClock.sleep(490);
            write(writers[1],114,0);
            SystemClock.sleep(60);
            write(writers[0],115,1);
            SystemClock.sleep(75);
            write(writers[1],114,1);
            SystemClock.sleep(95);
            write(writers[0],115,0);write(writers[1],114,0);
            SystemClock.sleep(65);
            if(!steps.isEmpty()||failure.get()!=null)throw new AssertionError("leak "+steps+" "+failure.get());
            String status=Bridge.read(result);
            System.out.println("PASS overlap + held release + cancelled combo, volume steps="+steps.size()+"; popup="+elapsed+"ms "+status);
            if(elapsed<500||elapsed>=1400||!"triggered".equals(status))throw new AssertionError("shortcut failed");
            shortcut.close();t.join(1000);
            if(t.isAlive())throw new AssertionError("listener still active");
        }finally{
            shortcut.close();
            VolumeKeyGuard.release(lines);
            for(OutputStream w:writers)if(w!=null)w.close();
            result.delete();temp.delete();
        }
        System.exit(0);
    }
}
