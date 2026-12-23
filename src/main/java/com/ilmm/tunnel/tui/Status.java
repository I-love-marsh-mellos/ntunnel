package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TextColor;

public enum Status {
    CONNECTED("connected", TextColor.ANSI.GREEN),
    CONNECTING("connecting", TextColor.ANSI.YELLOW),
    DISCONNECTED("disconnected", TextColor.ANSI.RED);

    public final String label;
    public final TextColor color;

    Status(String label, TextColor color) {
        this.label = label;
        this.color = color;
    }
}