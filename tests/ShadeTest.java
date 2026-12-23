package dev.spider.hypermorph;

public class ShadeTest {
    public static void main(String[] args){
        assert ShadeMath.fraction(-1,250)==0;
        assert ShadeMath.fraction(125,250)==.5f;
        assert ShadeMath.fraction(260,250)==1;
        assert ShadeMath.blur(0)==0 && ShadeMath.blur(1)==1;
        for(int bounce=0;bounce<=100;bounce++){
            assert ShadeMath.pop(0,bounce)==0;
            assert ShadeMath.pop(1,bounce)==1;
            for(int n=0;n<=100;n++){
                float value=ShadeMath.pop(n/100f,bounce);
                assert value>=0 && value<=1.4f;
            }
        }
        assert ShadeMath.toolFade(0,1)==0;
        assert ShadeMath.toolFade(1,0)==0;
        assert ShadeMath.toolFade(1,1.1f)==1;
        assert ShadeMath.toolFade(.9f,.65f)==.65f;
        for(int hz:new int[]{30,60,90,120,144}){
            float previous=1f;
            for(int i=hz;i>=0;i--){
                float alpha=ShadeMath.toolFade(i/(float)hz,1f);
                assert alpha>=0f && alpha<=previous;
                previous=alpha;
            }
        }
        float last=0;
        for(int i=0;i<=100;i++){
            float f=ShadeMath.blur(i/100f);
            assert f>=last && f<=1;
            last=f;
        }
        System.out.println("Shade motion and blur checks passed");
    }
}
