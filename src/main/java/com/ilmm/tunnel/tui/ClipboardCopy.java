package com.ilmm.tunnel.tui;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;

public class ClipboardCopy {
    private static String last;

    public static void setClipboard(String s) {
        if (s == null) last = null;
        if (s == null || Objects.equals(last, s)) {
            return;
        }

        String encoded = Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));

        // OSC 52 ANSI
        System.out.print("\033]52;c;" + encoded + "\007");
        System.out.flush();

        last = s;
    }
}