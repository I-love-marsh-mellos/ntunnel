package com.ilmm.tunnel;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class Metrics {
    private final EventTarget target;

    private final AtomicLong tunnelBytesIn = new AtomicLong();
    private final AtomicLong tunnelBytesOut = new AtomicLong();
    private long prevTunnelIn = 0;
    private long prevTunnelOut = 0;

    private long lastTickTime = 0;

    private final ConcurrentHashMap<Integer, long[]> connBytes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, long[]> prevConn = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, TunnelEvent.Protocol> connProto = new ConcurrentHashMap<>();

    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "metrics-ticker");
        t.setDaemon(true);
        return t;
    });

    public Metrics(EventTarget target) {
        this.target = target;
    }

    public void start() {
        lastTickTime = System.currentTimeMillis();
        ticker.scheduleAtFixedRate(this::tick, 1, 1, TimeUnit.SECONDS);
    }

    public void stop() {
        ticker.shutdownNow();
    }

    public void recordTunnelIn(int id, int tunnelBytes, int payloadBytes) {
        tunnelBytesIn.addAndGet(tunnelBytes);
        connBytes.computeIfPresent(id, (k, a) -> {
            a[0] += payloadBytes;
            return a;
        });
    }

    public void recordTunnelOut(int id, int tunnelBytes, int payloadBytes) {
        tunnelBytesOut.addAndGet(tunnelBytes);
        connBytes.computeIfPresent(id, (k, a) -> {
            a[1] += payloadBytes;
            return a;
        });
    }

    public void registerConn(int id, TunnelEvent.Protocol proto) {
        connBytes.put(id, new long[2]);
        connProto.put(id, proto);
    }

    public void removeConn(int id) {
        connBytes.remove(id);
        prevConn.remove(id);
        connProto.remove(id);
    }

    private void tick() {
        long curIn = tunnelBytesIn.get();
        long curOut = tunnelBytesOut.get();
        long inRate = curIn - prevTunnelIn;
        long outRate = curOut - prevTunnelOut;
        prevTunnelIn = curIn;
        prevTunnelOut = curOut;

        Map<Integer, ConnStats> snap = new HashMap<>();
        for (var entry : connBytes.entrySet()) {
            int id = entry.getKey();
            long[] cur = entry.getValue();
            long[] prev = prevConn.getOrDefault(id, new long[2]);
            TunnelEvent.Protocol proto = connProto.getOrDefault(id, TunnelEvent.Protocol.TCP);
            snap.put(id, new ConnStats(id, proto, cur[0], cur[1], cur[0] - prev[0], cur[1] - prev[1]));
            prevConn.put(id, new long[]{cur[0], cur[1]});
        }

        long now = System.currentTimeMillis();
        target.emit(new TunnelEvent.BandwidthTick(inRate, outRate, Collections.unmodifiableMap(snap), now - lastTickTime));
        lastTickTime = now;
    }
}