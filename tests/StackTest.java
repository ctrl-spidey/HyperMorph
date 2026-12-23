package dev.spider.hypermorph;
public class StackTest {
    public static void main(String[] args){
        for(int gap=2;gap<=9;gap++){
            for(int i=0;i<100;i++){
                float y=StackGeometry.bottom(100,gap,i);
                assert y==100+(i<3?i:3)*gap;
                for(int inset=2;inset<=12;inset++){
                    assert StackGeometry.scale(i,inset,1)==1;
                    float s=StackGeometry.scale(i,inset,0);
                    assert s>0 && s<=1;
                    assert StackGeometry.scale(i,inset,.5f)>=s;
                }
            }
        }
        assert StackGeometry.spring(0)==0 && StackGeometry.spring(1)==1;
        float max=0;
        for(int tick=0;tick<=100;tick++){
            float f=StackGeometry.spring(tick/100f);
            max=Math.max(max,f);
            assert f>=0 && f<1.04;
            for(int i=0;i<12;i++){
                float scale=StackGeometry.shadeScale(i,12,f);
                assert scale>0.69f && scale<=1;
            }
        }
        assert max>1;
        assert StackGeometry.reveal(1,160,9,2)>StackGeometry.reveal(2,160,9,2);
        assert StackGeometry.reveal(3,160,9,2)==0;
        System.out.println("Stack geometry checks passed");
    }
}
