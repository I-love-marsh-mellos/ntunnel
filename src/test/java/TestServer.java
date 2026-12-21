import com.ilmm.tunnel.Crypto;
import com.ilmm.tunnel.EventTarget;
import com.ilmm.tunnel.Server;
import com.ilmm.tunnel.ServerTunnelConnection;

import java.io.IOException;
import java.net.InetSocketAddress;

public class TestServer {
    public static void main(String[] args) throws Exception {
        Crypto crypto = new Crypto("tunneltestkey");

        ServerTunnelConnection transport = new ServerTunnelConnection(new InetSocketAddress(10500), crypto);

        Server server = new Server(transport, new InetSocketAddress(10405), new EventTarget());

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