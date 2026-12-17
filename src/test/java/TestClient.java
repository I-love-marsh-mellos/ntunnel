import com.ilmm.tunnel.Client;
import com.ilmm.tunnel.Crypto;
import com.ilmm.tunnel.CryptoException;

import java.io.IOException;
import java.net.InetSocketAddress;

public class TestClient {
    public static void main(String[] args) throws IOException {
        Crypto crypto = new Crypto("tunneltestkey");

        // forward port from the server tunnel to port 9220 on the client tunnel
        Client client = new Client(new InetSocketAddress("127.0.0.1", 10500), new InetSocketAddress("127.0.0.1", 9220));
//        client.setCrypto(crypto);
        client.start();

        client.startUdp();
    }
}