package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TerminalPosition;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;

public class TextInput {
    private final String label;
    private final String placeholder;
    private final StringBuilder value = new StringBuilder();
    private int cursor = 0;
    private String allowedCharacters = null;

    private boolean allowed(char c) {
        if (allowedCharacters == null) return true;
        return String.valueOf(c).matches(allowedCharacters);
    }

    public TextInput(String label, String placeholder) {
        this.label = label;
        this.placeholder = placeholder == null ? "" : placeholder;
    }

    public TextInput(String label, String placeholder, String initialValue) {
        this(label, placeholder);
        if (initialValue != null && !initialValue.isEmpty()) {
            value.append(initialValue);
            cursor = value.length();
        }
    }

    public String getLabel() {
        return label;
    }

    public String getValue() {
        return value.toString();
    }

    public void setValue(String newValue) {
        value.setLength(0);
        if (newValue != null) value.append(newValue);
        cursor = Math.min(cursor, value.length());
        if (cursor < 0) cursor = 0;
    }
    public boolean handle(KeyStroke key) {
        if (key == null) return false;

        KeyType type = key.getKeyType();
        if (type == KeyType.Character && key.getCharacter() != null) {
            char ch = key.getCharacter();
            if (!key.isCtrlDown() && !key.isAltDown()) {
                if (allowed(ch)) {
                    value.insert(cursor, ch);
                    cursor++;
                    return true;
                }
            }
            return false;
        }

        switch (type) {
            case Backspace -> {
                if (cursor > 0) {
                    value.deleteCharAt(cursor - 1);
                    cursor--;
                    return true;
                }
                return false;
            }
            case Delete -> {
                if (cursor < value.length()) {
                    value.deleteCharAt(cursor);
                    return true;
                }
                return false;
            }
            case ArrowLeft -> {
                if (cursor > 0) {
                    cursor--;
                    return true;
                }
                return false;
            }
            case ArrowRight -> {
                if (cursor < value.length()) {
                    cursor++;
                    return true;
                }
                return false;
            }
            case Home -> {
                if (cursor != 0) {
                    cursor = 0;
                    return true;
                }
                return false;
            }
            case End -> {
                if (cursor != value.length()) {
                    cursor = value.length();
                    return true;
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    public void draw(TextGraphics tg, int x, int y, int fieldWidth, boolean focused) {
        String text = value.toString();
        boolean showingPlaceholder = text.isEmpty() && !focused;

        String visible;
        if (showingPlaceholder) {
            visible = placeholder;
        } else {
            visible = text;
        }

        int innerWidth = Math.max(1, fieldWidth - 2);
        int windowStart = 0;
        if (!showingPlaceholder) {
            if (cursor > innerWidth) {
                windowStart = cursor - innerWidth;
            }
            if (cursor < windowStart) {
                windowStart = cursor;
            }
            int maxStart = Math.max(0, visible.length() - innerWidth);
            if (windowStart > maxStart) windowStart = maxStart;
        }

        String window = substringSafe(visible, windowStart, windowStart + innerWidth);
        String padded = padRight(window, innerWidth);

        TextColor borderColor = focused ? TextColor.ANSI.RED : TextColor.ANSI.WHITE;
        TextColor valueColor;
        if (showingPlaceholder) {
            valueColor = TextColor.ANSI.BLACK_BRIGHT;
        } else {
            valueColor = focused ? TextColor.ANSI.WHITE_BRIGHT : TextColor.ANSI.WHITE;
        }

        tg.setForegroundColor(borderColor);
        tg.putString(x, y, "[");
        tg.setForegroundColor(valueColor);
        tg.putString(x + 1, y, padded);
        tg.setForegroundColor(borderColor);
        tg.putString(x + 1 + innerWidth, y, "]");

        if (focused) {
            int cursorX = x + 1 + (cursor - windowStart);
            if (cursorX >= x + 1 && cursorX <= x + innerWidth) {
                char c = (cursor >= 0 && cursor < text.length()) ? text.charAt(cursor) : ' ';
                tg.setForegroundColor(TextColor.ANSI.BLACK);
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setCharacter(cursorX, y, c);
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            }
        }
    }

    public TerminalPosition cursorPosition(int x, int y, int fieldWidth) {
        int innerWidth = Math.max(1, fieldWidth - 2);
        int windowStart = 0;
        if (cursor > innerWidth) windowStart = cursor - innerWidth;
        int maxStart = Math.max(0, value.length() - innerWidth);
        if (windowStart > maxStart) windowStart = maxStart;
        int cursorX = x + 1 + (cursor - windowStart);
        return new TerminalPosition(cursorX, y);
    }

    private static String substringSafe(String s, int start, int end) {
        int safeStart = Math.max(0, Math.min(start, s.length()));
        int safeEnd = Math.max(safeStart, Math.min(end, s.length()));
        return s.substring(safeStart, safeEnd);
    }

    private static String padRight(String s, int width) {
        if (s.length() >= width) return s.substring(0, width);
        return s + " ".repeat(width - s.length());
    }

    public void setAllowedCharacters(String allowedCharacters) {
        this.allowedCharacters = allowedCharacters;
    }
}