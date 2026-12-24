package com.ilmm.tunnel;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

import static com.ilmm.tunnel.Tunnel.*;

public class ClientTunnelConnection extends TunnelDataChannel implements AutoCloseable {
    private final InetAddress address;
    private final int port;
    private final Crypto crypto;

    private volatile Socket sock;
    private volatile DataOutputStream out;
    private volatile boolean running = true;

    private EventTarget target;
    private Metrics metrics;
    private TunnelConnectionListener listener;

    public ClientTunnelConnection(InetSocketAddress address, Crypto crypto) {
        this.address = address.getAddress();
        this.port = address.getPort();
        this.crypto = crypto;

        // Outbound: encrypt and write onto the current socket.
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

        Thread t = new Thread(this::connectLoop, "tunnel-connect");
        t.setDaemon(true);
        t.start();
    }

    private void connectLoop() {
        while (running) {
            try {
                if (target != null) target.log("Connecting to " + address + ":" + port);

                sock = new Socket(address, port);
                sock.setTcpNoDelay(true);
                sock.setSoTimeout(10_000);

                out = new DataOutputStream(sock.getOutputStream());

                if (crypto != null) {
                    byte[] token = crypto.makeAuthToken();
                    out.writeByte(AUTH);
                    out.writeInt(token.length);
                    out.write(token);
                    out.flush();
                    if (target != null) target.log("Auth token sent");
                }

                if (listener != null) listener.opened(sock.getRemoteSocketAddress().toString());
                readLoop(sock);
            } catch (Exception e) {
                if (!running) break;
                if (target != null) target.emit(new TunnelEvent.Error("tunnel-connect", e.getMessage()));
            } finally {
                out = null;
                try {
                    if (sock != null) sock.close();
                } catch (IOException ignored) {}
                sock = null;
                if (listener != null) listener.closed("disconnected");
            }

            if (running) sleep(3_000);
        }
    }

    private void readLoop(Socket s) throws IOException {
        DataInputStream in = new DataInputStream(s.getInputStream());
        while (s.isConnected() && !s.isClosed()) {
            byte type = in.readByte();
            int id = in.readInt();
            int len = in.readInt();
            byte[] data = in.readNBytes(len);

            if (metrics != null) metrics.recordTunnelIn(id, len, len);

            int payloadLen = len;
            if (crypto != null && data.length > 0) {
                try {
                    data = crypto.decrypt(data);
                    payloadLen = data.length;
                } catch (Exception e) {
                    if (target != null) target.emit(new TunnelEvent.Error("decrypt", e.getMessage()));
                    continue;
                }
            }

            if (target != null) target.emit(new TunnelEvent.PacketReceived(type, id, payloadLen, len));

            if (type == AUTH_FAIL) {
                if (target != null) target.emit(new TunnelEvent.AuthFailed("Server refused auth"));
            }

            receivePacket(type, id, data);
        }
    }

    @Override
    public void close() {
        running = false;
        try {
            if (sock != null) sock.close();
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