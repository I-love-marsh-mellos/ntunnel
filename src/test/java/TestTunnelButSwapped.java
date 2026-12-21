import com.ilmm.tunnel.*;

import java.io.IOException;
import java.net.InetSocketAddress;

public class TestTunnelButSwapped {
    static String key = "testtunnelkey";

    public static void main(String[] args) {
        new Thread(TestTunnelButSwapped::server).start();
        new Thread(TestTunnelButSwapped::client).start();
    }

    public static void server() {
        // expose a service on the server over secure tunnel
        try {
            ServerTunnelConnection transport = new ServerTunnelConnection(new InetSocketAddress("127.0.0.1", 10510), new Crypto(key));
            Client client = new Client(transport, new InetSocketAddress("127.0.0.1", 9220), new EventTarget());
            client.startTcp();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static void client() {
        // connect to the service on the server
        try {
            ClientTunnelConnection transport = new ClientTunnelConnection(new InetSocketAddress("127.0.0.1", 10510), new Crypto(key));
            Server server = new Server(transport, new InetSocketAddress(10406), new EventTarget());
            server.startTcp();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}