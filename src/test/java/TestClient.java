import com.ilmm.tunnel.Client;
import com.ilmm.tunnel.ClientTunnelConnection;
import com.ilmm.tunnel.Crypto;
import com.ilmm.tunnel.EventTarget;

import java.net.InetSocketAddress;

public class TestClient {
    public static void main(String[] args) throws Exception {
        Crypto crypto = new Crypto("tunneltestkey");

        // forward port from the server tunnel to port 9220 on the client tunnel
        ClientTunnelConnection transport = new ClientTunnelConnection(new InetSocketAddress("127.0.0.1", 10500), crypto);

        Client client = new Client(transport, new InetSocketAddress("127.0.0.1", 9220), new EventTarget());

        client.startTcp();
        client.startUdp();
    }
}