package local.questmixer;

// 只有音量服务线程修改写入期限。文件通知线程通过同一个监视器唤醒服务。
final class MixSchedule {
    static final int REQUEST=1, KEYS=2;
    private int changes=REQUEST|KEYS;
    private long saveAt=Long.MAX_VALUE;

    synchronized void signal(int mask){
        changes|=mask;
        notifyAll();
    }
    synchronized int take(){
        int result=changes;
        changes=0;
        return result;
    }
    synchronized void await(long ms)throws InterruptedException{
        if(changes==0&&ms>0)wait(ms);
    }
    // 通知一到就读。补查时，短时间内的写入可能有相同的修改时间，仍需读内容。
    static boolean shouldRead(int flags,long previous,long modified,long wallTime){
        return (flags&REQUEST)!=0 || modified<=0 || modified!=previous || wallTime-modified<2000;
    }
    void edit(long now,boolean changed,boolean preview){
        if(changed)saveAt=now+450;
        if(!preview&&saveAt!=Long.MAX_VALUE)saveAt=now;
    }
    boolean due(long now){return now>=saveAt;}
    boolean dirty(){return saveAt!=Long.MAX_VALUE;}
    long until(long now,long waitMs){return Math.max(0,Math.min(waitMs,saveAt-now));}
    void saved(){saveAt=Long.MAX_VALUE;}

}
