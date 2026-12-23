package dev.spider.hypermorph;

public class DialTest {
    public static void main(String[] args){
        assert DialLayout.needsBackdrop(2304,1440,2304,1440,2560,1600);
        assert DialLayout.needsBackdrop(1152,720,2304,1440,2560,1600);
        assert !DialLayout.needsBackdrop(2304,1440,2304,1440,1600,2560);
        assert !DialLayout.needsBackdrop(2560,2560,2560,2560,2560,1600);
        assert !DialLayout.needsBackdrop(2304,1440,1600,2560,2560,1600);
        assert DialLayout.needsBackdrop(1440,2304,1440,2304,1600,2560);
        assert Math.abs(DialLayout.cover(2304,1440,2560,1600)*1440-1600)<.001;
        assert DialLayout.fitStack(100,600,276)==50;
        assert DialLayout.fitStack(100,600,100)==35;
        assert DialLayout.fitStack(92,600,600)==92;
        assert DialLayout.stackHeight(2560,1600)<1600*.60f;
        assert DialLayout.stackHeight(1600,2560)>2560*.53f;
        assert DialLayout.resize(100,800,800,80,0)==120;
        assert DialLayout.resize(100,800,800,0,-200)==75;
        assert DialLayout.resize(80,400,600,50,150)==100;
        assert DialLayout.resize(100,800,800,900,900)==145;
        assert DialLayout.resize(70,400,600,-500,-500)==35;
        assert DialLayout.resize(80,400,600,0,0)==80;
        assert DialLayout.scale(500,700,0)==1;
        assert DialLayout.scale(500,700,1)==.77f;
        assert DialLayout.scale(500,350,1)==.7f;
        for(int available=-100;available<=1500;available++){
            for(int i=0;i<=100;i++){
                float scale=DialLayout.scale(750,available,i/100f);
                assert scale>=0 && scale<=1 && scale*750<=Math.max(0,available)+.001f;
            }
        }
        for(int w:new int[]{1600,2560})for(int count=1;count<=3;count++){
            int h=w==1600?2560:1600;
            for(int size:new int[]{55,80,100,120})for(int pos:new int[]{-1,0,500,1000}){
                DialLayout.Widgets g=new DialLayout.Widgets();
                g.place(w,h,h,h*.5f,count,size,pos,pos);
                assert g.left>0 && g.top>0 && g.left+g.width<w && g.top+g.height<h;
                if(pos>=0 && g.rangeX>0)assert Math.abs(g.position(g.left,true)-pos)<=1;
                if(pos>=0 && g.rangeY>0)assert Math.abs(g.position(g.top,false)-pos)<=1;
                if(pos<0 && w<h)assert Math.abs(g.left+g.width*.5f-w*.5f)<.01f;
            }
        }
        System.out.println("Clock clearance checks passed");
    }
}
