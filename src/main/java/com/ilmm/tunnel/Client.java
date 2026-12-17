package com.ilmm.tunnel;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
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


    private final Map<Integer, Socket> tcpSessions = new ConcurrentHashMap<>();
    private DataOutputStream tunnelOut;
    private final Map<Integer, Queue<byte[]>> pendingData = new ConcurrentHashMap<>();

    private DatagramSocket udpSocket;
    private final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    private final AtomicInteger udpCounter = new AtomicInteger(200_000);

    private long lastRttMs;
    private long pingSentTs;

    private Shutdown shutdown;
    private Crypto crypto;

    public Client(InetSocketAddress server, InetSocketAddress local) {
        this.server = server;
        this.local = local;
    }

    public void setCrypto(Crypto crypto) {
        this.crypto = crypto;
    }

    public void start() {
        shutdown = new Shutdown();

        shutdown.start("ping", this::pingLoop);

        while (shutdown.isRunning()) {
            try {
                comm = new Socket(server.getAddress(), server.getPort());
                tunnelOut = new DataOutputStream(comm.getOutputStream());
                log("Tunnel Connected");

                comm.setTcpNoDelay(true);

                DataInputStream in = new DataInputStream(comm.getInputStream());

                while (shutdown.isRunning()) {
                    byte type = in.readByte();
                    int id = in.readInt();
                    int len = in.readInt();
                    byte[] data = in.readNBytes(len);

                    if (crypto != null && data.length > 0) {
                        data = crypto.decrypt(data);
                        len = data.length;
                    }

                    log("Receiving " + mapType(type) + " id=" + id + " len=" + len);

                    switch (type) {
                        case NEW_CONN -> shutdown.start("local", () -> connectLocal(id));
                        case TCP_DATA -> {
                            Socket lc = tcpSessions.get(id);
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
                            // causing connections to close too early
//                            pendingData.remove(id);
//                            Socket lc = tcpSessions.remove(id);
//                            if (lc != null) lc.close();
                        }
                        case PONG -> {
                            if (pingSentTs > 0) {
                                lastRttMs = System.currentTimeMillis() - pingSentTs;
                                System.out.println("Ping: " + lastRttMs + "ms");
                            }
                        }
                        case UDP_DATA -> {
                            udpSessions.computeIfAbsent(id, k -> createUdpSession(id));
                            UdpSession s = udpSessions.get(id);
                            if (s != null) {
                                s.lastSeen = System.currentTimeMillis();
                                s.socket.send(new DatagramPacket(data, len, s.address, s.port));
                            }
                        }
                        case UDP_CLOSE -> {
                            UdpSession s = udpSessions.remove(id);
                            if (s != null) {
                                s.socket.close();
                                reverseUdp.remove(s.key);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log("Tunnel Disconnected: " + e.getMessage());
                for (Integer i : tcpSessions.keySet()) {
                    try {
                        tcpSessions.remove(i).close();
                    } catch (IOException ignored) {}
                }
            } finally {
                if (shutdown.isRunning()) Tunnel.sleep(5000);
            }
        }
    }

    private void readUdpReplies(int id, DatagramSocket socket) {
        byte[] buf = new byte[1500];
        try {
            while (!socket.isClosed() && shutdown.isRunning()) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                socket.receive(pkt);
                sendToTunnelServer(UDP_DATA, id, pkt.getData(), pkt.getLength());
                UdpSession s = udpSessions.get(id);
                if (s != null) s.lastSeen = System.currentTimeMillis();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private UdpSession createUdpSession(int id) {
        try {
            DatagramSocket s = new DatagramSocket(0);
            UdpSession session = new UdpSession(InetAddress.getByName(local.getHostName()), local.getPort(), local + ":" + id);
            session.socket = s;
            shutdown.start("read-udp-replies-" + id, () -> readUdpReplies(id, s));
            return session;
        } catch (Exception e) {
            log("udp error");
            e.printStackTrace();
            return null;
        }
    }

    public void startUdp() throws IOException {
        udpSocket = new DatagramSocket(0);
        log("Client UDP listening on " + udpSocket.getLocalPort());

        shutdown.start("udp", () -> {
            while (shutdown.isRunning()) {
                sleep(5900);
                long now = System.currentTimeMillis();
                udpSessions.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastSeen > 60000) {
                        try {
                            sendToTunnelServer(UDP_CLOSE, e.getKey(), EMPTY_PACKET);
                            return true;
                        } catch (IOException ex) {
                            ex.printStackTrace();
                        } catch (CryptoException ex) {
                            log("Crypto Error");
                            ex.printStackTrace();
                            shutdown.shutdown();
                        }
                    }
                    return false;
                });
            }
        }).start();

        byte[] buf = new byte[1500];
        while (shutdown.isRunning()) {
            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            try {
                udpSocket.receive(pkt);
            } catch (SocketException e) {

            }

            InetAddress addr = pkt.getAddress();
            int srcPort = pkt.getPort();
            String key = addr.toString() + ":" + srcPort;

            int id = reverseUdp.computeIfAbsent(key, k -> {
                int newId = udpCounter.getAndIncrement();
                udpSessions.put(newId, new UdpSession(addr, srcPort, key));
                return newId;
            });

            try {
                sendToTunnelServer(UDP_DATA, id, Arrays.copyOf(pkt.getData(), pkt.getLength()));
            } catch (CryptoException e) {
                log("Crypto Error");
                e.printStackTrace();
                shutdown.shutdown();
            }
        }
    }

    private void connectLocal(int id) {
        try {
            Socket lc = new Socket(local.getAddress(), local.getPort());
            lc.setTcpNoDelay(true);
            tcpSessions.put(id, lc);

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
                sendToTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
            } catch (IOException ignored) {

            } catch (CryptoException ex) {
                log("Crypto Error");
                e.printStackTrace();
                shutdown.shutdown();
            }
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
            tcpSessions.remove(id);
            pendingData.remove(id);
            try {
                sendToTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
            } catch (IOException ignored) {

            } catch (CryptoException e) {
                log("Crypto Error");
                e.printStackTrace();
                shutdown.shutdown();
            }
            log("#" + id + " closed");
        }
    }

    private void pingLoop() {
        while (shutdown.isRunning()) {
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
            } catch (Exception ignored) {}
        }
    }

    private synchronized void sendToTunnelServer(byte type, int id, byte[] data) throws IOException, CryptoException {
        sendToTunnelServer(type, id, data, data != null ? data.length : 0);
    }

    private synchronized void sendToTunnelServer(byte type, int id, byte[] data, int len) throws IOException, CryptoException {
        if (tunnelOut == null) return;
        data = (crypto != null && data.length > 0) ? crypto.encrypt(data) : data;
        if (crypto != null) len = data.length;

        log("Sending (client -> server) " + mapType(type) + " id=" + id + " len=" + len);
        tunnelOut.writeByte(type);
        tunnelOut.writeInt(id);
        tunnelOut.writeInt(len);
        if (len > 0) {
            tunnelOut.write(data, 0, len);
        }
        tunnelOut.flush();
    }
}