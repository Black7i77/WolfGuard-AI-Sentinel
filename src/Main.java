package studio.wolf.sentinel;
import studio.wolf.sentinelai.R;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class Main extends Activity {
  static final int BG = 0xff090f18,
      PANEL = 0xff111e2c,
      BORDER = 0xff243547,
      INK = 0xfff0f6fc,
      SUB = 0xffa1b4c8,
      MINT = 0xff64caff,
      AMBER = 0xffffc47a,
      RED = 0xffff928d,
      BLUE = 0xff94c8ff;
  static final String[][] BUILTIN = {
    {"tcp/21", "FTP control"}, {"tcp/23", "Telnet"}, {"tcp/445", "SMB file sharing"},
    {"tcp/3389", "Remote Desktop"}, {"udp/3389", "Remote Desktop"}, {"tcp/25", "Mail relay"},
    {"tcp/80", "HTTP"}, {"udp/443", "QUIC / HTTP/3"}
  };

  static Set<String> defaults() {
    return new HashSet<>(Arrays.asList("tcp/21", "tcp/23", "tcp/445"));
  }

  LinearLayout root, body, nav;
  ScrollView scroll;
  TextView metrics, events, signal;
  int tab = 0, shown = -1, pending = 0;
  String shownError = "";
  SharedPreferences prefs;
  Set<String> ports, apps;
  Handler handler = new Handler(Looper.getMainLooper());
  final Runnable pulse =
      new Runnable() {
        public void run() {
          if (shown != Guard.mode || !shownError.equals(Guard.error)) render();
          stats();
          handler.postDelayed(this, 800);
        }
      };

  int dp(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  LinearLayout box(boolean row) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(row ? 0 : 1);
    if (row) v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  GradientDrawable shape(int color, int edge, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(radius));
    if (edge != 0) g.setStroke(dp(1), edge);
    return g;
  }

  TextView text(String str, int size, int color, boolean strong) {
    TextView t = new TextView(this);
    t.setText(str);
    t.setTextColor(color);
    t.setTextSize(size);
    t.setTypeface(Typeface.create(strong ? "sans-serif-medium" : "sans-serif", 0));
    t.setLineSpacing(dp(2), 1);
    t.setIncludeFontPadding(false);
    return t;
  }

  void add(LinearLayout parent, View v, int top) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(top);
    parent.addView(v, p);
  }

  void flex(LinearLayout parent, View v) {
    parent.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
  }

  TextView label(String s, int color) {
    TextView t = text(s, 11, color, true);
    t.setLetterSpacing(.13f);
    return t;
  }

  void section(String title) {
    add(body, label(title, SUB), 23);
  }

  LinearLayout card() {
    LinearLayout c = box(false);
    c.setPadding(dp(16), dp(15), dp(16), dp(15));
    c.setBackground(shape(PANEL, BORDER, 18));
    add(body, c, 10);
    return c;
  }

  TextView button(String s, int c, boolean fill, Runnable click) {
    TextView t = text(s, 15, fill ? BG : c, true);
    t.setGravity(Gravity.CENTER);
    t.setMinHeight(dp(48));
    t.setPadding(dp(10), dp(8), dp(10), dp(8));
    t.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33438e91),
            shape(fill ? c : 0xff192c3d, fill ? 0 : BORDER, 13),
            null));
    t.setFocusable(true);
    t.setOnClickListener(v -> click.run());
    return t;
  }

  void alert(String title, String msg) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(msg)
        .setPositiveButton("Close", null)
        .show();
  }

  void message(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  void open(Intent i) {
    try {
      startActivity(i);
    } catch (Exception e) {
      alert(
          "Unable to open",
          "Check that a compatible app is installed.\n" + (i.getData() == null ? "" : i.getData()));
    }
  }

  void web(String u) {
    open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/" + u)));
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (state != null) {
      tab = state.getInt("tab");
      pending = state.getInt("pending");
    }
    prefs = getSharedPreferences("policy", 0);
    ports = new HashSet<>(prefs.getStringSet("ports", defaults()));
    apps = new HashSet<>(prefs.getStringSet("apps", Collections.emptySet()));
    root = box(false);
    root.setBackgroundColor(BG);
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setDecorFitsSystemWindows(false);
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            Insets a =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            v.setPadding(a.left, a.top, a.right, a.bottom);
            return WindowInsets.CONSUMED;
          });
    }
    LinearLayout head = box(true);
    head.setPadding(dp(19), dp(14), dp(19), dp(12));
    ImageView icon = new ImageView(this);
    icon.setImageResource(R.drawable.mark);
    head.addView(icon, dp(36), dp(36));
    TextView brand = text("  WolfGuard AI", 20, INK, true);
    flex(head, brand);
    TextView info = label("v1.1.0", BLUE);
    info.setGravity(Gravity.CENTER);
    info.setMinHeight(dp(48));
    info.setContentDescription("About WolfGuard Sentinel version 1.1.0");
    info.setOnClickListener(v -> about());
    head.addView(info);
    add(root, head, 0);
    scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    body = box(false);
    body.setPadding(dp(18), 0, dp(18), dp(22));
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    nav = box(true);
    nav.setBackgroundColor(PANEL);
    nav.setPadding(dp(7), dp(7), dp(7), dp(7));
    add(root, nav, 0);
    setContentView(root);
    render();
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putInt("tab", tab);
    b.putInt("pending", pending);
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (tab == 3) render();
    handler.removeCallbacks(pulse);
    pulse.run();
  }

  @Override
  protected void onPause() {
    endView();
    handler.removeCallbacks(pulse);
    super.onPause();
  }

  void jump(int n) {
    tab = n;
    render();
    scroll.scrollTo(0, 0);
  }

  void render() {
    endView();
    shown = Guard.mode;
    shownError = Guard.error;
    metrics = events = signal = null;
    nav.removeAllViews();
    body.removeAllViews();
    String[] tabs = {"Sentinel", "Rules", "Security", "Sniff"};
    for (int j = 0; j < 4; j++) {
      final int n = j;
      TextView t = button(tabs[j], j == tab ? MINT : SUB, false, () -> jump(n));
      t.setTextSize(13);
      t.setPadding(dp(2), dp(6), dp(2), dp(6));
      if (j != tab) t.setBackground(null);
      flex(nav, t);
    }
    if (tab == 0) home();
    else if (tab == 1) rules();
    else if (tab == 2) security();
    else sniff();
  }

  class Beacon extends View {
    Beacon() {
      super(Main.this);
    }

    @Override
    protected void onMeasure(int w, int h) {
      setMeasuredDimension(MeasureSpec.getSize(w), dp(122));
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float x = getWidth() / 2f, y = getHeight() / 2f;
      canvas.translate(x, y);
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      int color = shown == 3 ? AMBER : shown == 0 ? BLUE : MINT;
      p.setShader(
          new RadialGradient(
              0, 0, dp(103), (color & 0xffffff) | 0x31000000, 0, Shader.TileMode.CLAMP));
      canvas.drawCircle(0, 0, dp(104), p);
      p.setShader(null);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(dp(1));
      p.setColor(0xff294456);
      canvas.drawCircle(0, 0, dp(44), p);
      canvas.drawCircle(0, 0, dp(57), p);
      for (int a = 0; a < 60; a++) {
        p.setColor(a % 5 == 0 ? color : 0xff426177);
        canvas.drawLine(0, dp(50), 0, dp(a % 5 == 0 ? 56 : 52), p);
        canvas.rotate(6);
      }
      if(shown==1){
        canvas.save();
        canvas.rotate((SystemClock.elapsedRealtime()%4000)*0.09f);
        p.setShader(new SweepGradient(0,0,new int[]{0,0,0x994eb9ff},new float[]{0,.75f,1}));
        p.setStrokeWidth(dp(6));
        canvas.drawCircle(0,0,dp(39),p);
        p.setShader(null);
        canvas.restore();
        postInvalidateDelayed(50);
      }
      p.setStrokeWidth(dp(2));
      p.setStrokeJoin(Paint.Join.ROUND);
      p.setColor(color);
      Path s = new Path();
      s.moveTo(0, -dp(32));
      s.lineTo(dp(27), -dp(21));
      s.cubicTo(dp(27), dp(10), dp(20), dp(22), 0, dp(33));
      s.cubicTo(-dp(20), dp(22), -dp(27), dp(10), -dp(27), -dp(21));
      s.close();
      canvas.drawPath(s, p);
      p.setStrokeWidth(dp(3));
      p.setStrokeCap(Paint.Cap.ROUND);
      if (shown == 1 || shown == 2) {
        canvas.drawLine(-dp(11), 0, -dp(3), dp(8), p);
        canvas.drawLine(-dp(3), dp(8), dp(12), -dp(10), p);
      } else if (shown == 3) {
        for (int i : new int[] {-6, 6}) canvas.drawLine(dp(i), -dp(9), dp(i), dp(9), p);
      } else {
        canvas.drawArc(new RectF(-dp(12), -dp(12), dp(12), dp(12)), -55, 290, false, p);
        canvas.drawLine(0, -dp(15), 0, -dp(2), p);
      }
    }
  }

  void center(LinearLayout c, TextView t, int gap) {
    t.setGravity(Gravity.CENTER);
    add(c, t, gap);
  }

  void home() {
    boolean on = shown != 0;
    if (!shownError.isEmpty()) add(body, text(shownError, 14, RED, true), 8);
    LinearLayout c = card();
    center(c, label("SENTINEL    /    LOCAL VPN", SUB), 0);
    add(c, new Beacon(), 8);
    String[] titles = {"Firewall off", "Firewall active", "Apps isolated", "Network paused"};
    String[] details = {
      ports.size() + " port rules ready to use",
      Guard.total + " port rules in effect",
      Guard.total + " selected apps blocked",
      "Blocking traffic routed to the VPN"
    };
    center(c, text(titles[shown], 25, INK, true), 7);
    center(c, text(details[shown], 14, SUB, false), 5);
    add(
        c,
        button(
            on ? "Stop " + Guard.labels[shown].toLowerCase(Locale.US) : "Start firewall",
            on ? AMBER : MINT,
            true,
            () -> {
              if (on) stop();
              else confirm(1);
            }),
        17);
    if (shown==0 || shown==1) {
      LinearLayout ai=card();
      add(ai,label("GHOST    /    ON-DEVICE ANALYSIS",BLUE),0);
      signal=text(on ? Guard.model.status() : "Traffic learning is off",17,INK,true);
      add(ai,signal,8);
      add(ai,text(on ? "Spikes can come from updates or poor reception. Check Sniff before blocking." :
        "Start the firewall to learn normal connection rates. Alerts begin after 30 samples.",14,SUB,false),6);
      ai.setOnClickListener(v -> alert("How Ghost works","A local statistical model learns the rate of new relays, blocks and setup failures each session. It flags sudden increases. Alerts never change your rules. Allow notifications for background alerts. Stopping clears the model."));
    }
    if (on) {
      if (shown == Guard.FILTER)
        add(c, button("Review active rules", MINT, false, () -> jump(1)), 8);
      section("CURRENT SESSION");
      LinearLayout s = card();
      metrics = text("", 15, INK, true);
      events = text("", 13, SUB, false);
      add(s, metrics, 0);
      add(s, events, 9);
      if (shown == 1) add(s, button("Connection diagnostics", MINT, false, this::diagnostics), 14);
      if (shown == 1) add(s, button("Open WolfSniff", BLUE, false, () -> jump(3)), 8);
      stats();
    } else {
      section("QUICK CONTROLS");
      add(body, button("Choose apps to isolate", BLUE, false, () -> pick(false)), 10);
      add(body, button("Pause network traffic", AMBER, false, () -> confirm(3)), 9);
    }
    section("GHOST   /   SECURITY GUIDE");
    String guidance =
        shown == 3
            ? "Stop the pause to reconnect. Online alerts and messages may be delayed."
            : shown == 2
                ? "Only selected apps are routed into the block. Port rules are inactive in this"
                    + " mode."
                : shown == 1
                    ? "A port match explains a block. It does not prove an attack. Stop the"
                        + " firewall if an app loses access."
                    : "Unexpected sign-in prompt? Deny it in the official app, then review the"
                        + " devices on your account.";
    LinearLayout g = card();
    add(g, text(guidance, 14, SUB, false), 0);
    add(g, button("Review account security", MINT, false, () -> jump(2)), 13);
  }

  void diagnostics() {
    String[] parts = Guard.data.split("\t", 2);
    if (Guard.mode != 1 || parts.length < 2) {
      message("Start the port firewall first.");
      return;
    }
    stats();
    String counts = metrics.getText().toString();
    String summary = "WolfGuard 1.1.0  •  Session snapshot\n" + counts + "\n\n" + parts[1];
    new AlertDialog.Builder(this)
        .setTitle("Connection diagnostics")
        .setMessage(
            summary
                + "\n\n"
                + "Counts cover setup attempts. An app can make several attempts. A failed setup"
                + " alone does not indicate an attack. A relay can open even if the service never"
                + " replies.\n\n"
                + "Copy includes counts and the last failure time. No IP addresses, app names or"
                + " browsing history.")
        .setPositiveButton("Close", null)
        .setNeutralButton(
            "Copy summary",
            (d, i) -> {
              getSystemService(ClipboardManager.class)
                  .setPrimaryClip(ClipData.newPlainText("Sentinel", summary));
              if (Build.VERSION.SDK_INT < 33) message("Summary copied.");
            })
        .show();
  }

  void stats() {
    if (tab == 3) {
      refresh();
      return;
    }
    if (metrics == null || Guard.data.isEmpty() || shown != Guard.mode) return;
    String[] lines = Guard.data.split("\t", 2)[0].split("\n", 2), vals = lines[0].split(",");
    long t = (SystemClock.elapsedRealtime() - Guard.started) / 1000;
    String time = String.format(Locale.US, "%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60);
    if (shown == 1) {
      if(signal!=null){ signal.setText(Guard.model.status()); signal.setTextColor(Guard.model.alerts>0 ? AMBER : INK); }
      metrics.setText(
          vals[1]
              + " blocked   •   "
              + vals[0]
              + " relays opened\n"
              + vals[2]
              + " setup failures   •   "
              + time);
      events.setText(
          lines.length > 1 && !lines[1].isEmpty()
              ? "Recent blocks\n" + lines[1]
              : "No blocks recorded this session.");
    } else {
      metrics.setText(vals[1] + " packets dropped   •   " + time);
      events.setText("Retries count as separate packets.");
    }
  }

  void stop() {
    Guard.error = "";
    if (Guard.mode == Guard.OFF) {
      render();
      return;
    }
    long session = Guard.started;
    try {
      // A bound VPN service may survive stopService. Release the tunnel explicitly.
      if (startService(Guard.stopIntent(this)) == null) {
        vpnHelp();
        return;
      }
    } catch (RuntimeException e) {
      vpnHelp();
      return;
    }
    handler.postDelayed(
        () -> {
          if (isFinishing() || isDestroyed()) return;
          if (Guard.mode == Guard.OFF) {
            if (shown != Guard.OFF) render();
            if (hasWindowFocus()) message("WolfGuard stopped. Rules can now be edited.");
          } else if (Guard.started == session && hasWindowFocus()) vpnHelp();
        },
        1800);
  }

  void vpnHelp() {
    new AlertDialog.Builder(this)
        .setTitle("Disconnect WolfGuard")
        .setMessage(
            "Android has not confirmed the stop. Select WolfGuard in Android VPN settings and"
                + " disconnect it.")
        .setPositiveButton("VPN settings", (d, i) -> open(new Intent(Settings.ACTION_VPN_SETTINGS)))
        .setNegativeButton("Close", null)
        .show();
  }

  void confirm(int m) {
    if (Guard.mode != 0) {
      message("Stop the current mode first.");
      return;
    }
    if (m == 1 && ports.isEmpty()) {
      message("Choose at least one port to block.");
      jump(1);
      return;
    }
    if (m == 2 && apps.isEmpty()) {
      message("Select at least one app.");
      return;
    }
    String[] msg = {
      "",
      "Routes TCP and UDP through this phone. Blocks selected destination ports and drops"
          + " unsupported traffic, including ping. Some apps or local services may stop working.",
      "Drops VPN traffic for the selected apps. Apps sharing an Android user ID may also be"
          + " affected. Other apps bypass Sentinel.",
      "Drops traffic that Android routes through this VPN. Messages, online calls and security"
          + " alerts may stop until you tap Stop. This does not turn off the radios."
    };
    new AlertDialog.Builder(this)
        .setTitle(Guard.labels[m])
        .setMessage(
            msg[m]
                + "\n\n"
                + "This replaces any current VPN. One mode runs at a time. No remote VPN server,"
                + " traffic history or added encryption. Protection ends when disconnected.")
        .setPositiveButton(
            m == 3 ? "Pause" : "Continue",
            (a, b) -> {
              pending = m;
              requestVpn();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  void requestVpn() {
    try {
      Intent i = VpnService.prepare(this);
      if (i != null) startActivityForResult(i, 42);
      else start();
    } catch (Exception e) {
      pending = 0;
      message("Check your Android VPN settings.");
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent i) {
    super.onActivityResult(code, result, i);
    if (code == 42) {
      if (result == RESULT_OK) start();
      else {
        pending = 0;
        message("VPN permission declined. Sentinel is off.");
      }
    }
  }

  void start() {
    int m = pending;
    pending = 0;
    if (m == 0) return;
    Guard.error = "";
    jump(0);
    try {
      startForegroundService(new Intent(this, Guard.class).putExtra("mode", m));
      if (Build.VERSION.SDK_INT >= 33
          && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
              != PackageManager.PERMISSION_GRANTED
          && !prefs.getBoolean("asked", false)) {
        prefs.edit().putBoolean("asked", true).apply();
        requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 33);
      }
    } catch (Exception e) {
      Guard.error = "Unable to start service. Check VPN settings.";
    }
  }

  void rules() {
    add(body, text("Firewall rules", 26, INK, true), 10);
    add(
        body,
        text(
            shown == 0
                ? "Select destination ports to block, then start the firewall. Service names are"
                    + " common uses only."
                : "Stop the active mode to edit rules. These apply only in Port firewall mode.",
            14,
            SUB,
            false),
        8);
    if (shown != 0) {
      add(body, button("Stop and edit rules", AMBER, true, this::stop), 13);
      add(
          body,
          button(
              "Android VPN settings",
              BLUE,
              false,
              () -> open(new Intent(Settings.ACTION_VPN_SETTINGS))),
          8);
    }
    if (shown == Guard.FILTER) {
      add(body, button("Check active rules", MINT, false, this::verifyRules), 8);
    }
    section(
        shown == Guard.FILTER
            ? "ACTIVE PORT POLICY"
            : shown == 0 ? "BLOCK DESTINATION PORTS" : "SAVED RULES   /   INACTIVE");
    LinearLayout c = card();
    Set<String> extra = new TreeSet<>(ports);
    for (String[] entry : BUILTIN) {
      port(c, entry[0], entry[1]);
      extra.remove(entry[0]);
    }
    for (String key : extra) port(c, key, "Custom rule");
    if (shown == 0) {
      add(c, button("Add custom port", MINT, false, this::custom), 9);
      add(
          body,
          button(
              "Restore default rules",
              SUB,
              false,
              () -> {
                ports = defaults();
                savePorts();
                render();
              }),
          10);
      add(body, button("Start firewall", MINT, true, () -> confirm(1)), 9);
    }
    add(
        body,
        text(
            "Defaults block TCP 21, 23 and 445. Blocking HTTP, QUIC or system ports can interrupt"
                + " normal access. Rules cannot identify encrypted content or remote account"
                + " logins.",
            13,
            SUB,
            false),
        15);
  }

  void port(LinearLayout c, String key, String title) {
    if (shown != Guard.OFF) {
      boolean selected = ports.contains(key);
      boolean blocking = shown == Guard.FILTER && selected;
      LinearLayout row = box(true);
      row.setMinimumHeight(dp(60));
      flex(row, text(title + "\n" + key.toUpperCase(Locale.US), 14, INK, false));
      row.addView(
          text(
              blocking ? "Blocked" : shown == Guard.FILTER ? "No rule" : selected ? "Saved" : "Off",
              13,
              blocking ? MINT : SUB,
              true));
      add(c, row, 0);
      return;
    }
    Switch sw = new Switch(this);
    sw.setText(title + "\n" + key.toUpperCase(Locale.US));
    sw.setTextColor(INK);
    sw.setTextSize(14);
    sw.setMinHeight(dp(58));
    sw.setChecked(ports.contains(key));
    sw.setEnabled(shown == 0);
    sw.setOnCheckedChangeListener(
        (v, checked) -> {
          if (checked) ports.add(key);
          else ports.remove(key);
          savePorts();
        });
    add(c, sw, 0);
  }

  void verifyRules() {
    if (Guard.mode != Guard.FILTER) {
      render();
      return;
    }
    boolean ok = Guard.checkRules(String.join(",", ports));
    alert(
        ok ? "Rule check passed" : "Rule check failed",
        ok
            ? ("The running engine blocked all "
                + ports.size()
                + " selected rules in both IPv4 and IPv6 simulations.\n\n"
                + "No traffic was sent. This checks the rules only. Android controls which"
                + " connections reach the VPN.")
            : "The active policy could not be verified. Stop the firewall, review the saved rules"
                  + " and start it again.");
  }

  void savePorts() {
    prefs.edit().putStringSet("ports", new HashSet<>(ports)).apply();
  }

  void custom() {
    LinearLayout form = box(false);
    form.setPadding(dp(22), dp(10), dp(22), 0);
    RadioGroup gr = new RadioGroup(this);
    gr.setOrientation(0);
    for (String s : new String[] {"TCP", "UDP"}) {
      RadioButton b = new RadioButton(this);
      b.setText(s);
      b.setId(View.generateViewId());
      gr.addView(b);
      if (s.equals("TCP")) b.setChecked(true);
    }
    EditText field = new EditText(this);
    field.setHint("Port number (1–65535)");
    field.setInputType(InputType.TYPE_CLASS_NUMBER);
    add(form, gr, 0);
    add(form, field, 12);
    AlertDialog dlg =
        new AlertDialog.Builder(this)
            .setTitle("Block a port")
            .setView(form)
            .setPositiveButton("Add", null)
            .setNegativeButton("Cancel", null)
            .show();
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                int p = Integer.parseInt(field.getText().toString());
                if (p <= 0 || p > 65535) throw new NumberFormatException();
                String k =
                    (gr.getCheckedRadioButtonId() == gr.getChildAt(0).getId() ? "tcp/" : "udp/")
                        + p;
                ports.add(k);
                savePorts();
                render();
                dlg.dismiss();
              } catch (NumberFormatException e) {
                field.setError("Use 1 to 65535");
              }
            });
  }

  void pick(boolean review) {
    PackageManager pm = getPackageManager();
    List<ResolveInfo> found =
        pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    TreeMap<String, String> labels = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    for (ResolveInfo r : found) {
      String pkg = r.activityInfo.packageName;
      if (!pkg.equals(getPackageName()))
        labels.put(
            r.loadLabel(pm).toString().replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim() + "\n" + pkg,
            pkg);
    }
    if (labels.isEmpty()) {
      message("No launcher apps visible.");
      return;
    }
    String[] names = labels.keySet().toArray(new String[0]),
        pkgs = labels.values().toArray(new String[0]);
    AlertDialog.Builder a = new AlertDialog.Builder(this).setNegativeButton("Cancel", null);
    if (review) {
      a.setTitle("Review an app").setItems(names, (d, i) -> review(pkgs[i])).show();
      return;
    }
    Set<String> next = new HashSet<>(apps);
    next.retainAll(labels.values());
    boolean[] checked = new boolean[names.length];
    for (int i = 0; i < names.length; i++) checked[i] = next.contains(pkgs[i]);
    a.setTitle("Isolate launcher apps")
        .setMultiChoiceItems(
            names,
            checked,
            (d, i, on) -> {
              if (on) next.add(pkgs[i]);
              else next.remove(pkgs[i]);
            })
        .setPositiveButton(
            "Review",
            (d, i) -> {
              apps = next;
              prefs.edit().putStringSet("apps", new HashSet<>(apps)).apply();
              confirm(2);
            })
        .show();
  }

  void review(String pkg) {
    PackageManager pm = getPackageManager();
    try {
      PackageInfo p = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS);
      StringBuilder b =
          new StringBuilder(pkg + "\n\nSensitive permissions marked granted by Android\n");
      int count = 0;
      if (p.requestedPermissions != null)
        for (int i = 0; i < p.requestedPermissions.length; i++) {
          if ((p.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) == 0)
            continue;
          try {
            PermissionInfo info = pm.getPermissionInfo(p.requestedPermissions[i], 0);
            if (info.getProtection() == PermissionInfo.PROTECTION_DANGEROUS) {
              b.append("\n• ").append(info.loadLabel(pm));
              count++;
            }
          } catch (Exception ignored) {
          }
        }
      if (count == 0) b.append("\nNone visible.");
      b.append(
          "\n\n"
              + "A grant does not show actual use. Check restrictions and special access in Android"
              + " settings.");
      new AlertDialog.Builder(this)
          .setTitle("Permission review")
          .setMessage(b.toString())
          .setNegativeButton("Close", null)
          .setPositiveButton(
              "App settings",
              (d, i) ->
                  open(
                      new Intent(
                          Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                          Uri.parse("package:" + pkg))))
          .show();
    } catch (Exception e) {
      message("Could not read app permissions.");
    }
  }

  void security() {
    add(body, text("Security centre", 26, INK, true), 10);
    section("GOOGLE ACCOUNT");
    LinearLayout g = card();
    add(
        g,
        text(
            "A sign-in on another device happens outside this firewall. If you didn’t request a"
                + " Google prompt, tap No in the prompt.",
            15,
            INK,
            false),
        0);
    add(
        g,
        text(
            "These links open myaccount.google.com. Sentinel never requests your password.",
            13,
            SUB,
            false),
        10);
    add(g, button("Review security activity  ↗", MINT, false, () -> web("notifications")), 14);
    add(g, button("Manage signed-in devices  ↗", BLUE, false, () -> web("device-activity")), 8);
    add(g, button("Set up a passkey  ↗", BLUE, false, () -> web("signinoptions/passkeys")), 8);
    section("ON THIS PHONE");
    LinearLayout d = card();
    boolean secure = getSystemService(KeyguardManager.class).isDeviceSecure();
    add(
        d,
        text(
            secure ? "Screen lock configured" : "No secure screen lock",
            17,
            secure ? MINT : AMBER,
            true),
        0);
    add(d, text("Android security patch  •  " + Build.VERSION.SECURITY_PATCH, 13, SUB, false), 7);
    add(d, button("Review app permissions", BLUE, false, () -> pick(true)), 14);
    add(
        d,
        button(
            "Android security settings",
            BLUE,
            false,
            () -> open(new Intent(Settings.ACTION_SECURITY_SETTINGS))),
        8);
    add(
        d,
        button(
            "Android VPN settings",
            BLUE,
            false,
            () -> open(new Intent(Settings.ACTION_VPN_SETTINGS))),
        8);
    add(body, button("About Sentinel & privacy", SUB, false, this::about), 15);
  }

  void about() {
    new AlertDialog.Builder(this)
        .setTitle("WolfGuard Sentinel  •  1.1.0")
        .setMessage(
            "Wolf Studio  /  Android\n\n"
                + "Sentinel filters traffic locally using fixed rules. Ghost offers preset"
                + " guidance. A local statistical model flags rate spikes. No sign-in monitoring.\n\n"
                + "Your rules and app selections stay on this device. Session counts and recent"
                + " blocks are held in memory. No analytics, payload logs, remote VPN or added"
                + " encryption.\n\n"
                + "Only traffic Android sends through this VPN is covered. Some system, local and"
                + " other-profile traffic can bypass it. Network changes may interrupt connections."
                + " Sentinel stops filtering on disconnect or restart.")
        .setPositiveButton("Close", null)
        .setNeutralButton(
            "Licences",
            (d, i) -> {
              try (java.io.InputStream f = getAssets().open("NOTICES.txt");
                  Scanner s = new Scanner(f, "UTF-8")) {
                alert("Open source licences", s.useDelimiter("\\A").next());
              } catch (Exception e) {
                message("See source archive for licences.");
              }
            })
        .show();
  }

  LinearLayout feed;
  TextView rates, notice, toggle, bans, totals;
  Graph graph;
  long previous, up, down, lastFail, warnUntil;
  String rowsKey = "";
  boolean watching;
  AlertDialog details;

  void endView() {
    if (watching && Guard.mode == 1) Guard.inspect("stop");
    watching = false;
    if (details != null) details.dismiss();
    details = null;
    if (feed != null) feed.removeAllViews();
    feed = null;
    previous = 0;
    warnUntil = 0;
    rowsKey = "";
  }

  class Graph extends View {
    float[] a = new float[45], b = new float[45];

    Graph() {
      super(Main.this);
    }

    void sample(float x, float y) {
      System.arraycopy(a, 1, a, 0, 44);
      System.arraycopy(b, 1, b, 0, 44);
      a[44] = x;
      b[44] = y;
      invalidate();
    }

    protected void onMeasure(int w, int h) {
      setMeasuredDimension(MeasureSpec.getSize(w), dp(106));
    }

    protected void onDraw(Canvas c) {
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      float w = getWidth(), h = getHeight() - dp(8), peak = 1024;
      for (int i = 0; i < 45; i++) peak = Math.max(peak, Math.max(a[i], b[i]));
      p.setColor(BORDER);
      p.setStrokeWidth(dp(1));
      for (int i = 0; i <= 4; i++) c.drawLine(0, dp(4) + h * i / 4, w, dp(4) + h * i / 4, p);
      p.setStrokeWidth(dp(2));
      p.setStrokeCap(Paint.Cap.ROUND);
      for (float[] v : new float[][] {a, b}) {
        p.setColor(v == a ? MINT : BLUE);
        for (int i = 1; i < 45; i++)
          c.drawLine(
              w * (i - 1) / 44,
              dp(4) + h * (1 - v[i - 1] / peak),
              w * i / 44,
              dp(4) + h * (1 - v[i] / peak),
              p);
      }
    }
  }

  String size(double n) {
    String[] unit = {"B", "KiB", "MiB", "GiB", "TiB"};
    int i = 0;
    while (n >= 1024 && i < 4) {
      n /= 1024;
      i++;
    }
    return String.format(Locale.US, "%.1f %s", n, unit[i]);
  }

  void sniff() {
    add(body, text("WolfSniff", 26, INK, true), 8);
    if (shown == Guard.FILTER) add(body, button("Stop firewall", AMBER, false, this::stop), 10);
    add(body, text("Local VPN traffic  •  This profile only", 14, SUB, false), 5);
    if (shown != 1) {
      LinearLayout c = card();
      add(
          c,
          text(
              shown == 0
                  ? "Start the port firewall, then return to Sniff to view traffic."
                  : "Stop the current mode and start the port firewall to view traffic.",
              15,
              INK,
              false),
          0);
      add(
          c,
          button(
              shown == 0 ? "Start firewall" : "Go to Sentinel",
              MINT,
              true,
              () -> {
                if (shown == 0) confirm(1);
                else jump(0);
              }),
          12);
      return;
    }
    LinearLayout c = card();
    add(c, label("TUNNEL TRAFFIC", SUB), 0);
    rates = text("Measuring…", 15, INK, true);
    add(c, rates, 10);
    graph = new Graph();
    add(c, graph, 8);
    totals = text("", 13, SUB, false);
    add(c, totals, 6);
    notice = text("", 14, AMBER, true);
    add(c, notice, 8);
    add(c, button("Copy traffic summary", BLUE, false, this::copyTraffic), 10);
    bans = button("Session IP blocks", SUB, false, this::manage);
    add(body, bans, 12);
    section("LIVE CONNECTIONS");
    add(
        body,
        text(
            "Show destination IPs, ports and visible DNS names in memory. Leaving this screen"
                + " clears the list. Encrypted DNS stays hidden.",
            13,
            SUB,
            false),
        9);
    toggle =
        button(
            "Show live details",
            MINT,
            false,
            () -> {
              if (Guard.mode != 1) return;
              watching = !watching;
              Guard.inspect(watching ? "start" : "stop");
              toggle.setText(watching ? "Hide and clear details" : "Show live details");
              rowsKey = "";
              refresh();
            });
    add(body, toggle, 12);
    feed = box(false);
    add(body, feed, 6);
    refresh();
  }

  String[] snapshot(String command) {
    if (Guard.mode != 1) return null;
    String s = Guard.inspect(command);
    if (s == null || s.isEmpty()) return null;
    return s.split("\n", 2);
  }

  void refresh() {
    if (feed == null) return;
    String[] parts = snapshot("");
    if (parts == null) return;
    String[] x = parts[0].split(",", -1);
    long now = SystemClock.elapsedRealtime(),
        u = Long.parseLong(x[0]),
        d = Long.parseLong(x[1]),
        f = Long.parseLong(x[2]);
    if (previous == 0 || now - previous >= 700) {
      if (previous != 0) {
        float seconds = (now - previous) / 1000f;
        float a = (u - up) / seconds, b = (d - down) / seconds;
        graph.sample(a, b);
        String first = "↑ " + size(a) + "/s";
        android.text.SpannableString z =
            new android.text.SpannableString(first + "     ↓ " + size(b) + "/s");
        z.setSpan(new android.text.style.ForegroundColorSpan(MINT), 0, first.length(), 0);
        z.setSpan(new android.text.style.ForegroundColorSpan(BLUE), first.length(), z.length(), 0);
        rates.setText(z);
        if (f - lastFail >= 5 && seconds < 2) warnUntil = now + 15000;
      }
      previous = now;
      up = u;
      down = d;
      lastFail = f;
      totals.setText(
          "Session   ↑ " + size(u) + "    ↓ " + size(d) + "\nAuto scale  •  Last 45 samples");
      notice.setText(
          now < warnUntil
              ? "Setup failures are rising quickly. Check connection diagnostics on Sentinel."
              : "");
      notice.setVisibility(now < warnUntil ? View.VISIBLE : View.GONE);
    }
    bans.setText("Session IP blocks   ·   " + (x[6].isEmpty() ? 0 : x[6].split(";").length));
    if (!watching) {
      feed.removeAllViews();
      return;
    }
    String key = "live" + parts[1];
    if (rowsKey.equals(key)) return;
    rowsKey = key;
    feed.removeAllViews();
    add(
        feed,
        text(
            parts[1].isEmpty()
                ? "Waiting for new connections…"
                : "Latest 32 events  •  Tap for details",
            13,
            SUB,
            false),
        6);
    for (String line : parts[1].split("\n")) {
      String[] r = line.split("\\|", -1);
      if (r.length != 8) continue;
      boolean dns = r[2].equals("dns");
      String time =
          new java.text.SimpleDateFormat("HH:mm:ss", Locale.US)
              .format(new Date(Long.parseLong(r[1])));
      TextView item =
          button(
              time
                  + "    "
                  + r[2].toUpperCase(Locale.US)
                  + " / "
                  + r[4]
                  + "    "
                  + (dns ? "Query" : r[7])
                  + "\n"
                  + (dns ? r[7] : r[3]),
              dns ? BLUE : r[7].equals("Attempt") ? INK : AMBER,
              false,
              () -> detail(r));
      item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      item.setTextSize(13);
      add(feed, item, 6);
    }
  }

  String owner(String[] r) {
    try {
      int uid =
          getSystemService(ConnectivityManager.class)
              .getConnectionOwnerUid(
                  r[2].equals("tcp") ? 6 : 17,
                  new java.net.InetSocketAddress(
                      android.net.InetAddresses.parseNumericAddress(r[5]), Integer.parseInt(r[6])),
                  new java.net.InetSocketAddress(
                      android.net.InetAddresses.parseNumericAddress(r[3]), Integer.parseInt(r[4])));
      if (uid >= 0) {
        String[] names = getPackageManager().getPackagesForUid(uid);
        return "UID " + uid + (names == null ? "" : "\n" + String.join("\n", names));
      }
    } catch (RuntimeException ignored) {
    }
    return "Unknown • socket closed or unavailable";
  }

  void detail(String[] r) {
    if (!watching || Guard.mode != 1) return;
    boolean dns = r[2].equals("dns");
    AlertDialog.Builder dialog =
        new AlertDialog.Builder(this)
            .setTitle(dns ? "DNS query" : "Connection details")
            .setMessage(
                (dns ? r[7] + "\nDNS resolver" : r[7] + "\nDestination")
                    + "\n"
                    + r[3]
                    + "\n"
                    + (dns ? "UDP" : r[2].toUpperCase(Locale.US))
                    + " port "
                    + r[4]
                    + "\n\nCurrent socket owner\n"
                    + owner(r)
                    + "\n\n"
                    + (dns
                        ? "This IP belongs to the resolver. It does not identify the website."
                        : "Blocking this IP affects new connections across apps until you unblock"
                            + " it or stop the firewall. Shared servers can affect multiple"
                            + " services. Existing flows may continue."))
            .setNegativeButton("Close", null);
    if (!dns)
      dialog.setPositiveButton(
          "Block IP",
          (d, i) -> {
            String[] parts = snapshot("+" + r[3]);
            if (parts == null) return;
            message(
                Arrays.asList(parts[0].split(",", -1)[6].split(";")).contains(r[3])
                    ? "IP blocked for new flows."
                    : "Session limit reached.");
            refresh();
          });
    details = dialog.show();
  }

  void manage() {
    String[] parts = snapshot("");
    if (parts == null) return;
    String ips = parts[0].split(",", -1)[6];
    if (ips.isEmpty()) {
      alert(
          "Session IP blocks",
          "Tap a connection and choose Block IP. These rules end when the firewall stops.");
      return;
    }
    String[] list = ips.split(";");
    details =
        new AlertDialog.Builder(this)
            .setTitle("Tap an IP to unblock")
            .setItems(
                list,
                (d, i) -> {
                  snapshot("-" + list[i]);
                  refresh();
                })
            .setNegativeButton("Close", null)
            .show();
  }

  void copyTraffic() {
    String[] parts = snapshot("");
    if (parts == null) return;
    String[] x = parts[0].split(",", -1);
    String report = TrafficReport.format(x);
    getSystemService(ClipboardManager.class)
        .setPrimaryClip(ClipData.newPlainText("WolfSniff", report));
    if (Build.VERSION.SDK_INT < 33) message("Summary copied.");
  }
}
