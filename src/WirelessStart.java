package local.questmixer;

import android.content.*;
import android.content.pm.PackageManager;
import android.net.*;
import android.net.nsd.*;
import android.os.*;
import android.provider.Settings;
import android.sun.security.x509.*;
import android.util.Log;
import io.github.muntashirakon.adb.AdbConnection;
import io.github.muntashirakon.adb.AdbStream;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.security.*;
import java.security.spec.*;
import java.util.Date;
import java.util.concurrent.*;

// 使用系统无线调试的动态端口和已获准的本机身份。仅在本机回环接口连接。
// 不保存网络、不代替用户确认系统对话框、不启用固定的 TCP 调试端口。
final class WirelessStart {
    static final String TAG="QuestMixerStart", WIFI="adb_wifi_enabled";
    static boolean granted(Context c){
        return c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean connected(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps!=null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }
    static boolean on(Context c) {
        return Settings.Global.getInt(c.getContentResolver(),WIFI,0)==1;
    }
    static final class Window implements Runnable {
        final Context ctx;
        final Handler main=new Handler(Looper.getMainLooper());
        boolean changed;
        Window(Context ctx){this.ctx=ctx;}
        synchronized void start() throws IOException {
            if(on(ctx))return;
            changed=true;
            main.postDelayed(this,60000);
            if(!Settings.Global.putInt(ctx.getContentResolver(),WIFI,1))throw new IOException("setting");
        }
        @Override public synchronized void run(){
            main.removeCallbacks(this);
            if(!changed)return;
            try{
                if(!on(ctx)||Settings.Global.putInt(ctx.getContentResolver(),WIFI,0)){
                    changed=false;
                    Log.i(TAG,"wireless setting restored");
                }else Log.w(TAG,"restore failed");
            }catch(RuntimeException e){Log.e(TAG,"restore unavailable");}
        }
    }

    static String run(Context c,Runnable confirm) {
        if(!granted(c))return LocalStart.OFF;
        File dir=c.getNoBackupFilesDir();
        File pub=new File(dir,"qm.pub"), key=new File(dir,"qm.key");
        if(!key.isFile()||!pub.isFile()){
            Log.w(TAG,"no local identity");
            return "请先通过 USB 完成一次本机调试授权。";
        }
        if(!connected(c))return "请先连接已信任的 Wi-Fi，再重新连接。";
        Window window=new Window(c);
        try{
            // 复用上次用户在头显上授权的应用私有身份，不导出到共享目录。
            KeyFactory keys=KeyFactory.getInstance("RSA");
            PrivateKey privateKey=keys.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(key.toPath())));
            PublicKey publicKey=keys.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(pub.toPath())));
            X509CertImpl cert=certificate(privateKey,publicKey);
            confirm.run();
            window.start();
            int port=localPort(c);
            if(port<1024 || port>65535 || !on(c)){
                Log.w(TAG,"no local wireless service");
                return "未发现本机调试。若系统询问，请确认当前 Wi-Fi 后再试。";
            }
            Log.i(TAG,"local wireless service found");
            try(AdbConnection client=AdbConnection.create("127.0.0.1",port,privateKey,cert,Build.VERSION.SDK_INT)){
                if(!client.connect(6,TimeUnit.SECONDS,true))return "本机授权超时，请重新连接。";
                Handler main=new Handler(Looper.getMainLooper());
                Runnable timeout=()->new Thread(()->{try{client.close();}catch(Exception ignored){}}).start();
                main.postDelayed(timeout,7000);
                try(AdbStream channel=client.open(LocalStart.command(c))){
                    channel.read(new byte[64],0,64);
                } finally {main.removeCallbacks(timeout);}
            }
            return null;
        }catch(Exception|LinkageError e){
            Log.w(TAG,"startup error "+e.getClass().getSimpleName()+" at "+e.getStackTrace()[0]);
            return "本机调试连接失败，请检查无线调试授权。";
        }finally{window.run();}
    }

    private static X509CertImpl certificate(PrivateKey key,PublicKey pub) throws Exception {
        X509CertInfo info=new X509CertInfo();
        X500Name local=new X500Name("CN=QuestMixer");
        long now=System.currentTimeMillis();
        info.set(X509CertInfo.VERSION,new CertificateVersion(CertificateVersion.V3));
        info.set(X509CertInfo.SERIAL_NUMBER,new CertificateSerialNumber(new SecureRandom().nextInt(2147483646)+1));
        info.set(X509CertInfo.ALGORITHM_ID,new CertificateAlgorithmId(AlgorithmId.get("SHA256withRSA")));
        info.set(X509CertInfo.SUBJECT,new CertificateSubjectName(local));
        info.set(X509CertInfo.ISSUER,new CertificateIssuerName(local));
        info.set(X509CertInfo.VALIDITY,new CertificateValidity(new Date(now-60000),new Date(now+86400000)));
        info.set(X509CertInfo.KEY,new CertificateX509Key(pub));
        X509CertImpl cert=new X509CertImpl(info);
        cert.sign(key,"SHA256withRSA");
        return cert;
    }

    // 解析 Android 发布的服务，只取本机接口的端口。绝不使用服务返回的地址连接。
    static int localPort(Context ctx)throws Exception {
        NsdManager nsd=ctx.getSystemService(NsdManager.class);
        BlockingQueue<NsdServiceInfo> pending=new LinkedBlockingQueue<>(24);
        NsdManager.DiscoveryListener listener=new NsdManager.DiscoveryListener(){
            public void onStartDiscoveryFailed(String s,int n){Log.w(TAG,"discovery unavailable "+n);}
            public void onStopDiscoveryFailed(String s,int n){}
            public void onDiscoveryStarted(String s){}
            public void onDiscoveryStopped(String s){}
            public void onServiceLost(NsdServiceInfo info){}
            public void onServiceFound(NsdServiceInfo info){pending.offer(info);}
        };
        nsd.discoverServices("_adb-tls-connect._tcp",NsdManager.PROTOCOL_DNS_SD,listener);
        try{
            long until=SystemClock.elapsedRealtime()+28000;
            while(SystemClock.elapsedRealtime()<until){
                NsdServiceInfo candidate=pending.poll(800,TimeUnit.MILLISECONDS);
                if(candidate==null)continue;
                CompletableFuture<Integer> result=new CompletableFuture<>();
                nsd.resolveService(candidate,new NsdManager.ResolveListener(){
                    public void onResolveFailed(NsdServiceInfo i,int n){result.complete(-1);}
                    public void onServiceResolved(NsdServiceInfo i){
                        try{
                            InetAddress addr=i.getHost();
                            if(addr!=null && (addr.isLoopbackAddress()||NetworkInterface.getByInetAddress(addr)!=null)){
                                result.complete(i.getPort());return;
                            }
                        }catch(SocketException ignored){}
                        result.complete(-1);
                    }
                });
                try{
                    int port=result.get(3,TimeUnit.SECONDS);
                    if(port>=1024&&port<=65535)return port;
                }catch(TimeoutException ignored){}
            }
            return -1;
        }finally{try{nsd.stopServiceDiscovery(listener);}catch(IllegalArgumentException ignored){}}
    }
}
