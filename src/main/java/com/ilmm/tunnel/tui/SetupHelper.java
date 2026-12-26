package com.ilmm.tunnel.tui;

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

public class SetupHelper {
    private static boolean toggle;
    private static TextInput input;

    public static void init() throws IOException, InterruptedException {
        Screen screen = new DefaultTerminalFactory().setMouseCaptureMode(MouseCaptureMode.CLICK_RELEASE_DRAG_MOVE).createScreen();
        screen.startScreen();
        screen.setCursorPosition(null);

        boolean toggle = false;

        TerminalSize size = screen.getTerminalSize();
        TextGraphics tg = screen.newTextGraphics();

        renderBorder(size, tg);

        input = new TextInput("Local service", "127.0.0.1:8080");

        renderInputs(size, tg);

        screen.refresh();

        while (true) {
            boolean changed = false;
            KeyStroke key = screen.pollInput();
            if (key != null) {
                toggle = !toggle;

                changed = true;

                if (key.getKeyType() == KeyType.Character && key.getCharacter() == 'q') {
                    screen.clear();
                    screen.close();
                    System.out.println("Setup Aborted");
                    System.exit(0);
                    return;
                }

                input.handle(key);
            }

            input.draw(tg, 5, 5, 16, true);

            TerminalSize newSize = screen.doResizeIfNecessary();
            if (newSize != null) {
                screen.clear();
                renderBorder(newSize, tg);
                renderInputs(newSize, tg);
                changed = true;
            }

            if (changed) screen.refresh();

            Thread.sleep(20);
        }
    }

    private static void renderBorder(TerminalSize size, TextGraphics tg) {
        String title = " NTunnel Setup ";

        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        DrawingUtil.drawRect(tg, 0, 0, size.getColumns(), size.getRows());
        tg.putString(2, 0, title);
    }

    private static void renderInputs(TerminalSize size, TextGraphics tg) {
        RockerButton.drawRocker(tg, new TerminalPosition(3, 3), 16, "OFF", "ON",
                toggle, TextColor.ANSI.DEFAULT, new TextColor.RGB(40, 40, 40), TextColor.ANSI.RED, TextColor.ANSI.BLACK, TextColor.ANSI.DEFAULT);

        input.setAllowedCharacters("[a-zA-Z0-9.:-]");
        input.draw(tg, 5, 5, 16, true);
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        init();
    }
}