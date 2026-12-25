package com.ilmm.tunnel.tui;

public record TableLayout(int protoWidth, int addrWidth, int bpsInWidth, int bpsOutWidth, int graphWidth, int ageWidth) {
    static TableLayout forWidth(int terminalWidth) {
        int usableWidth = Math.max(40, terminalWidth - 5);

        int protoWidth = 8;
        int bpsInWidth = 12;
        int bpsOutWidth = 12;
        int graphWidth = 4;
        int ageWidth = 10;

        int gaps = 5;
        int fixedUsed = protoWidth + bpsInWidth + bpsOutWidth + graphWidth + ageWidth + gaps;
        int addrWidth = Math.max(15, usableWidth - fixedUsed);

        return new TableLayout(protoWidth, addrWidth, bpsInWidth, bpsOutWidth, graphWidth, ageWidth);
    }
}