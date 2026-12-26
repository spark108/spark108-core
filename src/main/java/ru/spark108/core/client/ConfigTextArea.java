package ru.spark108.core.client;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatAllowedCharacters;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Forge 1.7.10's GuiTextField only supports a single line. */
final class ConfigTextArea {
    private static final int LINE = 10;
    private final FontRenderer font;
    private final int x, y, width, height, visibleLines;
    private final Consumer<String> listener;
    private final List<Integer> starts = new ArrayList<>();
    private String text;
    private int cursor, anchor, offset;
    private boolean scrolling;
    boolean visible, focused;

    ConfigTextArea(FontRenderer font, int x, int y, int width, int height, Consumer<String> listener) {
        this.font = font;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.listener = listener;
        visibleLines = Math.max(1, (height - 8) / LINE);
    }

    void setValue(String value) {
        text = value;
        cursor = anchor = offset = 0;
        wrap();
    }

    private void wrap() {
        starts.clear();
        starts.add(0);
        int pixels = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                starts.add(i + 1);
                pixels = 0;
            } else {
                int size = font.getCharWidth(c);
                if (pixels + size > width - 16) {
                    starts.add(i);
                    pixels = 0;
                }
                pixels += size;
            }
        }
    }

    private int end(int row) {
        if (row + 1 == starts.size()) {
            return text.length();
        }
        int next = starts.get(row + 1);
        return text.charAt(next - 1) == '\n' ? next - 1 : next;
    }

    private int currentRow() {
        int row = 0;
        while (row + 1 < starts.size() && starts.get(row + 1) <= cursor) {
            row++;
        }
        return row;
    }

    private int pixel(int row, int index) {
        return font.getStringWidth(text.substring(starts.get(row), index));
    }

    private int indexAt(int row, int px) {
        int line = Math.max(0, Math.min(row, starts.size() - 1));
        int start = starts.get(line);
        return start + font.trimStringToWidth(text.substring(start, end(line)), Math.max(0, px)).length();
    }

    private void move(int index, boolean selecting) {
        cursor = Math.max(0, Math.min(index, text.length()));
        if (!selecting) {
            anchor = cursor;
        }
        int row = currentRow();
        offset = Math.max(row - visibleLines + 1, Math.min(offset, row));
        scroll(0);
    }

    private void replace(String insert) {
        int from = Math.min(cursor, anchor);
        text = text.substring(0, from) + insert + text.substring(Math.max(cursor, anchor));
        wrap();
        move(from + insert.length(), false);
        listener.accept(text);
    }

    void type(char character, int key) {
        boolean ctrl = GuiScreen.isCtrlKeyDown();
        boolean shift = GuiScreen.isShiftKeyDown();
        int row = currentRow();
        if (ctrl && key == Keyboard.KEY_A) {
            anchor = 0;
            move(text.length(), true);
        } else if (ctrl && (key == Keyboard.KEY_C || key == Keyboard.KEY_X)) {
            GuiScreen.setClipboardString(text.substring(Math.min(anchor, cursor), Math.max(anchor, cursor)));
            if (key == Keyboard.KEY_X) {
                replace("");
            }
        } else if (ctrl && key == Keyboard.KEY_V) {
            replace(ConfigBrowser.literal(GuiScreen.getClipboardString()).replace("\r", "").replace("\t", "  "));
        } else if (key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE) {
            if (cursor == anchor) {
                int direction = key == Keyboard.KEY_BACK ? -1 : 1;
                if (cursor + direction < 0 || cursor + direction > text.length()) {
                    return;
                }
                anchor = text.offsetByCodePoints(cursor, direction);
            }
            replace("");
        } else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            int direction = key == Keyboard.KEY_LEFT ? -1 : 1;
            if (cursor + direction >= 0 && cursor + direction <= text.length()) {
                move(text.offsetByCodePoints(cursor, direction), shift);
            }
        } else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
            move(indexAt(row + (key == Keyboard.KEY_UP ? -1 : 1), pixel(row, cursor)), shift);
        } else if (key == Keyboard.KEY_HOME) {
            move(ctrl ? 0 : starts.get(row), shift);
        } else if (key == Keyboard.KEY_END) {
            move(ctrl ? text.length() : end(row), shift);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            replace("\n");
        } else if (key == Keyboard.KEY_TAB) {
            replace("  ");
        } else if (ChatAllowedCharacters.isAllowedCharacter(character)) {
            replace(String.valueOf(character));
        }
    }

    boolean contains(int mx, int my) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    void scroll(int step) {
        offset = Math.max(0, Math.min(starts.size() - visibleLines, offset + step));
    }

    void click(int mx, int my) {
        scrolling = mx >= x + width - 7 && starts.size() > visibleLines;
        if (!scrolling && !GuiScreen.isShiftKeyDown()) {
            anchor = indexAt(offset + (my - y - 4) / LINE, mx - x - 4);
        }
        drag(mx, my);
    }

    void drag(int mx, int my) {
        if (scrolling) {
            int target = (my - y - 1 - thumb() / 2) * (starts.size() - visibleLines) / (height - 2 - thumb());
            scroll(target - offset);
        } else {
            move(indexAt(offset + (my - y - 4) / LINE, mx - x - 4), true);
        }
    }

    private int thumb() {
        return Math.max(12, (height - 2) * visibleLines / starts.size());
    }

    void draw() {
        Gui.drawRect(x, y, x + width, y + height, focused ? 0xffffffff : 0xff808080);
        Gui.drawRect(x + 1, y + 1, x + width - 1, y + height - 1, 0xff000000);
        int row = currentRow();
        for (int i = offset; i < starts.size() && i < offset + visibleLines; i++) {
            int top = y + 4 + (i - offset) * LINE;
            int start = starts.get(i);
            int end = end(i);
            int first = Math.max(start, Math.min(anchor, cursor));
            int last = Math.min(end, Math.max(anchor, cursor));
            if (first < last) {
                Gui.drawRect(x + 4 + pixel(i, first), top, x + 4 + pixel(i, last), top + LINE, 0xff284f99);
            }
            font.drawStringWithShadow(text.substring(start, end), x + 4, top, 0xe0e0e0);
            if (focused && i == row && System.currentTimeMillis() / 400 % 2 == 0) {
                int left = x + 4 + pixel(i, cursor);
                Gui.drawRect(left, top - 1, left + 1, top + 9, 0xffffffff);
            }
        }
        if (starts.size() > visibleLines) {
            int top = y + 1 + offset * (height - 2 - thumb()) / (starts.size() - visibleLines);
            Gui.drawRect(x + width - 7, top, x + width - 1, top + thumb(), 0xffc0c0c0);
        }
    }
}
