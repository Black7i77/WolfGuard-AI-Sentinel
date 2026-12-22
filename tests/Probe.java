package studio.wolf.sentinel;
import java.io.*;
import java.net.*;
import android.system.*;
import java.lang.reflect.*;
import android.os.ParcelFileDescriptor;
public class Probe {
 public static void main(String[] args)throws Exception {
  System.load("/data/local/tmp/libsentinel.so");
  Method attach=Guard.class.getDeclaredMethod("attachTun",int.class,String.class);
  Method stats=Guard.class.getDeclaredMethod("snapshot");
  Method close=Guard.class.getDeclaredMethod("detachTun");
  for(Method m:new Method[]{attach,stats,close})m.setAccessible(true);
  FileDescriptor a=new FileDescriptor(),b=new FileDescriptor();
  Os.socketpair(OsConstants.AF_UNIX,OsConstants.SOCK_DGRAM,0,a,b);
  ParcelFileDescriptor p=ParcelFileDescriptor.dup(a);
  for(String mode:new String[]{"drop","tcp/23,udp/443","drop"}){
   if(!(boolean)attach.invoke(null,p.getFd(),mode))throw new Error("attach");
   // Test bytes are fed directly to the in-process VPN engine.
   byte[] pkt=new byte[]{69,0,0,32,0,0,0,0,64,17,0,0,10,93,0,1,(byte)192,0,2,25,88,1,1,(byte)187,0,12,0,0,1,2,3,4};
   int crc=0;
   for(int i=0;i<20;i+=2)crc+=((pkt[i]&255)<<8)|(pkt[i+1]&255);
   crc=~((crc&65535)+(crc>>16));pkt[10]=(byte)(crc>>8);pkt[11]=(byte)crc;
   Os.write(b,pkt,0,pkt.length);
   String result="";
   for(int i=0;i<50;i++){Thread.sleep(60);result=(String)stats.invoke(null);if(result.startsWith("0,1,0"))break;}
   System.out.println("MODE "+mode+" "+result);close.invoke(null);
   if(!result.startsWith("0,1,0")) throw new Error("unexpected counters");
  }
  System.out.println("JNI PASSED");
 }
}
