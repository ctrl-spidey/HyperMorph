package dev.spider.hypermorph;

public final class MobileLockTest {
    static void power() {
        AmbientState s = new AmbientState();
        assert !s.awake();
        for (int i=0;i<64;i++) {
            s.interactive = (i&1)==0;
            s.displayOn = (i&2)==0;
            s.screenOff = (i&4)!=0;
            s.dozing = (i&8)!=0;
            s.dreaming = (i&16)!=0;
            s.amount((i&32)==0 ? 0 : .25f);
            assert s.awake()==(i==0);
            s.settled();
            assert s.awake()==((i&31)==0);
        }
        // AOD pulse and wake in different callback orders.
        s.interactive = true;
        s.screenOff = false;
        s.dreaming = false;
        s.dozing = false;
        s.amount(0);
        assert !s.awake(); // panel still in doze
        s.amount(Float.NaN);
        s.displayOn = true;
        assert s.awake();
        s.amount(.1f);
        s.dreaming = true;
        s.amount(0);
        assert !s.awake();
        s.dreaming = false;
        assert s.awake();
        s.dozing = true;
        s.screenOff = true;
        s.unlocked();
        assert !s.awake() && s.dozing;
        s.screenOff = false;
        s.unlocked();
        assert s.awake();
    }

    static void motion() {
        for (int i=0;i<2;i++) {
            StackMotion m = new StackMotion(0);
            m.begin(440);
            m.settle(i,0);
            m.sample(1);
            int direction = i==0 ? 1 : -1;
            m.begin(440);
            m.drag(-direction*920);
            assert m.position==i && m.release(-direction*3500,3)==i;
            m.drag(direction*48);
            assert m.release(0,3)==i;
            assert m.release(2400*direction,3)==1-i;
            m.settle(1-i,2400*direction);
            m.sample(.15f);
            float caught = m.position;
            assert caught>0 && caught<1;
            m.begin(440);
            m.drag(0);
            assert m.position==caught;
            m.drag(-direction*440);
            assert m.release(-direction*2400,3)==i;
            m.settle(i,0);
            m.sample(1);
            assert m.position==i;
        }
    }

    static void geometry() {
        PlayerLayout m = new PlayerLayout();
        assert PlayerLayout.notificationAlpha(0)==1 && PlayerLayout.notificationAlpha(1)==0;
        for (int frame=1;frame<=100;frame++) {
            float alpha=PlayerLayout.notificationAlpha(frame/100f);
            assert alpha>=0 && alpha<=PlayerLayout.notificationAlpha((frame-1)/100f);
            if(frame>=36)assert alpha==0;
        }
        assert !m.fit(0,262,0,642,320,false,true);
        assert !m.fit(0,360,90,220,400,false,true);
        for (int[] screen : new int[][]{{320,568},{360,640},{360,800},{393,873},{412,915},
                {480,900},{800,360},{720,320},{800,1280},{1280,800}}) {
            int w=screen[0], h=screen[1];
            for (int lift : new int[]{62,84,172}) for (int size : new int[]{320,400,560}) {
                boolean tablet = w>h && h>=560;
                float left = w>h ? 48 : 0;
                float top = h*(tablet?.1f:w<h?.36f:.2f), bottom = h-(h<480?Math.min(h*.18f,lift):lift);
                assert m.fit(left,w,top,bottom,size,tablet,true);
                float last = bottom;
                for (int frame=0;frame<=100;frame++) {
                    m.position(frame/100f);
                    assert m.left>=left && m.right<=w && m.top>=top-.001f && m.top<=last+.001f;
                    last=m.top;
                    assert m.artSize>0 && m.artX>=m.left && m.artX+m.artSize<=m.right;
                    assert m.artY>=m.top && m.artY+m.artSize<=bottom;
                    assert m.controls+24<bottom && m.controls-24>=m.top;
                    assert m.button(0)-24>=m.left && m.button(2)+24<=m.right;
                    assert m.spacing>=48 && m.travel()>=94;
                    if (frame==0 && !m.stacked) assert m.artX+m.artSize+40<m.button(0)-24;
                    if (frame==100 || m.wide) {
                        assert m.timeline+19<m.controls;
                        assert m.artY+m.artSize<=m.timeline-5;
                    }
                }
            }
        }
        assert m.fit(0,360,156,540,400,false,true);
        m.position(1);
        assert m.top>=156 && m.bottom<=540;
        assert m.fit(0,360,156,540,400,false,false);
        m.position(1);
        assert !m.largeArt && m.opened==178;
        assert PlayerLayout.fraction(0,10,110)==0;
        assert PlayerLayout.fraction(190,10,110)==1;
        assert PlayerLayout.fraction(35,10,110)==.25f;
    }

    static void clearance() {
        DialLayout.Widgets row = new DialLayout.Widgets();
        for (int w : new int[]{320,360,412,800}) for(int size : new int[]{55,80,120}) {
            int h=w==800?1280:w*2;
            float u=Math.min(w/440f,h/800f), pivot=h*.135f, edge=h*.53f;
            for (int limit=h/3;limit<h;limit+=7) {
                row.place(w,h,limit,0,3,size,-1,1000);
                float ratio=row.clockScale(pivot,edge,32*u,12*u);
                float last=pivot+(edge-pivot)*ratio+32*u;
                row.place(w,h,limit,last,3,size,-1,-1);
                if (ratio>=.18f) assert last+12*u<=row.top+.01f;
            }
        }
    }

    public static void main(String[] args) {
        clearance();
        power();
        motion();
        geometry();
        System.out.println("Ambient states, phone media gestures and 9,090 layout samples passed");
    }
}
