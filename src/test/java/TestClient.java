import com.ilmm.tunnel.Client;

import java.net.InetSocketAddress;

public class TestClient {
    public static void main(String[] args) {
        // forward port from the server tunnel to port 9220 on the client tunnel
        Client client = new Client(new InetSocketAddress("127.0.0.1", 10500), new InetSocketAddress("127.0.0.1", 10401));
        client.start();
    }
}