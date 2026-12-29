package local.questmixer;

import android.net.LocalServerSocket;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import android.os.SystemClock;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** 头显本地混音。界面只传递编号和音量，不接受可执行命令。 */
public final class Bridge {
    static final String NAME="local.questmixer.control.v2";
    static final String MUSIC="com.netease.cloudmusic";
    final int ui,user;
    final File settings;
    final Map<String,Integer> prefs=new TreeMap<>();
    final MixSchedule schedule=new MixSchedule();
    long nextRefresh;
    final Players players;
    final Map<Integer,String> apps = new HashMap<>();
    final Set<Integer> known=new HashSet<>();
    final Map<Integer,Integer> levels = new HashMap<>();
    final Map<Integer,Integer> applied = new HashMap<>();
    final Map<Integer,Integer> lastState = new HashMap<>();
    boolean running=true;

    Bridge(int user,int ui,int initial,File dir) throws Exception {
        this.ui=ui;
        this.user=user;
        players=new Players();
        settings=new File(dir,"levels.v2");
        if(!settings.exists())prefs.put(MUSIC,Math.min(100,Math.max(0,initial)));
        for(String entry:read(settings).split(";")){
            String[] kv=entry.split("=");
            if(kv.length==2&&kv[0].matches("[a-zA-Z0-9._]+")&&kv[1].matches("[0-9]{1,3}"))
                prefs.put(kv[0],Math.min(Integer.parseInt(kv[1]),100));
        }
        refreshApps();
        if(!settings.exists())save();
    }
    void refreshApps() throws Exception {
        Map<Integer,String> found=new HashMap<>();
        Process p=new ProcessBuilder("/system/bin/pm","list","packages","-U","--user",Integer.toString(user)).start();
        Pattern re=Pattern.compile("package:([a-zA-Z0-9._]+)\\s+uid:([0-9]+).*");
        try(BufferedReader br=new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while((line=br.readLine())!=null) {
                Matcher m=re.matcher(line.trim());
                if(m.matches()) {
                    int id=Integer.parseInt(m.group(2));
                    // 同一标识对应多个包时跳过，避免连带调节。
                    found.put(id,found.containsKey(id)?"":m.group(1));
                }
            }
        }
        if(p.waitFor()!=0 || !"local.questmixer".equals(found.remove(ui)))
            throw new IOException("UI identity unavailable");
        known.clear();known.addAll(found.keySet());
        apps.clear();levels.clear();
        for(Map.Entry<Integer,String> a:found.entrySet()){
            String pkg=a.getValue();int id=a.getKey();
            if(pkg.isEmpty() || id%100000<10000 || id/100000!=user)continue;
            if((pkg.startsWith("com.oculus.")||pkg.startsWith("com.meta.")||pkg.startsWith("com.android.")||pkg.startsWith("android.")) &&
                !pkg.equals("com.oculus.browser")&&!pkg.equals("com.oculus.horizonmediaplayer"))continue;
            apps.put(id,pkg);
            if(prefs.getOrDefault(pkg,100)<100)levels.put(id,prefs.get(pkg));
        }
        nextRefresh=SystemClock.elapsedRealtime()+90000;
    }
    void save() throws IOException {
        StringBuilder text=new StringBuilder();
        for(Map.Entry<String,Integer> item:prefs.entrySet())
            text.append(item.getKey()).append('=').append(item.getValue()).append(';');
        write(settings,text.toString());
        schedule.saved();
    }

    static final class Entry {boolean started,available,failed,other;}
    synchronized String update(String command) throws Exception {
        String[] parts=command.equals("list")?null:command.split(" ");
        boolean preview=command.startsWith("preview ");
        boolean set=parts!=null && parts.length==3 && ("set".equals(parts[0])||preview);
        int target=set?Integer.parseInt(parts[1]):-1;
        int amount=set?Integer.parseInt(parts[2]):-1;
        List<Players.Track> tt=players.scan();
        if(SystemClock.elapsedRealtime()>nextRefresh && ("refresh".equals(command) ||
            tt.stream().anyMatch(t->t.state==2 && !known.contains(t.uid))))refreshApps();
        Map<Integer,Entry> rows=new TreeMap<>();
        for(Players.Track t:tt) {
            if(!apps.containsKey(t.uid)) continue;
            Entry row=rows.computeIfAbsent(t.uid,x->new Entry());
            if(t.state==2) {row.started=true; if(!t.adjustable())row.other=true;}
            if(t.adjustable() && (t.state==2 || t.state==3)) row.available=true;
        }
        if(set) {
            Entry row=rows.get(target);
            if(!apps.containsKey(target)||amount<0||amount>100||
               ((row==null||!row.available)&&!levels.containsKey(target))) return "ERR unavailable";
            if(amount==100) levels.remove(target); else levels.put(target,amount);
            Integer old=prefs.put(apps.get(target),amount);
            long now=SystemClock.elapsedRealtime();
            schedule.edit(now,old==null||old!=amount,preview);
            if(schedule.due(now))save();
        } else if("stop".equals(command)) {
            if(schedule.dirty())save();
            levels.clear();
            running=false;
        } else if(!"list".equals(command)&&!"refresh".equals(command)) return "ERR syntax";
        Set<Integer> seen=new HashSet<>();
        for(Players.Track t:tt) {
            if(!apps.containsKey(t.uid)||!t.adjustable()||(t.state!=2 && t.state!=3)) continue;
            int level=levels.getOrDefault(t.uid,100);
            seen.add(t.id);
            boolean changed=applied.getOrDefault(t.id,100)!=level;
            boolean restarted=t.state==2 && lastState.getOrDefault(t.id,-1)!=2;
            if(changed || (level<100 && restarted) || (set && target==t.uid && !preview)) {
                try {
                    t.volume(level);
                    if(level==100)applied.remove(t.id);else applied.put(t.id,level);
                } catch(Exception e) {rows.get(t.uid).failed=true;}
            }
            lastState.put(t.id,t.state);
        }
        applied.keySet().retainAll(seen);
        lastState.keySet().retainAll(seen);
        if(!running) return "STOP";
        StringBuilder out=new StringBuilder("OK");
        for(Map.Entry<Integer,Entry> r:rows.entrySet()) {
            int id=r.getKey();Entry e=r.getValue();
            if(!e.started&&!e.available)continue;
            String status=e.failed?"error":!e.available?(e.started?"native":"wait"):
                e.other?"mixed":e.started?"play":"paused";
            out.append(';').append(id).append(',').append(apps.get(id)).append(',')
               .append(levels.getOrDefault(id,100)).append(',').append(status);
        }
        return out.toString();
    }
    static String read(File file) throws IOException {
        if(!file.isFile())return "";
        // 控制文件通常不到一百字节。按打开后的文件读取，避免替换时读到半条命令。
        try(FileInputStream in=new FileInputStream(file)){
            byte[] data=new byte[192];
            int used=0;
            while(true){
                int n=in.read(data,used,data.length-used);
                if(n<0)break;
                for(int i=used;i<used+n;i++){
                    if(data[i]=='\n'||data[i]=='\r')return new String(data,0,i,StandardCharsets.UTF_8);
                }
                used+=n;
                if(used>16384)return "";
                if(used==data.length)data=Arrays.copyOf(data,Math.min(16385,used*2));
            }
            return new String(data,0,used,StandardCharsets.UTF_8);
        }
    }
    static void write(File file,String value) throws IOException {
        File tmp=new File(file.getParentFile(),file.getName()+".part");
        Files.write(tmp.toPath(),value.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    static synchronized String request(File dir,String command) throws IOException {
        if(dir==null)throw new IOException();
        File status=new File(dir,"response2");
        if(command.equals("peek")) {
            String s=read(status);
            int k=s.indexOf(' ');
            if(k<1 || Math.abs(System.currentTimeMillis()-status.lastModified())>18000)
                return request(dir,"list");
            return s.substring(k+1);
        }
        String token=Long.toString(SystemClock.elapsedRealtimeNanos())+" ";
        write(new File(dir,"request2"),token+command);
        for(int i=0;i<55;i++){
            SystemClock.sleep(i<5?14:38);
            String s=read(status);
            if(s.startsWith(token))return s.substring(token.length());
        }
        throw new IOException("Session offline");
    }
    public static void main(String[] args) throws Exception {
        int user=Integer.parseInt(args[1]);
        File dir=new File("/storage/emulated/"+user+"/Android/data/local.questmixer/files");
        if(!"serve".equals(args[0])) {
            System.out.println(request(dir,args[0]));
            return;
        }
        // 只用于互斥，避免多次打开面板产生多个辅助进程。
        try(LocalServerSocket lock=new LocalServerSocket(NAME)){
            Bridge b=new Bridge(user,Integer.parseInt(args[2]),Integer.parseInt(args[3]),dir);
            File req=new File(dir,"request2"),status=new File(dir,"response2"),keyMode=new File(dir,"keys.v4");
            if(!dir.isDirectory())throw new FileNotFoundException("Start the panel first");
            // 先取时间再读内容。期间若有原子替换，下次补查仍能看到变化。
            long requestStamp=req.lastModified();
            String last=read(req),token="0 ",lastReply=null;
            long burst=0,nextAudio=0,nextKeys=0,nextInbox=0;
            int failures=0;
            android.os.FileObserver observer=new android.os.FileObserver(dir,
                    android.os.FileObserver.MOVED_TO|android.os.FileObserver.CLOSE_WRITE){
                public void onEvent(int event,String file){
                    if("request2".equals(file))b.schedule.signal(MixSchedule.REQUEST);
                    if("keys.v4".equals(file))b.schedule.signal(MixSchedule.KEYS);
                }
            };
            observer.startWatching();
            VolumeShortcut buttons=null;
            // 只在初始化完成后释放包列表、类加载等短期分配。
            Runtime.getRuntime().gc();
            Pattern valid=Pattern.compile("[0-9]{1,20} (list|refresh|stop|(?:preview|set) [0-9]{1,8} [0-9]{1,3})");
            try{while(b.running){
                try {
                    long now=SystemClock.elapsedRealtime();
                    int flags=b.schedule.take();
                    if((flags&MixSchedule.KEYS)!=0||now>=nextKeys){
                        if(!dir.isDirectory())break;
                        boolean combo=!"system".equals(read(keyMode));
                        if(combo&&buttons==null){buttons=new VolumeShortcut(user,dir);buttons.start();}
                        if(!combo&&buttons!=null){buttons.close();buttons=null;}
                        if(!combo&&nextKeys==0){
                            write(new File(dir,"guard.v3"),"system");write(new File(dir,"shortcut.v3"),"system");
                        }
                        nextKeys=now+1800;
                    }
                    // 以文件事件为主，通知丢失时定期补查。
                    String line=last;
                    if((flags&MixSchedule.REQUEST)!=0||now>=nextInbox){
                        long stamp=req.lastModified();
                        if(MixSchedule.shouldRead(flags,requestStamp,stamp,System.currentTimeMillis())){
                            line=read(req);
                            requestStamp=stamp;
                        }
                        nextInbox=now+(now<burst?75:900);
                    }
                    boolean fresh=!line.equals(last) && valid.matcher(line).matches();
                    if(fresh || now>=nextAudio){
                        String cmd="list";
                        if(fresh){
                            int k=line.indexOf(' ')+1;
                            token=line.substring(0,k);
                            cmd=line.substring(k);
                            if(cmd.startsWith("preview ")){burst=now+450;nextInbox=now+75;}
                        }
                        String reply=b.update(cmd);
                        if(fresh||!reply.equals(lastReply)||!status.exists()){
                            write(status,token+reply);
                            lastReply=reply;
                        }
                        last=line;
                        nextAudio=now+(b.levels.isEmpty()?1450:900);
                    }
                    if(b.schedule.due(now))b.save();
                    failures=0;
                    now=SystemClock.elapsedRealtime();
                    long delay=Math.max(1,Math.min(nextInbox,Math.min(nextAudio,nextKeys))-now);
                    if(b.running)b.schedule.await(b.schedule.until(now,delay));
                }catch(IOException e){
                    // 响应写入出错时，下次必须重读请求，即使修改时间没有变化。
                    requestStamp=-1;
                    if(++failures>5)throw e;
                    SystemClock.sleep(450);
                }
            }}finally{
                observer.stopWatching();
                if(buttons!=null)buttons.close();
                if(dir.isDirectory()&&b.schedule.dirty())b.save();
            }
        }
    }
}
