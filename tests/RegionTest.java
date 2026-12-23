package dev.spider.hypermorph;
public class RegionTest {
    public static void main(String[] args){
        int[] pixels=new int[100];
        pixels[19]=0xffffff;pixels[20]=0xffffff;pixels[29]=0xfdfdfd;pixels[39]=0xeeeeee;
        byte[] alpha=new byte[100];
        assert RegionSelect.select(pixels,10,9,1,alpha);
        assert alpha[19]==-1 && alpha[29]==-1 && alpha[39]==-1 && alpha[20]==0;
        assert !RegionSelect.select(pixels,10,0,0,alpha);
        assert alpha[0]==0 && alpha[19]==-1;
        assert !RegionSelect.select(pixels,10,10,0,alpha);
        System.out.println("Foreground selection checks passed");
    }
}
