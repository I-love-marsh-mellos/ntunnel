package com.ilmm.tunnel;

import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ilmm.tunnel.Tunnel.*;

public class Client {
    private final InetSocketAddress server;
    private final InetSocketAddress local;
    private Socket sock;

    private final Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    private DataOutputStream tunnelOut;
    private final Map<Integer, Queue<byte[]>> pendingData = new ConcurrentHashMap<>();

    private DatagramSocket udpSocket;
    private final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    private final AtomicInteger udpCounter = new AtomicInteger(200000);

    private Shutdown shutdown;
    private Crypto crypto;
    private boolean tcpEnabled = false;

    public Client(InetSocketAddress server, InetSocketAddress local) {
        this.server = server;
        this.local = local;
    }

    public void startComm() {
        if (shutdown != null && shutdown.getState("comm")) return;
        shutdown = new Shutdown();
        shutdown.setState("comm", true);

        while (shutdown.isRunning()) {
            try {
                sock = new Socket(server.getAddress(), server.getPort());
                tunnelOut = new DataOutputStream(sock.getOutputStream());
                log("Connected to server");

                if (crypto != null) {
                    byte[] token = crypto.makeAuthToken();
                    tunnelOut.writeByte(AUTH);
                    tunnelOut.writeInt(token.length);
                    tunnelOut.write(token);
                    tunnelOut.flush();
                    log("Auth token sent");
                }

                sock.setTcpNoDelay(true);

                DataInputStream in = new DataInputStream(sock.getInputStream());

                while (shutdown.isRunning()) {
                    byte type = in.readByte();
                    int id = in.readInt();
                    int len = in.readInt();

                    if (type == NEW_CONN) {
                        if (!tcpEnabled) {
                            sendPacketTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
                            continue;
                        }

                        shutdown.start("client-" + id, () -> {
                            try {
                                log("Connecting to " + local + " id=" + id);
                                Socket lc = new Socket(local.getAddress(), local.getPort());
                                log("Connected " + local + " id=" + id);

                                lc.setTcpNoDelay(true);

                                connections.put(id, lc);

                                // Flush any buffered data
                                Queue<byte[]> queue = pendingData.remove(id);
                                if (queue != null) {
                                    OutputStream os = lc.getOutputStream();
                                    byte[] chunk;
                                    while ((chunk = queue.poll()) != null) {
                                        os.write(chunk);
                                    }
                                    os.flush();
                                    log("Flushed buffered data for id=" + id);
                                }

                                handleLocal(id, lc);
                            } catch (IOException e) {
                                System.err.println("Connection to " + local + " could not be established\n" + e.getMessage());

                                sendPacketTunnelServer(TCP_CLOSE, id, new byte[0]);
                            }
                        }).start();
                        log("Opened local connection #" + id);
                    } else if (type == TCP_DATA) {
                        byte[] data = in.readNBytes(len);
                        if (crypto != null && data.length > 0) data = crypto.decrypt(data);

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
                    } else if (type == TCP_CLOSE) {
                        pendingData.remove(id);
                        Socket lc = connections.remove(id);
                        if (lc != null) lc.close();
                    } else if (type == UDP_DATA) {
                        byte[] data = in.readNBytes(len);
                        if (crypto != null && data.length > 0) data = crypto.decrypt(data);

                        udpSessions.computeIfAbsent(id, k -> {
                            try {
                                DatagramSocket s = new DatagramSocket(0);
                                UdpSession session = new UdpSession(
                                        InetAddress.getByName(local.getHostName()), local.getPort(),
                                        local + ":" + id
                                );
                                session.socket = s;
                                shutdown.start("udp-reply-" + id, () -> readUdpReplies(id, s));
                                return session;
                            } catch (Exception e) {
                                log("UDP session create failed: " + e.getMessage());
                                return null;
                            }
                        });

                        UdpSession session = udpSessions.get(id);
                        if (session != null) {
                            session.lastSeen = System.currentTimeMillis();
                            DatagramPacket pkt = new DatagramPacket(
                                    data, data.length, session.address, session.port);
                            session.socket.send(pkt);
                        }
                    } else if (type == UDP_CLOSE) {
                        UdpSession s = udpSessions.remove(id);
                        if (s != null) {
                            s.socket.close();
                            reverseUdp.remove(s.key);
                        }
                    }
                }
            } catch (Exception e) {
                log("Disconnected: " + e.getMessage());
                for (Socket socket : connections.values()) {
                    try {
                        socket.close();
                    } catch (IOException ignored) {}
                }

                tunnelOut = null;
                connections.clear();
                pendingData.clear();
                udpSessions.clear();
                reverseUdp.clear();

                if (shutdown.isRunning()) sleep(3000);
            }
        }
    }

    void readUdpReplies(int id, DatagramSocket socket) {
        byte[] buf = new byte[1500];
        try {
            while (!socket.isClosed()) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                socket.receive(pkt);
                byte[] data = Arrays.copyOf(pkt.getData(), pkt.getLength());
                log("UDP reply from local id=" + id + " len=" + data.length);
                sendPacketTunnelServer(UDP_DATA, id, data);

                UdpSession s = udpSessions.get(id);
                if (s != null) s.lastSeen = System.currentTimeMillis();
            }
        } catch (Exception e) {
            if (!socket.isClosed()) log("UDP reply read error id=" + id + ": " + e.getMessage());
        }
    }

    private void handleLocal(int id, Socket lc) {
        System.out.println("Start reading from local id=" + id);
        try (lc; InputStream in = lc.getInputStream()) {
            byte[] buf = new byte[8192];
            int len;

            while ((len = in.read(buf)) != -1) {
                log("Reading from local id=" + id + " len=" + len);
                sendPacketTunnelServer(TCP_DATA, id, Arrays.copyOf(buf, len));
            }
        } catch (Exception e) {
            System.out.println(e.getMessage());
        } finally {
            connections.remove(id);
            sendPacketTunnelServer(TCP_CLOSE, id, new byte[0]);
            log("Closed local #" + id);
        }
    }

    private synchronized void sendPacketTunnelServer(byte type, int id, byte[] data) {
        try {
            if (crypto != null && data.length > 0) data = crypto.encrypt(data);

            log("Sending (client -> server) " + mapType(type) + " id=" + id + " len=" + data.length);
            tunnelOut.writeByte(type);
            tunnelOut.writeInt(id);
            tunnelOut.writeInt(data.length);
            tunnelOut.write(data);
            tunnelOut.flush();
        } catch (Exception e) {
            log("Send error: " + e.getMessage());
        }
    }

    public void startUdp() throws Exception {
        udpSocket = new DatagramSocket(0);
        log("Client UDP listening on " + udpSocket.getLocalPort());

        byte[] buf = new byte[1500];

        shutdown.start("udp", () -> {
            while (shutdown.isRunning()) {
                long now = System.currentTimeMillis();

                udpSessions.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastSeen > 60000) {
                        sendPacketTunnelServer(UDP_CLOSE, e.getKey(), new byte[0]);
                        return true;
                    }
                    return false;
                });

                sleep(5000);
            }
        });

        while (shutdown.isRunning()) {
            DatagramPacket packet = new DatagramPacket(buf, buf.length);
            udpSocket.receive(packet);

            InetAddress addr = packet.getAddress();
            int portRemote = packet.getPort();

            String key = addr.toString() + ":" + portRemote;

            int id = reverseUdp.computeIfAbsent(key, k -> {
                int newId = udpCounter.getAndIncrement();
                udpSessions.put(newId, new UdpSession(addr, portRemote, key));
                log("New client UDP session id=" + newId);
                return newId;
            });

            byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());

            sendPacketTunnelServer(UDP_DATA, id, data);
        }
    }

    public void setCrypto(Crypto crypto) {
        if (shutdown.isRunning()) throw new IllegalStateException("crypto cannot be set while running");
        this.crypto = crypto;
    }

    public void startTcp() {
        this.tcpEnabled = true;
    }
}