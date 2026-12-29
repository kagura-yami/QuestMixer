package local.questmixer;

import android.content.Context;
import android.util.Base64;
import com.tananaev.adblib.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;

// 用户打开应用或授权开机启动时按需运行。只使用本机调试服务。
// 不接受地址、外部命令或 Intent 参数，密钥仅存放于本应用的非备份目录。
final class LocalStart {
    static final String VM="-Xms2m -Xmx48m -XX:HeapGrowthLimit=32m -XX:HeapMaxFree=2m -XX:HeapMinFree=512k -XX:HeapTargetUtilization=0.8";
    static final String OFF="本机调试未连接。请连接 Wi-Fi 并确认系统调试授权。";
    static boolean enabled(Context ctx) {
        return ctx.getSharedPreferences("Mixer",0).getInt("auto",1)==1;
    }
    static String command(Context ctx) throws IOException {
        String path=ctx.getApplicationInfo().sourceDir;
        if(!path.matches("/data/app/[A-Za-z0-9_./~+=-]+/local\\.questmixer-[A-Za-z0-9_~+=-]+/base\\.apk"))
            throw new IOException("APK path");
        int uid=android.os.Process.myUid();
        String files="/storage/emulated/"+(uid/100000)+"/Android/data/local.questmixer/files/";
        return "shell:export CLASSPATH='"+path+"'; nohup app_process "+VM+" / local.questmixer.Bridge serve "+(uid/100000)+" "+uid+" 7 </dev/null >"+files+"startup.log 2>&1 & sleep 1; echo QM_READY";
    }
    static synchronized String launch(Context ctx, Runnable confirm) {
        File dir=ctx.getNoBackupFilesDir();
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}),5555),1700);
            socket.setSoTimeout(52000);
            File pub=new File(dir,"qm.pub"), key=new File(dir,"qm.key");
            AdbBase64 b=bytes->Base64.encodeToString(bytes,Base64.NO_WRAP);
            AdbCrypto identity;
            if(key.exists() && pub.exists())identity=AdbCrypto.loadAdbKeyPair(b,key,pub);
            else {
                identity=AdbCrypto.generateAdbKeyPair(b);
                identity.saveAdbKeyPair(key,pub);
            }
            // 旧式 ADB shell 默认使用终端，等待工作进程就绪再关闭本机连接。
            String boot=command(ctx);
            AdbConnection client=AdbConnection.create(socket,identity);
            try {
                confirm.run();
                if(!client.connect(46,TimeUnit.SECONDS,false))return "等待授权超时，请重新连接。";
                socket.setSoTimeout(4500);
                AdbStream stream=client.open(boot);
                try {stream.read();} catch(IOException end) { /* 单次命令执行完毕会关闭通道 */ }
            } finally { client.close(); }
            return null;
        }catch(ConnectException e){return WirelessStart.run(ctx,confirm);}
        catch(Exception e){return "本机连接中断，请检查头显里的调试授权。";}
    }
}
