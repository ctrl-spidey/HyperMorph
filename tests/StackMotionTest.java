package dev.spider.hypermorph;

/** Run with assertions enabled. Coordinates are physical pixels, velocity is pixels/second. */
public final class StackMotionTest {
    private static StackMotion startAt(int stop) {
        StackMotion motion = new StackMotion();
        motion.begin(200);
        motion.settle(stop, 0);
        motion.sample(1);
        return motion;
    }

    private static void close(float a, float b) {
        assert Math.abs(a-b)<.0001f : a+" vs "+b;
    }

    private static void release() {
        StackMotion m = startAt(0);
        m.begin(200);
        m.drag(18);
        assert m.release(12,2)==0;
        assert m.release(1650,2)==1;
        m.drag(-18);
        assert m.release(-1650,2)==-1;
        m.drag(-105);
        assert m.release(0,2)==-1;
        assert m.release(1450,2)==0;
        m.drag(85);
        assert m.release(0,2)==1;
        assert m.release(-1650,2)==0;
        m.drag(0);
        assert m.release(0,2)==0;
        for (int s : new int[]{-1,1}) {
            m=startAt(s);
            m.begin(200);
            m.drag(-s*900);
            close(m.position,0);
            assert m.release(-s*4500,2)==0;
            m.settle(m.rest(), 0); // cancel restores the previous stop
            m.sample(1);
            close(m.position,s);
        }
        m.reset();
        assert m.rest()==0 && m.position==0;
    }

    private static void interruption() {
        for (int stop : new int[]{1,-1}) {
            for (int step=1;step<100;step++) {
                StackMotion m = startAt(0);
                m.begin(200);
                m.settle(stop,0);
                m.sample(step/100f);
                float captured = m.position;
                m.begin(200);
                m.drag(0);
                close(m.position,captured);
                m.drag(-stop*10);
                close(m.position,captured-stop*.05f);
                m.settle(0,-stop*1000);
                m.sample(1);
                close(m.position,0);
            }
        }
    }

    private static void spring() {
        for (int hz : new int[]{30,60,90,120,144}) {
            for (int from=-1;from<=1;from++) for(int to=-1;to<=1;to++) {
                for (float v : new float[]{-14000,-600,0,600,14000}) {
                    StackMotion m = startAt(from);
                    m.begin(200);
                    m.drag((to-from)*30);
                    float previous = m.position;
                    int duration=m.settle(to,v);
                    assert duration>=0 && duration<=390;
                    if (duration==0) continue;
                    for (int frame=0;frame*1000f/hz<duration;frame++) {
                        m.sample(frame*1000f/hz/duration);
                        assert Math.abs(to-m.position)<=Math.abs(to-previous)+1e-6f;
                        assert m.position>=-1 && m.position<=1 : hz+" "+from+" "+to+" "+frame+" "+v+" "+m.position;
                        previous=m.position;
                    }
                    m.sample(1);
                    assert m.position==to;
                }
            }
        }
    }

    private static void layout() {
        for (float dp : new float[]{1,1.5f,2,3.5f}) for(int gap=2;gap<=9;gap++) {
            float peek=StackGeometry.peek(80*dp,gap,dp);
            assert peek>=8*dp && peek<=14*dp;
            for (int count=1;count<=12;count++) {
                float tail=StackGeometry.tail(peek,count-1);
                for (int frame=0;frame<=100;frame++) {
                    float t=frame/100f, last=0, anchor=2000*dp;
                    for (int i=0;i<count;i++) {
                        float unfolded=anchor-(count-1-i)*85*dp;
                        float y=StackGeometry.cardBottom(anchor,tail,peek,i,unfolded,t);
                        assert y>=last && y<=anchor;
                        if (frame==0 && i>=3) close(y,last);
                        if (frame==100) close(y,unfolded);
                        if (i==count-1) close(y,anchor);
                        last=y;
                        float alpha=StackGeometry.opacity(i,t,0);
                        assert alpha>0 && alpha<=1;
                        if (frame==100) close(alpha,1);
                        close(StackGeometry.opacity(i,0,1),0);
                    }
                }
            }
        }
    }

    public static void main(String[] args) {
        release();
        interruption();
        spring();
        layout();
        System.out.println("Stack drag, velocity, cancellation, 30–144 Hz settling and row ordering passed");
    }
}
