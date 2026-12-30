package com.ilmm.tunnel;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ilmm.tunnel.Tunnel.*;

public class Server {
    private final InetSocketAddress forward;

    // tcp
    private final Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    private final AtomicInteger connCounter = new AtomicInteger(1);
    private final Map<Integer, Queue<byte[]>> pendingWrites = new ConcurrentHashMap<>();

    // udp
    private DatagramSocket udpSocket;
    private final Map<Integer, UdpSession> udpSessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> reverseUdp = new ConcurrentHashMap<>();
    private final AtomicInteger udpCounter = new AtomicInteger(100000); // separate ID space

    private final Shutdown shutdown;
    private final Metrics metrics;
    private final EventTarget target;
    private final TunnelDataChannel transport;

    private volatile long lastRttMs;
    private final AtomicBoolean allowConnections = new AtomicBoolean(false);

    private RouteInfo peerInfo = null;
    private final RouteInfo localInfo;

    public Server(TunnelDataChannel transport, InetSocketAddress forward, EventTarget target) {
        this.shutdown = new Shutdown();
        this.forward = forward;
        this.transport = transport;
        this.target = target;
        this.metrics = new Metrics(target);
        metrics.start();

        this.localInfo = new RouteInfo(getHostname(), forward.getHostString() + ":" + forward.getPort());

        transport.setTarget(target);
        transport.setMetrics(metrics);

        transport.setListener(new TunnelConnectionListener() {
            @Override
            public void opened(String s) {
                target.emit(new TunnelEvent.TunnelConnected(s));
                allowConnections.set(true);

                shutdown.start("route-info", () -> {
                    Tunnel.sleep(2000);
                    sendPacketTunnelClient(ROUTE_INFO, -1, localInfo.toBytes());
                });
            }

            @Override
            public void closed(String s) {
                allowConnections.set(false);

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
                pendingWrites.clear();
            }
        });

        transport.onReceivePacket((type, id, data) -> {
            if (type == PING) {
                if (data != null && data.length >= 16) {
                    long p = ByteBuffer.wrap(data).getLong(8);
                    if (p != -1) {
                        lastRttMs = p;
                        target.emit(new TunnelEvent.PingUpdated(p));
                    }

                    sendPacketTunnelClient(PONG, id, data);
                }
            }

            if (type == ROUTE_INFO) {
                peerInfo = RouteInfo.fromBytes(data);
                target.emit(new TunnelEvent.RouteInfoUpdated(localInfo, peerInfo));
            }

            if (id < 0) return;

            switch (type) {
                case TCP_DATA -> {
                    pendingWrites.computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>()).add(data);
                    Socket s = connections.get(id);
                    if (s != null) flushPending(id, s);
                }

                case TCP_CLOSE -> {
                    Queue<byte[]> q = pendingWrites.remove(id);
                    Socket s = connections.remove(id);
                    if (s != null) {
                        if (q != null && !q.isEmpty()) flushPending(id, s);
                        try {
                            s.close();
                        } catch (IOException ignored) {}
                    }

                    metrics.removeConn(id);
                    target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
                }

                case UDP_DATA -> {
                    UdpSession s = udpSessions.get(id);
                    if (s != null) {
                        try {
                            udpSocket.send(new DatagramPacket(data, data.length, s.address, s.port));
                        } catch (IOException e) {
                            target.error("udp-send-" + id, e.getMessage());
                        }
                    }
                }

                case UDP_CLOSE -> {
                    UdpSession s = udpSessions.remove(id);
                    if (s != null) reverseUdp.remove(s.key);
                    metrics.removeConn(id);
                    target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.UDP));
                }

                case ROUTE_INFO -> {
                    peerInfo = RouteInfo.fromBytes(data);
                    target.emit(new TunnelEvent.RouteInfoUpdated(localInfo, peerInfo));
                }
            }
        });

        shutdown.register(transport);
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
            target.logExtra("Write failed id=" + id + " " + e.getMessage());
            try {
                s.close();
            } catch (IOException ignored) {}

            connections.remove(id);
            pendingWrites.remove(id);
            target.logExtra("Connection closed #" + id);
            metrics.removeConn(id);
            target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
            sendPacketTunnelClient(TCP_CLOSE, id, EMPTY_PACKET);
        }
    }

    public void startTcp() throws Exception {
        ServerSocket server = new ServerSocket(forward.getPort(), 0, forward.getAddress());
        shutdown.register(server);
        target.logExtra("TCP forward port listening on " + forward.getHostString() + ":" + forward.getPort());

        shutdown.start("tcp", () -> {
            try {
                while (shutdown.isRunning()) {
                    Socket client = server.accept();

                    if (!allowConnections.get()) {
                        client.close();
                        continue;
                    }

                    int id = connCounter.getAndIncrement();
                    connections.put(id, client);

                    shutdown.start("client-" + id, () -> handleClient(id, client));
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private void handleClient(int id, Socket client) {
        // flush anything that arrived early
        flushPending(id, client);

        metrics.registerConn(id, TunnelEvent.Protocol.TCP);
        target.emit(new TunnelEvent.ConnectionOpened(id, TunnelEvent.Protocol.TCP, client.getRemoteSocketAddress().toString()));
        target.logExtra("New connection #" + id);

        sendPacketTunnelClient(NEW_TCP, id, client.getRemoteSocketAddress().toString().getBytes(StandardCharsets.UTF_8));

        try (client; InputStream in = client.getInputStream()) {
            byte[] buf = new byte[8192];
            int len;

            while ((len = in.read(buf)) != -1) {
                sendPacketTunnelClient(TCP_DATA, id, Arrays.copyOf(buf, len));
            }
        } catch (Exception e) {
            // TODO: log errors in a separate place in TUI
            target.logExtra("LOCAL READ ERROR id=" + id + " " + e);
        } finally {
            connections.remove(id);
            pendingWrites.remove(id);
            target.logExtra("Connection closed #" + id);
            metrics.removeConn(id);
            target.emit(new TunnelEvent.ConnectionClosed(id, TunnelEvent.Protocol.TCP));
            sendPacketTunnelClient(TCP_CLOSE, id, EMPTY_PACKET);
        }
    }

    public void startUdp() throws Exception {
        udpSocket = new DatagramSocket(forward);
        target.logExtra("UDP listening on " + forward.getHostString() + ":" + forward.getPort());

        byte[] buf = new byte[1500];

        shutdown.start("udp", () -> {
            while (shutdown.isRunning()) {
                long now = System.currentTimeMillis();

                udpSessions.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastSeen > 60000) {
                        target.emit(new TunnelEvent.ConnectionClosed(e.getKey(), TunnelEvent.Protocol.UDP));
                        sendPacketTunnelClient(UDP_CLOSE, e.getKey(), EMPTY_PACKET);
                        return true;
                    }
                    return false;
                });

                sleep(5000);
            }
        });

        while (shutdown.isRunning()) {
            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            udpSocket.receive(pkt);

            InetAddress addr = pkt.getAddress();
            int portRemote = pkt.getPort();

            String key = addr.toString() + ":" + portRemote;

            int id = reverseUdp.computeIfAbsent(key, k -> {
                int newId = udpCounter.getAndIncrement();
                udpSessions.put(newId, new UdpSession(addr, portRemote, key));
                target.logExtra("New UDP session id=" + newId + " " + key);
                target.emit(new TunnelEvent.ConnectionOpened(newId, TunnelEvent.Protocol.UDP, pkt.getAddress().toString()));
                sendPacketTunnelClient(NEW_UDP, newId, pkt.getAddress().toString().getBytes(StandardCharsets.UTF_8));
                return newId;
            });

            UdpSession s = udpSessions.get(id);
            if (s != null) s.lastSeen = System.currentTimeMillis();

            sendPacketTunnelClient(UDP_DATA, id, Arrays.copyOfRange(buf, 0, pkt.getLength()));
        }
    }

    private synchronized void sendPacketTunnelClient(byte type, int id, byte[] data) {
        target.logExtra("Sending (server -> client) " + mapType(type) + " id=" + id + " len=" + data.length);
        transport.sendPacket(type, id, data);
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