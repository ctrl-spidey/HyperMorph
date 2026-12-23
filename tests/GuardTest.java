package dev.spider.hypermorph;
public class GuardTest {
 public static void main(String[] args) {
  assert Guard.next(0,100,0)==1;
  assert Guard.next(100,200,1)==2;
  assert Guard.next(200,300,2)==3;
  assert Guard.next(300,90000,3)==3;
  assert Guard.next(200,90000,2)==1;
  assert Guard.next(500,10,2)==1;
  for(int d=120;d<=550;d++){
   float previous=0;
   for(int i=0;i<=d;i++){
    float s=Guard.scale(i,d);
    assert s>=previous && s<=1 && s>=.935f;
    previous=s;
   }
   assert previous==1;
  }
  System.out.println("Guard and animation checks passed");
 }
}
