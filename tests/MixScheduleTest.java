package local.questmixer;

public final class MixScheduleTest {
    private static int checks;
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("case "+checks);}
    public static void main(String[] args)throws Exception{
        MixSchedule s=new MixSchedule();
        check(s.take()==(MixSchedule.KEYS|MixSchedule.REQUEST));
        check(!s.dirty()&&s.take()==0);
        s.signal(MixSchedule.REQUEST);s.signal(MixSchedule.KEYS);s.signal(MixSchedule.REQUEST);
        check(s.take()==3&&s.take()==0);
        check(MixSchedule.shouldRead(MixSchedule.REQUEST,1,1,5000));
        check(!MixSchedule.shouldRead(MixSchedule.KEYS,1,1,5000));
        check(MixSchedule.shouldRead(0,1,2,5000));
        check(MixSchedule.shouldRead(0,-1,2,5000));
        check(MixSchedule.shouldRead(0,0,0,5000));
        check(MixSchedule.shouldRead(0,3000,3000,4999));
        check(MixSchedule.shouldRead(0,3000,3000,2000));
        check(!MixSchedule.shouldRead(0,3000,3000,5000));
        int writes=0;
        for(int i=0;i<100;i++){
            long now=75L*i;
            s.edit(now,true,true);
            if(s.due(now)){writes++;s.saved();}
            check(s.until(now,900)==450);
        }
        s.edit(7500,false,false);
        if(s.due(7500)){writes++;s.saved();}
        check(writes==1&&!s.dirty());
        s.edit(7600,false,false);check(!s.dirty());
        s.edit(7700,true,true);check(!s.due(8149)&&s.due(8150));
        check(s.until(8150,900)==0);s.saved();
        s.edit(9000,true,false);check(s.due(9000));s.saved();
        check(s.until(9000,900)==900);
        System.out.println("PASS "+checks+" scheduling checks, 100 previews + release => "+writes+" settings write");
    }
}
