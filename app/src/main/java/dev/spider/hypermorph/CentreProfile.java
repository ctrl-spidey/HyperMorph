package dev.spider.hypermorph;

import java.util.*;

/** Immutable, versioned wire format shared by Settings and System UI. */
final class CentreProfile {
    static final String KEY="centreV1";
    static final int SLOTS=3;
    static String slot(int i){return KEY+".look"+i;}
    static final String[] FINISH={"Pearl","Lagoon","Dusk","Ember","Mist"};
    static final int[] TINT={0xffc2d6ff,0xff53e6cf,0xffbf9bff,0xffffb27c,0xfff5f7ff};
    static final int[] BASE={0xff192740,0xff092f35,0xff271e41,0xff3a2420,0xff17171c};
    static final String COLOR="1:4:50:6:44:0:1:3:";
    static final String DEFAULT="1:0:32:6:56:0:1:0:bt,hotspot";
    static final int ON=0,TONE=1,RADIUS=2,GAP=3,OPACITY=4,BARS=5,ART=6,GRID=7,SCALE=8,PORTRAIT_SCALE=9;
    private static final int[] MAX={1,4,50,12,95,1,1,3,100,100}, MIN={0,0,12,2,10,0,0,0,80,80};
    private final int[] v;
    final Set<String> wide;
    final Board board,portrait;
    Board boardFor(boolean vertical){return vertical?portrait:board;}
    final List<String> order;
    final Map<String,Integer> sizes;
    private CentreProfile(int[] v,Set<String> w){this(v,w,List.of(),Map.of());}
    private CentreProfile(int[] v,Set<String> w,List<String> order,Map<String,Integer> sizes){
        this(v,w,order,sizes,Board.EMPTY);
    }
    private CentreProfile(int[] v,Set<String> w,List<String> order,Map<String,Integer> sizes,Board board){
        this(v,w,order,sizes,board,board);
    }
    private CentreProfile(int[] v,Set<String> w,List<String> order,Map<String,Integer> sizes,Board board,Board portrait){
        this.board=board;this.portrait=portrait;
        this.v=v;wide=Collections.unmodifiableSet(w);
        this.order=List.copyOf(order);this.sizes=Collections.unmodifiableMap(sizes);
    }
    static CentreProfile read(String raw){
        if(raw!=null && raw.length()<=8192)try{
            String[] scale=raw.split("~",3);
            String[] sections=scale[0].split("#",3);
            String[] parts=sections[0].split(":",9);
            int[] v=new int[10];
            v[PORTRAIT_SCALE]=scale.length==3?clamp(PORTRAIT_SCALE,Integer.parseInt(scale[2])):84;
            v[SCALE]=scale.length>=2?clamp(SCALE,Integer.parseInt(scale[1])):87;
            for(int i=0;i<8;i++)v[i]=clamp(i,Integer.parseInt(parts[i]));
            LinkedHashSet<String> w=new LinkedHashSet<>();
            String[] layout=parts[8].split("[|]",-1);
            for(String tile:layout[0].split(","))if(valid(tile)&&w.size()<48)w.add(tile);
            LinkedHashSet<String> order=new LinkedHashSet<>();
            LinkedHashMap<String,Integer> sizes=new LinkedHashMap<>();
            if(layout.length==3){
                for(String tile:layout[1].split(","))if(valid(tile))order.add(tile);
                for(String item:layout[2].split(",")){
                    int i=item.indexOf('=');
                    if(i<=0 || i+2!=item.length() || !valid(item.substring(0,i)))continue;
                    int n=item.charAt(i+1)-'0';
                    if(n>=1 && n<=4)sizes.put(item.substring(0,i),n);
                }
            }
            Board board=sections.length>=2?Board.read(sections[1]):Board.EMPTY;
            return new CentreProfile(v,w,new ArrayList<>(order),sizes,board,sections.length==3?Board.read(sections[2]):board);
        }catch(IllegalArgumentException|IndexOutOfBoundsException ignored){}
        return new CentreProfile(new int[]{0,0,32,6,56,0,1,0,87,84},new LinkedHashSet<>());
    }
    private static boolean valid(String tile){
        return tile!=null && !tile.isEmpty() && tile.length()<=180 && tile.matches("[A-Za-z0-9_.$()/+-]+");
    }
    static boolean fits(int start,int span,int count){
        return start>=0 && span>0 && span<=count && start<=count-span;
    }
    private static int clamp(int i,int n){return Math.min(MAX[i],Math.max(MIN[i],n));}
    int get(int i){return v[i];}
    boolean enabled(){return v[ON]==1;}
    boolean color(){return enabled() && v[GRID]==3;}
    int accent(){return TINT[v[TONE]];}
    int base(){return BASE[v[TONE]];}
    boolean expanded(String spec){
        return span(spec)>1;
    }
    int span(String spec){
        if(!enabled() || spec==null)return 1;
        if(color() && "mute".equals(spec))return 2;
        return sizes.getOrDefault(spec,baseSpan(spec));
    }
    private int baseSpan(String spec){
        return v[GRID]==2 || v[GRID]==0 && wide.contains(spec)?2:1;
    }
    CentreProfile resize(String spec,int width){
        if(!valid(spec) || width<1 || width>4 || (color() && "mute".equals(spec)))return this;
        Map<String,Integer> next=new LinkedHashMap<>(sizes);
        if(width==baseSpan(spec))next.remove(spec);else next.put(spec,width);
        return checked(new CentreProfile(v,wide,order,next));
    }
    CentreProfile move(List<String> visible,String from,String to){
        ArrayList<String> next=new ArrayList<>(new LinkedHashSet<>(visible));
        int i=next.indexOf(to);
        if(i<0 || from.equals(to) || !next.remove(from))return this;
        for(String id:next)if(!valid(id))return this;
        if(!valid(from))return this;
        next.add(i,from);
        return checked(new CentreProfile(v,wide,next,sizes));
    }
    CentreProfile layout(Board next){
        if(next.slots.size()>100 || !Board.read(next.toString()).toString().equals(next.toString()))return this;
        return checked(new CentreProfile(v,wide,List.of(),Map.of(),next));
    }
    CentreProfile layout(Board next,boolean vertical){
        if(!Board.read(next.toString()).toString().equals(next.toString()))return this;
        return checked(new CentreProfile(v,wide,order,sizes,vertical?board:next,vertical?next:portrait));
    }
    CentreProfile resetTiles(){return new CentreProfile(v,wide);}
    private CentreProfile checked(CentreProfile next){
        return next.toString().length()<=8192?next:this;
    }
    CentreProfile change(int i,int n){
        int[] a=v.clone();a[i]=clamp(i,n);
        return new CentreProfile(a,wide,order,i==GRID?Map.of():sizes,i==GRID?Board.EMPTY:board,i==GRID?Board.EMPTY:portrait);
    }
    CentreProfile toggle(String spec,Collection<String> visible){
        if(v[GRID]==0)return toggle(spec);
        LinkedHashSet<String> w=new LinkedHashSet<>();
        if(v[GRID]==2)for(String s:visible)if(valid(s) && w.size()<48)w.add(s);
        int[] a=v.clone();a[GRID]=0;
        return new CentreProfile(a,w).toggle(spec);
    }
    CentreProfile toggle(String spec){
        LinkedHashSet<String> w=new LinkedHashSet<>(wide);
        if(valid(spec) && !w.remove(spec) && w.size()<48)w.add(spec);
        int[] a=v.clone();a[GRID]=0;
        CentreProfile next=new CentreProfile(a,w);
        return next.toString().length()<=8192?next:this;
    }
    public String toString(){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<SCALE;i++)b.append(v[i]).append(':');
        b.append(String.join(",",wide));
        if(!order.isEmpty() || !sizes.isEmpty()){
            b.append('|').append(String.join(",",order)).append('|');
            StringJoiner entries=new StringJoiner(",");
            sizes.forEach((id,n)->entries.add(id+"="+n));
            b.append(entries);
        }
        boolean separate=portrait!=board && !portrait.toString().equals(board.toString());
        if(separate || !board.slots.isEmpty())b.append('#').append(board);
        if(separate)b.append('#').append(portrait);
        if(v[SCALE]!=87 || v[PORTRAIT_SCALE]!=84)b.append('~').append(v[SCALE]);
        if(v[PORTRAIT_SCALE]!=84)b.append('~').append(v[PORTRAIT_SCALE]);
        return b.toString();
    }
}
