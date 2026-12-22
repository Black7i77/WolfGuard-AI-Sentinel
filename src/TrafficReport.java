package studio.wolf.sentinel;

final class TrafficReport {
  static String format(String[] x) {
    return "WolfSniff 1.0.0 • Local VPN session\nOutbound bytes "
        + x[0]
        + "\nInbound bytes "
        + x[1]
        + "\nRelays opened "
        + x[4]
        + "\nSetup failures "
        + x[2]
        + "\nBlocks "
        + x[3];
  }
}
