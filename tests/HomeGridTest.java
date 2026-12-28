package dev.spider.hypermorph.fx;

import java.util.Arrays;
import java.util.Random;

import static dev.spider.hypermorph.fx.FreeGridMath.*;

public class HomeGridTest {
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void verify(int cols, int rows, int[][] original, int[] sizes, int[][] pos) {
        boolean[][] used = new boolean[rows][cols];
        for (int i = 0; i < pos.length; i++) {
            int w = sizes[i] < 0 ? original[i][2] : spanX(sizes[i]);
            int h = sizes[i] < 0 ? original[i][3] : spanY(sizes[i]);
            int x = pos[i][0], y = pos[i][1];
            check(x >= 0 && y >= 0 && x+w <= cols && y+h <= rows, "outside");
            for (int r = y; r < y+h; r++) for (int c = x; c < x+w; c++) {
                check(!used[r][c], "collision");
                used[r][c] = true;
            }
        }
    }

    public static void main(String[] args) {
        int[][] mixed = {{0,0,1,1}, {1,0,1,1}, {0,1,2,1}, {3,1,1,1}};
        int[] one = {SIZE_2X2,-1,-1,-1};
        int[][] first = PagePlanner.plan(4,2,mixed,one);
        check(first != null, "icon first");
        verify(4,2,mixed,one,first);
        int[][] second = PagePlanner.plan(4,2,new int[][]{mixed[0],mixed[2],mixed[1],mixed[3]},one);
        check(second != null && Arrays.equals(first[1],second[2]) && Arrays.equals(first[2],second[1]),"order dependent");
        int[][] two = {{0,0,1,1},{2,0,1,1},{1,0,1,1},{3,0,1,1}};
        int[] groups = {SIZE_2X1,SIZE_2X1,-1,-1};
        verify(4,2,two,groups,PagePlanner.plan(4,2,two,groups));
        check(PagePlanner.plan(4,1,two,groups) == null, "full grid");
        check(PagePlanner.plan(4,3,two,new int[]{SIZE_4X2,SIZE_1X1,-1,-1}) == null,"overlap pinned");
        int[][] edge = {{5,3,1,1},{4,2,1,1}};
        int[][] moved = PagePlanner.plan(6,4,edge,new int[]{SIZE_4X2_DENSE,-1});
        check(Arrays.equals(moved[0],new int[]{2,2}) && edge[0][0]==5 && edge[0][1]==3,"edge");
        check(capacity(SIZE_2X1)==3 && capacity(SIZE_1X2)==3 && capacity(SIZE_2X2_DENSE)==9
            && capacity(SIZE_4X2)==10 && capacity(SIZE_4X2_DENSE)==18,"density");
        check(snap(2,2,SIZE_1X1,true)==SIZE_2X2_DENSE && snap(4,2,SIZE_2X2_DENSE,true)==SIZE_4X2_DENSE,"retain density");
        check(snap(1.58f,1,SIZE_1X1,false)==SIZE_1X1,"hysteresis");
        check(!overlaps(150,0,200,200,0,0,200,200) && overlaps(149,0,200,200,0,0,200,200),"strict 25%");
        check(!overlaps(0,0,0,200,0,0,200,200),"empty");
        check(Math.abs(friction(-200,90)+30)<0.001 && friction(5,0)==0 && friction(Float.NaN,90)==0,"friction");
        check(flip(0,-80,0,300,240,2) && !flip(0,20,0,300,240,2),"distance");
        check(flip(0,-15,-1250,300,240,2) && !flip(0,15,1250,300,240,2)
            && !flip(0,-15,1800,300,240,2),"directional velocity");

        StackOrder stack = new StackOrder("14,13,14,invalid",1,Long.MIN_VALUE);
        check(stack.top==14 && stack.members.size()==3,"legacy");
        check(stack.add(~145L) && !stack.add(~145L), "duplicate");
        stack.move(3,0);
        check(stack.top==~145L && stack.encode(true).equals("14,13"),"host ownership");
        stack = new StackOrder(stack.encode(false),0,stack.top);
        check(stack.top==~145L && stack.members.get(0)==~145L,"restored");
        stack.remove(13);
        check(stack.top==~145L,"top identity");
        stack.remove(~145L);
        check(stack.top==0 && stack.members.size()==2,"successor");
        stack.remove(14);
        check(stack.members.size()==1 && stack.top==0, "dissolve");
        for (int i=1;i<=9;i++) check(stack.add(i),"capacity");
        check(!stack.add(10) && stack.members.size()==10,"over capacity");

        Random random = new Random(35);
        for (int trial=0;trial<2000;trial++) {
            int n=1+random.nextInt(24);
            int[][] items=new int[n][4];
            int[] sizes=new int[n];
            Arrays.fill(sizes,-1);
            int size = PRESETS[random.nextInt(PRESETS.length)];
            sizes[0]=size;
            for (int i=0;i<n;i++) items[i]=new int[]{i%6,i/6,1,1};
            int[][] plan=PagePlanner.plan(6,4,items,sizes);
            check((plan!=null)==(n-1+spanX(size)*spanY(size)<=24),"capacity trial "+trial);
            if (plan!=null) verify(6,4,items,sizes,plan);
        }
        System.out.println("HomeGridTest passed, including 2000 page layouts");
    }
}
