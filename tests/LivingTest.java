package dev.spider.hypermorph;
class LivingTest {
    public static void main(String[] args){
        for(int rate:new int[]{30,60,90,120,144}){
            LivingMotion m=new LivingMotion();
            m.set(1600,0,0,true);m.set(960,.61f,0,true);
            for(int i=1;i<=rate;i++){
                float old=m.space;
                m.sample(Math.round(i*1000f/rate));
                assert m.space<=old && m.space>=960 && m.amount>=0 && m.amount<=.61f;
            }
            assert m.space==960 && !m.sample(1100);
            m.set(1600,0,1100,true);m.sample(1210);
            float before=m.space;
            m.set(855,.82f,1210,true);m.sample(1210);
            assert m.space==before;
            m.sample(1480);assert m.space==855;
            m.set(1600,0,1490,false);assert m.space==1600 && !m.sample(1491);
        }
        System.out.println("Clock pressure, interruption and reduced motion passed at 30–144 Hz");
    }
}
