import com.ilmm.tunnel.Client;
import com.ilmm.tunnel.Crypto;

import java.net.InetSocketAddress;

public class TestClient {
    public static void main(String[] args) throws Exception {
        Crypto crypto = new Crypto("tunneltestkey");

        // forward port from the server tunnel to port 9220 on the client tunnel
        Client client = new Client(new InetSocketAddress("127.0.0.1", 10500), new InetSocketAddress("127.0.0.1", 9220));
        client.setCrypto(crypto);
        new Thread(client::startComm).start();

        client.startTcp();
        client.startUdp();
    }
}