package local.questmixer;

// 不依赖系统时间的手势和空闲判定，测试可传入任意单调时钟。
final class PopupTiming {
    static final long HOLD=500L, IDLE=5000L;
    static final class Chord {
        private int mask;
        private long due=-1;
        private boolean fired;
        boolean both(){return mask==3;}
        boolean released(){return mask==0;}
        void key(int bit,boolean down,long now){
            int before=mask;
            mask=down?mask|bit:mask&~bit;
            if(mask==before)return;
            if(mask==0)fired=false;
            due=mask==3&&!fired?now+HOLD:-1;
        }
        long waitMs(long now){return due<0?-1:Math.max(0,due-now);}
        boolean fire(long now){
            if(waitMs(now)!=0)return false;
            fired=true;due=-1;return true;
        }
    }
    // 每次从全松开到下一次全松开算一次手势。两键一旦重叠，就不再补发单键动作。
    static final class Buttons {
        static final long REPEAT_START=350,REPEAT_STEP=200;
        final Chord chord=new Chord();
        private boolean overlap,repeating;
        private long next=-1;
        private int steps;
        int key(int bit,boolean down,long now){
            int before=chord.mask;
            chord.key(bit,down,now);
            if(before==chord.mask)return 0;
            if(before==0){
                overlap=false;repeating=false;steps=0;next=now+REPEAT_START;
            }
            if(chord.both()){overlap=true;next=-1;}
            if(chord.released()){
                next=-1;
                if(!overlap&&!repeating)return bit==1?1:-1;
            }
            return 0;
        }
        long waitMs(long now){
            return next<0?chord.waitMs(now):Math.max(0,next-now);
        }
        int repeat(long now){
            if(next<0||now<next||overlap||chord.released())return 0;
            repeating=true;
            // 避免抬起事件异常丢失时永久连发。此机从最小到最大共 15 格。
            next=++steps>=15?-1:now+REPEAT_STEP;
            return chord.mask==1?1:-1;
        }
    }
    static final class Idle {
        final long delay;
        Idle(){this(IDLE);}
        Idle(long duration){delay=duration==3000||duration==8000?duration:IDLE;}
        private long last;
        private boolean down;
        private float x=Float.NaN,y=Float.NaN;
        void activity(long now){last=now;}
        void press(boolean isDown,long now){down=isDown;last=now;}
        boolean hover(float px,float py,float tolerance,long now){
            float dx=px-x,dy=py-y;
            if(!Float.isNaN(x)&&dx*dx+dy*dy<tolerance*tolerance)return false;
            x=px;y=py;last=now;return true;
        }
        void leave(){x=Float.NaN;y=Float.NaN;}
        long waitMs(long now){return down?-1:Math.max(0,last+delay-now);}
    }
}
