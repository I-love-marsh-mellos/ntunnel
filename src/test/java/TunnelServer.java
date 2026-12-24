import com.ilmm.tunnel.Tunnel;

public class TunnelServer {
    public static void main(String[] args) throws Exception {
        args = new String[]{
                "-mode", "server",
                "-type", "tcpudp",
                "-forward", "127.0.0.1:10410",
                "-comm", "127.0.0.1:15010",
                "-tui"
        };

        Tunnel.main(args);
    }
}