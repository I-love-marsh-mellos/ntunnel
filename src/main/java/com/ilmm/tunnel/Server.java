package com.ilmm.tunnel;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ilmm.tunnel.Tunnel.*;

public class Server {
    private final InetSocketAddress forward;
    private final InetSocketAddress comm;

    private Crypto crypto;

    private final Set<String> seenNonces = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public Server(InetSocketAddress forward, InetSocketAddress comm) {
        this.forward = forward;
        this.comm = comm;
    }

    // tcp
    private final Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    private volatile DataOutputStream tunnelOut;
    private final AtomicInteger connCounter = new AtomicInteger(1);
    private final Map<Integer, Queue<byte[]>> pendingWrites = new ConcurrentHashMap<>();

    // udp
    private DatagramSocket udpSocket;
    private final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    private final AtomicInteger udpCounter = new AtomicInteger(100000); // separate ID space

    private Shutdown shutdown;

    public void startComm() throws IOException {
        if (shutdown != null && shutdown.getState("comm")) return;
        shutdown = new Shutdown();
        shutdown.setState("comm", true);

        ServerSocket server = null;
        while (shutdown.isRunning()) {
            try {
                server = new ServerSocket(comm.getPort(), 0, comm.getAddress());
                log("Comm server listening on " + comm.getHostString() + ":" + comm.getPort());
                Socket sock = server.accept();
                log("Client connected: " + sock.getRemoteSocketAddress());

                if (crypto != null) {
                    AtomicBoolean kick = new AtomicBoolean(true);

                    shutdown.start("auth", () -> {
                        try {
                            Thread.sleep(5000);
                            if (kick.get()) {
                                log("Auth failed: auth timeout");
                                sock.close();
                            }
                        } catch (IOException | InterruptedException e) {
                            throw new RuntimeException(e);
                        }
                    });

                    DataInputStream authIn = new DataInputStream(sock.getInputStream());

                    byte msgType = authIn.readByte();
                    if (msgType != AUTH) {
                        log("Auth failed: unexpected message type " + msgType);
                        sock.close();
                        continue; // back to accept loop
                    }

                    int tokenLen = authIn.readInt();
                    byte[] token = authIn.readNBytes(tokenLen);

                    try {
                        byte[] authNonce = crypto.verifyAuthToken(token);
                        String nonceHex = HexFormat.of().formatHex(authNonce);

                        if (!seenNonces.add(nonceHex)) {
                            throw new SecurityException("Replayed nonce: " + nonceHex);
                        }

                        log("Client authenticated successfully, nonce=" + nonceHex);

                        kick.set(false);
                    } catch (Exception e) {
                        log("Auth failed: " + e.getMessage());
                        sock.close();
                        continue;
                    }
                }

                sock.setTcpNoDelay(true);

                tunnelOut = new DataOutputStream(sock.getOutputStream());
                DataInputStream in = new DataInputStream(sock.getInputStream());

                while (shutdown.isRunning()) {
                    byte type = in.readByte();
                    int id = in.readInt();
                    int len = in.readInt();

                    log("Receiving " + mapType(type) + " id=" + id + " len=" + len);

                    if (type == TCP_DATA) {
                        byte[] data = in.readNBytes(len);
                        if (crypto != null && data.length > 0) data = crypto.decrypt(data);

                        pendingWrites.computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>()).add(data);

                        Socket s = connections.get(id);
                        if (s != null) {
                            flushPending(id, s);
                        }
                    } else if (type == TCP_CLOSE) {
                        Socket s = connections.remove(id);
                        if (s != null) s.close();
                    } else if (type == UDP_DATA) {
                        byte[] data = in.readNBytes(len);
                        if (crypto != null && data.length > 0) data = crypto.decrypt(data);

                        UdpSession session = udpSessions.get(id);
                        if (session != null) {
                            DatagramPacket packet = new DatagramPacket(
                                    data,
                                    data.length,
                                    session.address,
                                    session.port
                            );
                            udpSocket.send(packet);
                        }
                    } else if (type == UDP_CLOSE) {
                        UdpSession s = udpSessions.remove(id);
                        if (s != null) reverseUdp.remove(s.key);
                    }
                }
            } catch (Exception e) {
                if (server != null) try { server.close(); } catch (IOException ignored) {}
                log("Comm error: " + e.getMessage());
                if (shutdown.isRunning()) sleep(2000);
            } finally {
                tunnelOut = null;
                udpSocket.close();
                reverseUdp.clear();
                udpSessions.clear();
                connections.clear();
                pendingWrites.clear();
            }
        }

        if (server != null) server.close();
    }

    void flushPending(int id, Socket s) {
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

    public void startTcp() throws Exception {
        ServerSocket server = new ServerSocket(forward.getPort(), 0, forward.getAddress());
        log("TCP forward port listening on " + forward.getHostString() + ":" + forward.getPort());

        if (crypto != null) startNonceCleanup();

        while (shutdown.isRunning()) {
            Socket client = server.accept();
            int id = connCounter.getAndIncrement();
            connections.put(id, client);

            // flush anything that arrived early
            flushPending(id, client);

            log("New connection #" + id);

            sendPacketTunnelClient(NEW_CONN, id, new byte[0]);

            shutdown.start("client-" + id, () -> handleClient(id, client));
        }
    }

    private void handleClient(int id, Socket client) {
        try (client; InputStream in = client.getInputStream()) {
            byte[] buf = new byte[8192];
            int len;

            while ((len = in.read(buf)) != -1) {
                sendPacketTunnelClient(TCP_DATA, id, Arrays.copyOf(buf, len));
            }
        } catch (Exception e) {
            log("LOCAL READ ERROR id=" + id + " " + e);
            e.printStackTrace();
        } finally {
            connections.remove(id);
            log("Connection closed #" + id);

            try {
                sendPacketTunnelClient(TCP_CLOSE, id, new byte[0]);
            } catch (CryptoException | IOException ignored) {}
        }
    }

    public void startUdp() throws Exception {
        udpSocket = new DatagramSocket(forward);
        log("UDP listening on " + forward.getHostString() + ":" + forward.getPort());

        byte[] buf = new byte[1500];

        shutdown.start("udp", () -> {
            while (shutdown.isRunning()) {
                long now = System.currentTimeMillis();

                udpSessions.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastSeen > 60000) {
                        try {
                            sendPacketTunnelClient(UDP_CLOSE, e.getKey(), new byte[0]);
                        } catch (CryptoException | IOException ignored) {}
                        return true;
                    }
                    return false;
                });

                sleep(5000);
            }
        }).start();

        while (shutdown.isRunning()) {
            DatagramPacket packet = new DatagramPacket(buf, buf.length);
            udpSocket.receive(packet);

            System.out.println("Recv UDP Packet");

            InetAddress addr = packet.getAddress();
            int portRemote = packet.getPort();

            String key = addr.toString() + ":" + portRemote;

            int id = reverseUdp.computeIfAbsent(key, k -> {
                int newId = udpCounter.getAndIncrement();
                udpSessions.put(newId, new UdpSession(addr, portRemote, key));
                log("New UDP session id=" + newId + " " + key);
                return newId;
            });

            UdpSession session = udpSessions.get(id);
            if (session != null) {
                session.lastSeen = System.currentTimeMillis();
            }

            byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());

            sendPacketTunnelClient(UDP_DATA, id, data);
        }
    }

    private synchronized void sendPacketTunnelClient(byte type, int id, byte[] data) throws CryptoException, IOException {
        if (crypto != null && data.length > 0) data = crypto.encrypt(data);

        if (tunnelOut == null) return;
        log("Sending (server -> client) " + mapType(type) + " id=" + id + " len=" + data.length);
        tunnelOut.writeByte(type);
        tunnelOut.writeInt(id);
        tunnelOut.writeInt(data.length);
        tunnelOut.write(data);
        tunnelOut.flush();
    }

    private void startNonceCleanup() {
        shutdown.start("nonce", () -> {
            while (shutdown.isRunning()) {
                sleep(30_000);
                seenNonces.clear();
            }
        }).start();
    }

    public void setCrypto(Crypto crypto) {
        if (shutdown.isRunning()) throw new IllegalStateException("crypto cannot be set while running");
        this.crypto = crypto;
    }
}