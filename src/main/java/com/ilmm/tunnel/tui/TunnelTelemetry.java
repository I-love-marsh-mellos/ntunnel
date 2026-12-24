package com.ilmm.tunnel.tui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static com.ilmm.tunnel.TunnelEvent.Protocol.TCP;
import static com.ilmm.tunnel.TunnelEvent.Protocol.UDP;

public final class TunnelTelemetry {
    Status status = Status.DISCONNECTED;
    double pingMs = 14.2;
    double avgPingMs = 15.8;
    double[] rxSeries = new double[64];
    double[] txSeries = new double[64];
    final List<ConnectionMetric> connections = new ArrayList<>();

    TunnelTelemetry() {
//        connections.add(new ConnectionMetric(TCP, "198.51.100.42:54112", 252, 24_100_000, 11_000_000));
//        connections.add(new ConnectionMetric(TCP, "203.0.113.88:49201", 1144, 14_800_000, 5_200_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.19:51820", 68, 6_400_000, 2_100_000));
//        connections.add(new ConnectionMetric(UDP, "203.0.113.12:38110", 38, 2_900_000, 1_300_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.77:60214", 12, 0, 412_000));
//        connections.add(new ConnectionMetric(TCP, "192.0.2.15:44300", 510, 950_000, 320_000));
//        connections.add(new ConnectionMetric(TCP, "198.51.100.90:51109", 95, 180_000, 90_000));
//        connections.add(new ConnectionMetric(UDP, "203.0.113.55:44123", 24, 540_000, 210_000));
//        connections.add(new ConnectionMetric(TCP, "192.0.2.88:39201", 620, 75_000, 40_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
//        connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
    }

    double totalBpsIn() {
        double sum = 0;
        for (ConnectionMetric c : connections) {
            sum += c.bpsIn;
        }
        return sum;
    }

    double totalBpsOut() {
        double sum = 0;
        for (ConnectionMetric c : connections) {
            sum += c.bpsOut;
        }
        return sum;
    }

    void resizeBandwidthHistory(int size) {
        rxSeries = resizeRightAligned(rxSeries, size);
        txSeries = resizeRightAligned(txSeries, size);
    }

    private double[] resizeRightAligned(double[] original, int newSize) {
        double[] resized = new double[newSize];
        int copyLength = Math.min(original.length, newSize);
        int srcPos = original.length - copyLength;
        int destPos = newSize - copyLength;
        System.arraycopy(original, srcPos, resized, destPos, copyLength);
        return resized;
    }

    private static void pushHistory(double[] arr, double val) {
        System.arraycopy(arr, 1, arr, 0, arr.length - 1);
        arr[arr.length - 1] = val;
    }
}