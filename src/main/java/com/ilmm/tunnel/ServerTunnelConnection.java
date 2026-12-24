package com.ilmm.tunnel;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.ilmm.tunnel.Tunnel.*;

public class ServerTunnelConnection extends TunnelDataChannel implements AutoCloseable {
    private final ServerSocket serverSocket;
    private final Crypto crypto;
    private final Set<String> seenNonces = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Thread nonceCleanup;

    private volatile DataOutputStream out;
    private volatile Socket sock;
    private volatile boolean running = true;

    private EventTarget target;
    private Metrics metrics;
    private TunnelConnectionListener listener;

    public ServerTunnelConnection(InetSocketAddress address, Crypto crypto) throws IOException {
        this.serverSocket = new ServerSocket(address.getPort(), 0, address.getAddress());
        this.crypto = crypto;

        // Outbound: encrypt and write onto the current client socket.
        this.onSendPacket((type, id, data) -> {
            DataOutputStream o = out;
            if (o == null) return;
            try {
                byte[] wire = (crypto != null && data.length > 0) ? crypto.encrypt(data) : data;
                o.writeByte(type);
                o.writeInt(id);
                o.writeInt(wire.length);
                o.write(wire);
                o.flush();
                if (metrics != null) metrics.recordTunnelOut(id, wire.length, data.length);
                if (target != null) target.emit(new TunnelEvent.PacketSent(type, id, data.length, wire.length));
            } catch (Exception e) {
                if (listener != null) listener.closed(e.getMessage());
                try {
                    if (sock != null) sock.close();
                } catch (IOException ignored) {}
            }
        });

        nonceCleanup = new Thread(this::nonceCleanupLoop, "nonce-cleanup");
        if (crypto != null) nonceCleanup.start();

        Thread acceptThread = new Thread(this::acceptLoop, "tunnel-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket incoming = serverSocket.accept();
                if (!running) {
                    incoming.close();
                    break;
                }

                incoming.setSoTimeout(10000);

                if (!authenticate(incoming)) continue;

                // Swap in the new connection.
                Socket old = sock;
                if (old != null) {
                    try {
                        old.close();
                    } catch (IOException ignored) {}
                }
                sock = incoming;
                out = new DataOutputStream(incoming.getOutputStream());

                if (listener != null) listener.opened(incoming.getRemoteSocketAddress().toString());
                readLoop(incoming);
            } catch (IOException e) {
                if (!running) break;
            }
        }

        closeQuietly();
    }

    private boolean authenticate(Socket s) throws IOException {
        if (crypto == null) return true;

        DataOutputStream out = new DataOutputStream(s.getOutputStream());

        AtomicBoolean timedOut = new AtomicBoolean(true);
        Thread watchdog = new Thread(() -> {
            sleep(5000);
            if (timedOut.get()) {
                if (target != null) target.emit(new TunnelEvent.AuthFailed("auth timeout"));

                try {
                    out.writeByte(AUTH_FAIL);
                    out.writeInt(-1);
                    out.writeInt(0);
                    out.flush();
                    s.close();
                } catch (IOException ignored) {}
            }
        });
        watchdog.setDaemon(true);
        watchdog.start();

        try {
            DataInputStream in = new DataInputStream(s.getInputStream());
            byte msgType = in.readByte();
            if (msgType != AUTH) {
                if (target != null) target.emit(new TunnelEvent.AuthFailed("unexpected type " + msgType));
                out.writeByte(AUTH_FAIL);
                out.writeInt(-1);
                out.writeInt(0);
                out.flush();
                s.close();
                return false;
            }
            int tokenLen = in.readInt();
            byte[] token = in.readNBytes(tokenLen);

            byte[] nonce = crypto.verifyAuthToken(token);
            String nonceHex = HexFormat.of().formatHex(nonce);
            if (!seenNonces.add(nonceHex)) throw new SecurityException("Replayed nonce: " + nonceHex);

            timedOut.set(false);
            if (target != null) target.emit(new TunnelEvent.ClientAuthenticated(nonceHex));
            out.writeByte(AUTH_OK);
            out.writeInt(-1);
            out.writeInt(0);
            out.flush();
            return true;
        } catch (Exception e) {
            if (target != null) target.emit(new TunnelEvent.AuthFailed(e.getMessage()));
            try {
                out.writeByte(AUTH_FAIL);
                out.writeInt(-1);
                out.writeInt(0);
                out.flush();
                s.close();
            } catch (IOException ignored) {}
            return false;
        }
    }

    private void readLoop(Socket s) {
        try {
            DataInputStream in = new DataInputStream(s.getInputStream());
            while (s.isConnected() && !s.isClosed()) {
                byte type = in.readByte();
                int id = in.readInt();
                int len = in.readInt();
                byte[] data = in.readNBytes(len);

                if (metrics != null) metrics.recordTunnelIn(id, len, len);

                int payloadLen = len;
                if (crypto != null && data.length > 0) {
                    data = crypto.decrypt(data);
                    payloadLen = data.length;
                }

                if (target != null) target.emit(new TunnelEvent.PacketReceived(type, id, payloadLen, len));
                receivePacket(type, id, data);
            }
        } catch (IOException e) {
            if (listener != null) listener.closed(e.getMessage());
        } catch (Exception e) {
            if (target != null) target.emit(new TunnelEvent.Error("tunnel-read", e.getMessage()));
        } finally {
            try {
                s.close();
                out.close();
            } catch (IOException ignored) {}
            out = null;
            sock = null;
        }
    }

    private void nonceCleanupLoop() {
        while (running) {
            sleep(30_000);
            seenNonces.clear();
        }
    }

    @Override
    public void close() {
        running = false;
        nonceCleanup.interrupt();

        try {
            serverSocket.close();
        } catch (IOException ignored) {}
    }

    private void closeQuietly() {
        try {
            if (sock != null) sock.close();
            if (out != null) out.close();
            serverSocket.close();
        } catch (IOException ignored) {}
    }

    public void setListener(TunnelConnectionListener listener) {
        this.listener = listener;
    }

    public void setMetrics(Metrics metrics) {
        this.metrics = metrics;
    }

    public void setTarget(EventTarget target) {
        this.target = target;
    }
}