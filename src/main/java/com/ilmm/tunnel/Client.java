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
    private final InetSocketAddress local;

    // tcp
    private final Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    private final Map<Integer, Queue<byte[]>> pendingData = new ConcurrentHashMap<>();

    // udp
    private DatagramSocket udpSocket;
    private final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    private final AtomicInteger udpCounter = new AtomicInteger(200000);

    private final Shutdown shutdown;
    private final Metrics metrics;
    private final EventTarget target;
    private final TunnelDataChannel transport;

    private long lastRttMs;
    private volatile long pingSentTs;
    private static final int PING_INTERVAL_MS = 5000;
    private boolean tcpEnabled = false;

    private RouteInfo peerInfo = null;
    private final RouteInfo localInfo;

    public Client(TunnelDataChannel transport, InetSocketAddress local, EventTarget target) {
        this.shutdown = new Shutdown();
        this.local = local;
        this.transport = transport;
        this.target = target;
        this.metrics = new Metrics(target);
        metrics.start();

        this.localInfo = new RouteInfo(getHostname(), local.getHostString() + ":" + local.getPort());

        transport.setTarget(target);
        transport.setMetrics(metrics);
        shutdown.register(transport);

        transport.setListener(new TunnelConnectionListener() {
            @Override
            public void opened(String s) {
                target.emit(new TunnelEvent.TunnelConnected(s));
                shutdown.start("route-info", () -> {
                    Tunnel.sleep(2000);
                    sendPacketTunnelServer(ROUTE_INFO, -1, localInfo.toBytes());
                });
            }

            @Override
            public void closed(String s) {
                target.emit(new TunnelEvent.TunnelDisconnected(s));
                for (Map.Entry<Integer, Socket> entry : connections.entrySet()) {
                    metrics.removeConn(entry.getKey());
                    target.emit(new TunnelEvent.ConnectionClosed(entry.getKey(), TunnelEvent.Protocol.TCP));
                        try {
                        entry.getValue().close();
                    } catch (IOException ignored) {}
                }

                for (Map.Entry<Integer, UdpSession> entry : udpSessions.entrySet()) {
                    entry.getValue().socket.close();
                    metrics.removeConn(entry.getKey());
                    target.emit(new TunnelEvent.ConnectionClosed(entry.getKey(), TunnelEvent.Protocol.UDP));
                }

                udpSessions.clear();
                reverseUdp.clear();
                connections.clear();
                pendingData.clear();
            }
        });

        transport.onReceivePacket((type, id, data) -> {
            if (type == AUTH_OK) {
                return;
            }

            if (type == AUTH_FAIL) {
                target.emit(new TunnelEvent.AuthFailed("Server refused auth"));
                return;
            }

            if (type == PONG) {
                if (pingSentTs > 0) {
                    lastRttMs = System.currentTimeMillis() - pingSentTs;
                    target.emit(new TunnelEvent.PingUpdated(lastRttMs));
                }
                return;
            }

            if (type == ROUTE_INFO) {
                peerInfo = RouteInfo.fromBytes(data);
                target.emit(new TunnelEvent.RouteInfoUpdated(localInfo, peerInfo));
            }

            if (id < 0) return;

            switch (type) {
                case NEW_TCP -> {
                    if (tcpEnabled) {
                        String remoteAddress = new String(data);
                        shutdown.start("local-" + id, () -> connectLocal(id, remoteAddress));
                    } else {
                        target.log("Rejected TCP #" + id + " (TCP disabled)");
                        sendPacketTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
                    }
                }

                case TCP_DATA -> {
                    pendingData.computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>()).add(data);
                    Socket lc = connections.get(id);
                    if (lc != null) flushPendingToLocal(id, lc);
                }

                case TCP_CLOSE -> {
                    Queue<byte[]> q = pendingData.remove(id);
                    Socket s = connections.remove(id);
                    if (s != null) {
                        if (q != null && !q.isEmpty()) flushPendingToLocal(id, s);
                        try {
                            s.close();
                        } catch (IOException ignored) {}
                    }

                    pendingData.remove(id);
                    metrics.removeConn(id);
                    target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
                }

                case NEW_UDP -> {
                    String remoteAddress = new String(data);
                    udpSessions.put(id, createUdpSession(id, remoteAddress));
                }

                case UDP_DATA -> {
                    UdpSession s = udpSessions.get(id);
                    if (s != null) {
                        s.lastSeen = System.currentTimeMillis();
                        try {
                            s.socket.send(new DatagramPacket(data, data.length, s.address, s.port));
                        } catch (IOException e) {
                            target.error("udp-send-" + id, e.getMessage());
                        }
                    }
                }

                case UDP_CLOSE -> {
                    UdpSession s = udpSessions.remove(id);
                    if (s != null) {
                        s.socket.close();
                        reverseUdp.remove(s.key);
                    }

                    metrics.removeConn(id);
                    target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.UDP));
                }
            }
        });

        shutdown.start("ping", this::pingLoop);
    }

    private void flushPendingToLocal(int id, Socket lc) {
        Queue<byte[]> q = pendingData.get(id);
        if (q == null) return;
        try {
            OutputStream os = lc.getOutputStream();
            byte[] chunk;
            while ((chunk = q.poll()) != null) os.write(chunk);
            os.flush();
        } catch (IOException e) {
            target.error("flush-local-" + id, e.getMessage());

            connections.remove(id);
            pendingData.remove(id);
            metrics.removeConn(id);
            target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
            sendPacketTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
            try {
                lc.close();
            } catch (IOException ignored) {}
        }
    }

    private void connectLocal(int id, String remoteAddress) {
        try {
            Socket lc = new Socket(local.getAddress(), local.getPort());
            lc.setTcpNoDelay(true);
            connections.put(id, lc);
            metrics.registerConn(id, TunnelEvent.Protocol.TCP);
            target.emit(new TunnelEvent.ConnectionOpened(id, TunnelEvent.Protocol.TCP, remoteAddress));

            flushPendingToLocal(id, lc);

            handleLocal(id, lc);
        } catch (IOException e) {
            target.error("local-" + id, "Connection to " + local + " failed: " + e.getMessage());
            sendPacketTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
        } finally {
            pendingData.remove(id);
            metrics.removeConn(id);
            target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
        }
    }

    private void pingLoop() {
        while (!shutdown.isShutdown()) {
            sleep(PING_INTERVAL_MS);
            if (shutdown.isShutdown()) break;
            pingSentTs = System.currentTimeMillis();
            sendPacketTunnelServer(PING, -1, ByteBuffer.allocate(16).putLong(pingSentTs).putLong(lastRttMs).array());
        }
    }

    private UdpSession createUdpSession(int id, String remoteAddress) {
        try {
            DatagramSocket s = new DatagramSocket(0);
            UdpSession session = new UdpSession(InetAddress.getByName(local.getHostName()), local.getPort(), local + ":" + id);
            session.socket = s;
            metrics.registerConn(id, TunnelEvent.Protocol.UDP);
            target.emit(new TunnelEvent.ConnectionOpened(id, TunnelEvent.Protocol.UDP, remoteAddress));
            shutdown.start("udp-reply-" + id, () -> readUdpReplies(id, s));
            return session;
        } catch (Exception e) {
            target.error("udp-session-" + id, e.getMessage());
            return null;
        }
    }

    void readUdpReplies(int id, DatagramSocket socket) {
        byte[] buf = new byte[1500];
        try {
            while (!socket.isClosed()) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                socket.receive(pkt);
                byte[] data = pkt.getData();
                target.logExtra("UDP reply from local id=" + id + " len=" + data.length);
                sendPacketTunnelServer(UDP_DATA, id, Arrays.copyOfRange(buf, 0, pkt.getLength()));

                UdpSession s = udpSessions.get(id);
                if (s != null) s.lastSeen = System.currentTimeMillis();
            }
        } catch (Exception e) {
            if (!socket.isClosed()) target.logExtra("UDP reply read error id=" + id + ": " + e.getMessage());
            socket.close();

            UdpSession session = udpSessions.remove(id);
            if (session != null) reverseUdp.remove(session.key);

            metrics.removeConn(id);
            target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.UDP));
            sendPacketTunnelServer(UDP_CLOSE, id, EMPTY_PACKET);
        }
    }

    private void handleLocal(int id, Socket lc) {
        target.logExtra("Start reading from local id=" + id);
        try (lc; InputStream in = lc.getInputStream()) {
            byte[] buf = new byte[8192];
            int len;

            while ((len = in.read(buf)) != -1) {
                target.logExtra("Reading from local id=" + id + " len=" + len);
                sendPacketTunnelServer(TCP_DATA, id, Arrays.copyOf(buf, len));
            }
        } catch (Exception e) {
            // TODO: log errors in a separate place in TUI
        } finally {
            connections.remove(id);
            pendingData.remove(id);
            target.logExtra("Closed local #" + id);
            sendPacketTunnelServer(TCP_CLOSE, id, EMPTY_PACKET);
            metrics.removeConn(id);
            target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
        }
    }

    private synchronized void sendPacketTunnelServer(byte type, int id, byte[] data) {
        try {
            target.logExtra("Sending (client -> server) " + mapType(type) + " id=" + id + " len=" + data.length);
            transport.sendPacket(type, id, data);
        } catch (Exception e) {
            target.logExtra("Send error: " + e.getMessage());
        }
    }

    public void startUdp() throws Exception {
        udpSocket = new DatagramSocket(0);
        shutdown.register(udpSocket);

        target.logExtra("Client UDP listening on " + udpSocket.getLocalPort());

        byte[] buf = new byte[1500];

        shutdown.start("udp", () -> {
            while (shutdown.isRunning()) {
                long now = System.currentTimeMillis();

                udpSessions.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastSeen > 60000) {
                        target.emit(new TunnelEvent.ConnectionClosed(e.getKey(), TunnelEvent.Protocol.UDP));
                        sendPacketTunnelServer(UDP_CLOSE, e.getKey(), EMPTY_PACKET);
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
                target.logExtra("New client UDP session id=" + newId);
                return newId;
            });

            byte[] data = packet.getData();
            sendPacketTunnelServer(UDP_DATA, id, data);
        }
    }

    public void startTcp() {
        this.tcpEnabled = true;
    }

    public long getLastRttMs() {
        return lastRttMs;
    }

    public void close() {
        shutdown.shutdown();
        metrics.stop();
        transport.close();
    }
}