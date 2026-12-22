package studio.wolf.sentinel;

public class ReportTest {
  public static void main(String[] args) {
    String result = TrafficReport.format("101,202,303,404,505,true,192.0.2.8".split(","));
    if (!result.endsWith(
            "Outbound bytes 101\n"
                + "Inbound bytes 202\n"
                + "Relays opened 505\n"
                + "Setup failures 303\n"
                + "Blocks 404")
        || result.contains("192.0.2.8")) throw new AssertionError();
  }
}
