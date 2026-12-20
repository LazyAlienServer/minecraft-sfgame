package com.sfgame.client;

import com.sfgame.data.MatchRules;
import com.sfgame.game.AdminRuleCatalog;
import com.sfgame.game.MatchPhase;
import com.sfgame.network.AdminActionPacket;
import com.sfgame.network.AdminSnapshot;
import com.sfgame.network.SFGameNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * In-game administrator control panel.  The visual language intentionally
 * mirrors the existing class cards: opaque dark surfaces, strong contrast and
 * immediate hover/press feedback, with square corners throughout.
 */
public final class SFGameAdminScreen extends Screen {
    private static final int BORDER = SFGameUi.BORDER;
    private static final int ACCENT = SFGameUi.ACCENT;
    private static final int HOT = SFGameUi.HOT;
    private static final int COLD = SFGameUi.MUTED;
    private static final int RULE_ROW_HEIGHT = 38;
    private static final int TOP_ACTION_MARGIN = 16;
    private static final int TOP_ACTION_TOP = 6;
    private static final int TOP_ACTION_WIDTH = 72;
    private static final int TOP_ACTION_HEIGHT = 20;

    private enum Page { STATUS, RULES }

    private Page page = Page.STATUS;
    private boolean rebuilding;
    private int panelLeft;
    private int panelRight;
    private int contentTop;
    private int contentBottom;
    private int ruleScroll;
    private int maxRuleScroll;
    private int statusScroll;
    private int maxStatusScroll;
    private int mapScroll;
    private int visibleMapCount;
    private int totalMapCount;
    private int statusPollTicks;
    private final List<RuleControl> ruleControls = new ArrayList<>();

    public SFGameAdminScreen() {
        super(Component.translatable("sfgame.admin.title"));
    }

    @Override
    protected void init() {
        rebuild();
        SFGameNetwork.sendToServer(AdminActionPacket.request(false));
    }

    public void refresh() {
        if (minecraft != null && minecraft.screen == this) rebuild();
    }

    private void rebuild() {
        if (rebuilding) return;
        rebuilding = true;
        clearWidgets();
        ruleControls.clear();
        AdminSnapshot snapshot = ClientAdminState.snapshot();
        calculateLayout();

        addRenderableWidget(new SquareButton(width - TOP_ACTION_MARGIN - TOP_ACTION_WIDTH, TOP_ACTION_TOP,
                TOP_ACTION_WIDTH, TOP_ACTION_HEIGHT,
                Component.translatable("sfgame.admin.back"), false,
                button -> minecraft.setScreen(new SFGameScreen())));

        if (snapshot == null) {
            addRenderableWidget(new SquareButton(width / 2 - 60, height / 2 - 11, 120, 22,
                    Component.translatable("sfgame.admin.refresh"), false,
                    button -> SFGameNetwork.sendToServer(AdminActionPacket.request(false))));
            rebuilding = false;
            return;
        }

        boolean arenaEditable = snapshot.phase() == MatchPhase.LOBBY || snapshot.phase() == MatchPhase.UNCONFIGURED;
        addModeTabs(snapshot, arenaEditable);
        addMapTabs(snapshot, arenaEditable);

        int pageWidth = 98;
        addRenderableWidget(new SquareButton(panelLeft, 77, pageWidth, 22,
                Component.translatable("sfgame.admin.page.status"), page == Page.STATUS,
                button -> changePage(Page.STATUS)));
        addRenderableWidget(new SquareButton(panelLeft + pageWidth + 6, 77, pageWidth, 22,
                Component.translatable("sfgame.admin.page.rules"), page == Page.RULES,
                button -> changePage(Page.RULES)));
        if (page == Page.RULES) {
            addRenderableWidget(new SquareButton(panelRight - 72, 77, 72, 22,
                    Component.translatable("sfgame.admin.refresh"), false,
                    button -> SFGameNetwork.sendToServer(AdminActionPacket.request(false))));
        }

        if (page == Page.RULES) addRuleControls(snapshot);
        rebuilding = false;
    }

    private void calculateLayout() {
        int panelWidth = Math.min(760, Math.max(320, width - 32));
        panelLeft = (width - panelWidth) / 2;
        panelRight = panelLeft + panelWidth;
        contentTop = 106;
        contentBottom = height - 18;
    }

    private void addModeTabs(AdminSnapshot snapshot, boolean editable) {
        int count = Math.max(1, snapshot.modes().size());
        int gap = 5;
        int tabWidth = Math.max(58, (panelRight - panelLeft - gap * (count - 1)) / count);
        for (int i = 0; i < snapshot.modes().size(); i++) {
            AdminSnapshot.ModeView mode = snapshot.modes().get(i);
            boolean selected = mode.id().equals(snapshot.selectedMode());
            SquareButton button = new SquareButton(panelLeft + i * (tabWidth + gap), 30, tabWidth, 20,
                    modeLabel(mode.id()), selected,
                    ignored -> SFGameNetwork.sendToServer(AdminActionPacket.selectMode(mode.id())));
            button.active = editable && !selected;
            addRenderableWidget(button);
        }
    }

    private void addMapTabs(AdminSnapshot snapshot, boolean editable) {
        AdminSnapshot.ModeView selectedMode = snapshot.modes().stream()
                .filter(mode -> mode.id().equals(snapshot.selectedMode())).findFirst().orElse(null);
        if (selectedMode == null) return;
        totalMapCount = selectedMode.maps().size();
        int tabWidth = 92;
        int gap = 5;
        visibleMapCount = Math.max(1, Math.min(totalMapCount,
                (panelRight - panelLeft + gap) / (tabWidth + gap)));
        int maxScroll = Math.max(0, totalMapCount - visibleMapCount);
        mapScroll = Math.max(0, Math.min(mapScroll, maxScroll));
        for (int visible = 0; visible < visibleMapCount; visible++) {
            int index = mapScroll + visible;
            if (index >= selectedMode.maps().size()) break;
            AdminSnapshot.MapView map = selectedMode.maps().get(index);
            boolean selected = map.id().equals(snapshot.selectedMap());
            SquareButton button = new SquareButton(panelLeft + visible * (tabWidth + gap), 55, tabWidth, 18,
                    Component.literal(map.name()), selected,
                    ignored -> SFGameNetwork.sendToServer(AdminActionPacket.selectMap(
                            snapshot.selectedMode(), map.id())));
            button.active = editable && !selected;
            addRenderableWidget(button);
        }
    }

    private void changePage(Page target) {
        if (page == target) return;
        page = target;
        rebuild();
    }

    @Override
    public void tick() {
        super.tick();
        if (page != Page.STATUS) {
            statusPollTicks = 0;
            return;
        }
        if (++statusPollTicks >= 20) {
            statusPollTicks = 0;
            SFGameNetwork.sendToServer(AdminActionPacket.request(false));
        }
    }

    private void addRuleControls(AdminSnapshot snapshot) {
        List<AdminSnapshot.RuleView> hot = snapshot.rules().stream().filter(AdminSnapshot.RuleView::hotReload).toList();
        List<AdminSnapshot.RuleView> cold = snapshot.rules().stream().filter(rule -> !rule.hotReload()).toList();
        int totalHeight = 24 + hot.size() * RULE_ROW_HEIGHT + 26 + cold.size() * RULE_ROW_HEIGHT;
        maxRuleScroll = Math.max(0, totalHeight - Math.max(1, contentBottom - contentTop));
        ruleScroll = Math.max(0, Math.min(ruleScroll, maxRuleScroll));
        boolean activeMatch = isActiveMatch(snapshot.phase());
        int y = contentTop + 24 - ruleScroll;
        y = addRuleSection(snapshot, hot, y, activeMatch);
        y += 26;
        addRuleSection(snapshot, cold, y, activeMatch);
    }

    private int addRuleSection(AdminSnapshot snapshot, List<AdminSnapshot.RuleView> rules, int y,
                               boolean activeMatch) {
        for (AdminSnapshot.RuleView rule : rules) {
            int rowY = y;
            y += RULE_ROW_HEIGHT;
            // Keep partially visible rows and clip them during rendering. The
            // previous full-row check discarded them, producing a changing
            // blank band because the 30 px wheel step is not divisible by the
            // 38 px row height.
            if (rowY + RULE_ROW_HEIGHT <= contentTop || rowY >= contentBottom) continue;
            boolean enabled = rule.hotReload() || !activeMatch;
            int controlX = panelRight - 202;
            if (rule.type() == AdminRuleCatalog.ValueType.BOOLEAN) {
                boolean current = Boolean.parseBoolean(rule.value());
                SquareButton toggle = new SquareButton(controlX, rowY + 8, 122, 22,
                        Component.translatable(current ? "sfgame.admin.enabled" : "sfgame.admin.disabled"),
                        current, button -> setRule(snapshot, rule, Boolean.toString(!current)));
                toggle.clipTo(panelLeft, contentTop, panelRight, contentBottom);
                toggle.active = enabled;
                addRenderableWidget(toggle);
                ruleControls.add(new RuleControl(rule, rowY, null, toggle, null));
            } else if (rule.type() == AdminRuleCatalog.ValueType.ENUM) {
                String current = rule.value();
                List<String> values = AdminRuleCatalog.enumValues(rule.key());
                int currentIndex = Math.max(0, values.indexOf(current));
                String next = values.isEmpty() ? current : values.get((currentIndex + 1) % values.size());
                SquareButton selector = new SquareButton(controlX, rowY + 8, 192, 22,
                        enumLabel(rule.key(), current), false,
                        button -> setRule(snapshot, rule, next));
                selector.clipTo(panelLeft, contentTop, panelRight, contentBottom);
                selector.active = enabled;
                addRenderableWidget(selector);
                ruleControls.add(new RuleControl(rule, rowY, null, selector, null));
            } else {
                RuleValueBox editor = new RuleValueBox(font, controlX, rowY + 8, 122, 22, rule);
                editor.clipTo(panelLeft, contentTop, panelRight, contentBottom);
                editor.setValue(rule.value());
                editor.active = enabled;
                addRenderableWidget(editor);
                SquareButton apply = new SquareButton(panelRight - 72, rowY + 8, 62, 22,
                        Component.translatable("sfgame.admin.apply"), false,
                        button -> setRule(snapshot, rule, editor.getValue()));
                apply.clipTo(panelLeft, contentTop, panelRight, contentBottom);
                apply.active = enabled;
                addRenderableWidget(apply);
                ruleControls.add(new RuleControl(rule, rowY, editor, apply, snapshot));
            }
        }
        return y;
    }

    private void setRule(AdminSnapshot snapshot, AdminSnapshot.RuleView rule, String value) {
        SFGameNetwork.sendToServer(AdminActionPacket.setRule(
                snapshot.selectedMode(), snapshot.selectedMap(), rule.key(), value));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseY >= 52 && mouseY <= 75 && totalMapCount > visibleMapCount) {
            int next = Math.max(0, Math.min(totalMapCount - visibleMapCount,
                    mapScroll + (delta < 0 ? 1 : -1)));
            if (next != mapScroll) {
                mapScroll = next;
                rebuild();
            }
            return true;
        }
        if (page == Page.RULES && mouseX >= panelLeft && mouseX <= panelRight
                && mouseY >= contentTop && mouseY <= contentBottom && maxRuleScroll > 0) {
            int next = Math.max(0, Math.min(maxRuleScroll, ruleScroll + (delta < 0 ? 30 : -30)));
            if (next != ruleScroll) {
                ruleScroll = next;
                rebuild();
            }
            return true;
        }
        if (page == Page.STATUS && mouseX >= panelLeft && mouseX <= panelRight
                && mouseY >= contentTop && mouseY <= contentBottom && maxStatusScroll > 0) {
            int next = Math.max(0, Math.min(maxStatusScroll, statusScroll + (delta < 0 ? 30 : -30)));
            if (next != statusScroll) statusScroll = next;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            for (RuleControl control : ruleControls) {
                if (control.editor != null && control.editor.isFocused() && control.editor.active
                        && control.snapshot != null) {
                    setRule(control.snapshot, control.rule, control.editor.getValue());
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(panelLeft, 8, panelLeft + 3, 20, ACCENT);
        graphics.drawString(font, SFGameUi.plain(title), panelLeft + 9, 10, SFGameUi.TEXT, true);
        String subtitle = Component.translatable("sfgame.admin.subtitle").getString();
        graphics.drawString(font, subtitle, panelLeft + 9 + font.width(SFGameUi.plain(title)) + 8, 11,
                0xFFB6C3D4, true);
        AdminSnapshot snapshot = ClientAdminState.snapshot();
        if (snapshot != null) {
            if (page == Page.STATUS) renderStatus(graphics, snapshot);
            else renderRules(graphics, snapshot);
            renderMapScrollHints(graphics);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderStatus(GuiGraphics graphics, AdminSnapshot snapshot) {
        int gap = 10;
        int availableWidth = panelRight - panelLeft - 28;
        int columns = availableWidth >= 600 ? 3 : availableWidth >= 330 ? 2 : 1;
        int cardWidth = (availableWidth - gap * (columns - 1)) / columns;
        int x0 = panelLeft + 14;
        List<StatusCard> cards = List.of(
                new StatusCard("sfgame.admin.status.phase", phaseLabel(snapshot.phase()), "sfgame.ui.accent"),
                new StatusCard("sfgame.admin.status.selection",
                        modeLabel(snapshot.selectedMode()).getString() + " / " + selectedMapName(snapshot), "sfgame.ui.text"),
                new StatusCard("sfgame.admin.status.players", snapshot.onlinePlayers() + " / "
                        + snapshot.participatingPlayers() + " / " + snapshot.queuedPlayers(), "sfgame.ui.text"),
                new StatusCard("sfgame.admin.status.time", formatSeconds(snapshot.remainingSeconds()), "sfgame.ui.text"),
                new StatusCard("sfgame.admin.status.map", Component.translatable(snapshot.mapConfigured()
                        ? "sfgame.admin.configured" : "sfgame.admin.incomplete").getString(),
                        snapshot.mapConfigured() ? "sfgame.ui.hot" : "sfgame.ui.danger"),
                new StatusCard("sfgame.admin.status.inheritance", snapshot.ruleParent(), "sfgame.ui.text"),
                new StatusCard("sfgame.admin.status.dev", Component.translatable(snapshot.devMode()
                        ? "sfgame.admin.enabled" : "sfgame.admin.disabled").getString(),
                        snapshot.devMode() ? "sfgame.ui.hot" : "sfgame.ui.muted"),
                new StatusCard("sfgame.admin.status.scores", "R " + snapshot.redScore() + "  B " + snapshot.blueScore()
                        + "  Y " + snapshot.yellowScore() + "  G " + snapshot.greenScore(), "sfgame.ui.text")
        );
        int cardHeight = 58;
        int rows = (cards.size() + columns - 1) / columns;
        int naturalHeight = 14 + rows * (cardHeight + gap) + 6 + 66 + 14;
        maxStatusScroll = Math.max(0, naturalHeight - Math.max(1, contentBottom - contentTop));
        statusScroll = Math.max(0, Math.min(statusScroll, maxStatusScroll));
        int y0 = contentTop + 14 - statusScroll;

        graphics.enableScissor(panelLeft, contentTop, panelRight, contentBottom);
        for (int i = 0; i < cards.size(); i++) {
            int column = i % columns;
            int row = i / columns;
            drawCard(graphics, x0 + column * (cardWidth + gap), y0 + row * (cardHeight + gap),
                    cardWidth, cardHeight, cards.get(i));
        }
        int restoreY = y0 + rows * (cardHeight + gap) + 6;
        renderRestoreStatus(graphics, snapshot, x0, restoreY, panelRight - panelLeft - 28, 66);
        graphics.disableScissor();

        if (maxStatusScroll > 0) renderScrollBar(graphics, statusScroll, maxStatusScroll);
    }

    private void renderRestoreStatus(GuiGraphics graphics, AdminSnapshot snapshot, int x, int y, int width, int height) {
        int accent = snapshot.restoringMap() ? ACCENT : COLD;
        SFGameUi.card(graphics, x, y, x + width, y + height, accent);
        String restoreLabel = Component.translatable("sfgame.admin.status.restore").getString();
        graphics.drawString(font, restoreLabel, x + 12, y + 9, SFGameUi.MUTED, false);
        String state = snapshot.restoringMap()
                ? Component.translatable("sfgame.admin.restore.running").getString()
                : Component.translatable("sfgame.admin.restore.idle").getString();
        String partitions = snapshot.totalPartitions() > 0
                ? "  ·  " + snapshot.restoredPartitions() + "/" + snapshot.totalPartitions() : "";
        String restoreValue = state + partitions + "  ·  " + snapshot.restoreElapsedMillis() + " ms";
        graphics.drawString(font, restoreValue, x + 12, y + 23, SFGameUi.TEXT, false);
        int percent = (int) Math.round(snapshot.restoreProgress() * 100.0);
        String percentText = percent + "%";
        graphics.drawString(font, percentText, x + width - 12 - font.width(percentText), y + 9,
                accent, false);
        int barX = x + 12;
        int barY = y + 45;
        int barWidth = width - 24;
        graphics.fill(barX, barY, barX + barWidth, barY + 8, 0xFF080B11);
        SFGameUi.outline(graphics, barX, barY, barX + barWidth, barY + 8, 0xFF273447);
        int fill = (int) Math.round((barWidth - 2) * snapshot.restoreProgress());
        if (fill > 0) {
            graphics.fill(barX + 1, barY + 1, barX + 1 + fill, barY + 7, accent);
            graphics.fill(barX + 1, barY + 1, barX + 1 + fill, barY + 2, 0x66FFFFFF);
        }
    }

    private void renderRules(GuiGraphics graphics, AdminSnapshot snapshot) {
        int hotY = contentTop + 6 - ruleScroll;
        graphics.enableScissor(panelLeft, contentTop, panelRight, contentBottom);
        SFGameUi.sectionHeading(graphics, font, Component.translatable("sfgame.admin.rules.hot"),
                panelLeft + 10, hotY, HOT, true);
        int hotCount = (int) snapshot.rules().stream().filter(AdminSnapshot.RuleView::hotReload).count();
        int coldY = hotY + 24 + hotCount * RULE_ROW_HEIGHT;
        SFGameUi.sectionHeading(graphics, font, Component.translatable("sfgame.admin.rules.cold"),
                panelLeft + 10, coldY, COLD, true);
        for (RuleControl control : ruleControls) renderRuleLabel(graphics, control);
        graphics.disableScissor();
        if (maxRuleScroll > 0) {
            renderScrollBar(graphics, ruleScroll, maxRuleScroll);
        }
    }

    private void renderScrollBar(GuiGraphics graphics, int scroll, int maximum) {
        int trackTop = contentTop + 8;
        int trackBottom = contentBottom - 8;
        int trackHeight = Math.max(1, trackBottom - trackTop);
        int thumbHeight = Math.max(18, trackHeight * trackHeight / (trackHeight + maximum));
        thumbHeight = Math.min(trackHeight, thumbHeight);
        int thumbY = trackTop + (trackHeight - thumbHeight) * scroll / Math.max(1, maximum);
        graphics.fill(panelRight - 3, trackTop, panelRight - 1, trackBottom, 0x661A2433);
        graphics.fill(panelRight - 4, thumbY, panelRight, thumbY + thumbHeight, ACCENT);
        graphics.fill(panelRight - 4, thumbY, panelRight - 3, thumbY + thumbHeight, 0x88FFFFFF);
    }

    private void renderRuleLabel(GuiGraphics graphics, RuleControl control) {
        int y = control.y;
        int rowAccent = control.rule.hotReload() ? HOT : COLD;
        graphics.fill(panelLeft + 8, y + 3, panelRight - 8, y + RULE_ROW_HEIGHT - 3, 0xB0161F2C);
        graphics.fill(panelLeft + 8, y + 3, panelLeft + 11, y + RULE_ROW_HEIGHT - 3, rowAccent);
        graphics.fill(panelLeft + 11, y + 3, panelRight - 8, y + 4, 0x22FFFFFF);
        SFGameUi.outline(graphics, panelLeft + 8, y + 3, panelRight - 8, y + RULE_ROW_HEIGHT - 3, 0x802C394C);
        String translationKey = "sfgame.admin.rule." + control.rule.key();
        Component translated = Component.translatable(translationKey);
        String label = translated.getString().equals(translationKey) ? control.rule.key() : translated.getString();
        graphics.drawString(font, label, panelLeft + 18, y + 8, SFGameUi.TEXT, false);
        String range = switch (control.rule.type()) {
            case BOOLEAN -> control.rule.key();
            case ENUM -> control.rule.key() + "  ["
                    + String.join("|", AdminRuleCatalog.enumValues(control.rule.key())) + "]";
            case INTEGER, DECIMAL -> control.rule.key() + "  ["
                    + numericRangeText(control.rule.key(), control.rule.minimum(), control.rule.maximum()) + "]";
        };
        graphics.drawString(font, range, panelLeft + 18, y + 21, SFGameUi.MUTED, false);
        String badgeLabel = Component.translatable(control.rule.hotReload()
                ? "sfgame.admin.badge.hot" : "sfgame.admin.badge.cold").getString();
        int badgeColor = control.rule.hotReload() ? HOT : COLD;
        int badgeX = panelRight - 270;
        int badgeWidth = font.width(badgeLabel) + 8;
        graphics.fill(badgeX, y + 10, badgeX + badgeWidth, y + 22,
                control.rule.hotReload() ? 0x332F7F60 : 0x22506078);
        SFGameUi.outline(graphics, badgeX, y + 10, badgeX + badgeWidth, y + 22,
                control.rule.hotReload() ? 0x995CE0A0 : 0x66506078);
        graphics.drawString(font, badgeLabel, badgeX + 4, y + 12, badgeColor, false);
    }

    private static Component enumLabel(String key, String value) {
        String translationKey = "mapSnapshotMode".equals(key)
                ? "sfgame.admin.snapshot_mode." + value
                : "sfgame.admin.enum." + key + "." + value;
        Component translated = Component.translatable(translationKey);
        return translated.getString().equals(translationKey) ? Component.literal(value) : translated;
    }

    private void renderMapScrollHints(GuiGraphics graphics) {
        if (totalMapCount <= visibleMapCount) return;
        if (mapScroll > 0) {
            Component arrow = SFGameText.colored("sfgame.ui.text", "‹");
            graphics.drawString(font, arrow, panelLeft - 10, 58, SFGameText.colorOf(arrow), false);
        }
        if (mapScroll + visibleMapCount < totalMapCount) {
            Component arrow = SFGameText.colored("sfgame.ui.text", "›");
            graphics.drawString(font, arrow, panelRight + 4, 58, SFGameText.colorOf(arrow), false);
        }
    }

    private void drawCard(GuiGraphics graphics, int x, int y, int width, int height, StatusCard card) {
        int accent = SFGameUi.colorFor(card.colorKey);
        SFGameUi.card(graphics, x, y, x + width, y + height, accent);
        String title = Component.translatable(card.titleKey).getString();
        graphics.drawString(font, title, x + 12, y + 9, SFGameUi.MUTED, false);
        graphics.fill(x + width - 12, y + 11, x + width - 7, y + 16, accent);
        String value = font.plainSubstrByWidth(card.value, width - 26);
        graphics.drawString(font, value, x + 12, y + 28, accent, true);
    }

    private static void outline(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        SFGameUi.outline(graphics, left, top, right, bottom, color);
    }

    private static boolean isActiveMatch(MatchPhase phase) {
        return phase == MatchPhase.PREPARING || phase == MatchPhase.COUNTDOWN
                || phase == MatchPhase.RUNNING || phase == MatchPhase.RESULT;
    }

    private static String phaseLabel(MatchPhase phase) {
        return Component.translatable("sfgame.phase." + phase.name().toLowerCase(Locale.ROOT)).getString();
    }

    private static Component modeLabel(String id) {
        String key = "sfgame.mode." + id;
        Component translated = Component.translatable(key);
        return translated.getString().equals(key) ? Component.literal(id) : translated;
    }
    private static String selectedMapName(AdminSnapshot snapshot) {
        return snapshot.modes().stream()
                .filter(mode -> mode.id().equals(snapshot.selectedMode()))
                .flatMap(mode -> mode.maps().stream())
                .filter(map -> map.id().equals(snapshot.selectedMap()))
                .map(AdminSnapshot.MapView::name)
                .findFirst()
                .orElse(snapshot.selectedMap());
    }

    private static String formatSeconds(int seconds) {
        int safe = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", safe / 60, safe % 60);
    }

    private static String compact(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    static String numericRangeText(String key, double minimum, double maximum) {
        if ("maxPlayers".equals(key)) {
            return MatchRules.UNLIMITED_PLAYERS + " | " + MatchRules.MIN_PLAYER_LIMIT
                    + ".." + MatchRules.MAX_PLAYER_LIMIT;
        }
        return compact(minimum) + ".." + compact(maximum);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record StatusCard(String titleKey, String value, String colorKey) { }

    private record RuleControl(AdminSnapshot.RuleView rule, int y, RuleValueBox editor,
                               Button action, AdminSnapshot snapshot) { }

    private static class SquareButton extends Button {
        private final boolean selected;
        private boolean clipped;
        private int clipLeft;
        private int clipTop;
        private int clipRight;
        private int clipBottom;

        SquareButton(int x, int y, int width, int height, Component message, boolean selected, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.selected = selected;
        }

        SquareButton clipTo(int left, int top, int right, int bottom) {
            clipped = true;
            clipLeft = left;
            clipTop = top;
            clipRight = right;
            clipBottom = bottom;
            return this;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (clipped) graphics.enableScissor(clipLeft, clipTop, clipRight, clipBottom);
            boolean hovered = isHoveredOrFocused();
            boolean enabled = active || selected;
            int background = !enabled ? 0xC8141A24
                    : hovered && active ? SFGameUi.HOVER
                    : selected ? SFGameUi.SELECTED : 0xD8161F2D;
            int border = selected ? ACCENT : hovered && active ? SFGameUi.BORDER_BRIGHT : BORDER;
            graphics.fill(getX(), getY(), getX() + width, getY() + height, background);
            graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + 2, 0x22FFFFFF);
            outline(graphics, getX(), getY(), getX() + width, getY() + height, border);
            if (selected) graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, ACCENT);
            if (hovered && active && !selected) {
                graphics.fill(getX(), getY() + height - 1, getX() + width, getY() + height, 0x88F4C453);
            }
            int textColor = selected ? 0xFFFFF2C8 : !active ? SFGameUi.MUTED : SFGameUi.TEXT;
            Font font = Minecraft.getInstance().font;
            String text = font.plainSubstrByWidth(SFGameUi.plain(getMessage()), width - 8);
            int textX = getX() + (width - font.width(text)) / 2;
            graphics.drawString(font, text, textX, getY() + (height - 8) / 2 + 1, textColor, false);
            if (clipped) graphics.disableScissor();
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return super.isMouseOver(mouseX, mouseY) && (!clipped
                    || mouseX >= clipLeft && mouseX < clipRight
                    && mouseY >= clipTop && mouseY < clipBottom);
        }
    }

    private static final class RuleValueBox extends EditBox {
        private static final int HORIZONTAL_PADDING = 6;
        private static final int HIT_SLOP_HORIZONTAL = 4;
        private static final int HIT_SLOP_VERTICAL = 5;
        private final int frameX;
        private final int frameY;
        private final int frameWidth;
        private final int frameHeight;
        private boolean clipped;
        private int clipLeft;
        private int clipTop;
        private int clipRight;
        private int clipBottom;

        RuleValueBox(Font font, int x, int y, int width, int height, AdminSnapshot.RuleView rule) {
            // An unbordered vanilla EditBox renders text at its widget origin.
            // Keep the editable text widget on the centered baseline and draw
            // the larger SFGame frame around it.
            super(font, x + HORIZONTAL_PADDING, y + (height - 8) / 2,
                    width - HORIZONTAL_PADDING * 2, 8, Component.literal(rule.key()));
            this.frameX = x;
            this.frameY = y;
            this.frameWidth = width;
            this.frameHeight = height;
            setBordered(false);
            setMaxLength(32);
            setTextColor(SFGameText.colorOf("sfgame.ui.text"));
            setTextColorUneditable(SFGameText.colorOf("sfgame.ui.muted"));
            if (rule.type() == AdminRuleCatalog.ValueType.INTEGER) {
                setFilter(value -> value.matches(rule.key().equals("maxPlayers")
                        ? "(?:[0-9]*|-1?)"
                        : "[0-9]*"));
            } else {
                setFilter(value -> value.matches("[0-9]*\\.?[0-9]*"));
            }
        }

        RuleValueBox clipTo(int left, int top, int right, int bottom) {
            clipped = true;
            clipLeft = left;
            clipTop = top;
            clipRight = right;
            clipBottom = bottom;
            return this;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (clipped) graphics.enableScissor(clipLeft, clipTop, clipRight, clipBottom);
            int background = active ? 0xFF0F1621 : 0xFF171C25;
            int border = isFocused() && active ? ACCENT : BORDER;
            graphics.fill(frameX, frameY, frameX + frameWidth, frameY + frameHeight, background);
            if (isHoveredOrFocused() && active) {
                graphics.fill(frameX, frameY, frameX + frameWidth, frameY + 1, 0x66F4C453);
            }
            outline(graphics, frameX, frameY, frameX + frameWidth, frameY + frameHeight, border);
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            if (clipped) graphics.disableScissor();
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            int hitLeft = frameX - HIT_SLOP_HORIZONTAL;
            int hitTop = frameY - HIT_SLOP_VERTICAL;
            int hitRight = frameX + frameWidth + HIT_SLOP_HORIZONTAL;
            int hitBottom = frameY + frameHeight + HIT_SLOP_VERTICAL;
            return visible && mouseX >= hitLeft && mouseX < hitRight
                    && mouseY >= hitTop && mouseY < hitBottom
                    && (!clipped || mouseX >= clipLeft && mouseX < clipRight
                    && mouseY >= clipTop && mouseY < clipBottom);
        }
        @Override
        protected boolean clicked(double mouseX, double mouseY) {
            return isMouseOver(mouseX, mouseY);
        }


        @Override
        public void onClick(double mouseX, double mouseY) {
            // Clicking the visual padding should focus the editor too. Clamp
            // to the inner text area so vanilla cursor placement remains sane.
            super.onClick(Mth.clamp(mouseX, getX(), getX() + width), getY() + 1);
        }
    }
}
