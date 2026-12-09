package com.ilmm.tunnel;

import java.io.*;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ilmm.tunnel.Tunnel.*;

public class Client {
    private static final int PING_INTERVAL_MS = 10000;
    private final InetSocketAddress server;
    private final InetSocketAddress local;
    private Socket comm;

    DatagramSocket udpSocket;
    final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    final AtomicInteger udpCounter = new AtomicInteger(200_000);
    private long lastRttMs;
    private long pingSentTs;

    public Client(InetSocketAddress server, InetSocketAddress local) {
        this.server = server;
        this.local = local;
    }

    private final Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    private DataOutputStream out;
    private final Map<Integer, Queue<byte[]>> pendingData = new ConcurrentHashMap<>();

    public void start() {
        new Thread(() -> {
            while (true) pingLoop();
        }).start();

        while (true) {
            try {
                comm = new Socket(server.getAddress(), server.getPort());
                out = new DataOutputStream(comm.getOutputStream());
                log("Tunnel Connected");

                comm.setTcpNoDelay(true);

                DataInputStream in = new DataInputStream(comm.getInputStream());

                while (true) {
                    byte type = in.readByte();
                    int id = in.readInt();
                    int len = in.readInt();

                    log("Receiving " + mapType(type) + " id=" + id + " len=" + len);

                    switch (type) {
                        case NEW_CONN -> new Thread(() -> connectLocal(id)).start();
                        case TCP_DATA -> {
                            byte[] data = in.readNBytes(len);

                            Socket lc = connections.get(id);
                            if (lc != null) {
                                log("Sent to local server id=" + id + " len=" + len);
                                OutputStream os = lc.getOutputStream();
                                os.write(data);
                                os.flush();
                            } else {
                                // Buffer it instead of blocking
                                pendingData.computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>()).add(data);

                                log("Buffered id=" + id + " len=" + len);
                            }
                        }
                        case TCP_CLOSE -> {
                            pendingData.remove(id);
                            Socket lc = connections.remove(id);
                            if (lc != null) lc.close();
                        }
                        case PONG -> {
                            if (pingSentTs > 0) {
                                in.skipNBytes(len);
                                lastRttMs = System.currentTimeMillis() - pingSentTs;
                                System.out.println("Ping: " + lastRttMs + "ms");
                                continue;
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log("Tunnel Disconnected: " + e.getMessage());
                for (Integer i : connections.keySet()) {
                    try {
                        connections.remove(i).close();
                    } catch (IOException ignored) {}
                }
            } finally {
                Tunnel.sleep(5000);
            }
        }
    }

    private void connectLocal(int id) {
        try {
            Socket lc = new Socket(local.getAddress(), local.getPort());
            lc.setTcpNoDelay(true);
            connections.put(id, lc);

            Queue<byte[]> queue = pendingData.remove(id);
            if (queue != null) {
                OutputStream os = lc.getOutputStream();
                byte[] chunk;
                while ((chunk = queue.poll()) != null)
                    os.write(chunk);
                os.flush();
            }

            handleLocal(id, lc);
        } catch (IOException e) {
            log("#" + id + " Connection to " + local + " failed: " + e.getMessage());
            try {
                sendToTunnelServer(TCP_CLOSE, id, new byte[0]);
            } catch (IOException ignored) {}
        }
    }

    private void handleLocal(int id, Socket lc) {
        try (lc; InputStream in = lc.getInputStream()) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) {
                sendToTunnelServer(TCP_DATA, id, buf, len);
            }
        } catch (Exception e) {
            log("local-" + id + " " + e.getMessage());
        } finally {
            connections.remove(id);
            pendingData.remove(id);
            try {
                sendToTunnelServer(TCP_CLOSE, id, new byte[0]);
            } catch (IOException ignored) {}
            log("#" + id + " closed");
        }
    }

    private void pingLoop() {
        while (true) {
            if (lastRttMs > 10000) {
                log("Ping too high, reconnecting");

                try {
                    comm.close();
                } catch (IOException ignored) {}
            }

            sleep(PING_INTERVAL_MS);

            pingSentTs = System.currentTimeMillis();
            try {
                sendToTunnelServer(PING, -1, ByteBuffer.allocate(8).putLong(pingSentTs).array());
            } catch (IOException ignored) {}
        }
    }

    private synchronized void sendToTunnelServer(byte type, int id, byte[] data) throws IOException {
        sendToTunnelServer(type, id, data, data != null ? data.length : 0);
    }

    private synchronized void sendToTunnelServer(byte type, int id, byte[] data, int len) throws IOException {
        if (out == null) return;
        out.writeByte(type);
        out.writeInt(id);
        out.writeInt(len);
        if (len > 0) {
            out.write(data, 0, len);
        }
        out.flush();
    }
}