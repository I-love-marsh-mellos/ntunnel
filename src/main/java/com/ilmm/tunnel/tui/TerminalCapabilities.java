package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.terminal.Terminal;
import com.googlecode.lanterna.terminal.swing.SwingTerminalFrame;

public final class TerminalCapabilities {
    private TerminalCapabilities() {}

    public static boolean isNotRawLinuxTTY() {
        String term = System.getenv("TERM");
        boolean isLinuxConsole = term != null && term.equalsIgnoreCase("linux");
        return !isLinuxConsole;
    }
}