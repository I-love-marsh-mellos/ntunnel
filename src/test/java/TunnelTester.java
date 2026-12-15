import com.ilmm.tunnel.ArgParser;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static com.ilmm.tunnel.Tunnel.log;

public class TunnelTester {
    // Frame types
    private static final byte TYPE_SHORT_DATA = 1;
    private static final byte TYPE_LONG_DATA = 2;
    private static final byte TYPE_ACK = 3;

    // Header size for UDP: magic(4) + type(1) + streamId(8) + seq(8) + sendNanos(8) + payloadLen(4) = 33 bytes
    private static final int UDP_MAGIC = 0x544E4C31; // "TNL1"
    private static final int UDP_HEADER_BYTES = 33;
    private static final int MAX_UDP_PAYLOAD = 1200; // Below MTU

    public static void main(String[] args) throws Exception{
        ArgParser parser = new ArgParser(args);

        if (parser.hasFlag("help") || parser.hasFlag("h") || parser.getPositionalArgs().isEmpty()) {
            printUsage();
            return;
        }

        String mode = parser.getPositionalArgs().get(0).toLowerCase();
        String[] remainingArgs = args.length > 1 ? Arrays.copyOfRange(args, 1, args.length) : new String[0];
        ArgParser opts = new ArgParser(remainingArgs);

        switch (mode) {
            case"server" -> runServer(opts);
            case"client" -> runClient(opts);
            default -> {
                System.err.println("Unknown mode: " + mode);
                printUsage();
                System.exit(1);
            }
        }
    }

    private static void runClient(ArgParser opts) throws SocketException, UnknownHostException, InterruptedException {
        String host = getStr(opts, "host", "127.0.0.1");
        int tcpPort = getInt(opts, "tcp-port", 9001);
        int udpPort = getInt(opts, "udp-port", 9002);
        double hours = getDouble(opts, "hours", 12.0);
        int longStreams = Math.max(1, getInt(opts, "long-streams", 2));
        int shortIntervalMs = Math.max(200, getInt(opts, "short-interval-ms", 1500));
        int udpIntervalMs = Math.max(20, getInt(opts, "udp-interval-ms", 120));
        double fluctuation = Math.max(0.0, Math.min(1.0, getDouble(opts, "fluctuation", 0.75)));
        int cycleSec = Math.max(15, getInt(opts, "cycle-sec", 90));

        Duration totalDuration = Duration.ofMillis((long) (hours * 3_600_000.0));
        Instant startTime = Instant.now();
        Instant endTime = startTime.plus(totalDuration);
        AtomicBoolean running = new AtomicBoolean(true);

        // Metrics
        AtomicLong shortAttempts = new AtomicLong();
        AtomicLong shortSuccess = new AtomicLong();
        AtomicLong shortErrors = new AtomicLong();
        AtomicLong shortRttTotalUs = new AtomicLong();
        AtomicLong shortRttSamples = new AtomicLong();

        AtomicLong longReconnects = new AtomicLong();
        AtomicLong longDrops = new AtomicLong();
        AtomicLong longFramesOk = new AtomicLong();
        AtomicLong longFramesErr = new AtomicLong();
        AtomicLong longRttTotalUs = new AtomicLong();
        AtomicLong longRttSamples = new AtomicLong();

        AtomicLong udpSent = new AtomicLong();
        AtomicLong udpAcked = new AtomicLong();
        AtomicLong udpTimeouts = new AtomicLong();
        AtomicLong udpRttTotalUs = new AtomicLong();
        AtomicLong udpRttSamples = new AtomicLong();

        ConcurrentHashMap<Long, Long> udpPendingSendNanos = new ConcurrentHashMap<>();

        log(String.format("Starting tunnel test -> target=%s (tcp:%d, udp:%d) duration=%.2fh fluctuation=%.2f cycle=%ds",
                host, tcpPort, udpPort, hours, fluctuation, cycleSec));

        var workers = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });

        // Short term connection worker
        workers.submit(() -> {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            long streamCounter = 1;
            while (running.get() && Instant.now().isBefore(endTime)) {
                double factor = fluctuationFactor(startTime, cycleSec, fluctuation, rnd);
                long sid = 100_000L + (streamCounter++);
                shortAttempts.incrementAndGet();

                long t0 = System.nanoTime();
                try (Socket sock = new Socket()) {
                    sock.setTcpNoDelay(true);
                    sock.setSoTimeout(4000);
                    sock.connect(new InetSocketAddress(host, tcpPort), 3500);

                    DataOutputStream out = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream()));
                    DataInputStream in = new DataInputStream(new BufferedInputStream(sock.getInputStream()));

                    // Fluctuating number of small messages per short connection (1 to 12)
                    int burstMessages = Math.max(1, (int) Math.round((1 + rnd.nextInt(6)) * (0.4 + factor * 1.4)));
                    for (int i = 0; i < burstMessages; i++) {
                        int payloadSize = randomPayloadSize(rnd, factor, 32, 4096);
                        byte[] payload = makePayload(payloadSize, rnd);
                        long sendNanos = System.nanoTime();

                        out.writeByte(TYPE_SHORT_DATA);
                        out.writeLong(sid);
                        out.writeLong(i);
                        out.writeLong(sendNanos);
                        out.writeInt(payload.length);
                        out.write(payload);
                        out.flush();

                        // Read ACK
                        byte ackType = in.readByte();
                        in.readLong();
                        in.readLong();
                        long echoedSendNanos = in.readLong();
                        in.readInt();

                        if (ackType == TYPE_ACK) {
                            long rttUs = (System.nanoTime() - echoedSendNanos) / 1_000L;
                            shortRttTotalUs.addAndGet(rttUs);
                            shortRttSamples.incrementAndGet();
                        }
                    }

                    shortSuccess.incrementAndGet();
                    long connMs = (System.nanoTime() - t0) / 1_000_000L;
                    if (shortAttempts.get() % 25 == 0) {
                        log("SHORT-TCP sample stream=" + sid + " msgs=" + burstMessages + " total_ms=" + connMs + " factor=" + formatDouble(factor));
                    }
                } catch (IOException e) {
                    shortErrors.incrementAndGet();
                    log("SHORT-TCP ERROR stream=" + sid + " factor=" + formatDouble(factor) + " -> " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }

                long sleepMs = computeFluctuatedSleepMs(shortIntervalMs, factor, rnd, 80, 15_000);
                sleepQuietly(sleepMs, running);
            }
        });

        // Long term persistent TCP connection workers
        for (int s = 0; s < longStreams; s++) {
            final long longStreamId = 1_000_000L + s;
            workers.submit(() -> {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                long seq = 0;

                while (running.get() && Instant.now().isBefore(endTime)) {
                    Instant connStart = Instant.now();
                    try (Socket sock = new Socket()) {
                        sock.setTcpNoDelay(true);
                        sock.setKeepAlive(true);
                        sock.setSoTimeout(20_000);
                        sock.connect(new InetSocketAddress(host, tcpPort), 5000);

                        log("LONG-TCP connected stream=" + longStreamId);
                        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream()));
                        DataInputStream in = new DataInputStream(new BufferedInputStream(sock.getInputStream()));

                        while (running.get() && Instant.now().isBefore(endTime)) {
                            double factor = fluctuationFactor(startTime, cycleSec, fluctuation, rnd);

                            if (rnd.nextDouble() < 0.08 * fluctuation) {
                                long idleSec = 5 + rnd.nextInt(25);
                                Thread.sleep(idleSec * 1000L);
                            }

                            int framesInBurst = Math.max(1, (int) Math.round((1 + rnd.nextInt(4)) * (0.3 + factor * 1.6)));
                            for (int b = 0; b < framesInBurst; b++) {
                                int payloadSize = randomPayloadSize(rnd, factor, 64, 16_384);
                                byte[] payload = makePayload(payloadSize, rnd);
                                long sendNanos = System.nanoTime();
                                long curSeq = seq++;

                                out.writeByte(TYPE_LONG_DATA);
                                out.writeLong(longStreamId);
                                out.writeLong(curSeq);
                                out.writeLong(sendNanos);
                                out.writeInt(payload.length);
                                out.write(payload);
                                out.flush();

                                byte ackType = in.readByte();
                                in.readLong();
                                in.readLong();
                                long echoedSendNanos = in.readLong();
                                in.readInt();

                                if (ackType == TYPE_ACK) {
                                    long rttUs = (System.nanoTime() - echoedSendNanos) / 1_000L;
                                    longFramesOk.incrementAndGet();
                                    longRttTotalUs.addAndGet(rttUs);
                                    longRttSamples.incrementAndGet();
                                } else {
                                    longFramesErr.incrementAndGet();
                                }
                            }

                            long paceMs = computeFluctuatedSleepMs(1200, factor, rnd, 100, 12_000);
                            sleepQuietly(paceMs, running);
                        }
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (IOException e) {
                        Duration upFor = Duration.between(connStart, Instant.now());
                        longDrops.incrementAndGet();
                        longReconnects.incrementAndGet();
                        log("LONG-TCP DROP stream=" + longStreamId + " uptime=" + upFor.toSeconds() + "s reason=" + e.getClass().getSimpleName() + ": " + e.getMessage());

                        long backoffMs = 500 + rnd.nextInt(4500);
                        sleepQuietly(backoffMs, running);
                    }
                }
            });
        }

        // UDP sender and receiver over a single socket
        DatagramSocket udpSocket = new DatagramSocket();
        udpSocket.setSoTimeout(500);
        InetAddress targetAddr = InetAddress.getByName(host);
        long udpStreamId = 9_000_000L;

        workers.submit(() -> {
            byte[] buf = new byte[512];
            while (running.get() && Instant.now().isBefore(endTime)) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                try {
                    udpSocket.receive(pkt);
                } catch (SocketTimeoutException ignored) {
                    long now = System.nanoTime();
                    udpPendingSendNanos.entrySet().removeIf(entry -> {
                        if (now - entry.getValue() > 3_000_000_000L) {
                            udpTimeouts.incrementAndGet();
                            return true;
                        }
                        return false;
                    });
                    continue;
                } catch (IOException e) {
                    if (running.get()) {
                        log("UDP recv error: " + e.getMessage());
                    }
                    break;
                }

                if (pkt.getLength() >= UDP_HEADER_BYTES) {
                    ByteBuffer bb = ByteBuffer.wrap(pkt.getData(), 0, pkt.getLength());
                    int magic = bb.getInt();
                    byte type = bb.get();
                    bb.getLong();
                    long seq = bb.getLong();
                    long sendNanos = bb.getLong();

                    if (magic == UDP_MAGIC && type == TYPE_ACK) {
                        Long sentAt = udpPendingSendNanos.remove(seq);
                        long baseNanos = (sentAt != null) ? sentAt : sendNanos;
                        long rttUs = Math.max(0L, (System.nanoTime() - baseNanos) / 1_000L);
                        udpAcked.incrementAndGet();
                        udpRttTotalUs.addAndGet(rttUs);
                        udpRttSamples.incrementAndGet();
                    }
                }
            }
        });

        workers.submit(() -> {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            long seq = 0;

            while (running.get() && Instant.now().isBefore(endTime)) {
                double factor = fluctuationFactor(startTime, cycleSec, fluctuation, rnd);

                int burstCount = Math.max(1, (int) Math.round((1 + rnd.nextInt(8)) * (0.25 + factor * 2.0)));
                for (int i = 0; i < burstCount && running.get(); i++) {
                    int payloadLen = randomPayloadSize(rnd, factor, 24, MAX_UDP_PAYLOAD);
                    byte[] payload = makePayload(payloadLen, rnd);
                    long curSeq = seq++;
                    long nowNanos = System.nanoTime();

                    ByteBuffer bb = ByteBuffer.allocate(UDP_HEADER_BYTES + payloadLen);
                    bb.putInt(UDP_MAGIC);
                    bb.put(TYPE_LONG_DATA);
                    bb.putLong(udpStreamId);
                    bb.putLong(curSeq);
                    bb.putLong(nowNanos);
                    bb.putInt(payloadLen);
                    bb.put(payload);

                    byte[] packetBytes = bb.array();
                    DatagramPacket pkt = new DatagramPacket(packetBytes, packetBytes.length, targetAddr, udpPort);
                    try {
                        udpPendingSendNanos.put(curSeq, nowNanos);
                        udpSocket.send(pkt);
                        udpSent.incrementAndGet();
                    } catch (IOException e) {
                        udpPendingSendNanos.remove(curSeq);
                        udpTimeouts.incrementAndGet();
                    }

                    if (burstCount > 4 && i < burstCount - 1) {
                        sleepQuietly(Math.max(5, rnd.nextInt(40)), running);
                    }
                }

                long gapMs = computeFluctuatedSleepMs(udpIntervalMs, factor, rnd, 15, 4000);
                sleepQuietly(gapMs, running);
            }
        });

        ScheduledExecutorService reporter = Executors.newSingleThreadScheduledExecutor();
        reporter.scheduleAtFixedRate(() -> {
            long elapsedMin = Duration.between(startTime, Instant.now()).toMinutes();
            long remMin = Math.max(0, Duration.between(Instant.now(), endTime).toMinutes());

            double shortAvgMs = avgMs(shortRttTotalUs.get(), shortRttSamples.get());
            double longAvgMs = avgMs(longRttTotalUs.get(), longRttSamples.get());
            double udpAvgMs = avgMs(udpRttTotalUs.get(), udpRttSamples.get());

            long sent = udpSent.get();
            long acked = udpAcked.get();
            long timedOut = udpTimeouts.get();
            double lossPct = sent == 0 ? 0.0 : (100.0 * Math.max(0L, sent - acked - udpPendingSendNanos.size()) / sent);

            log(String.format(
                    "SUMMARY [+%dm / -%dm] | SHORT-TCP ok=%d/%d err=%d avg=%.1fms | " +
                            "LONG-TCP ok=%d err=%d drops=%d avg=%.1fms | " +
                            "UDP sent=%d ack=%d lost%.1f%%(to=%d) avg=%.1fms",
                    elapsedMin, remMin,
                    shortSuccess.get(), shortAttempts.get(), shortErrors.get(), shortAvgMs,
                    longFramesOk.get(), longFramesErr.get(), longDrops.get(), longAvgMs,
                    sent, acked, lossPct, timedOut, udpAvgMs
            ));
        }, 10, 10, TimeUnit.SECONDS);
        
        while (running.get() && Instant.now().isBefore(endTime)) {
            Thread.sleep(1000);
        }

        running.set(false);
        reporter.shutdownNow();
        workers.shutdownNow();
        udpSocket.close();
        log("Test finished after " + Duration.between(startTime, Instant.now()).toMinutes() + " minutes.");
    }

    private static double fluctuationFactor(Instant start, int cycleSec, double intensity, ThreadLocalRandom rnd) {
        double elapsedSec = Duration.between(start, Instant.now()).toMillis() / 1000.0;
        double wave = 0.5 + 0.5 * Math.sin((2.0 * Math.PI * elapsedSec) / cycleSec);
        double jitter = (rnd.nextDouble() - 0.5) * 2.0 * intensity;
        double raw = wave * (1.0 - 0.5 * intensity) + 0.5 * intensity + jitter * 0.5;
        return Math.max(0.05, Math.min(1.5, raw));
    }

    private static int randomPayloadSize(ThreadLocalRandom rnd, double factor, int minBytes, int maxBytes) {
        double biased = Math.min(1.0, rnd.nextDouble() * (0.4 + factor));
        return minBytes + (int) ((maxBytes - minBytes) * biased);
    }

    private static byte[] makePayload(int size, ThreadLocalRandom rnd){
        byte[] data = new byte[size];
        rnd.nextBytes(data);
        return data;
    }

    private static double avgMs(long totalUs, long samples){
        return samples == 0 ? 0.0 : (totalUs / 1000.0) / samples;
    }

    private static void sleepQuietly(long ms, AtomicBoolean running) {
        if (ms <= 0 || !running.get()) {
            return;
        }

        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String formatDouble(double v) {
        return String.format("%.2f", v);
    }

    private static long computeFluctuatedSleepMs(int baseMs, double factor, ThreadLocalRandom rnd, int minMs, int maxMs) {
        // Higher fluctuation factor -> shorter sleep (higher rate)
        double scaled = baseMs / Math.max(0.15, factor);
        double randomMultiplier = 0.4 + rnd.nextDouble() * 1.4;
        long ms = Math.round(scaled * randomMultiplier);
        return Math.max(minMs, Math.min(maxMs, ms));
    }

    private static void handleTcpClient(Socket sock, long connNum, AtomicLong tcpFramesEchoed) {
        String remote = sock.getRemoteSocketAddress().toString();
        long frames = 0;
        try (sock;
             DataInputStream in = new DataInputStream(new BufferedInputStream(sock.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream()))) {

            sock.setSoTimeout(30_000);
            sock.setTcpNoDelay(true);

            while (true) {
                byte type;
                try {
                    type = in.readByte();
                } catch (EOFException eof) {
                    break;
                }
                long streamId = in.readLong();
                long seq = in.readLong();
                long sendNanos = in.readLong();
                int payloadLen = in.readInt();

                if (payloadLen < 0 || payloadLen > 262_144) {
                    throw new IOException("Invalid frame length: " + payloadLen);
                }
                byte[] payload = new byte[payloadLen];
                in.readFully(payload);

                // Echo ACK back
                out.writeByte(TYPE_ACK);
                out.writeLong(streamId);
                out.writeLong(seq);
                out.writeLong(sendNanos);
                out.writeInt(type);
                out.flush();

                frames++;
                tcpFramesEchoed.incrementAndGet();
            }
        } catch (IOException e) {
            // diagnosing tunnel resets
            if (frames > 20) {
                log("TCP handler #" + connNum + " (" + remote + ") ended after " + frames + " frames: " + e.getMessage());
            }
        }
    }

    private static void runServer(ArgParser opts) throws InterruptedException {
        String bindHost = getStr(opts, "bind", "0.0.0.0");
        int tcpPort = getInt(opts, "tcp-port", 9001);
        int udpPort = getInt(opts, "udp-port", 9002);

        AtomicLong tcpConnectionsAccepted = new AtomicLong();
        AtomicLong tcpFramesEchoed = new AtomicLong();
        AtomicLong udpPacketsEchoed = new AtomicLong();

        ExecutorService clientPool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "tcp-client-handler");
            t.setDaemon(true);
            return t;
        });

        // TCP Listener
        Thread tcpThread = new Thread(() -> {
            try (java.net.ServerSocket serverSocket = new java.net.ServerSocket()) {
                serverSocket.setReuseAddress(true);
                serverSocket.bind(new InetSocketAddress(bindHost, tcpPort));
                log("TCP server listening on " + bindHost + ":" + tcpPort);

                while (!Thread.currentThread().isInterrupted()) {
                    Socket sock = serverSocket.accept();
                    long connNum = tcpConnectionsAccepted.incrementAndGet();
                    clientPool.submit(() -> handleTcpClient(sock, connNum, tcpFramesEchoed));
                }
            } catch (IOException e) {
                log("TCP server stopped: " + e.getMessage());
            }
        }, "tcp-acceptor");
        tcpThread.setDaemon(true);
        tcpThread.start();

        // UDP Listener
        Thread udpThread = new Thread(() -> {
            try (DatagramSocket udpSocket = new DatagramSocket(new InetSocketAddress(bindHost, udpPort))) {
                udpSocket.setSoTimeout(1000);
                log("UDP server listening on " + bindHost + ":" + udpPort);

                byte[] buf = new byte[4096];
                while (!Thread.currentThread().isInterrupted()) {
                    DatagramPacket packet = new DatagramPacket(buf, buf.length);
                    try {
                        udpSocket.receive(packet);
                    } catch (SocketTimeoutException ignored) {
                        continue;
                    }

                    int len = packet.getLength();
                    if (len >= UDP_HEADER_BYTES) {
                        ByteBuffer bb = ByteBuffer.wrap(packet.getData(), 0, len);
                        int magic = bb.getInt();
                        if (magic == UDP_MAGIC) {
                            byte type = bb.get();
                            long streamId = bb.getLong();
                            long seq = bb.getLong();
                            long sendNanos = bb.getLong();
                            int payloadLen = bb.getInt();

                            ByteBuffer ackBuf = ByteBuffer.allocate(UDP_HEADER_BYTES);
                            ackBuf.putInt(UDP_MAGIC);
                            ackBuf.put(TYPE_ACK);
                            ackBuf.putLong(streamId);
                            ackBuf.putLong(seq);
                            ackBuf.putLong(sendNanos);
                            ackBuf.putInt(Math.max(0, payloadLen));

                            byte[] ackBytes = ackBuf.array();
                            DatagramPacket reply = new DatagramPacket(ackBytes, ackBytes.length, packet.getSocketAddress());
                            udpSocket.send(reply);
                            udpPacketsEchoed.incrementAndGet();
                            if (type == TYPE_LONG_DATA && seq % 500 == 0) {
                                log("UDP stream=" + streamId + " reached seq=" + seq);
                            }
                        }
                    }
                }
            } catch (IOException e) {
                log("UDP server stopped: " + e.getMessage());
            }
        }, "udp-listener");
        udpThread.setDaemon(true);
        udpThread.start();

        // Periodic stats
        ScheduledExecutorService stats = Executors.newSingleThreadScheduledExecutor();
        stats.scheduleAtFixedRate(() -> log(String.format(
                "SERVER STATS | tcp_conns=%d tcp_echoed=%d udp_echoed=%d",
                tcpConnectionsAccepted.get(), tcpFramesEchoed.get(), udpPacketsEchoed.get()
        )), 15, 15, TimeUnit.SECONDS);

        Thread.currentThread().join();
    }

    private static String getStr(ArgParser opts, String key, String def) {
        return opts.hasFlag(key) ? opts.getFlag(key) : def;
    }

    private static void printUsage() {
        System.out.println("""
              Usage:
                java TunnelTester server [--bind=0.0.0.0] [--tcp-port=9001] [--udp-port=9002]
                
                java TunnelTester client [--host=127.0.0.1] [--tcp-port=9001] [--udp-port=9002]
                [--hours=12] [--long-streams=2] [--short-interval-ms=1500]
                [--udp-interval-ms=120] [--fluctuation=0.75] [--cycle-sec=90]
                """);
    }

    private static int getInt(ArgParser opts, String key, int def) {
        String v = opts.getFlag(key);
        return v == null ? def : Integer.parseInt(v);
    }

    private static double getDouble(ArgParser opts, String key, double def){
        String v = opts.getFlag(key);
        return v == null ? def : Double.parseDouble(v);
    }
}