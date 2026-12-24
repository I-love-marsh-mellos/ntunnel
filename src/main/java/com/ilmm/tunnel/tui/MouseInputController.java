package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TerminalPosition;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.MouseAction;
import com.googlecode.lanterna.input.MouseActionType;

public class MouseInputController {
    private TerminalPosition currentPosition = new TerminalPosition(-1, -1);
    private TerminalPosition pressOrigin = null;
    private TerminalPosition releasePosition = null;
    private TerminalPosition lastScrollPosition = null;

    private boolean isDown = false;
    private boolean justReleased = false;
    private int scrollDelta = 0;

    public void beginFrame() {
        justReleased = false;
        releasePosition = null;
        scrollDelta = 0;
        lastScrollPosition = null;
    }

    public void input(KeyStroke keyStroke) {
        if (keyStroke instanceof MouseAction) {
            update((MouseAction) keyStroke);
        }
    }

    public void update(MouseAction action) {
        if (action == null) return;

        currentPosition = action.getPosition();
        MouseActionType type = action.getActionType();

        if (type == MouseActionType.SCROLL_UP || action.getButton() == 4) {
            scrollDelta -= 1;
            lastScrollPosition = currentPosition;
            return;
        } else if (type == MouseActionType.SCROLL_DOWN || action.getButton() == 5) {
            scrollDelta += 1;
            lastScrollPosition = currentPosition;
            return;
        }

        if (action.getButton() == 1) {
            if (type == MouseActionType.CLICK_DOWN) {
                isDown = true;
                pressOrigin = currentPosition;
            } else if (type == MouseActionType.CLICK_RELEASE) {
                if (isDown) {
                    justReleased = true;
                    releasePosition = currentPosition;
                }
                isDown = false;
            }
        } else if (type == MouseActionType.CLICK_RELEASE && isDown) {
            justReleased = true;
            releasePosition = currentPosition;
            isDown = false;
        }
    }

    public void setMouseState(int col, int row, boolean isDown) {
        this.currentPosition = new TerminalPosition(col, row);
        if (isDown && !this.isDown) {
            this.pressOrigin = this.currentPosition;
        } else if (!isDown && this.isDown) {
            this.justReleased = true;
            this.releasePosition = this.currentPosition;
        }
        this.isDown = isDown;
    }

    public boolean isHover(int col, int row, int w, int h) {
        return !isDown && isInside(currentPosition, col, row, w, h);
    }

    public boolean isPressed(int col, int row, int w, int h) {
        return isDown && isInside(currentPosition, col, row, w, h);
    }

    public boolean wasPressed(int col, int row, int w, int h) {
        if (!justReleased || releasePosition == null || pressOrigin == null) {
            return false;
        }
        return isInside(pressOrigin, col, row, w, h)
            && isInside(releasePosition, col, row, w, h);
    }

    public int getScroll(int col, int row, int w, int h) {
        if (scrollDelta == 0 || lastScrollPosition == null) {
            return 0;
        }
        return isInside(lastScrollPosition, col, row, w, h) ? scrollDelta : 0;
    }

    public TerminalPosition getCurrentPosition() {
        return currentPosition;
    }

    private boolean isInside(TerminalPosition pos, int col, int row, int w, int h) {
        if (pos == null) return false;
        int c = pos.getColumn();
        int r = pos.getRow();
        return c >= col && c < (col + w) && r >= row && r < (row + h);
    }
}
