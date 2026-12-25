package com.ilmm.tunnel.tui;

import com.ilmm.tunnel.RouteInfo;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TunnelTelemetry {
    Status status = Status.DISCONNECTED;
    double pingMs = 0;
    double[] pingSeries = new double[8];
    double[] rxSeries = new double[64];
    double[] txSeries = new double[64];
    final List<ConnectionMetric> connections = new CopyOnWriteArrayList<>();

    double totalBpsIn = 0;
    double totalBpsOut = 0;

    public RouteInfo localInfo;
    public RouteInfo peerInfo;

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

    public static void pushHistory(double[] arr, double val) {
        System.arraycopy(arr, 1, arr, 0, arr.length - 1);
        arr[arr.length - 1] = val;
    }

    public static double average(double[] array) {
        if (array.length == 0) return 0;
        if (array.length == 1) return array[0];

        double total = 0;
        for (double v : array) {
            total += v;
        }

        return total / array.length;
    }
}