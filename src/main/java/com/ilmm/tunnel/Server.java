package com.ilmm.tunnel;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ilmm.tunnel.Tunnel.*;

public class Server {
    private final InetSocketAddress forward;
    private final InetSocketAddress comm;

    public Server(InetSocketAddress forward, InetSocketAddress comm) {
        this.forward = forward;
        this.comm = comm;
    }
    
    private final Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    private volatile DataOutputStream tunnelOut;
    private final AtomicInteger connCounter = new AtomicInteger(1);
    private final Map<Integer, Queue<byte[]>> pendingWrites = new ConcurrentHashMap<>();

    public void startComm() {
        while (true) {
            try (ServerSocket server = new ServerSocket(comm.getPort(), 0, comm.getAddress())) {
                log("Comm server listening on " + comm.getHostString() + ":" + comm.getPort());
                Socket sock = server.accept();
                log("Tunnel connected: " + sock.getRemoteSocketAddress());

                sock.setTcpNoDelay(true);

                tunnelOut = new DataOutputStream(sock.getOutputStream());
                DataInputStream in = new DataInputStream(sock.getInputStream());

                while (true) {
                    byte type = in.readByte();
                    int id = in.readInt();
                    int len = in.readInt();

                    log("Receiving " + mapType(type) + " id=" + id + " len=" + len);

                    switch (type) {
                        case PING -> sendToTunnelClient(PONG, id, in.readNBytes(len)); // echo timestamp back
                        case TCP_DATA -> {
                            byte[] data = in.readNBytes(len);

                            pendingWrites.computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>()).add(data);

                            Socket s = connections.get(id);
                            if (s != null) flushPending(id, s);
                        }
                        case TCP_CLOSE -> {
                            Socket s = connections.remove(id);
                            if (s != null) s.close();
                        }
                    }
                }
            } catch (Exception e) {
                log("Tunnel Disconnected: " + e.getMessage());
                sleep(2000);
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

            while (true) {
                Socket client = server.accept();
                int id = connCounter.getAndIncrement();
                connections.put(id, client);

                // flush anything that arrived early
                flushPending(id, client);

                log("New connection #" + id);

                sendToTunnelClient(NEW_CONN, id, new byte[0]);

                new Thread(() -> handleClient(id, client)).start();
            }
        }
    }

    private void handleClient(int id, Socket client) {
        try (client; InputStream in = client.getInputStream()) {
            byte[] buf = new byte[8192];
            int len;

            while ((len = in.read(buf)) != -1) {
                sendToTunnelClient(TCP_DATA, id, buf, 0, len);
            }
        } catch (Exception e) {
            log("LOCAL READ ERROR id=" + id + " " + e);
            e.printStackTrace();
        } finally {
            connections.remove(id);
            log("Connection closed #" + id);
            try {
                sendToTunnelClient(TCP_CLOSE, id, new byte[0]);
            } catch (IOException ignored) {}
        }
    }

    private synchronized void sendToTunnelClient(byte type, int id, byte[] data, int offset, int length) throws IOException {
        if (tunnelOut == null) return;
        log("Sending (server -> client) " + mapType(type) + " id=" + id + " len=" + length);
        tunnelOut.writeByte(type);
        tunnelOut.writeInt(id);
        tunnelOut.writeInt(length);
        tunnelOut.write(data, offset, length);
        tunnelOut.flush();
    }

    private synchronized void sendToTunnelClient(byte type, int id, byte[] data) throws IOException {
        sendToTunnelClient(type, id, data, 0, data.length);
    }
}