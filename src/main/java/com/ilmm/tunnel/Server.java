package com.ilmm.tunnel;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ilmm.tunnel.Tunnel.*;

public class Server {
    private final InetSocketAddress forward;
    private final InetSocketAddress comm;

    private final Map<Integer, Socket> tcpSessions = new ConcurrentHashMap<>();
    private volatile DataOutputStream tunnelOut;
    private final AtomicInteger tcpCounter = new AtomicInteger(1);
    private final Map<Integer, Queue<byte[]>> pendingWrites = new ConcurrentHashMap<>();

    private DatagramSocket udpSocket;
    private final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    private final AtomicInteger udpCounter = new AtomicInteger(200_000);

    private Shutdown shutdown;
    private Crypto crypto;

    public Server(InetSocketAddress forward, InetSocketAddress comm) {
        this.forward = forward;
        this.comm = comm;
    }

    public void setCrypto(Crypto crypto) {
        this.crypto = crypto;
    }

    public void startComm() {
        shutdown = new Shutdown();

        while (shutdown.isRunning()) {
            ServerSocket server = null;

            try {
                server = new ServerSocket(comm.getPort(), 0, comm.getAddress());

                log("Comm server listening on " + comm.getHostString() + ":" + comm.getPort());
                Socket sock = server.accept();
                log("Tunnel connected: " + sock.getRemoteSocketAddress());

                sock.setTcpNoDelay(true);

                tunnelOut = new DataOutputStream(sock.getOutputStream());
                DataInputStream in = new DataInputStream(sock.getInputStream());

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
                        case PING -> sendToTunnelClient(PONG, id, data); // echo timestamp back
                        case TCP_DATA -> {
                            pendingWrites.computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>()).add(data);

                            Socket s = tcpSessions.get(id);
                            if (s != null) flushPending(id, s);
                        }
                        case TCP_CLOSE -> {
                            Socket s = tcpSessions.remove(id);
                            if (s != null) s.close();
                        }
                        case UDP_DATA -> {
                            UdpSession s = udpSessions.get(id);
                            if (s != null) udpSocket.send(new DatagramPacket(data, len, s.address, s.port));
                        }
                        case UDP_CLOSE -> {
                            UdpSession s = udpSessions.remove(id);
                            if (s != null) reverseUdp.remove(s.key);
                        }
                    }
                }
            } catch (Exception e) {
                log("Tunnel Disconnected: " + e.getMessage());
                if (shutdown.isRunning()) sleep(2000);
            } finally {
                if (server != null) {
                    try {
                        server.close();
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                }
            }
        }
    }

    private void flushPending(int id, Socket s) {
        Queue<byte[]> q = pendingWrites.get(id);
        if (q == null) return;

        try {
            OutputStream os = s.getOutputStream();
            byte[] chunk;

            while ((chunk = q.poll()) != null) {
                os.write(chunk);
            }
            os.flush();
        } catch (IOException e) {
            log("Write failed id=" + id + " " + e.getMessage());
        }
    }

    public void startForward() throws Exception {
        try (ServerSocket server = new ServerSocket(forward.getPort(), 0, forward.getAddress())) {
            log("Forward port listening on " + forward.getHostString() + ":" + forward.getPort());

            while (shutdown.isRunning()) {
                try {
                    Socket client = server.accept();
                    int id = tcpCounter.getAndIncrement();
                    tcpSessions.put(id, client);

                    shutdown.start("tcp-" + id, () -> handleClient(id, client));
                } catch (RuntimeException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    private void handleClient(int id, Socket client) {
        try (client; InputStream in = client.getInputStream()) {
            // flush anything that arrived early
            flushPending(id, client);

            log("New connection #" + id);

            sendToTunnelClient(NEW_CONN, id, EMPTY_PACKET);

            byte[] buf = new byte[8192];
            int len;

            while ((len = in.read(buf)) != -1) {
                sendToTunnelClient(TCP_DATA, id, buf, len);
            }
        } catch (Exception e) {
//            log("LOCAL READ ERROR id=" + id + " " + e);
//            e.printStackTrace();
        } finally {
            tcpSessions.remove(id);
            log("Connection closed #" + id);
            try {
                sendToTunnelClient(TCP_CLOSE, id, EMPTY_PACKET);
            } catch (IOException ignored) {} catch (CryptoException e) {
                log("Crypto Error");
                e.printStackTrace();
                shutdown.shutdown();
            }
        }
    }

    public void startUdp() throws IOException {
        udpSocket = new DatagramSocket(forward);
        log("UDP listening on " + forward.getHostString() + ":" + forward.getPort());

        shutdown.start("udp", () -> {
            while (shutdown.isRunning()) {
                sleep(5000);
                long now = System.currentTimeMillis();
                udpSessions.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastSeen > 60000) {
                        reverseUdp.remove(e.getValue().key);
                        try {
                            sendToTunnelClient(UDP_CLOSE, e.getKey(), EMPTY_PACKET);
                        } catch (IOException ignored) {
                        } catch (CryptoException ex) {
                            log("Crypto Error");
                            ex.printStackTrace();
                            shutdown.shutdown();
                        }
                        return true;
                    }
                    return false;
                });
            }
        });

        byte[] buf = new byte[1500];
        while (shutdown.isRunning()) {
            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            udpSocket.receive(pkt);
            
            InetAddress addr = pkt.getAddress();
            int srcPort = pkt.getPort();
            String key = addr.toString() + ":" + srcPort;

            int id = reverseUdp.computeIfAbsent(key, k -> {
                int newId = udpCounter.getAndIncrement();
                udpSessions.put(newId, new UdpSession(addr, srcPort, key));
                return newId;
            });

            UdpSession session = udpSessions.get(id);
            if (session != null) session.lastSeen = System.currentTimeMillis();

            try {
                sendToTunnelClient(UDP_DATA, id, Arrays.copyOf(pkt.getData(), pkt.getLength()));
            } catch (CryptoException e) {
                log("Crypto Error");
                e.printStackTrace();
                shutdown.shutdown();
            }
        }
    }

    private synchronized void sendToTunnelClient(byte type, int id, byte[] data) throws IOException, CryptoException {
        sendToTunnelClient(type, id, data, data.length);
    }

    private synchronized void sendToTunnelClient(byte type, int id, byte[] payload, int len) throws IOException, CryptoException {
        if (tunnelOut == null) return;
        byte[] data = (crypto != null && payload.length > 0) ? crypto.encrypt(payload) : payload;
        log("Sending (server -> client) " + mapType(type) + " id=" + id + " len=" + len);

        tunnelOut.writeByte(type);
        tunnelOut.writeInt(id);
        tunnelOut.writeInt(data.length);
        tunnelOut.write(data);
        tunnelOut.flush();
    }
}