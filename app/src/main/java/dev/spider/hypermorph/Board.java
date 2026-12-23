package dev.spider.hypermorph;

import java.util.*;

/** Layout is independent of the host's QS list. Each entry owns a rectangular slot. */
final class Board {
    static final class Slot {
        final String id;
        final int w,h,glass,tint,shape;
        final boolean hidden;
        Slot(String id,int w,int h,boolean hidden){
            this(id,w,h,hidden,0,0,0);
        }
        Slot(String id,int w,int h,boolean hidden,int glass,int tint,int shape){
            this.glass=glass;this.tint=tint;this.shape=shape;
            this.id=id;this.w=Math.max(1,Math.min(4,w));this.h=Math.max(1,Math.min(4,h));this.hidden=hidden;
        }
        Slot with(Slot other){return new Slot(other.id,w,h,hidden,other.glass,other.tint,other.shape);}
    }
    static final Board EMPTY=new Board(List.of());
    final List<Slot> slots;
    private Board(List<Slot> slots){this.slots=List.copyOf(slots);}
    static Board read(String wire){
        ArrayList<Slot> slots=new ArrayList<>();
        HashSet<String> ids=new HashSet<>();
        if(wire.isEmpty() || wire.length()>8192)return EMPTY;
        for(String s:wire.split(",")){
            if(s.length()<4 || s.length()>191 || slots.size()>=100)return EMPTY;
            String[] parts=s.substring(3).split(":",-1);
            String id=parts[0];
            if(id.length()>180)return EMPTY;
            int glass=0,tint=0,shape=0;
            if(parts.length!=1){
                if(parts.length!=4 || !parts[1].matches("[0-3]") || !parts[2].matches("[0-5]") || !parts[3].matches("[0-2]"))return EMPTY;
                glass=parts[1].charAt(0)-48;tint=parts[2].charAt(0)-48;shape=parts[3].charAt(0)-48;
            }
            int w=s.charAt(1)-'0',h=s.charAt(2)-'0';
            if(!ids.add(id) || !id.matches("[@a-zA-Z0-9_.$()/+-]+") || w<1 || w>4 || h<1 || h>4 ||
                (s.charAt(0)!='+' && s.charAt(0)!='-'))return EMPTY;
            slots.add(new Slot(id,w,h,s.charAt(0)=='-',glass,tint,shape));
        }
        return new Board(slots);
    }
    public String toString(){
        StringJoiner out=new StringJoiner(",");
        for(Slot s:slots)out.add((s.hidden?"-":"+")+s.w+s.h+s.id+((s.glass|s.tint|s.shape)==0?"":":"+s.glass+":"+s.tint+":"+s.shape));
        return out.toString();
    }
    Slot get(String id){
        for(Slot s:slots)if(s.id.equals(id))return s;
        return null;
    }
    Board resolve(List<Slot> available){
        LinkedHashMap<String,Slot> pool=new LinkedHashMap<>();
        for(Slot s:available)pool.put(s.id,s);
        ArrayList<Slot> result=new ArrayList<>();
        for(Slot s:slots)if(pool.remove(s.id)!=null)result.add(s);
        result.addAll(pool.values());
        return new Board(result);
    }
    Board style(String id,int glass,int tint,int shape){
        Slot s=get(id);
        if(s==null || glass<0 || glass>3 || tint<0 || tint>5 || shape<0 || shape>2)return this;
        ArrayList<Slot> next=new ArrayList<>(slots);
        next.set(next.indexOf(s),new Slot(id,s.w,s.h,s.hidden,glass,tint,shape));
        return new Board(next);
    }
    Board size(String id,int w,int h){
        ArrayList<Slot> next=new ArrayList<>(slots);
        Slot s=get(id);
        if(s==null)return this;
        next.set(next.indexOf(s),new Slot(id,w,h,s.hidden,s.glass,s.tint,s.shape));
        return new Board(next);
    }
    Board visibility(String id,boolean show){
        Slot s=get(id);
        if(s==null || s.hidden!=show)return this;
        if(!show && slots.stream().filter(v->!v.hidden).count()<2)return this;
        ArrayList<Slot> next=new ArrayList<>(slots);
        next.set(next.indexOf(s),new Slot(id,s.w,s.h,!show,s.glass,s.tint,s.shape));
        return new Board(next);
    }
    Board exchange(String a,String b,boolean swap){
        Slot from=get(a),to=get(b);
        if(from==null || to==null || from==to)return this;
        ArrayList<Slot> next=new ArrayList<>(slots);
        int i=next.indexOf(from),j=next.indexOf(to);
        if(swap){
            next.set(i,from.with(to));next.set(j,to.with(from));
        }else{
            next.remove(i);next.add(j,from);
        }
        return new Board(next);
    }
    // First-fit packing lets a short item occupy the space beside a tall one.
    Map<String,Integer> pack(){
        Map<String,Integer> places=new LinkedHashMap<>();
        int[] used=new int[slots.size()*4+4];
        for(Slot s:slots){
            if(s.hidden)continue;
            search:for(int cell=0;;cell++){
                int x=cell%4,y=cell/4;
                if(x+s.w>4)continue;
                int mask=((1<<s.w)-1)<<x;
                for(int r=y;r<y+s.h;r++)if((used[r]&mask)!=0)continue search;
                for(int r=y;r<y+s.h;r++)used[r]|=mask;
                places.put(s.id,cell);break;
            }
        }
        return places;
    }
}
