import com.ilmm.tunnel.Server;

import java.net.InetSocketAddress;

public class TestServer {
    public static void main(String[] args) throws Exception {
        Server server = new Server(new InetSocketAddress(4000), new InetSocketAddress(10500));
        new Thread(server::startComm).start();
        server.startForward();
    }
}