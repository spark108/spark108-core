package ru.spark108.core.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.spark108.core.ConfigEditor;
import ru.spark108.core.ConfigPacket;

import java.util.List;

public final class ConfigScreen extends Screen {
    private static final int WHITE = 0xffffff;
    private static final int GRAY = 0xbfbfbf;
    private static final int ROW_HEIGHT = 26;
    private final ConfigBrowser browser;
    private final Rows files;
    private final Rows fields;
    private Rows dragging;
    private String tooltip;
    private int right;
    private int leftWidth;
    private EditBox search;
    private MultiLineEditBox editor;
    private Button settings, document, choice, save, cancel, done;

    private ConfigScreen(ConfigEditor.Response catalog) {
        super(Component.literal("Настройки сервера"));
        browser = new ConfigBrowser(catalog.files);
        files = new Rows(browser.files);
        fields = new Rows(browser.fields);
    }

    public static void receive(ConfigEditor.Response response) {
        Minecraft client = Minecraft.getInstance();
        if (response.files != null) {
            client.setScreen(new ConfigScreen(response));
        } else if (client.screen instanceof ConfigScreen screen) {
            if (screen.browser.pending && (response.error != null || response.address.equals(screen.browser.address))) {
                screen.browser.receive(response);
                if (response.error == null) {
                    screen.refresh();
                } else {
                    screen.updateButtons();
                }
            }
        } else if (response.error != null && client.player != null) {
            client.player.displayClientMessage(Component.literal(response.error), false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int sidebar = Math.min(192, Math.max(108, width / 3));
        right = width - sidebar - 6;
        leftWidth = right - 12;
        files.place(right, 26, sidebar, height - 90);
        fields.place(6, 51, leftWidth, height - 95);
        int half = (leftWidth - 4) / 2;
        settings = button(6, 26, half, "Настройки", this::cancel);
        document = button(10 + half, 26, half, "Файл JSON", () -> edit(null));
        choice = button(6, 56, leftWidth, "", () -> {
            browser.cycle();
            updateButtons();
        });
        cancel = button(6, height - 26, half, "Отмена", this::cancel);
        save = button(10 + half, height - 26, half, "Сохранить", this::save);
        done = button(right, height - 26, sidebar, "Готово", () -> super.onClose());
        search = addRenderableWidget(new EditBox(font, right, height - 50, sidebar, 14, search, Component.literal("Поиск")));
        search.setResponder(this::filter);
        editor = addRenderableWidget(new MultiLineEditBox(font, 6, 51, leftWidth - 8, height - 95,
                Component.empty(), Component.literal("Значение")) {
            @Override
            public void setValue(String text) {
                super.setValue(text);
                // Start document navigation at its first line, including for keyboard input.
                super.keyPressed(GLFW.GLFW_KEY_PAGE_UP, 0, 0);
                setScrollAmount(0);
            }
        });
        editor.setValueListener(browser::setDraft);
        if (browser.address == null && !browser.files.isEmpty()) {
            select(browser.files.get(0));
        } else {
            refresh();
        }
    }

    private Button button(int x, int y, int w, String title, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(title), button -> action.run())
                .bounds(x, y, w, 20).build());
    }

    private void filter(String query) {
        browser.filter(query);
        files.offset = 0;
    }

    private void select(ConfigBrowser.Row row) {
        if (browser.pending || browser.dirty()) {
            return;
        }
        fields.offset = 0;
        ConfigPacket.send(browser.open(row.id));
        refresh();
    }

    private void edit(String key) {
        browser.edit(key);
        refresh();
    }

    private void cancel() {
        if (!browser.pending) {
            browser.cancel();
            refresh();
        }
    }

    private void save() {
        if (!browser.pending && browser.dirty()) {
            try {
                ConfigPacket.send(browser.save());
            } catch (IllegalArgumentException invalid) {
                browser.fail(invalid.getMessage());
            }
            updateButtons();
        }
    }

    private void refresh() {
        editor.setValue(browser.draft);
        updateButtons();
        setFocused(editor.visible ? editor : null);
    }

    private void updateButtons() {
        boolean ready = !browser.pending;
        boolean editing = browser.editing();
        boolean dirty = browser.dirty();
        settings.visible = document.visible = browser.key == null;
        settings.active = ready && browser.raw && !dirty;
        document.active = ready && browser.loaded() && !browser.raw;
        editor.visible = editing && browser.choices.isEmpty();
        choice.visible = !browser.choices.isEmpty();
        if (choice.visible) {
            choice.setMessage(Component.literal(fit(browser.draft, leftWidth - 8)));
        }
        choice.active = ready;
        cancel.visible = save.visible = editing;
        cancel.active = ready;
        save.active = ready && dirty;
        done.active = !dirty && ready;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        updateButtons();
        super.render(g, mouseX, mouseY, delta);
        tooltip = null;
        String path = browser.address == null ? "Настройки сервера" : path(browser.address);
        center(g, path, 6, 10, leftWidth, WHITE);
        center(g, "Моды и файлы", right, 10, files.w, WHITE);
        center(g, "Поиск", right, height - 61, files.w, WHITE);
        files.draw(g, mouseX, mouseY, browser.address, "Нет файлов");
        if (!browser.editing()) {
            fields.draw(g, mouseX, mouseY, null, browser.pending ? "" : "Нет настроек");
        } else if (browser.key != null) {
            center(g, browser.key, 6, 32, leftWidth, WHITE);
        }
        if (mouseX <= leftWidth + 6) {
            if (mouseY >= 8 && mouseY < 21 && !path.equals(fit(path, leftWidth))) {
                tooltip = path;
            } else if (browser.key != null && mouseY >= 30 && mouseY < 43 && !browser.key.equals(fit(browser.key, leftWidth))) {
                tooltip = browser.key;
            }
        }
        String status = browser.status;
        if (status.isEmpty()) {
            if (browser.dirty()) {
                status = "Сохраните или отмените изменения";
            } else if (choice.visible) {
                status = "Нажмите на значение, чтобы сменить его";
            } else if (browser.loaded() && !browser.editing() && !browser.fields.isEmpty()) {
                status = "Выберите параметр для изменения";
            }
        }
        center(g, status, 6, height - 38, leftWidth, browser.error ? 0xff7777 : GRAY);
        if (mouseX <= leftWidth + 6 && mouseY >= height - 40 && mouseY < height - 27
                && !status.equals(fit(status, leftWidth))) {
            tooltip = status;
        }
        if (tooltip != null) {
            String text = ConfigBrowser.literal(tooltip);
            if (text.length() > 320) {
                text = text.substring(0, 317) + "...";
            }
            setTooltipForNextRenderPass(Component.literal(text));
        }
    }

    private static String path(String address) {
        return "config/" + address.replace('.', '/') + ".json";
    }

    private String fit(String text, int limit) {
        String line = ConfigBrowser.literal(text).replace("\n", "\\n").replace("\r", "\\r");
        return font.width(line) <= limit ? line : font.plainSubstrByWidth(line, limit - font.width("...")) + "...";
    }

    private void center(GuiGraphics g, String text, int x, int y, int w, int color) {
        g.drawCenteredString(font, fit(text, w), x + w / 2, y, color);
    }

    private boolean clickRow(int x, int y) {
        Rows list = files.contains(x, y) ? files : !browser.editing() && fields.contains(x, y) ? fields : null;
        if (list == null) {
            return false;
        }
        if (x >= list.x + list.w - 6 && list.maxOffset() > 0) {
            dragging = list;
            list.drag(y);
        } else if (!browser.pending && !browser.dirty()) {
            int index = list.offset + (y - list.y) / ROW_HEIGHT;
            if (index < list.rows.size() && index < list.offset + list.visible()) {
                ConfigBrowser.Row row = list.rows.get(index);
                if (list == files) {
                    select(row);
                } else {
                    edit(row.id);
                }
            }
        }
        return true;
    }

    @Override
    public void onClose() {
        if (browser.editing()) {
            cancel();
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_S && hasControlDown() && browser.editing()) {
            save();
            return true;
        }
        if (browser.pending && key != GLFW.GLFW_KEY_ESCAPE) {
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return !browser.pending && super.charTyped(character, modifiers);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && clickRow((int) x, (int) y)) {
            return true;
        }
        boolean wasEditing = editor.visible;
        boolean handled = super.mouseClicked(x, y, button);
        if (!wasEditing && editor.visible) {
            setFocused(editor);
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        int step = -(int) Math.signum(vertical);
        if (files.contains((int) x, (int) y)) {
            files.scroll(step);
        } else if (!browser.editing() && fields.contains((int) x, (int) y)) {
            fields.scroll(step);
        } else {
            return super.mouseScrolled(x, y, horizontal, vertical);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragging != null) {
            dragging.drag((int) y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        dragging = null;
        return super.mouseReleased(x, y, button);
    }

    private final class Rows {
        final List<ConfigBrowser.Row> rows;
        int x, y, w, h, offset;

        Rows(List<ConfigBrowser.Row> rows) {
            this.rows = rows;
        }

        void place(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            scroll(0);
        }

        int visible() {
            return Math.max(1, h / ROW_HEIGHT);
        }

        int maxOffset() {
            return Math.max(0, rows.size() - visible());
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        void scroll(int step) {
            offset = Math.max(0, Math.min(maxOffset(), offset + step));
        }

        int thumbHeight() {
            return Math.max(12, h * visible() / rows.size());
        }

        void drag(int my) {
            int thumb = thumbHeight();
            int target = Math.round((my - y - thumb / 2f) * maxOffset() / (h - thumb));
            scroll(target - offset);
        }

        void draw(GuiGraphics g, int mx, int my, String selected, String empty) {
            scroll(0);
            g.fill(x, y, x + w, y + h, 0x90000000);
            g.fill(x, y, x + w, y + 1, 0x80555555);
            g.fill(x, y + h - 1, x + w, y + h, 0x80555555);
            if (rows.isEmpty()) {
                center(g, empty, x, y + 10, w, GRAY);
                return;
            }
            int end = x + w - (maxOffset() > 0 ? 6 : 0);
            int limit = end - x - 10;
            for (int i = 0; i < visible() && i + offset < rows.size(); i++) {
                ConfigBrowser.Row row = rows.get(i + offset);
                int top = y + i * ROW_HEIGHT;
                boolean hovered = mx >= x && mx < end && my >= top && my < top + ROW_HEIGHT;
                if (hovered && (!fit(row.title, limit).equals(row.title) || !fit(row.detail, limit).equals(row.detail))) {
                    tooltip = this == files ? row.title + "\n" + path(row.id) : row.title + "\n" + row.detail;
                }
                if (row.id.equals(selected)) {
                    g.fill(x, top, end, top + ROW_HEIGHT, 0xff808080);
                    g.fill(x + 1, top + 1, end - 1, top + ROW_HEIGHT - 1, 0xff000000);
                } else if (hovered) {
                    g.fill(x, top, end, top + ROW_HEIGHT, 0x35ffffff);
                }
                g.drawString(font, fit(row.title, limit), x + 5, top + 4, WHITE);
                g.drawString(font, fit(row.detail, limit), x + 5, top + 14, GRAY);
            }
            if (maxOffset() > 0) {
                int thumb = thumbHeight();
                int top = y + offset * (h - thumb) / maxOffset();
                g.fill(end, y, end + 6, y + h, 0xff000000);
                g.fill(end, top, end + 6, top + thumb, 0xff808080);
                g.fill(end, top, end + 5, top + thumb - 1, 0xffc0c0c0);
            }
        }
    }
}
