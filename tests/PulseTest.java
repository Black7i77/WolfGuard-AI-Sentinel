package studio.wolf.sentinel;
public class PulseTest {
 public static void main(String[] args){
   for(int j=0;j<3;j++){
     Pulse p=new Pulse();
     long[] c={0,0,0};
     for(int i=0;i<=30;i++){
       c[0]+=2;
       if(p.observe(i*1000,c))throw new AssertionError();
     }
     c[j]+=50;
     if(!p.observe(31000,c)||p.alerts!=1)throw new AssertionError();
     System.out.println(p.status());
     c[j]+=100;
     if(p.observe(41000,c)||p.observe(42000,0,0,0))throw new AssertionError();
   }
 }
}
