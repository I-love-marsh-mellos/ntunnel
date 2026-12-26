package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TerminalPosition;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.screen.Screen;

public class RockerButton {
    private static final char LEFT_EIGHTH_BLOCK = '▏';

    public static void drawRocker(TextGraphics tg, TerminalPosition position, int width, String opt1, String opt2,
                                  boolean enabled, TextColor unselected, TextColor unselectedBg, TextColor selectedBg, TextColor selected, TextColor bgDefault) {

        int halfWidth = width / 2;
        int rightWidth = width - halfWidth;

        String leftText = centerText(opt1, halfWidth);
        String rightText = centerText(opt2, rightWidth);

        int startX = position.getColumn();
        int y = position.getRow();
        int rightStartX = startX + halfWidth;

        if (enabled) {
            tg.setBackgroundColor(selectedBg);
            tg.setForegroundColor(selected);
            tg.putString(startX, y, leftText);
        } else {
            tg.setBackgroundColor(unselectedBg);
            tg.setForegroundColor(unselected);

            tg.setCharacter(startX, y, LEFT_EIGHTH_BLOCK);
            if (halfWidth > 1) {
                tg.putString(startX + 1, y, leftText.substring(1));
            }
        }

        if (!enabled) {
            tg.setBackgroundColor(selectedBg);
            tg.setForegroundColor(selected);
            tg.putString(rightStartX, y, rightText);

            tg.setBackgroundColor(bgDefault);
            tg.setForegroundColor(TextColor.ANSI.DEFAULT);
            tg.setCharacter(rightStartX + rightWidth, y, ' ');
        } else {
            tg.setBackgroundColor(unselectedBg);
            tg.setForegroundColor(unselected);

            if (rightWidth > 1) {
                tg.putString(rightStartX, y, rightText.substring(0, rightWidth - 1));
            }

            tg.setForegroundColor(bgDefault);
            tg.setBackgroundColor(unselectedBg);
            tg.setCharacter(rightStartX + rightWidth - 1, y, ' ');

            tg.setBackgroundColor(bgDefault);
            tg.setCharacter(rightStartX + rightWidth, y, LEFT_EIGHTH_BLOCK);
        }
    }

    private static String centerText(String text, int targetWidth) {
        if (targetWidth <= 0) return "";
        if (text.length() >= targetWidth) {
            return text.substring(0, targetWidth);
        }
        int padTotal = targetWidth - text.length();
        int padLeft = padTotal / 2;
        int padRight = padTotal - padLeft;
        return " ".repeat(padLeft) + text + " ".repeat(padRight);
    }
}