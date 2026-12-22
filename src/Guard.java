package studio.wolf.sentinel;
import studio.wolf.sentinelai.R;

import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.os.*;
import java.util.*;

public final class Guard extends VpnService {
  static final int OFF = 0, FILTER = 1, APPS = 2, PAUSE = 3;
  static final String[] labels = {"Off", "Port firewall", "App isolation", "Network pause"};
  static volatile int mode = OFF;
  static volatile String error = "", data = "";
  static volatile long started;
  static volatile int total;
  private ParcelFileDescriptor tun;
  private final Handler handler = new Handler(Looper.getMainLooper());

  private static native boolean attachTun(int fd, String rules);

  private static native void detachTun();

  private static native String snapshot();

  static native boolean checkRules(String rules);

  static native String inspect(String command);

  static Pulse model=new Pulse();
  long lastNotice;
  void analyze(){
    long now=SystemClock.elapsedRealtime();
    String[] v=data.split("\n",2)[0].split(",");
    if(!model.observe(now,Long.parseLong(v[0]),Long.parseLong(v[1]),Long.parseLong(v[2])))return;
    if(lastNotice!=0 && now-lastNotice<60000)return;
    NotificationManager nm=getSystemService(NotificationManager.class);
    if(!nm.areNotificationsEnabled())return;
    try {
      nm.createNotificationChannel(new NotificationChannel("spikes","Traffic spikes",NotificationManager.IMPORTANCE_DEFAULT));
      nm.notify(43,new Notification.Builder(this,"spikes").setSmallIcon(R.drawable.shield)
        .setContentTitle("Unusual traffic • Review in Sentinel")
        .setContentText(model.latest).setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(this,1,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE)).build());
      lastNotice=now;
    } catch(SecurityException ignored){}
  }

  private final Runnable update =
      new Runnable() {
        public void run() {
          if (mode == OFF) return;
          data = snapshot();
          if (data.isEmpty()) {
            end("VPN connection ended. Filtering has stopped.");
            return;
          }
          if(mode==FILTER) analyze();
          handler.postDelayed(this, 1000);
        }
      };

  private static final String STOP = "stop";

  static Intent stopIntent(Context context) {
    return new Intent(context, Guard.class).setAction(STOP);
  }

  private Notification notice(int m) {
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("guard", "Firewall status", NotificationManager.IMPORTANCE_LOW));
    int f = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, Main.class), f);
    PendingIntent stop = PendingIntent.getService(this, 2, stopIntent(this), f);
    return new Notification.Builder(this, "guard")
        .setSmallIcon(R.drawable.shield)
        .setContentTitle("Sentinel  •  " + labels[m])
        .setOngoing(true)
        .setContentText(
            m == PAUSE
                ? "VPN traffic blocked. Stop to restore access."
                : "Local VPN running. Tap for session details.")
        .setContentIntent(open)
        .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
        .build();
  }

  public int onStartCommand(Intent i, int flags, int id) {
    if (i == null || STOP.equals(i.getAction())) {
      end("");
      return START_NOT_STICKY;
    }
    if (mode != OFF) return START_NOT_STICKY;
    int m = i.getIntExtra("mode", 0);
    if (m < 1 || m > 3) {
      stopSelf();
      return START_NOT_STICKY;
    }
    error = "";
    try {
      startForeground(42, notice(m));
      System.loadLibrary("sentinel");
      Builder b =
          new Builder()
              .setSession("Sentinel • " + labels[m])
              .setMtu(1500)
              .addAddress("10.93.0.1", 32)
              .addAddress("fd42:573a:1::1", 128)
              .addRoute("0.0.0.0", 0)
              .addRoute("::", 0)
              .setBlocking(false);
      SharedPreferences p = getSharedPreferences("policy", 0);
      String rules = "drop";
      total = 0;
      if (m == FILTER) {
        // Outbound relay sockets must use the underlying network.
        b.addDisallowedApplication(getPackageName());
        Set<String> ports = p.getStringSet("ports", Main.defaults());
        if (ports.isEmpty()) throw new IllegalArgumentException();
        total = ports.size();
        rules = String.join(",", ports);
      } else if (m == APPS) {
        Set<String> selected = p.getStringSet("apps", Collections.emptySet());
        if (selected.isEmpty()) throw new IllegalArgumentException();
        for (String pkg : selected) {
          b.addAllowedApplication(pkg);
          total++;
        }
      }
      tun = b.establish();
      if (tun == null || !attachTun(tun.getFd(), rules)) throw new IllegalStateException();
      started = SystemClock.elapsedRealtime();
      model=new Pulse(); lastNotice=0;
      mode = m;
      update.run();
    } catch (android.content.pm.PackageManager.NameNotFoundException ex) {
      end("An app was removed. Update your selection and try again.");
    } catch (Exception | LinkageError ex) {
      end(
          "Could not start the local VPN. Check Android VPN settings. ("
              + ex.getClass().getSimpleName()
              + ")");
    }
    return START_NOT_STICKY;
  }

  private void release() {
    handler.removeCallbacks(update);
    if (mode != OFF) {
      mode = OFF;
      detachTun();
    }
    if (tun != null) {
      try {
        tun.close();
      } catch (Exception ignored) {
      }
      tun = null;
    }
    model=new Pulse();
    getSystemService(NotificationManager.class).cancel(43);
    data = "";
    stopForeground(STOP_FOREGROUND_REMOVE);
  }

  private void end(String why) {
    error = why;
    release();
    stopSelf();
  }

  @Override
  public void onRevoke() {
    handler.post(() -> end("Android disconnected the VPN. Filtering has stopped."));
  }

  @Override
  public void onDestroy() {
    release();
    super.onDestroy();
  }
}
