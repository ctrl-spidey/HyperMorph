package dev.spider.hypermorph;
import static dev.spider.hypermorph.CentreProfile.*;
public class CentreTest {
    public static void main(String[] args){
        CentreProfile color=read(COLOR);
        assert color.color() && color.expanded("mute") && !color.expanded("bt");
        assert read(color.toString()).color() && !color.change(ON,0).color();
        assert !color.toggle("flashlight").color();
        CentreProfile p=read(DEFAULT);
        assert fits(2,2,4) && fits(3,1,4);
        assert !fits(3,2,4) && !fits(-1,1,4) && !fits(0,0,4);
        assert p.enabled() && p.expanded("bt") && !p.expanded("airplane");
        assert DEFAULT.equals(p.toString());
        assert !read(null).enabled() && !read("1:0:2").enabled();
        assert !read("1:0:2:1:1:0:0:z:bt").enabled();
        assert !read(DEFAULT+" ".repeat(8500)).enabled();
        assert p.change(GRID,1).expanded("bt")==false;
        assert p.change(GRID,2).expanded("airplane");
        java.util.List<String> tiles=java.util.List.of("bt","hotspot","airplane");
        CentreProfile custom=p.change(GRID,2).toggle("bt",tiles);
        assert !custom.expanded("bt") && custom.expanded("hotspot") && custom.expanded("airplane");
        custom=p.change(GRID,1).toggle("bt",tiles);
        assert custom.expanded("bt") && !custom.expanded("hotspot");
        assert !slot(0).equals(slot(1)) && !slot(1).equals(KEY);
        String spec="custom(com.sample/.Tiles$Light)";
        CentreProfile q=p.toggle(spec).toggle("bt").change(GAP,-99).change(TONE,77);
        assert !p.expanded(spec)&&p.expanded("bt");
        assert q.get(GAP)==2&&q.get(TONE)==4;
        assert read(q.toString()).expanded(spec) && !q.expanded("bt");
        assert !q.change(ON,0).expanded(spec);
        assert !q.toggle("a,bt").expanded("bt");
        assert read(q.toString()).toString().equals(q.toString());
        for(int i=0;i<160;i++)q=q.toggle("s"+i);
        assert q.wide.size()==48;
        CentreProfile edited=color.resize("hotspot",3).resize(spec,4).move(tiles,"bt","airplane");
        assert edited.color() && edited.span(spec)==4 && edited.span("hotspot")==3;
        assert edited.resize("mute",4).span("mute")==2;
        assert edited.order.equals(java.util.List.of("hotspot","airplane","bt"));
        assert edited.toString().equals(read(edited.toString()).toString());
        assert edited.change(ON,0).span(spec)==1 && edited.change(TONE,1).span(spec)==4;
        assert edited.resize("hotspot",1).span("hotspot")==1;
        assert edited.resetTiles().toString().equals(COLOR);
        assert edited.move(tiles,"missing","airplane")==edited;
        assert edited.resize("bad|id",3)==edited && edited.resize("bt",5)==edited;
        assert read(COLOR+"|bt,bt|bt=0,cell=9,airplane=3").span("airplane")==3;
        assert read(COLOR+"|bt,bt|bt=0,cell=9,airplane=3").span("bt")==1;
        java.util.List<String> realGrid=java.util.List.of("cell","hotspot","airplane","flashlight","screenshot",spec);
        for(int width=1;width<=4;width++){
            CentreProfile result=color.resize("cell",width).move(realGrid,"flashlight","hotspot");
            CentreProfile saved=read(result.toString());
            assert saved.order.get(1).equals("flashlight") && saved.span("cell")==width;
            assert saved.span("mute")==2 && saved.resetTiles().toString().equals(COLOR);
            assert read(saved.toString()).toString().equals(saved.toString());
        }
        Board b=Board.read("+22wifi,+11bt,+11mute,+11@hub,+11@volume,+11@light,+22@player");
        assert b.pack().get("wifi")==0 && b.pack().get("@hub")==6;
        b=b.exchange("wifi","mute",true);
        assert b.get("mute").w==2 && b.get("wifi").h==1;
        b=b.visibility("mute",false).exchange("wifi","mute",true);
        assert b.get("wifi").hidden && !b.get("mute").hidden;
        assert b.visibility("wifi",true).pack().containsKey("wifi");
        assert Board.read("+11bt,+11bt")==Board.EMPTY && Board.read("+33#")==Board.EMPTY;
        assert Board.read("+11@hub").visibility("@hub",false).get("@hub").hidden==false;
        Board fixed=Board.read("+21wifi,+21cell,+22@player,+12@light,+21bt,+12@volume,+21hotspot,+11airplane,+11mute,+11@hub,+11flashlight");
        for(Board.Slot a:fixed.slots)for(Board.Slot z:fixed.slots){
            Board swapped=fixed.exchange(a.id,z.id,true);
            assert swapped.pack().get(z.id).equals(fixed.pack().get(a.id));
            assert swapped.get(z.id).w==a.w && swapped.get(z.id).h==a.h;
            for(Board.Slot s:fixed.slots)if(s!=a && s!=z)
                assert fixed.pack().get(s.id).equals(swapped.pack().get(s.id));
            assert swapped.exchange(z.id,a.id,true).toString().equals(fixed.toString());
        }
        CentreProfile both=read(COLOR+"#"+fixed);
        assert both.get(SCALE)==87 && both.boardFor(true).toString().equals(fixed.toString());
        assert both.change(SCALE,20).get(SCALE)==80 && both.change(SCALE,200).get(SCALE)==100;
        Board styled=fixed.style("@volume",2,5,1).size("@volume",2,1).exchange("@volume","wifi",true);
        assert styled.get("@volume").tint==5 && styled.get("wifi").glass==0;
        assert styled.visibility("@volume",false).get("@volume").shape==1;
        assert Board.read("+11foo:4:2:0").slots.isEmpty();
        CentreProfile split=read(both.change(SCALE,91).layout(styled,true).toString());
        assert split.get(PORTRAIT_SCALE)==84;
        CentreProfile vertical=read(split.change(PORTRAIT_SCALE,82).toString());
        assert vertical.get(PORTRAIT_SCALE)==82 && vertical.get(SCALE)==91;
        assert vertical.change(PORTRAIT_SCALE,84).toString().equals(split.toString());
        assert read(color.change(PORTRAIT_SCALE,100).toString()).get(SCALE)==87;
        assert split.get(SCALE)==91 && split.boardFor(true).toString().equals(styled.toString());
        assert split.boardFor(false).toString().equals(fixed.toString());
        assert read(split.layout(Board.EMPTY,false).toString()).portrait.get("@volume").glass==2;
        assert both.layout(styled,true).layout(fixed,true).toString().equals(both.toString());
        java.util.Random rand=new java.util.Random(12);
        for(int i=0;i<1000;i++){
            Board.Slot s=b.slots.get(rand.nextInt(b.slots.size()));
            b=b.size(s.id,1+rand.nextInt(4),1+rand.nextInt(4));
            b=b.exchange(s.id,b.slots.get(rand.nextInt(b.slots.size())).id,rand.nextBoolean());
            java.util.BitSet occupied=new java.util.BitSet();
            var packed=b.pack();
            for(Board.Slot a:b.slots){
                if(a.hidden){assert !packed.containsKey(a.id);continue;}
                int at=packed.get(a.id);
                assert at%4+a.w<=4;
                for(int r=0;r<a.h;r++)for(int col=0;col<a.w;col++){
                    int index=at+r*4+col;
                    assert !occupied.get(index);occupied.set(index);
                }
            }
            assert read(color.layout(b).toString()).board.toString().equals(b.toString());
        }
        System.out.println("Centre profile and 1,000 two-dimensional layouts passed");
    }
}
