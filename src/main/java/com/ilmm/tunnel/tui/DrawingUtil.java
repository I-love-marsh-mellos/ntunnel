package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.Symbols;
import com.googlecode.lanterna.graphics.TextGraphics;

public class DrawingUtil {
    public static void drawRect(TextGraphics tg, int x, int y, int width, int height) {
        tg.drawLine(x + 1, y, width - 2, y, Symbols.SINGLE_LINE_HORIZONTAL);
        tg.drawLine(x + 1, height - 1, width - 2, height - 1, Symbols.SINGLE_LINE_HORIZONTAL);
        tg.drawLine(0, 1, 0, height - 2, Symbols.SINGLE_LINE_VERTICAL);
        tg.drawLine(width - 1, 1, width - 1, height - 2, Symbols.SINGLE_LINE_VERTICAL);

        tg.setCharacter(x, y, Symbols.SINGLE_LINE_TOP_LEFT_CORNER);
        tg.setCharacter(width - 1, y, Symbols.SINGLE_LINE_TOP_RIGHT_CORNER);
        tg.setCharacter(x, height - 1, Symbols.SINGLE_LINE_BOTTOM_LEFT_CORNER);
        tg.setCharacter(width - 1, height - 1, Symbols.SINGLE_LINE_BOTTOM_RIGHT_CORNER);
    }
}