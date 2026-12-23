package dev.spider.hypermorph;

final class Guard {
    static int next(long last,long now,int count) {
        return count>=3 ? 3 : last>0 && now>=last && now-last<60000 ? count+1 : 1;
    }
    static float scale(long age,int duration) {
        float left=Math.min(1,Math.max(0,1-age/(float)Math.max(1,duration)));
        return 1-.065f*left*left*left;
    }
}
