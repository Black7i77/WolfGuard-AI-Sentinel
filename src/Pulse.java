package studio.wolf.sentinel;

import java.util.Locale;

// Online Gaussian model per counter, with bounded influence from bursts.
final class Pulse {
  private final double[] mean=new double[3], variance=new double[3];
  private final double[] floor={15,6,5};
  private final String[] names={"New relays","Blocked attempts","Setup failures"};
  private long[] last;
  private long time;
  int samples,alerts;
  String latest="";
  boolean observe(long now, long... counters) {
    long elapsed=now-time;
    long[] old=last;
    last=counters.clone();
    time=now;
    if(old==null || elapsed<500 || elapsed>3500) return false;
    for(int i=0;i<3;i++) if(counters[i]<old[i]) return false;
    double best=4;
    String reason="";
    for(int i=0;i<3;i++){
      double rate=1000.0*(counters[i]-old[i])/elapsed;
      double sigma=Math.sqrt(variance[i]+1);
      double delta=rate-mean[i];
      if(samples>=30 && rate>=floor[i] && delta/sigma>best){
        best=delta/sigma;
        reason=String.format(Locale.US,"%s rose to %.1f/s (usual %.1f/s)",names[i],rate,mean[i]);
      }
      double weight=1.0/Math.min(60,samples+1);
      if(samples>=30) delta=Math.min(delta,3*sigma);
      mean[i]+=weight*delta;
      variance[i]=(1-weight)*(variance[i]+weight*delta*delta);
    }
    samples++;
    if(reason.isEmpty()) return false;
    latest=reason;
    alerts++;
    return true;
  }
  String status(){
    if(samples<30) return "Learning your traffic   ·   "+samples+" / 30 samples";
    return alerts==0 ? "Monitoring   ·   No spikes flagged" :
      "Flagged intervals   ·   "+alerts+"\nLast signal   ·   "+latest;
  }
}
