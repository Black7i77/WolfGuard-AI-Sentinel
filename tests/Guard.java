package studio.wolf.sentinel;
// Host harness only. A local datagram socket stands in for Android's tunnel.
public class Guard {
 static native boolean attachTun(int fd,String rules);
 static native void detachTun();
 static native String snapshot();
 static native String inspect(String command);
 static native boolean checkRules(String rules);
 public static void main(String[] args){
   System.load(args[0]);
   int fd=Integer.parseInt(args[1]);
   String rules="tcp/21,tcp/23,tcp/445,tcp/3389,udp/3389";
   for(int i=0;i<50;i++){
     if(!attachTun(fd,rules)||!checkRules(rules)||checkRules("tcp/1234")||!snapshot().startsWith("0,0,0")||!inspect("start").contains("true"))throw new AssertionError();
     detachTun();
     if(!snapshot().isEmpty()||checkRules(rules))throw new AssertionError();
   }
   System.out.println("50 JNI lifecycle checks passed");
 }
}
