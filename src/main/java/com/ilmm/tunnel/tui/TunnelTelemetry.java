package com.ilmm.tunnel.tui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TunnelTelemetry {
    Status status = Status.DISCONNECTED;
    double pingMs = 0;
    double avgPingMs = 0;
    double[] rxSeries = new double[64];
    double[] txSeries = new double[64];
    final List<ConnectionMetric> connections = new CopyOnWriteArrayList<>();

    double totalBpsIn = 0;
    double totalBpsOut = 0;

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
}