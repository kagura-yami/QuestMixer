package local.questmixer;

public final class PopupTimingTest {
    static int count;
    static void check(boolean pass,String what){
        if(!pass)throw new AssertionError(what);
        count++;
    }
    public static void main(String[] args){
        for(int a:new int[]{1,2}){
            int b=3-a;
            PopupTiming.Chord c=new PopupTiming.Chord();
            check(c.released()&&!c.both(),"初始状态不处理音量键");
            c.key(a,true,10);
            check(!c.released()&&!c.both(),"单键交给系统");
            check(!c.fire(2010),"单键不能呼出");
            c.key(b,true,2100);
            check(c.both(),"双键重叠即进入保护状态");
            c.key(a,true,2200);
            check(c.waitMs(2599)==1&&!c.fire(2599),"重复键不重置，不能提前触发");
            c.key(b,false,2599);
            check(!c.fire(5000),"提前松开应取消");
            c.key(b,true,5200);
            check(c.fire(5700),"第二键按下满 500 毫秒");
            check(!c.fire(12000),"持续长按只触发一次");
            c.key(a,false,13000);
            check(!c.both()&&!c.released(),"先松开一键时仍有按键按住");
            c.key(a,true,13100);
            check(!c.fire(14600),"未全松开时不能再次触发");
            c.key(a,false,14610);
            c.key(b,false,14620);
            check(c.released()&&!c.both(),"两键全松开时解除保护");
            c.key(a,true,14700);
            c.key(b,true,14800);
            check(c.fire(15300),"两键抬起后可重新呼出");
        }
        for(int a:new int[]{1,2}){
            int b=3-a,dir=a==1?1:-1;
            PopupTiming.Buttons k=new PopupTiming.Buttons();
            check(k.key(a,true,10)==0&&k.key(a,false,55)==dir,"短按松开仅调一格");
            check(k.key(a,false,56)==0,"重复松开不调音");
            k.key(a,true,100);
            check(k.repeat(449)==0&&k.repeat(450)==dir,"单键按住 350 毫秒开始");
            check(k.repeat(649)==0&&k.repeat(650)==dir&&k.key(a,false,660)==0,"单键连发后不补调");
            k.key(a,true,1000);
            check(k.key(b,true,1349)==0&&k.repeat(1350)==0,"双键重叠阻止第一次调音");
            check(k.chord.fire(1849)&&k.repeat(2049)==0,"呼出时不连发");
            check(k.key(a,false,2050)==0&&k.repeat(2700)==0,"只松一个不补调");
            check(k.key(b,false,2800)==0,"双键抬起不补调");
            k.key(a,true,3000);k.key(b,true,3020);k.key(b,false,3150);
            check(k.key(a,false,3200)==0&&!k.chord.fire(3700),"双键按不满半秒仍不调音");
            k.key(b,true,4000);
            check(k.key(b,false,4100)==-dir,"下一次单键可正常工作");
        }
        PopupTiming.Idle i=new PopupTiming.Idle();
        for(int ms:new int[]{3000,5000,8000}){
            PopupTiming.Idle selected=new PopupTiming.Idle(ms);
            selected.activity(100);
            check(selected.waitMs(99+ms)==1&&selected.waitMs(100+ms)==0,"按选定时间收起");
        }
        check(new PopupTiming.Idle(-1).delay==5000,"无效时长恢复五秒");
        i.activity(50);
        check(i.waitMs(5049)==1&&i.waitMs(5050)==0,"空闲满五秒收起");
        check(i.hover(10,10,5,6000),"指针进入");
        check(!i.hover(12,13,5,10500)&&i.waitMs(11000)==0,"微小抖动不续期");
        check(i.hover(13,14,5,11100)&&i.waitMs(16099)==1,"有实际移动时续期");
        i.press(true,16100);
        check(i.waitMs(21700)==-1,"拖动中途不得关闭");
        i.press(false,21800);
        check(i.waitMs(26799)==1&&i.waitMs(26800)==0,"松开再等五秒");
        i.leave();
        check(i.hover(13,14,5,26900),"从相同位置重新进入");
        System.out.println("PASS "+count);
    }
}
