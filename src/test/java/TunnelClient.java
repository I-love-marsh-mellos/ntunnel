import com.ilmm.tunnel.Tunnel;

public class TunnelClient {
    public static void main(String[] args) throws Exception {
        args = new String[]{
                "-mode", "client",
                "-type", "tcpudp",
                "-local", "127.0.0.1:9220",
                "-host", "127.0.0.1:15010",
                "-tui"
        };

        Tunnel.main(args);
    }
}