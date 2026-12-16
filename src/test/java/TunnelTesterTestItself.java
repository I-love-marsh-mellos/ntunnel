public class TunnelTesterTestItself {
    public static void main(String[] args) {
        new Thread(() -> {
            // Server
            try {
                TunnelTester.main(new String[]{
                        "server",
                        "--bind=127.0.0.1",
                        "--tcp-port=10402",
                        "--udp-port=10402",
                });
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).start();

        // Client
        try {
            TunnelTester.main(new String[]{
                    "client", "--host=127.0.0.1",
                    "--tcp-port=10402",
                    "--udp-port=10402",
                    "--hours=6",
                    "--long-streams=4",
                    "--short-interval-ms=1500",
                    "--udp-interval-ms=120",
                    "--fluctuation=0.75",
                    "-cycle-sec=90"
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}