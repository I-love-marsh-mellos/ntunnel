package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.SGR;
import com.googlecode.lanterna.TerminalPosition;
import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import com.googlecode.lanterna.terminal.MouseCaptureMode;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class SetupHelper {
    private boolean serverMode = true;
    private boolean reverseTunnel = true;
    private int protoIndex = 2; // tcp+udp default
    private boolean tuiEnabled = true;

    private final TextInput commInput = new TextInput("comm", "0.0.0.0:9000");
    private final TextInput hostInput = new TextInput("host", "server-ip:9000");
    private final TextInput forwardInput = new TextInput("forward", "0.0.0.0:8080");
    private final TextInput localInput = new TextInput("local", "127.0.0.1:8080");
    private final TextInput keyInput = new TextInput("key", "(optional)");

    private int focus = 0;
    private int scrollOffset = 0;
    private String generated = "";

    public static void init() throws IOException {
        new SetupHelper().run();
    }

    private void run() throws IOException {
        Screen screen = new DefaultTerminalFactory().setMouseCaptureMode(MouseCaptureMode.CLICK_RELEASE_DRAG_MOVE).createScreen();
        screen.startScreen();
        screen.setCursorPosition(null);

        commInput.setAllowedCharacters("[0-9.:a-zA-Z]");
        hostInput.setAllowedCharacters("[0-9.:a-zA-Z]");
        forwardInput.setAllowedCharacters("[0-9.:a-zA-Z]");
        localInput.setAllowedCharacters("[0-9.:a-zA-Z]");
        keyInput.setAllowedCharacters("[a-zA-Z0-9._:@+,/-]");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (!generated.isEmpty()) {
                System.out.println(generated);
            } else {
                System.out.println("No command was generated");
            }
        }));

        MouseInputController inputController = new MouseInputController();

        try {
            while (true) {
                inputController.beginFrame();

                List<Field> fields = buildFields();
                focus = clamp(focus, Math.max(0, fields.size() - 1));

                TerminalSize newSize = screen.doResizeIfNecessary();
                TerminalSize size = (newSize != null) ? newSize : screen.getTerminalSize();

                generated = createCommand();


                KeyStroke key = screen.pollInput();
                if (key == null) {
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    continue;
                }

                inputController.input(key);

                if (isCtrlC(key)) {
                    break;
                }

                Field current = fields.get(focus);
                if (current.kind == FieldKind.OPTION) {
                    if (isLeft(key)) {
                        current.optionIndex = (current.optionIndex - 1 + current.options.length) % current.options.length;
                        applyOption(current);
                    } else if (isRight(key) || isSpace(key) || key.getKeyType() == KeyType.Enter) {
                        current.optionIndex = (current.optionIndex + 1) % current.options.length;
                        applyOption(current);
                    } else if (key.getKeyType() == KeyType.ArrowDown) {
                        focus = Math.min(fields.size() - 1, focus + 1);
                        ensureFocusedVisible();
                    } else if (key.getKeyType() == KeyType.ArrowUp) {
                        focus = Math.max(0, focus - 1);
                        ensureFocusedVisible();
                    }
                } else if (current.kind == FieldKind.TEXT) {
                    if (key.getKeyType() == KeyType.ArrowDown) {
                        focus = Math.min(fields.size() - 1, focus + 1);
                        ensureFocusedVisible();
                    } else if (key.getKeyType() == KeyType.ArrowUp) {
                        focus = Math.max(0, focus - 1);
                        ensureFocusedVisible();
                    } else {
                        current.input.handle(key);
                    }
                } else {
                    if (key.getKeyType() == KeyType.ArrowDown) {
                        focus = Math.min(fields.size() - 1, focus + 1);
                        ensureFocusedVisible();
                    } else if (key.getKeyType() == KeyType.ArrowUp) {
                        focus = Math.max(0, focus - 1);
                        ensureFocusedVisible();
                    }
                }

                render(screen, size, fields, inputController);
            }
        } finally {
            screen.stopScreen();
        }
    }

    private void applyOption(Field field) {
        switch (field.id) {
            case "mode" -> serverMode = field.optionIndex == 0;
            case "tunnel" -> reverseTunnel = field.optionIndex == 0;
            case "proto" -> protoIndex = field.optionIndex;
            case "tui" -> tuiEnabled = field.optionIndex == 1;
            default -> {}
        }
    }

    private List<Field> buildFields() {
        List<Field> fields = new ArrayList<>();
        fields.add(Field.option("mode", "Role",
                "Server hosts the tunnel control channel, Client connects to it.",
                new String[]{"Server", "Client"}, serverMode ? 0 : 1));
        fields.add(Field.option("tunnel", "Tunnel direction",
                reverseTunnel
                        ? "Reverse: server exposes a listen port, client forwards to a local service. Useful to expose a local service."
                        : "Normal: client exposes a local listen port, server connects to a target service. Useful to reach a remote service.",
                new String[]{"Reverse", "Normal"}, reverseTunnel ? 0 : 1));
        fields.add(Field.option("proto", "Protocol",
                "Traffic type to forward through the tunnel.",
                new String[]{"tcp", "udp", "tcp+udp"}, protoIndex));
        fields.add(Field.option("tui", "TUI",
                "Show the live terminal dashboard.",
                new String[]{"Off", "On"}, tuiEnabled ? 1 : 0));

        if (serverMode) {
            fields.add(Field.text("comm", "Comm bind",
                    "Control channel the client connects to (bind ip:port).", commInput));
            if (reverseTunnel) {
                fields.add(Field.text("forward", "Forward/listen",
                        "Public port exposed by the server, incoming traffic is tunneled to the client.", forwardInput));
            } else {
                fields.add(Field.text("local", "Target service",
                        "Where the server connects to for tunneled traffic (target ip:port).", localInput));
            }
        } else {
            fields.add(Field.text("host", "Server host",
                    "Tunnel server control address (host:port).", hostInput));
            if (reverseTunnel) {
                fields.add(Field.text("local", "Local service",
                        "Local service the client forwards tunneled traffic to (ip:port).", localInput));
            } else {
                fields.add(Field.text("forward", "Forward/listen",
                        "Local port the client listens on, connections are tunneled to the server.", forwardInput));
            }
        }

        fields.add(Field.text("key", "Encryption key", "Optional shared key, leave empty for no encryption.", keyInput));
        return fields;
    }

    private void render(Screen screen, TerminalSize size, List<Field> fields, MouseInputController inputController) throws IOException {
        int width = size.getColumns();
        int height = size.getRows();

        TextGraphics tg = screen.newTextGraphics();
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.fill(' ');

        DrawingUtil.drawRect(tg, 0, 0, width, height);

        String title = " NTunnel Setup ";
        tg.putString(2, 0, title);

        int listStartRow = 3;
        int bottomReserved = 5;
        int listEndRow = height - bottomReserved;
        int visibleLines = Math.max(2, listEndRow - listStartRow);
        int totalLines = fields.size() * 3;

        ensureFocusedVisible(fields, visibleLines);

        int maxScroll = Math.max(0, totalLines - visibleLines);
        scrollOffset = clamp(scrollOffset, maxScroll);

        if (totalLines > visibleLines) {
            TerminalPosition[] scrollbarButtons;

            if (TerminalCapabilities.isNotRawLinuxTTY()) {
                scrollbarButtons = Scrollbar.drawScrollbar(tg, width - 2, listStartRow, visibleLines - 1,
                        totalLines, scrollOffset, TextColor.ANSI.DEFAULT, TextColor.ANSI.BLACK);
            } else {
                scrollbarButtons = Scrollbar.drawScrollbarSimple(tg, width - 2, listStartRow, visibleLines - 1,
                        totalLines, scrollOffset, TextColor.ANSI.DEFAULT, TextColor.ANSI.BLACK);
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
        }

        int labelX = 3;
        int labelW = Math.min(20, Math.max(14, (width - 6) / 3));
        int valueX = labelX + labelW;
        int valueW = Math.max(10, width - valueX - 4);

        int contentY = listStartRow - scrollOffset;
        for (int i = 0; i < fields.size(); i++) {
            Field f = fields.get(i);
            boolean focused = i == focus;

            int rowY = contentY + i;
            int hintY = contentY + 1 + i;

            if (rowY >= listStartRow && rowY < listEndRow) {
                // label (left)
                TextColor labelColor = focused ? TextColor.ANSI.WHITE : TextColor.ANSI.BLACK_BRIGHT;
                tg.setForegroundColor(labelColor);
                if (focused) tg.enableModifiers(SGR.BOLD);
                tg.putString(labelX, rowY, TextUtils.padOrTruncate(f.label, labelW - 1));
                if (focused) tg.disableModifiers(SGR.BOLD);

                // value (right)
                if (f.kind == FieldKind.OPTION) {
                    drawOption(tg, valueX, rowY, f, focused, valueW);
                } else if (f.kind == FieldKind.TEXT) {
                    f.input.draw(tg, valueX, rowY, Math.min(valueW, 42), focused);
                    if (focused) {
                        screen.setCursorPosition(f.input.cursorPosition(valueX, rowY, Math.min(valueW, 42)));
                    }
                } else {
                    tg.setForegroundColor(TextColor.ANSI.WHITE);
                    if (focused) tg.enableModifiers(SGR.BOLD);
                    tg.putString(valueX, rowY, TextUtils.padOrTruncate(f.label, valueW));
                    if (focused) tg.disableModifiers(SGR.BOLD);
                }
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            }

            if (hintY >= listStartRow && hintY < listEndRow) {
                String hint = "  " + f.hint;
                tg.setForegroundColor(focused ? TextColor.ANSI.RED : TextColor.ANSI.BLACK_BRIGHT);
                tg.putString(labelX, hintY, TextUtils.padOrTruncate(hint, Math.max(0, width - labelX - 3)));
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);
            }

            contentY += 2;
        }

        Field focusedField = (focus >= 0 && focus < fields.size()) ? fields.get(focus) : null;
        if (focusedField == null || focusedField.kind != FieldKind.TEXT) {
            screen.setCursorPosition(null);
        }

        int cmdDivider = height - bottomReserved;
        if (cmdDivider > 0 && cmdDivider < height - 1) {
            tg.setCharacter(0, cmdDivider, com.googlecode.lanterna.Symbols.SINGLE_LINE_T_RIGHT);
            tg.drawLine(1, cmdDivider, width - 2, cmdDivider, com.googlecode.lanterna.Symbols.SINGLE_LINE_HORIZONTAL);
            tg.setCharacter(width - 1, cmdDivider, com.googlecode.lanterna.Symbols.SINGLE_LINE_T_LEFT);
            String label = " Command ";
            tg.putString(2, cmdDivider, label);
        }

        String cmd = generated.isEmpty() ? "(Missing fields)" : generated;

        if (!generated.isEmpty()) ClipboardCopy.setClipboard(generated);

        int cmdY = cmdDivider + 1;
        tg.setForegroundColor(generated.isEmpty() ? TextColor.ANSI.BLACK_BRIGHT : TextColor.ANSI.RED);
        for (String line : wrap(cmd, Math.max(10, width - 6))) {
            if (cmdY >= height - 2) break;
            tg.putString(3, cmdY++, line);
        }
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);

        String controls = " [←/→] Change  [Ctrl+C] Quit and print command ";
        tg.putString(2, height - 1, TextUtils.padOrTruncate(controls, Math.max(0, width - 4)));

        screen.refresh();
    }

    private void drawOption(TextGraphics tg, int x, int y, Field f, boolean focused, int maxWidth) {
        // Two option fields
        if (f.options.length == 2) {
            int w = Math.min(maxWidth, Math.max(12, Math.max(f.options[0].length(), f.options[1].length()) * 2 + 6));
            boolean leftSelected = f.optionIndex == 0;
            TextColor unselected = TextColor.ANSI.WHITE;
            TextColor unselectedBg = TextColor.ANSI.DEFAULT;
            TextColor selectedBg = TextColor.ANSI.RED;
            TextColor selectedFg = TextColor.ANSI.BLACK;
            RockerButton.drawRocker(tg, new TerminalPosition(x, y), w, f.options[0], f.options[1],
                    leftSelected, unselected, unselectedBg, selectedBg, selectedFg, TextColor.ANSI.DEFAULT);

            tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            tg.setForegroundColor(TextColor.ANSI.DEFAULT);
            return;
        }

        // Multi option: < tcp | udp | tcp+udp >
        StringBuilder plain = new StringBuilder();
        plain.append("< ");
        for (int i = 0; i < f.options.length; i++) {
            if (i > 0) plain.append(" | ");
            plain.append(f.options[i]);
        }
        plain.append(" >");
        if (plain.length() > maxWidth) {
            tg.setForegroundColor(focused ? TextColor.ANSI.RED : TextColor.ANSI.WHITE);
            tg.putString(x, y, TextUtils.padOrTruncateDots("< " + f.optionValue() + " >", maxWidth));
            tg.setForegroundColor(TextColor.ANSI.DEFAULT);
            return;
        }

        int cx = x;
        tg.setForegroundColor(focused ? TextColor.ANSI.RED : TextColor.ANSI.WHITE);
        tg.putString(cx, y, "< ");
        cx += 2;
        for (int i = 0; i < f.options.length; i++) {
            boolean selected = i == f.optionIndex;
            String opt = f.options[i];
            if (selected) {
                tg.setForegroundColor(TextColor.ANSI.BLACK);
                tg.setBackgroundColor(TextColor.ANSI.RED);
                tg.putString(cx, y, opt);
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            } else {
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                tg.putString(cx, y, opt);
            }
            cx += opt.length();
            if (i < f.options.length - 1) {
                tg.setForegroundColor(TextColor.ANSI.WHITE);
                tg.putString(cx, y, " | ");
                cx += 3;
            }
        }
        tg.setForegroundColor(focused ? TextColor.ANSI.RED : TextColor.ANSI.WHITE);
        tg.putString(cx, y, " >");
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
    }

    private void ensureFocusedVisible() {
        int focusedLine = focus * 3;
        if (focusedLine < scrollOffset) {
            scrollOffset = focusedLine;
        }
    }

    private void ensureFocusedVisible(List<Field> fields, int visibleLines) {
        int totalLines = fields.size() * 3;
        int focusedTop = focus * 3;
        int focusedBottom = focusedTop + 3;
        if (focusedTop < scrollOffset) {
            scrollOffset = focusedTop;
        } else if (focusedBottom > scrollOffset + visibleLines) {
            scrollOffset = focusedBottom - visibleLines;
        }
        int maxScroll = Math.max(0, totalLines - visibleLines);
        scrollOffset = clamp(scrollOffset, maxScroll);
    }

    private String createCommand() {
        List<String> missing = new ArrayList<>();
        if (serverMode) {
            if (commInput.getValue().isBlank()) missing.add("--comm");
            if (reverseTunnel && forwardInput.getValue().isBlank()) missing.add("--forward");
            if (!reverseTunnel && localInput.getValue().isBlank()) missing.add("--local");
        } else {
            if (hostInput.getValue().isBlank()) missing.add("--host");
            if (reverseTunnel && localInput.getValue().isBlank()) missing.add("--local");
            if (!reverseTunnel && forwardInput.getValue().isBlank()) missing.add("--forward");
        }
        if (!missing.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("--mode=").append(serverMode ? "server" : "client");
        sb.append(" --tunnel=").append(reverseTunnel ? "reverse" : "normal");
        sb.append(" --type=").append(protoName());

        if (serverMode) {
            sb.append(" --comm=").append(commInput.getValue().trim());
            if (reverseTunnel) {
                sb.append(" --forward=").append(forwardInput.getValue().trim());
            } else {
                sb.append(" --local=").append(localInput.getValue().trim());
            }
        } else {
            sb.append(" --host=").append(hostInput.getValue().trim());
            if (reverseTunnel) {
                sb.append(" --local=").append(localInput.getValue().trim());
            } else {
                sb.append(" --forward=").append(forwardInput.getValue().trim());
            }
        }

        String key = keyInput.getValue().trim();
        if (!key.isEmpty()) sb.append(" --key=\"").append(TextUtils.escapeForShell(key)).append('"');
        if (tuiEnabled) sb.append(" --tui");

        return getApplicationPath() + " " + sb;
    }

    private String protoName() {
        return switch (protoIndex) {
            case 0 -> "tcp";
            case 1 -> "udp";
            default -> "tcp+udp";
        };
    }

    private static boolean isCtrlC(KeyStroke key) {
        return key.getKeyType() == KeyType.Character && key.getCharacter().equals('c') && key.isCtrlDown();
    }

    private static boolean isLeft(KeyStroke key) {
        return key.getKeyType() == KeyType.ArrowLeft;
    }

    private static boolean isRight(KeyStroke key) {
        return key.getKeyType() == KeyType.ArrowRight;
    }

    private static boolean isSpace(KeyStroke key) {
        return key.getKeyType() == KeyType.Character && key.getCharacter() != null && key.getCharacter() == ' ';
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }

    private static List<String> wrap(String s, int width) {
        List<String> lines = new ArrayList<>();
        if (s == null || s.isEmpty()) {
            lines.add("");
            return lines;
        }
        int i = 0;
        while (i < s.length()) {
            int end = Math.min(s.length(), i + width);
            lines.add(s.substring(i, end));
            i = end;
        }
        return lines;
    }

    public static String getApplicationPath() {
        try {
            Path jarPath = Paths.get(SetupHelper.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            String javaExePath = ProcessHandle.current().info().command().orElseThrow(() -> new IllegalStateException("Could not determine JVM executable path"));
            return javaExePath + " -jar " + jarPath;
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] args) throws IOException {
        init();
    }
}