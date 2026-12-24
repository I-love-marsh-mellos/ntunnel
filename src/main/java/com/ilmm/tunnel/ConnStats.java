package com.ilmm.tunnel;

public record ConnStats(int id, TunnelEvent.Protocol proto, long totalBytesIn, long totalBytesOut, long bpsIn, long bpsOut) {
    @Override
    public String toString() {
        if (id == -1) {
            return "ConnStats{" +
                    "tunnel=true" +
                    ", totalBytesIn=" + totalBytesIn +
                    ", totalBytesOut=" + totalBytesOut +
                    ", bpsIn=" + bpsIn +
                    ", bpsOut=" + bpsOut +
                    '}';
        }
        return "ConnStats{" +
                "id=" + id +
                ", proto=" + proto +
                ", totalBytesIn=" + totalBytesIn +
                ", totalBytesOut=" + totalBytesOut +
                ", bpsIn=" + bpsIn +
                ", bpsOut=" + bpsOut +
                '}';
    }
}