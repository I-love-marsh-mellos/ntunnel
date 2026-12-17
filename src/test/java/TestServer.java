import com.ilmm.tunnel.Crypto;
import com.ilmm.tunnel.Server;

import java.net.InetSocketAddress;

public class TestServer {
    public static void main(String[] args) throws Exception {
        Crypto crypto = new Crypto("tunneltestkey");

        Server server = new Server(new InetSocketAddress(10405), new InetSocketAddress(10500));
//        server.setCrypto(crypto);
        new Thread(server::startComm).start();
        new Thread(() -> {
            try {
                server.startForward();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).start();

        server.startUdp();
    }
}