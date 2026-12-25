package com.ilmm.tunnel.tui;

public class BrailleUtil {
    private BrailleUtil () {};

    // bottom up bitmasks for a 2x4 Braille cell (0 to 4 dots per column)
    private static final int[] LEFT_BITS  = {0x00, 0x40, 0x44, 0x46, 0x47};
    private static final int[] RIGHT_BITS = {0x00, 0x80, 0xA0, 0xB0, 0xB8};

    public static char getBraille(int left, int right) {
        int l = Math.max(0, Math.min(4, left));
        int r = Math.max(0, Math.min(4, right));
        return (char) (0x2800 | LEFT_BITS[l] | RIGHT_BITS[r]);
    }

    public static String span(int w, int h, int[][] data) {
        StringBuilder sb = new StringBuilder();

        for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
                int leftIdx = col * 2;
                int rightIdx = leftIdx + 1;

                int leftVal = (row < data.length && leftIdx < data[row].length) ? data[row][leftIdx] : 0;
                int rightVal = (row < data.length && rightIdx < data[row].length) ? data[row][rightIdx] : 0;

                sb.append(getBraille(leftVal, rightVal));
            }
            if (row < h - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    public static String spanFromHeights(int w, int h, int[] heights) {
        int[][] grid = new int[h][w * 2];

        for (int x = 0; x < w * 2 && x < heights.length; x++) {
            int remainingDots = Math.max(0, Math.min(h * 4, heights[x]));

            // Fill from bottom row (h - 1) up to top row (0)
            for (int row = h - 1; row >= 0; row--) {
                int dotsInCell = Math.min(4, remainingDots);
                grid[row][x] = dotsInCell;
                remainingDots -= dotsInCell;
            }
        }
        return span(w, h, grid);
    }
}