import com.ilmm.tunnel.*;

import java.io.IOException;
import java.net.InetSocketAddress;

public class TestServer {
    public static void main(String[] args) throws Exception {
        Crypto crypto = new Crypto("tunneltestkey");

        ServerTunnelConnection transport = new ServerTunnelConnection(new InetSocketAddress(10500), crypto);

        Server server = new Server(transport, new InetSocketAddress(10405), Tunnel.defaultEventTarget());

        new Thread(() -> {
            try {
                server.startTcp();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).start();

        server.startUdp();
    }
}