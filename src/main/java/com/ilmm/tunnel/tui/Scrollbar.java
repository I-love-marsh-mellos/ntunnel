package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TerminalPosition;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;

public class Scrollbar {
    private static final char[] EIGHTHS = {
            ' ', '▁', '▂', '▃', '▄', '▅', '▆', '▇', '█'
    };

    public static TerminalPosition[] drawScrollbar(TextGraphics tg, int col, int startRow, int height, int totalItems, int offset, TextColor thumbColor, TextColor trackColor) {
        if (height < 0) return null;

        int totalRows = height + 1;

        if (totalItems <= totalRows) {
            tg.setForegroundColor(thumbColor);
            tg.setBackgroundColor(trackColor);
            for (int i = 0; i < totalRows; i++) {
                tg.setCharacter(col, startRow + i, ' ');
            }
            return null;
        }

        tg.setForegroundColor(thumbColor);
        tg.setBackgroundColor(trackColor);

        if (totalRows < 3) {
            tg.setCharacter(col, startRow, '↑');
            if (totalRows == 2) {
                tg.setCharacter(col, startRow + 1, '↓');
            }
            return new TerminalPosition[] {new TerminalPosition(col, startRow), new TerminalPosition(col, startRow + 1)};
        }

        tg.setCharacter(col, startRow, '↑');
        tg.setCharacter(col, startRow + height, '↓');

        int trackStart = startRow + 1;
        int trackHeight = totalRows - 2;
        int subRows = trackHeight * 8;

        int minThumb = Math.min(subRows, 8);
        int thumbSize = Math.max(minThumb, (int) Math.round((double) subRows * totalRows / totalItems));
        thumbSize = Math.min(subRows, thumbSize);

        int maxThumbTop = subRows - thumbSize;
        int maxOffset = Math.max(1, totalItems - totalRows);
        int clampedOffset = Math.max(0, Math.min(offset, maxOffset));
        int thumbTop = (int) Math.round((double) clampedOffset * maxThumbTop / maxOffset);
        int thumbBottom = thumbTop + thumbSize; // exclusive

        for (int i = 0; i < trackHeight; i++) {
            int cellTop = i * 8;
            int cellBottom = cellTop + 8;

            int overlapStart = Math.max(cellTop, thumbTop);
            int overlapEnd = Math.min(cellBottom, thumbBottom);
            int filled = Math.max(0, overlapEnd - overlapStart);

            if (filled == 0) {
                tg.setForegroundColor(thumbColor);
                tg.setBackgroundColor(trackColor);
                tg.setCharacter(col, trackStart + i, ' ');
            } else if (filled == 8) {
                tg.setForegroundColor(thumbColor);
                tg.setBackgroundColor(trackColor);
                tg.setCharacter(col, trackStart + i, '█');
            } else if (thumbTop > cellTop) {
                tg.setForegroundColor(thumbColor);
                tg.setBackgroundColor(trackColor);
                tg.setCharacter(col, trackStart + i, EIGHTHS[filled]);
            } else {
                tg.setForegroundColor(trackColor);
                tg.setBackgroundColor(thumbColor);
                tg.setCharacter(col, trackStart + i, EIGHTHS[8 - filled]);
            }
        }

        tg.setBackgroundColor(trackColor);
        tg.setForegroundColor(thumbColor);

        return new TerminalPosition[] {new TerminalPosition(col, startRow), new TerminalPosition(col, startRow + height)};
    }

    public static TerminalPosition[] drawScrollbarSimple(TextGraphics tg, int col, int startRow, int height, int totalItems, int offset, TextColor thumbColor, TextColor trackColor) {
        if (height < 0) return null;

        int totalRows = height + 1;

        if (totalItems <= totalRows) {
            tg.setForegroundColor(thumbColor);
            tg.setBackgroundColor(trackColor);
            for (int i = 0; i < totalRows; i++) {
                tg.setCharacter(col, startRow + i, ' ');
            }
            return null;
        }

        tg.setForegroundColor(thumbColor);
        tg.setBackgroundColor(trackColor);

        if (totalRows < 3) {
            tg.setCharacter(col, startRow, '↑');
            if (totalRows == 2) {
                tg.setCharacter(col, startRow + 1, '↓');
            }
            return new TerminalPosition[] {new TerminalPosition(col, startRow), new TerminalPosition(col, startRow + 1)};
        }

        tg.setCharacter(col, startRow, '↑');
        tg.setCharacter(col, startRow + height, '↓');

        int trackStart = startRow + 1;
        int trackHeight = totalRows - 2;

        int maxOffset = Math.max(1, totalItems - totalRows);
        float progress = (float) offset / (float) maxOffset;
        int trackOffset = Math.round(progress * (trackHeight - 1));
        trackOffset = Math.max(0, Math.min(trackHeight - 1, trackOffset));

        tg.setCharacter(col, trackStart + trackOffset, '█');

        tg.setBackgroundColor(trackColor);
        tg.setForegroundColor(thumbColor);

        return new TerminalPosition[] {new TerminalPosition(col, startRow), new TerminalPosition(col, startRow + height)};
    }
}