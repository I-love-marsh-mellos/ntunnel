package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TextColor;

public enum Status {
    CONNECTED("connected", TextColor.ANSI.GREEN),
    CONNECTED_UNSECURE("connected", TextColor.ANSI.YELLOW),
    DISCONNECTED("disconnected", TextColor.ANSI.RED);

    public String label;
    public TextColor color;

    Status(String label, TextColor color) {
        this.label = label;
        this.color = color;
    }
}