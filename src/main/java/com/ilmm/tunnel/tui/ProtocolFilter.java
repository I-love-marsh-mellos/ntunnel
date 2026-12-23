package com.ilmm.tunnel.tui;

public enum ProtocolFilter {
    ALL("all"),
    TCP("tcp"),
    UDP("udp");

    final String label;

    ProtocolFilter(String label) {
        this.label = label;
    }
}