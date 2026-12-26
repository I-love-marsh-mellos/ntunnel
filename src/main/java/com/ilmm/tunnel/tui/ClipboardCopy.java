package com.ilmm.tunnel.tui;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class ClipboardCopy {
    public static void setClipboard(String s) {
        String encoded = Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));

        // OSC 52 ANSI
        System.out.print("\033]52;c;" + encoded + "\007");
        System.out.flush();
    }
}