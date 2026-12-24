package com.ilmm.tunnel.tui;

import com.ilmm.tunnel.TunnelEvent;

public final class ConnectionMetric {
    final TunnelEvent.Protocol proto;
    final String remoteAddress;
    final long ageSeconds;
    double bpsIn;
    double bpsOut;
    final double[] historyIn = new double[4];
    final double[] historyOut = new double[4];

    ConnectionMetric(TunnelEvent.Protocol proto, String remoteAddress, long ageSeconds, double bpsIn, double bpsOut) {
        this.proto = proto;
        this.remoteAddress = remoteAddress;
        this.ageSeconds = ageSeconds;
        this.bpsIn = bpsIn;
        this.bpsOut = bpsOut;
        for (int i = 0; i < 4; i++) {
            this.historyIn[i] = bpsIn * (0.4 + 0.2 * i);
            this.historyOut[i] = bpsOut * (0.4 + 0.2 * i);
        }
    }

    double peakBps() {
        double max = Math.max(bpsIn, bpsOut);
        for (int i = 0; i < 4; i++) {
            max = Math.max(max, Math.max(historyIn[i], historyOut[i]));
        }
        return max;
    }

    void pushSample(double newIn, double newOut) {
        this.bpsIn = newIn;
        this.bpsOut = newOut;
        for (int i = 0; i < 3; i++) {
            historyIn[i] = historyIn[i + 1];
            historyOut[i] = historyOut[i + 1];
        }
        historyIn[3] = newIn;
        historyOut[3] = newOut;
    }
}