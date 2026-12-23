package dev.spider.hypermorph;

/** Four-connected selection in the low-resolution opacity grid. */
final class RegionSelect {
    private static int distance(int a,int b){
        int r=((a>>16)&255)-((b>>16)&255);
        int g=((a>>8)&255)-((b>>8)&255);
        int blue=(a&255)-(b&255);
        return r*r+g*g+blue*blue;
    }
    static boolean select(int[] pixels,int width,int x,int y,byte[] opacity){
        int length=pixels.length;
        if(x<0||x>=width||y<0||y>=length/width)return false;
        int seed=y*width+x;
        boolean[] seen=new boolean[length];
        int[] queue=new int[length];
        queue[0]=seed;seen[seed]=true;
        int end=1;int[] neighbors={-1,1,-width,width};
        for(int j=0;j<end;j++){
            int p=queue[j];
            for(int delta:neighbors){
                int n=p+delta;
                if(n<0||n>=length||seen[n]||Math.abs(n%width-p%width)>1)continue;
                if(distance(pixels[n],pixels[seed])>3000||distance(pixels[n],pixels[p])>675)continue;
                seen[n]=true;queue[end++]=n;
            }
            if(end>length*.42f)return false;
        }
        for(int i=0;i<end;i++)opacity[queue[i]]=(byte)255;
        return true;
    }
}
