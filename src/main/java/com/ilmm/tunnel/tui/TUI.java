package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.*;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.input.MouseAction;
import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import com.googlecode.lanterna.terminal.MouseCaptureMode;
import com.ilmm.tunnel.EventTarget;
import com.ilmm.tunnel.RouteInfo;

import java.io.IOException;
import java.util.*;

import static com.ilmm.tunnel.TunnelEvent.Protocol.TCP;
import static com.ilmm.tunnel.TunnelEvent.Protocol.UDP;
import static com.ilmm.tunnel.tui.TextUtils.padOrTruncate;
import static com.ilmm.tunnel.tui.TextUtils.truncate;

public class TUI {
    private enum SortMode {
        BPS("bps"),
        IN("in"),
        OUT("out"),
        REMOTE("peer"),
        AGE("age");

        final String label;

        SortMode(String label) {
            this.label = label;
        }
    }

    private static String type;
    private static boolean infoScreen;

    private static ProtocolFilter filter = ProtocolFilter.ALL;
    private static SortMode sortMode = SortMode.BPS;
    private static int scrollOffset = 0;

    public static void init(EventTarget target, String type) throws Exception {
        TUI.type = type.replace("c", "C").replace("s", "S");
        Screen screen = new DefaultTerminalFactory().setMouseCaptureMode(MouseCaptureMode.CLICK_RELEASE_DRAG_MOVE).createScreen();
        screen.startScreen();
        screen.setCursorPosition(null);

        TunnelTelemetry telemetry = new TunnelTelemetry();
        new TUIEventTargetAdapter(target, telemetry);

        MouseInputController inputController = new MouseInputController();
        TextGraphics tg = screen.newTextGraphics();
        TerminalSize size = screen.getTerminalSize();
        DrawingUtil.drawRect(tg, 0, 0, size.getColumns(), size.getRows());

        render(screen, tg, telemetry, inputController);

        Thread main = new Thread(() -> {
            try (screen) {
                long lastTick = 0;

                while (true) {
                    KeyStroke key = screen.pollInput();
                    boolean changed = false;

                    inputController.beginFrame();

                    if (key != null) {
                        inputController.input(key);

                        if (key instanceof MouseAction) {
                            changed = true;
                        }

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
                            } else if (ch == 'i') {
                                changed = true;
                                infoScreen = !infoScreen;
                                screen.clear();
                                DrawingUtil.drawRect(tg, 0, 0, size.getColumns(), size.getRows());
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
                    if (newSize != null) {
                        telemetry.resizeBandwidthHistory(newSize.getColumns());
                        screen.clear();
                        DrawingUtil.drawRect(tg, 0, 0, newSize.getColumns(), newSize.getRows());
                        changed = true;
                    }

                    long now = System.currentTimeMillis();
                    if (now - lastTick >= 1000) {
                        lastTick = now;
                        changed = true;
                    }

                    if (changed) {
                        render(screen, tg, telemetry, inputController);
                    }

                    Thread.sleep(20);
                }
            } catch (IOException | InterruptedException e) {
                System.out.println("FATAL: TUI error");
                throw new RuntimeException(e);
            } finally {
                screen.clear();
            }
        });

        main.start();

        Runtime.getRuntime().addShutdownHook(new Thread(main::interrupt));
    }

    private static SortMode nextSort(SortMode current) {
        SortMode[] values = SortMode.values();
        return values[(current.ordinal() + 1) % values.length];
    }

    private static SortMode prevSort(SortMode current) {
        SortMode[] values = SortMode.values();
        return values[(current.ordinal() - 1 + values.length) % values.length];
    }

    private static void render(Screen screen, TextGraphics tg, TunnelTelemetry telemetry, MouseInputController inputController) throws IOException {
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

        if (!infoScreen) {
            // horizontal divider between throughput and connections
            tg.setCharacter(0, dividerRow, Symbols.SINGLE_LINE_T_RIGHT);
            tg.drawLine(1, dividerRow, width - 2, dividerRow, Symbols.SINGLE_LINE_HORIZONTAL);
            tg.setCharacter(width - 1, dividerRow, Symbols.SINGLE_LINE_T_LEFT);
        }

        // Top border tunnel status and ping
        String leftTitle = " NTunnel " + type + " [";
        tg.putString(2, topBorderRow, leftTitle);
        tg.setForegroundColor(telemetry.status.color);
        tg.putString(2 + leftTitle.length(), topBorderRow, "● " + telemetry.status.label);
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(2 + leftTitle.length() + 2 + telemetry.status.label.length(), topBorderRow, "] ");

        String pingText = String.format(Locale.US, "ping: %.1fms (avg %.1fms)", telemetry.pingMs, TunnelTelemetry.average(telemetry.pingSeries));
        int pingCol = (width - pingText.length() - 4);
        if (pingCol - 4 > width / 2) {
            tg.putString(pingCol, topBorderRow, " " + pingText + " ");
        }

        double totalIn = telemetry.totalBpsIn;
        double totalOut = telemetry.totalBpsOut;

        if (!infoScreen) {
            // RX and TX sections
            int innerWidth = width - 2;
            int halfWidth = innerWidth / 2;

            drawThroughputSection(tg, 2, 1, halfWidth - 1, "receive", totalIn, telemetry.rxSeries, TextColor.ANSI.CYAN);
            drawThroughputSection(tg, 2 + halfWidth, 1, innerWidth - halfWidth - 1, "transmit", totalOut, telemetry.txSeries, TextColor.ANSI.MAGENTA);

            // Filter and sort connections
            List<ConnectionMetric> filtered = new ArrayList<>();
            int tcpCount = 0;
            int udpCount = 0;
            for (ConnectionMetric c : telemetry.connections) {
                if (c == null) {
                    telemetry.connections.remove(c);
                    continue;
                }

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
            TableLayout layout = TableLayout.forWidth(width);
            int tableStartX = 2;

            int x = tableStartX;
            tg.putString(x, headerRow, padOrTruncate("Protocol", layout.protoWidth()));
            x += layout.protoWidth() + 1;

            tg.putString(x, headerRow, padOrTruncate("Remote Address", layout.addrWidth()));
            x += layout.addrWidth() + 1;

            tg.putString(x, headerRow, padOrTruncate("BPS In", layout.bpsInWidth()));
            x += layout.bpsInWidth() + 1;

            tg.putString(x, headerRow, padOrTruncate("BPS Out", layout.bpsOutWidth()));
            x += layout.bpsOutWidth() + 1;

            x += layout.graphWidth() + 1;

            tg.putString(x, headerRow, padOrTruncate("Age", layout.ageWidth()));


            double peakFlowBps = 1.0;
            for (ConnectionMetric c : telemetry.connections) {
                peakFlowBps = Math.max(peakFlowBps, c.peakBps());
            }

            boolean trueColor = ColorUtil.supportsTrueColor();
            TextColor fadeTargetRgb = new TextColor.RGB(60, 60, 60);
            TextColor normalRgb = new TextColor.RGB(220, 220, 220);

            // Render visible connection rows
            for (int rowIdx = 0; rowIdx < visibleRows; rowIdx++) {
                int y = listStartRow + rowIdx;
                int connIdx = scrollOffset + rowIdx;
                if (connIdx < filtered.size()) {
                    ConnectionMetric c = filtered.get(connIdx);
                    String miniGraph = renderFourCharBraille(c.historyIn, c.historyOut, peakFlowBps);
                    String age = formatAge(c.ageSeconds);

                    double rowFade = computeRowFade(rowIdx, visibleRows, connIdx, filtered.size(), scrollOffset, maxScroll);
                    TextColor textColor = applyFade(normalRgb, fadeTargetRgb, rowFade, trueColor);
                    TextColor graphColor = applyFade(TextColor.ANSI.GREEN, fadeTargetRgb, rowFade, trueColor);

                    int rowX = tableStartX;

                    tg.setForegroundColor(textColor);
                    tg.putString(rowX, y, padOrTruncate(String.valueOf(c.proto), layout.protoWidth()));
                    rowX += layout.protoWidth() + 1;

                    tg.putString(rowX, y, padOrTruncate(c.remoteAddress, layout.addrWidth()));
                    rowX += layout.addrWidth() + 1;

                    tg.putString(rowX, y, padOrTruncate(formatBps(c.bpsIn), layout.bpsInWidth()));
                    rowX += layout.bpsInWidth() + 1;

                    tg.putString(rowX, y, padOrTruncate(formatBps(c.bpsOut), layout.bpsOutWidth()));
                    rowX += layout.bpsOutWidth() + 1;

                    tg.setForegroundColor(graphColor);
                    tg.putString(rowX, y, padOrTruncate(miniGraph, layout.graphWidth()));
                    rowX += layout.graphWidth() + 1;

                    tg.setForegroundColor(textColor);
                    tg.putString(rowX, y, padOrTruncate(age, layout.ageWidth()));
                    tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                }
            }

            TerminalPosition[] scrollbarButtons;

            // scrollbar inside the connections panel
            if (TerminalCapabilities.isNotRawLinuxTTY()) {
                scrollbarButtons = Scrollbar.drawScrollbar(tg, width - 2, listStartRow - 1, visibleRows, filtered.size(), scrollOffset, TextColor.ANSI.WHITE, TextColor.ANSI.BLACK);
            } else {
                scrollbarButtons = Scrollbar.drawScrollbarSimple(tg, width - 2, listStartRow - 1, visibleRows, filtered.size(), scrollOffset, TextColor.ANSI.WHITE, TextColor.ANSI.BLACK);
            }

            if (scrollbarButtons != null) {
                TerminalPosition up = scrollbarButtons[0];
                if (inputController.wasPressed(up.getColumn(), up.getRow(), 1, 1)) {
                    scrollOffset = Math.max(scrollOffset - 1, 0);
                }
                TerminalPosition down = scrollbarButtons[1];
                if (inputController.wasPressed(down.getColumn(), down.getRow(), 1, 1)) {
                    scrollOffset = Math.min(scrollOffset + 1, maxScroll);
                }
            }
        } else {
            int startX = width / 2;
            int startY = 3;

            if (telemetry.localInfo == null || telemetry.peerInfo == null) {
                String msg = "No Info / Not Connected";
                tg.putString(startX - msg.length() / 2, startY, msg);
            } else {
                boolean isServer = type.equalsIgnoreCase("server");

                // Always render exposed endpoint as (server forward) -> local target (client service)
                RouteInfo left = isServer ? telemetry.localInfo : telemetry.peerInfo;
                RouteInfo right = isServer ? telemetry.peerInfo : telemetry.localInfo;

                String leftHost = left.hostname + (isServer ? " (This Machine)" : "");
                String leftIp = left.targetIpAndPort;

                String rightHost = right.hostname + (isServer ? "" : " (This Machine)");
                String rightIp = right.targetIpAndPort;

                String arrow = "  ->  ";
                int leftColWidth = Math.max(leftHost.length(), leftIp.length());
                int rightColWidth = Math.max(rightHost.length(), rightIp.length());

                String format = "%-" + leftColWidth + "s%s%-" + rightColWidth + "s";

                String h = String.format(format, leftHost, " ".repeat(arrow.length()), rightHost);
                String s = String.format(format, leftIp, arrow, rightIp);

                String msg = "Route Info";
                tg.putString(startX - msg.length() / 2, startY, msg);
                tg.putString(startX - h.length() / 2, startY + 1, h);
                tg.putString(startX - s.length() / 2, startY + 2, s);
            }
        }

        // Bottom border
        String[] buttons = new String[]{
                "[1] All",
                "[2] TCP",
                "[3] UDP",
                "[s] Sort",
                "[i] Info"
        };
        int start = 2;
        int length = 0;

        for (String button : buttons) {
            if (inputController.isHover(start + length, bottomBorderRow, button.length(), 1)) {
                tg.setForegroundColor(TextColor.ANSI.CYAN);
            }

            if (button.equals(buttons[4])) {
                if (infoScreen) tg.setForegroundColor(TextColor.ANSI.CYAN);
            }

            if (inputController.wasPressed(start + length, bottomBorderRow, button.length(), 1)) {
                if (button.equals(buttons[0])) {
                    filter = ProtocolFilter.ALL;
                    scrollOffset = 0;
                } else if (button.equals(buttons[1])) {
                    filter = ProtocolFilter.TCP;
                    scrollOffset = 0;
                } else if (button.equals(buttons[2])) {
                    filter = ProtocolFilter.UDP;
                    scrollOffset = 0;
                } else if (button.equals(buttons[3])) {
                    sortMode = nextSort(sortMode);
                } else if (button.equals(buttons[4])) {
                    if (infoScreen) tg.setForegroundColor(TextColor.ANSI.CYAN);
                    infoScreen = !infoScreen;
                    screen.clear();
                    tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                    DrawingUtil.drawRect(tg, 0, 0, size.getColumns(), size.getRows());
                }
            }

            tg.putString(start + length, bottomBorderRow, " " + button + " ");
            length += button.length() + 2;

            tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        }

        String totalSummary = String.format(Locale.US, " Total: ↓ %s ↑ %s ", formatBps(totalIn), formatBps(totalOut));
        int totalCol = width - 2 - totalSummary.length();
        int minTotalCol = 2 + length + 3;
        if (totalCol >= minTotalCol) {
            tg.putString(totalCol, bottomBorderRow, totalSummary);
        }

        screen.refresh();
    }

    private static final int MAX_FADE_ROWS = 2;

    private static double smoothstep(double x) {
        double t = Math.max(0.0, Math.min(1.0, x));
        return t * t * (3.0 - 2.0 * t);
        // x^2 * (3 - 2x)
    }

    private static double computeRowFade(int rowIdx, int visibleRows, int connIdx, int totalFilteredCount, int scrollOffset, int maxScroll) {
        if (connIdx == 0 || connIdx == totalFilteredCount - 1) {
            return 0.0;
        }

        int rowsScrolledFromTop = Math.max(0, scrollOffset);
        int rowsRemainingBelow = Math.max(0, maxScroll - scrollOffset);

        int layoutCap = Math.max(0, (visibleRows - 3) / 2);
        double fade = 0.0;

        int activeTopDepth = Math.min(MAX_FADE_ROWS, Math.min(layoutCap, rowsScrolledFromTop));
        if (activeTopDepth > 0 && rowIdx <= activeTopDepth) {
            double scrollRamp = (double) activeTopDepth / MAX_FADE_ROWS;
            double proximity = (double) (activeTopDepth + 1 - rowIdx) / (activeTopDepth + 1);
            double topFade = smoothstep(proximity) * (0.45 + 0.55 * scrollRamp);
            fade = Math.max(fade, topFade);
        }

        int distFromBottomEdge = (visibleRows - 1) - rowIdx;
        int activeBottomDepth = Math.min(MAX_FADE_ROWS, Math.min(layoutCap, rowsRemainingBelow));
        if (activeBottomDepth > 0 && distFromBottomEdge <= activeBottomDepth) {
            double scrollRamp = (double) activeBottomDepth / MAX_FADE_ROWS;
            double proximity = (double) (activeBottomDepth + 1 - distFromBottomEdge) / (activeBottomDepth + 1);
            double bottomFade = smoothstep(proximity) * (0.45 + 0.55 * scrollRamp);
            fade = Math.max(fade, bottomFade);
        }

        return Math.max(0.0, Math.min(1.0, fade));
    }

    private static TextColor applyFade(TextColor baseColor, TextColor fadeTargetRgb, double fade, boolean trueColor) {
        if (fade <= 0.0) {
            return baseColor;
        }

        if (trueColor) {
            return ColorUtil.lerpTextColor(baseColor, fadeTargetRgb, fade);
        } else {
            // ANSI
            if (fade >= 0.45) {
                return TextColor.ANSI.BLACK_BRIGHT;
            }
            return baseColor;
        }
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

        tg.putString(x, y + 1, rateLabel + "      ");
        tg.setForegroundColor(color);

        int totalSamples = graphWidth * 2;
        int maxDots = graphHeight * 4;
        int[] heights = new int[totalSamples];

        for (int i = 0; i < totalSamples; i++) {
            int idx = series.length - totalSamples + i;
            double val = (idx >= 0) ? series[idx] : 0.0;
            double norm = Math.min(1.0, Math.max(0.0, val / maxVal));
            heights[i] = (int) Math.round(norm * maxDots) + 1;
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
}