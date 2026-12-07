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
    InetSocketAddress forward;
    InetSocketAddress comm;

    public Server(InetSocketAddress forward, InetSocketAddress comm) {
        this.forward = forward;
        this.comm = comm;
    }

    Map<Integer, Socket> connections = new ConcurrentHashMap<>();
    volatile DataOutputStream tunnelOut;
    AtomicInteger connCounter = new AtomicInteger(1);
    Map<Integer, Queue<byte[]>> pendingWrites = new ConcurrentHashMap<>();

    public void startComm() {
        while (true) {
            ServerSocket server = null;
            try {
                server = new ServerSocket(comm.getPort(), 0, comm.getAddress());
                log("Comm server listening on " + comm.getHostString() + ":" + comm.getPort());
                Socket sock = server.accept();
                log("Client connected: " + sock.getRemoteSocketAddress());

                sock.setTcpNoDelay(true);

                tunnelOut = new DataOutputStream(sock.getOutputStream());
                DataInputStream in = new DataInputStream(sock.getInputStream());

                while (true) {
                    byte type = in.readByte();
                    int id = in.readInt();
                    int len = in.readInt();

                    log("Receiving " + mapType(type) + " id=" + id + " len=" + len);

                    if (type == TCP_DATA) {
                        byte[] data = in.readNBytes(len);

                        pendingWrites
                                .computeIfAbsent(id, k -> new ConcurrentLinkedQueue<>())
                                .add(data);

                        Socket s = connections.get(id);
                        if (s != null) {
                            flushPending(id, s);
                        }
                    } else if (type == TCP_CLOSE) {
                        Socket s = connections.remove(id);
                        if (s != null)
                            s.close();
                    }
                }
            } catch (Exception e) {
                if (server != null) try {
                    server.close();
                } catch (IOException ignored) {
                }
                log("Comm error: " + e.getMessage());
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
        ServerSocket server = new ServerSocket(forward.getPort(), 0, forward.getAddress());
        log("Forward port listening on " + forward.getHostString() + ":" + forward.getPort());

        while (true) {
            Socket client = server.accept();
            int id = connCounter.getAndIncrement();
            connections.put(id, client);

            // flush anything that arrived early
            flushPending(id, client);

            log("New connection #" + id);

            sendPacketTunnelClient(NEW_CONN, id, new byte[0]);

            new Thread(() -> handleClient(id, client)).start();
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
            sendPacketTunnelClient(TCP_CLOSE, id, new byte[0]);
            log("Connection closed #" + id);
        }
    }

    private synchronized void sendPacketTunnelClient(byte type, int id, byte[] data) {
        try {
            if (tunnelOut == null) return;
            log("Sending (server -> client) " + mapType(type) + " id=" + id + " len=" + data.length);
            tunnelOut.writeByte(type);
            tunnelOut.writeInt(id);
            tunnelOut.writeInt(data.length);
            tunnelOut.write(data);
            tunnelOut.flush();
        } catch (Exception e) {
            log("Send failed: " + e.getMessage());
        }
    }
}