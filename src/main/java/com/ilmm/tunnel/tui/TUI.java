package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.Symbols;
import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import com.ilmm.tunnel.TunnelEvent;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

import static com.ilmm.tunnel.TunnelEvent.Protocol.TCP;
import static com.ilmm.tunnel.TunnelEvent.Protocol.UDP;

public class TUI {
    private enum SortMode {
        BPS("bps"),
        IN("in"),
        OUT("out"),
        REMOTE("remote"),
        AGE("age");

        final String label;

        SortMode(String label) {
            this.label = label;
        }
    }

    private static final class ConnectionMetric {
        final TunnelEvent.Protocol proto;
        final String remoteAddress;
        final long ageSeconds;
        double bpsIn;
        double bpsOut;
        final double[] historyIn = new double[4];
        final double[] historyOut = new double[4];

        ConnectionMetric(TunnelEvent.Protocol proto, String remoteAddress, long ageSeconds, double bpsIn, double bpsOut) {
            this.proto = proto;
            this.remoteAddress = remoteAddress;
            this.ageSeconds = ageSeconds;
            this.bpsIn = bpsIn;
            this.bpsOut = bpsOut;
            for (int i = 0; i < 4; i++) {
                this.historyIn[i] = bpsIn * (0.4 + 0.2 * i);
                this.historyOut[i] = bpsOut * (0.4 + 0.2 * i);
            }
        }

        double peakBps() {
            double max = Math.max(bpsIn, bpsOut);
            for (int i = 0; i < 4; i++) {
                max = Math.max(max, Math.max(historyIn[i], historyOut[i]));
            }
            return max;
        }

        void pushSample(double newIn, double newOut) {
            this.bpsIn = newIn;
            this.bpsOut = newOut;
            for (int i = 0; i < 3; i++) {
                historyIn[i] = historyIn[i + 1];
                historyOut[i] = historyOut[i + 1];
            }
            historyIn[3] = newIn;
            historyOut[3] = newOut;
        }
    }

    private static final class TunnelTelemetry {
        Status status = Status.CONNECTED;
        double pingMs = 14.2;
        double avgPingMs = 15.8;
        double[] rxSeries = new double[64];
        double[] txSeries = new double[64];
        final List<ConnectionMetric> connections = new ArrayList<>();

        TunnelTelemetry() {
            connections.add(new ConnectionMetric(TCP, "198.51.100.42:54112", 252, 24_100_000, 11_000_000));
            connections.add(new ConnectionMetric(TCP, "203.0.113.88:49201", 1144, 14_800_000, 5_200_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.19:51820", 68, 6_400_000, 2_100_000));
            connections.add(new ConnectionMetric(UDP, "203.0.113.12:38110", 38, 2_900_000, 1_300_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.77:60214", 12, 0, 412_000));
            connections.add(new ConnectionMetric(TCP, "192.0.2.15:44300", 510, 950_000, 320_000));
            connections.add(new ConnectionMetric(TCP, "198.51.100.90:51109", 95, 180_000, 90_000));
            connections.add(new ConnectionMetric(UDP, "203.0.113.55:44123", 24, 540_000, 210_000));
            connections.add(new ConnectionMetric(TCP, "192.0.2.88:39201", 620, 75_000, 40_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
            connections.add(new ConnectionMetric(UDP, "198.51.100.31:53001", 19, 120_000, 65_000));
        }

        double totalBpsIn() {
            double sum = 0;
            for (ConnectionMetric c : connections) {
                sum += c.bpsIn;
            }
            return sum;
        }

        double totalBpsOut() {
            double sum = 0;
            for (ConnectionMetric c : connections) {
                sum += c.bpsOut;
            }
            return sum;
        }

        void resizeBandwidthHistory(int size) {
            rxSeries = resizeRightAligned(rxSeries, size);
            txSeries = resizeRightAligned(txSeries, size);
        }

        private double[] resizeRightAligned(double[] original, int newSize) {
            double[] resized = new double[newSize];
            int copyLength = Math.min(original.length, newSize);
            int srcPos = original.length - copyLength;
            int destPos = newSize - copyLength;
            System.arraycopy(original, srcPos, resized, destPos, copyLength);
            return resized;
        }

        // fake data for testing
        void tickSimulation() {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            pingMs = Math.max(2.0, pingMs + rnd.nextDouble(-1.8, 1.8));
            avgPingMs = avgPingMs * 0.9 + pingMs * 0.1;

            double totalIn = 0;
            double totalOut = 0;

            for (ConnectionMetric c : connections) {
                double factorIn = Math.max(0.0, 1.0 + rnd.nextDouble(-0.25, 0.25));
                double factorOut = Math.max(0.0, 1.0 + rnd.nextDouble(-0.25, 0.25));
                double nextIn = c.bpsIn == 0 && rnd.nextDouble() < 0.7 ? 0 : c.bpsIn * factorIn;
                double nextOut = c.bpsOut == 0 && rnd.nextDouble() < 0.7 ? 0 : c.bpsOut * factorOut;
                c.pushSample(nextIn, nextOut);
                totalIn += nextIn;
                totalOut += nextOut;
            }

            pushHistory(rxSeries, totalIn);
            pushHistory(txSeries, totalOut);
        }

        private static void pushHistory(double[] arr, double val) {
            System.arraycopy(arr, 1, arr, 0, arr.length - 1);
            arr[arr.length - 1] = val;
        }
    }

    private static ProtocolFilter filter = ProtocolFilter.ALL;
    private static SortMode sortMode = SortMode.BPS;
    private static int scrollOffset = 0;

    public static void main(String[] args) throws Exception {
        Screen screen = new DefaultTerminalFactory().createScreen();
        screen.startScreen();
        screen.setCursorPosition(null);

        TunnelTelemetry telemetry = new TunnelTelemetry();
        long lastTick = 0;

        render(screen, telemetry);

        while (true) {
            KeyStroke key = screen.pollInput();
            boolean changed = false;

            if (key != null) {
                if (key.getKeyType() == KeyType.Character && key.getCharacter() != null) {
                    char ch = Character.toLowerCase(key.getCharacter());
                    if (ch == '1') {
                        filter = ProtocolFilter.ALL;
                        scrollOffset = 0;
                        changed = true;
                    } else if (ch == '2') {
                        filter = ProtocolFilter.TCP;
                        scrollOffset = 0;
                        changed = true;
                    } else if (ch == '3') {
                        filter = ProtocolFilter.UDP;
                        scrollOffset = 0;
                        changed = true;
                    } else if (ch == 's') {
                        if (key.isShiftDown()) {
                            sortMode = prevSort(sortMode);
                        } else {
                            sortMode = nextSort(sortMode);
                        }
                        changed = true;
                    }
                } else if (key.getKeyType() == KeyType.ArrowDown) {
                    scrollOffset++;
                    changed = true;
                } else if (key.getKeyType() == KeyType.ArrowUp) {
                    scrollOffset = Math.max(0, scrollOffset - 1);
                    changed = true;
                }
            }

            TerminalSize newSize = screen.doResizeIfNecessary();
            if (newSize != null) {;
                telemetry.resizeBandwidthHistory(newSize.getColumns());
                changed = true;
            }

            long now = System.currentTimeMillis();
            if (now - lastTick >= 100) {
                telemetry.tickSimulation();
                lastTick = now;
                changed = true;
            }

            if (changed) {
                render(screen, telemetry);
            }

            Thread.sleep(20);
        }
    }

    private static SortMode nextSort(SortMode current) {
        SortMode[] values = SortMode.values();
        return values[(current.ordinal() + 1) % values.length];
    }

    private static SortMode prevSort(SortMode current) {
        SortMode[] values = SortMode.values();
        return values[(current.ordinal() - 1 + values.length) % values.length];
    }

    private static void render(Screen screen, TunnelTelemetry telemetry) throws IOException {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        TerminalSize size = screen.getTerminalSize();
        int width = size.getColumns();
        int height = size.getRows();

        if (width < 50 || height < 10) {
            String tooSmall = "Terminal too small";
            tg.putString(width / 2 - tooSmall.length() / 2, height / 2, tooSmall);
            screen.refresh();
            return;
        }

        int topBorderRow = 0;
        int dividerRow = 5;
        int headerRow = 6;
        int listStartRow = 7;
        int bottomBorderRow = height - 1;
        int visibleRows = Math.max(1, bottomBorderRow - listStartRow);

        // Outer frame
        tg.drawLine(1, topBorderRow, width - 2, topBorderRow, Symbols.SINGLE_LINE_HORIZONTAL);
        tg.drawLine(1, bottomBorderRow, width - 2, bottomBorderRow, Symbols.SINGLE_LINE_HORIZONTAL);
        tg.drawLine(0, 1, 0, height - 2, Symbols.SINGLE_LINE_VERTICAL);
        tg.drawLine(width - 1, 1, width - 1, height - 2, Symbols.SINGLE_LINE_VERTICAL);

        tg.setCharacter(0, topBorderRow, Symbols.SINGLE_LINE_TOP_LEFT_CORNER);
        tg.setCharacter(width - 1, topBorderRow, Symbols.SINGLE_LINE_TOP_RIGHT_CORNER);
        tg.setCharacter(0, bottomBorderRow, Symbols.SINGLE_LINE_BOTTOM_LEFT_CORNER);
        tg.setCharacter(width - 1, bottomBorderRow, Symbols.SINGLE_LINE_BOTTOM_RIGHT_CORNER);

        // horizontal divider between throughput and connections
        tg.setCharacter(0, dividerRow, Symbols.SINGLE_LINE_T_RIGHT);
        tg.drawLine(1, dividerRow, width - 2, dividerRow, Symbols.SINGLE_LINE_HORIZONTAL);
        tg.setCharacter(width - 1, dividerRow, Symbols.SINGLE_LINE_T_LEFT);

        // Top border tunnel status and ping
        String leftTitle = " NTunnel [";
        tg.putString(2, topBorderRow, leftTitle);
        tg.setForegroundColor(telemetry.status.color);
        tg.putString(2 + leftTitle.length(), topBorderRow, "● " + telemetry.status.label);
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(2 + leftTitle.length() + 2 + telemetry.status.label.length(), topBorderRow, "] ");

        String pingText = String.format(Locale.US, "ping: %.1fms (avg %.1fms)", telemetry.pingMs, telemetry.avgPingMs);
        int pingCol = Math.max(28, (width - pingText.length()) / 2);
        if (pingCol + pingText.length() < width - 2) {
            tg.putString(pingCol, topBorderRow, " " + pingText + " ");
        }

        // RX and TX sections
        int innerWidth = width - 2;
        int halfWidth = innerWidth / 2;
        double totalIn = telemetry.totalBpsIn();
        double totalOut = telemetry.totalBpsOut();

        drawThroughputSection(tg, 2, 1, halfWidth - 1, "receive", totalIn, telemetry.rxSeries, TextColor.ANSI.CYAN);
        drawThroughputSection(tg, 2 + halfWidth, 1, innerWidth - halfWidth - 1, "transmit", totalOut, telemetry.txSeries, TextColor.ANSI.MAGENTA);

        // Filter and sort connections
        List<ConnectionMetric> filtered = new ArrayList<>();
        int tcpCount = 0;
        int udpCount = 0;
        for (ConnectionMetric c : telemetry.connections) {
            if (c.proto == TCP) tcpCount++;
            if (c.proto == UDP) udpCount++;

            if (filter.label.equalsIgnoreCase("tcp") && c.proto == UDP) continue;
            if (filter.label.equalsIgnoreCase("udp") && c.proto == TCP) continue;

            filtered.add(c);
        }

        filtered.sort(getComparator(sortMode));

        int maxScroll = Math.max(0, filtered.size() - visibleRows);
        scrollOffset = Math.min(scrollOffset, maxScroll);

        // Divider label + controls
        String connHeader = String.format(Locale.US, " Connections [%d active: %d TCP · %d UDP] ", telemetry.connections.size(), tcpCount, udpCount);
        tg.putString(2, dividerRow, connHeader);

        String filterSort = String.format(Locale.US, " filter: [%s] ─ sort: [%s] ", filter.label, sortMode.label);
        int fsCol = width - 2 - filterSort.length();
        if (fsCol > 2 + connHeader.length()) {
            tg.putString(fsCol, dividerRow, filterSort);
        }

        // Connection column header
        String cols = String.format(Locale.US, "%-6s %-21s %-11s %-11s %-4s   %-10s",
                "Protocol", "Remote Address", "BPS In", "BPS Out", "", "Age");
        tg.putString(2, headerRow, truncate(cols, width - 5));

        double peakFlowBps = 1.0;
        for (ConnectionMetric c : telemetry.connections) {
            peakFlowBps = Math.max(peakFlowBps, c.peakBps());
        }

        // Render visible connection rows
        for (int rowIdx = 0; rowIdx < visibleRows; rowIdx++) {
            int y = listStartRow + rowIdx;
            int connIdx = scrollOffset + rowIdx;
            if (connIdx < filtered.size()) {
                ConnectionMetric c = filtered.get(connIdx);
                String miniGraph = renderFourCharBraille(c.historyIn, c.historyOut, peakFlowBps);
                String age = formatAge(c.ageSeconds);
                String line = String.format(Locale.US, "%-6s %-21s %-11s %-11s ",
                        c.proto,
                        truncate(c.remoteAddress, 21),
                        formatBps(c.bpsIn),
                        formatBps(c.bpsOut));
                tg.putString(2, y, truncate(line, width - 20));

                int graphCol = Math.min(width - 18, 2 + line.length());
                tg.setForegroundColor(TextColor.ANSI.GREEN);
                tg.putString(graphCol, y, miniGraph);
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);

                int ageCol = Math.min(width - 12, graphCol + 6);
                tg.putString(ageCol, y, truncate(age, 10));
            }
        }

        // scrollbar inside the connections panel
        Scrollbar.drawScrollbar(tg, width - 2, listStartRow - 1, visibleRows, filtered.size(), scrollOffset, TextColor.ANSI.WHITE, TextColor.ANSI.BLACK);

        // Bottom border
        String controls = "[1] All  [2] TCP  [3] UDP  [s] Sort";
        tg.putString(2, bottomBorderRow, " " + controls + " ");

        String totalSummary = String.format(Locale.US, " Total: ↓ %s ↑ %s ", formatBps(totalIn), formatBps(totalOut));
        int totalCol = width - 2 - totalSummary.length();
        int minTotalCol = 2 + controls.length() + 3;
        if (totalCol >= minTotalCol) {
            tg.putString(totalCol, bottomBorderRow, totalSummary);
        }

        screen.refresh();
    }

    private static void drawThroughputSection(TextGraphics tg, int x, int y, int width, String title, double currentBps, double[] series, TextColor color) {
        if (width < 12) return;
        tg.putString(x, y, truncate(title, width));

        String rateLabel = formatBps(currentBps);
        int graphStartX = x + rateLabel.length() + 1;
        int graphWidth = width - rateLabel.length() - 1;
        int graphHeight = 3;

        double maxVal = 1.0;
        for (double v : series) {
            if (v > maxVal) maxVal = v;
        }

        tg.putString(x, y + 1, rateLabel);
        tg.setForegroundColor(color);

        int totalSamples = graphWidth * 2;
        int maxDots = graphHeight * 4;
        int[] heights = new int[totalSamples];

        for (int i = 0; i < totalSamples; i++) {
            int idx = series.length - totalSamples + i;
            double val = (idx >= 0) ? series[idx] : 0.0;
            double norm = Math.min(1.0, Math.max(0.0, val / maxVal));
            heights[i] = (int) Math.round(norm * maxDots);
        }

        String[] rows = BrailleUtil.spanFromHeights(graphWidth, graphHeight, heights).split("\n");
        for (int row = 0; row < rows.length; row++) {
            tg.putString(graphStartX, y + 1 + row, rows[row]);
        }

        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
    }

    // 4 horizontal braille glyphs per connection row automatically scale to fit peakFlowBps
    private static String renderFourCharBraille(double[] inSamples, double[] outSamples, double peakFlowBps) {
        char[] out = new char[4];
        for (int i = 0; i < 4; i++) {
            double combined = Math.max(inSamples[i], outSamples[i]);
            double ratio = peakFlowBps > 0 ? Math.min(1.0, Math.max(0.0, combined / peakFlowBps)) : 0.0;
            out[i] = BrailleUtil.getBraille((int) (ratio * 3) + 1, (int) (ratio * 3) + 1);
        }
        return new String(out);
    }

    private static Comparator<ConnectionMetric> getComparator(SortMode mode) {
        return switch (mode) {
            case BPS -> Comparator.comparingDouble((ConnectionMetric c) -> c.bpsIn + c.bpsOut).reversed();
            case IN -> Comparator.comparingDouble((ConnectionMetric c) -> c.bpsIn).reversed();
            case OUT -> Comparator.comparingDouble((ConnectionMetric c) -> c.bpsOut).reversed();
            case REMOTE -> Comparator.comparing(c -> c.remoteAddress);
            case AGE -> Comparator.comparingLong((ConnectionMetric c) -> c.ageSeconds).reversed();
        };
    }

    private static String formatBps(double bps) {
        if (bps >= 1_000_000_000.0) {
            return String.format(Locale.US, "%.1f Gbps", bps / 1_000_000_000.0);
        } else if (bps >= 1_000_000.0) {
            return String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0);
        } else if (bps >= 1_000.0) {
            return String.format(Locale.US, "%.1f Kbps", bps / 1_000.0);
        } else {
            return String.format(Locale.US, "%.0f bps", bps);
        }
    }

    private static String formatAge(long seconds) {
        if (seconds < 60) return seconds + "s";
        long mins = seconds / 60;
        long rem = seconds % 60;
        if (mins < 60) return mins + "m" + String.format(Locale.US, "%02ds", rem);
        long hours = mins / 60;
        return hours + "h" + (mins % 60) + "m";
    }

    private static String truncate(String s, int maxLen) {
        if (maxLen <= 0) return "";
        if (s.length() <= maxLen) return s;
        if (maxLen == 1) return s.substring(0, 1);
        return s.substring(0, maxLen - 1) + "…";
    }
}