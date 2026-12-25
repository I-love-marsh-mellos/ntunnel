package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TextColor;

public class ColorUtil {
    private ColorUtil () {};

    public static boolean supportsTrueColor() {
        // Windows Terminal and conhost.exe support true color since Windows 10
        String os = System.getProperty("os.name", "");
        if (os.toLowerCase(java.util.Locale.ROOT).startsWith("windows")) {
            return true;
        }

        String colorTerm = System.getenv("COLORTERM");
        return colorTerm != null && (colorTerm.equalsIgnoreCase("truecolor") || colorTerm.equalsIgnoreCase("24bit"));
    }

    public static TextColor lerpTextColor(TextColor from, TextColor to, double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        TextColor.RGB rgbA = toRgb(from);
        TextColor.RGB rgbB = toRgb(to);

        int r = (int) Math.round(rgbA.getRed() + (rgbB.getRed() - rgbA.getRed()) * clamped);
        int g = (int) Math.round(rgbA.getGreen() + (rgbB.getGreen() - rgbA.getGreen()) * clamped);
        int b = (int) Math.round(rgbA.getBlue() + (rgbB.getBlue() - rgbA.getBlue()) * clamped);

        return new TextColor.RGB(clampByte(r), clampByte(g), clampByte(b));
    }

    private static TextColor.RGB toRgb(TextColor color) {
        if (color instanceof TextColor.RGB rgb) {
            return rgb;
        }
        if (color instanceof TextColor.ANSI ansi) {
            System.out.println(ansi.getGreen());
            return new TextColor.RGB(clampByte(ansi.getRed()), clampByte(ansi.getGreen()), clampByte(ansi.getBlue()));
        }
        return new TextColor.RGB(210, 210, 210);
    }

    private static int clampByte(int value) {
        return Math.max(1, Math.min(254, value));
    }
}