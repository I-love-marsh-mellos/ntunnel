package com.ilmm.tunnel.tui;

import java.util.Locale;

public class TextUtils {
    private TextUtils() {};

    public static String padOrTruncate(String value, int targetWidth) {
        if (targetWidth <= 0) return "";
        String s = value == null ? "" : value;
        if (s.length() > targetWidth) {
            return truncate(s, targetWidth);
        }
        return String.format(Locale.US, "%-" + targetWidth + "s", s);
    }

    public static String padOrTruncateDots(String s, int width) {
        if (width <= 0) return "";
        if (s == null) s = "";
        if (s.length() == width) return s;
        if (s.length() < width) {
            return s + " ".repeat(width - s.length());
        }
        if (width == 1) return "…";
        return s.substring(0, width - 1) + "…";
    }

    public static String truncate(String s, int maxLen) {
        if (maxLen <= 0) return "";
        if (s.length() <= maxLen) return s;
        if (maxLen == 1) return s.substring(0, 1);
        return s.substring(0, maxLen - 1) + "…";
    }

    public static String escapeForShell(String value) {
        if (value == null) return "";

        String sanitized = value.replace("\n", "").replace("\r", "");
        boolean isWindows = System.getProperty("os.name", "").toLowerCase().contains("win");

        if (isWindows) {
            return sanitized
                    .replace("\"", "\"\"")
                    .replace("%", "%%");
        } else {
            return sanitized
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("$", "\\$")
                    .replace("`", "\\`");
        }
    }
}