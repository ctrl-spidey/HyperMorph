package dev.spider.hypermorph;

import android.graphics.*;

/** Four fixed cells in a 556 by 520 design grid. Keep the separator circular. */
final class ImmersiveDigits {
    static void add(Path out,String time,float cx,float top,float width,float height){
        out.setFillType(Path.FillType.EVEN_ODD);
        float sx=width/556, sy=height/520;
        for(int i=0;i<4;i++){
            Path p=glyph(time.charAt(i<2?i:i+1));
            Matrix m=new Matrix();
            m.setScale(sx,sy);
            m.postTranslate(cx-width/2+(i*124+(i>=2?60:0)+7)*sx,top);
            out.addPath(p,m);
        }
        for(int y:new int[]{138,380})out.addCircle(cx,top+y*sy,14*Math.min(sx,sy),Path.Direction.CW);
    }
    private static Path loop(float y,float bottom){
        Path p=new Path();
        p.setFillType(Path.FillType.EVEN_ODD);
        p.addRoundRect(1,y,109,bottom,54,66,Path.Direction.CW);
        p.addRoundRect(40,y+7,70,bottom-7,15,36,Path.Direction.CCW);
        return p;
    }
    private static Path glyph(char digit){
        Path p=new Path();
        switch(digit){
            case '0':return loop(0,520);
            case '1':
                p.moveTo(2,89);p.lineTo(42,2);p.lineTo(71,2);p.lineTo(71,491);
                p.quadTo(71,512,91,512);p.lineTo(104,512);p.lineTo(104,519);p.lineTo(6,519);p.lineTo(6,512);
                p.quadTo(35,514,35,493);p.lineTo(35,40);p.lineTo(7,94);break;
            case '2':
                p.moveTo(1,107);p.lineTo(1,70);p.cubicTo(1,-22,108,-25,108,65);
                p.lineTo(108,148);p.cubicTo(108,240,18,324,10,483);
                p.lineTo(98,483);p.lineTo(103,457);p.lineTo(109,457);p.lineTo(109,518);
                p.lineTo(0,518);p.cubicTo(0,322,70,261,70,140);p.lineTo(70,50);
                p.cubicTo(70,-16,9,-4,9,72);p.lineTo(9,107);break;
            case '3':
                p.moveTo(4,2);p.lineTo(109,2);p.lineTo(48,243);
                p.quadTo(109,230,109,314);p.lineTo(109,447);p.cubicTo(109,546,2,546,2,440);
                p.lineTo(2,397);p.lineTo(9,397);p.cubicTo(6,534,71,539,71,465);
                p.lineTo(71,298);p.quadTo(71,234,37,260);p.lineTo(91,30);
                p.lineTo(14,30);p.lineTo(9,89);p.lineTo(3,89);break;
            case '4':
                p.moveTo(36,2);p.lineTo(74,2);p.lineTo(7,341);p.lineTo(55,341);p.lineTo(55,180);
                p.lineTo(92,180);p.lineTo(92,341);p.lineTo(115,341);p.lineTo(113,357);p.lineTo(92,357);
                p.lineTo(92,495);p.quadTo(92,513,115,512);p.lineTo(115,519);p.lineTo(30,519);
                p.lineTo(30,512);p.quadTo(55,513,55,495);p.lineTo(55,357);p.lineTo(-3,357);break;
            case '5':
                p.moveTo(6,2);p.lineTo(106,2);p.lineTo(103,36);p.lineTo(15,36);p.lineTo(12,214);
                p.quadTo(109,166,109,282);p.lineTo(109,449);p.cubicTo(109,547,1,542,1,445);
                p.lineTo(1,408);p.lineTo(9,408);p.cubicTo(5,530,71,544,71,459);
                p.lineTo(71,266);p.quadTo(71,183,3,232);break;
            case '6':case '9':
                p=loop(209,520);
                Path stem=new Path();stem.moveTo(1,286);stem.lineTo(1,76);
                stem.cubicTo(1,-25,108,-28,108,79);stem.lineTo(108,112);stem.lineTo(101,112);
                stem.cubicTo(103,-8,40,-24,40,58);stem.lineTo(40,284);stem.close();
                p.op(stem,Path.Op.UNION);
                if(digit=='9'){Matrix m=new Matrix();m.setRotate(180,55,260);p.transform(m);}
                return p;
            case '7':
                p.moveTo(2,2);p.lineTo(110,2);p.lineTo(55,518);p.lineTo(14,518);
                p.lineTo(97,35);p.lineTo(13,35);p.lineTo(8,92);p.lineTo(2,92);break;
            case '8':p=loop(0,246);p.addPath(loop(246,520));return p;
            default:throw new IllegalArgumentException("Expected ASCII digit");
        }
        p.close();return p;
    }
}
