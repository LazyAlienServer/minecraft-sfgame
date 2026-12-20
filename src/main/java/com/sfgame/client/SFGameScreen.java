package com.sfgame.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.NativeImage;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.TimelessAPI;
import com.sfgame.SFGame;
import com.sfgame.data.ItemStrings;
import com.sfgame.game.MatchPhase;
import com.sfgame.game.TeamSide;
import com.sfgame.network.ClientActionPacket;
import com.sfgame.network.MatchSnapshot;
import com.sfgame.network.SFGameNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class SFGameScreen extends Screen {
    static final int CONTENT_TOP = 64;
    static final int CONTENT_BOTTOM_MARGIN = 12;
    private static final int CLASS_CARD_SIZE = 44;
    private static final int CLASS_CARD_GAP = 8;
    private static final int TALL_CARD_WIDTH = 72;
    private static final int TALL_CARD_HEIGHT = 96;
    private static final int TALL_CARD_GAP = 8;
    private static final int VOTE_ROW_HEIGHT = 26;
    private static final int VOTE_ABSTAIN_HEIGHT = 22;
    private static final int VOTE_SECTION_GAP = 6;
    private static final int RESPAWN_CARD_WIDTH = 136;
    private static final int RESPAWN_CARD_HEIGHT = 32;
    private static final int RESPAWN_CARD_GAP = 4;

    private boolean rebuilding;
    private int classScrollOffset;
    private int contentScrollOffset;
    private int contentHeight;
    private boolean draggingContentScrollBar;
    private int contentScrollDragOffset;
    private String lastModeId;
    private int classHeadingX;
    private int classHeadingY = -1;
    private int classStripLeft;
    private int classStripRight;
    private int classStripY = -1;
    private int visibleClassCount;
    private int totalClassCount;
    private final List<ClassCardButton> classCards = new ArrayList<>();
    private int captainVoteHeadingX;
    private int captainVoteHeadingY = -1;
    private int anchorVoteHeadingX;
    private int anchorVoteHeadingY = -1;
    private int respawnHeadingX;
    private int respawnHeadingY = -1;
    private int supplyHeadingX;
    private int supplyHeadingY = -1;
    private int shopHeadingX;
    private int shopHeadingY = -1;
    private int supplyEmptyX;
    private int supplyEmptyY = -1;
    private int cardStripLeft;
    private int cardStripRight;
    private final List<TallCardButton> tallCards = new ArrayList<>();
    private TeamSide voteSide = TeamSide.NONE;
    private String captainVoteSelection;
    private boolean captainVoteAbstain;
    private String anchorVoteSelection;
    private boolean anchorVoteAbstain;

    public SFGameScreen() {
        super(Component.translatable("sfgame.menu.title"));
    }

    @Override
    protected void init() {
        rebuild();
        // The server only answers this request for permission level 2.  A
        // normal player never receives administrator state or mutation access.
        SFGameNetwork.sendToServer(com.sfgame.network.AdminActionPacket.request(false));
    }

    public void refresh() {
        if (minecraft != null && minecraft.screen == this) rebuild();
    }

    private void rebuild() {
        if (rebuilding) return;
        rebuilding = true;
        clearWidgets();
        resetLayoutMarkers();

        MatchSnapshot snapshot = ClientMatchState.snapshot();
        int center = width / 2;
        if (snapshot == null) {
            addRenderableWidget(new DarkButton(center - 60, 70, 120, 22, Component.literal("Refresh"),
                    button -> requestRefresh()));
            rebuilding = false;
            return;
        }
        if (!snapshot.modeId().equals(lastModeId)) {
            lastModeId = snapshot.modeId();
            contentScrollOffset = 0;
            classScrollOffset = 0;
        }
        if (snapshot.side() != voteSide) {
            voteSide = snapshot.side();
            captainVoteSelection = null;
            captainVoteAbstain = false;
            anchorVoteSelection = null;
            anchorVoteAbstain = false;
        }
        if (snapshot.electionSeconds() <= 0) {
            captainVoteSelection = null;
            captainVoteAbstain = false;
        }
        if (snapshot.anchorElectionSeconds() <= 0) {
            anchorVoteSelection = null;
            anchorVoteAbstain = false;
        }
        if (ClientAdminState.snapshot() != null) {
            addRenderableWidget(new DarkButton(width - 88, 6, 72, 20,
                    Component.translatable("sfgame.admin.open"),
                    button -> SFGameNetwork.sendToServer(com.sfgame.network.AdminActionPacket.request(true))));
        }

        boolean activeMatch = snapshot.phase() == MatchPhase.PREPARING
                || snapshot.phase() == MatchPhase.COUNTDOWN
                || snapshot.phase() == MatchPhase.RUNNING
                || snapshot.phase() == MatchPhase.RESULT;
        boolean attackerElectionLocked = snapshot.phase() == MatchPhase.PREPARING
                && snapshot.electionSeconds() > 0 && snapshot.side() == snapshot.attacker();
        boolean showJoin = !snapshot.participating() && !attackerElectionLocked;
        boolean showLeave = !activeMatch;
        boolean joinedLobby = showLeave && snapshot.side() != TeamSide.NONE;
        boolean showElection = snapshot.electionSeconds() > 0 && snapshot.side() == snapshot.attacker();
        boolean showAnchorElection = snapshot.anchorElectionSeconds() > 0 && snapshot.side() != TeamSide.NONE;
        boolean economy = snapshot.economyEnabled();
        int supplyCount = snapshot.side() != TeamSide.NONE ? snapshot.supplyItems().size() : 0;
        int shopCount = economy ? snapshot.shopItems().size() : 0;

        int prefixHeight = 0;
        if (showJoin || showLeave) prefixHeight += 34;
        if (snapshot.awaitingRespawnSelection()) {
            prefixHeight += respawnSectionHeight(snapshot.respawnOptions().size());
        }
        if (showElection) {
            prefixHeight += voteSectionHeight(snapshot.captainCandidates().size());
        }
        if (showAnchorElection) {
            prefixHeight += voteSectionHeight(snapshot.anchorCaptainCandidates().size());
        }
        BodyLayout layout = layoutBody(width, prefixHeight, supplyCount, shopCount);
        contentHeight = layout.contentHeight();
        contentScrollOffset = Math.max(0, Math.min(contentScrollOffset,
                maxContentScroll(contentHeight, height)));

        int contentY = 0;
        if (showJoin) {
            Component joinLabel = snapshot.queued()
                    ? Component.translatable("sfgame.menu.queued") : Component.translatable("sfgame.menu.join");
            DarkButton join = new DarkButton(showLeave ? center - 125 : center - 60, contentToScreen(contentY),
                    120, 22, joinLabel, button -> action(ClientActionPacket.Action.JOIN, ""));
            join.active = !snapshot.queued() && !joinedLobby;
            addBodyWidget(join);
        }
        if (showLeave) {
            DarkButton leave = new DarkButton(showJoin ? center + 5 : center - 60, contentToScreen(contentY),
                    120, 22, Component.translatable("sfgame.menu.leave"),
                    button -> action(ClientActionPacket.Action.LEAVE, ""));
            leave.active = joinedLobby;
            addBodyWidget(leave);
        }
        if (showJoin || showLeave) contentY += 34;
        if (snapshot.awaitingRespawnSelection()) {
            respawnHeadingX = center - 150;
            respawnHeadingY = visibleHeadingY(contentY);
            contentY += 16;
            int beaconCount = (int) snapshot.respawnOptions().stream()
                    .filter(option -> "beacon".equals(option.type())).count();
            int beaconNumber = 0;
            int gridLeft = center - respawnGridWidth() / 2;
            int rowStep = RESPAWN_CARD_HEIGHT + RESPAWN_CARD_GAP;
            for (int i = 0; i < snapshot.respawnOptions().size(); i++) {
                MatchSnapshot.RespawnOption option = snapshot.respawnOptions().get(i);
                if ("beacon".equals(option.type())) beaconNumber++;
                int column = i % 2;
                int row = i / 2;
                RespawnOptionButton card = new RespawnOptionButton(
                        gridLeft + column * (RESPAWN_CARD_WIDTH + RESPAWN_CARD_GAP),
                        contentToScreen(contentY + row * rowStep), option, beaconNumber, beaconCount,
                        button -> action(ClientActionPacket.Action.SELECT_RESPAWN, option.id()));
                addBodyWidget(card);
            }
            contentY += respawnCardsHeight(snapshot.respawnOptions().size());
        }

        if (showElection) {
            captainVoteHeadingX = center - 150;
            captainVoteHeadingY = visibleHeadingY(contentY);
            contentY += 16;
            for (int i = 0; i < snapshot.captainCandidates().size(); i++) {
                MatchSnapshot.CaptainCandidate candidate = snapshot.captainCandidates().get(i);
                int column = i % 2;
                int row = i / 2;
                boolean selected = !captainVoteAbstain && candidate.uuid().equals(captainVoteSelection);
                addBodyWidget(new VoteCandidateButton(center - 150 + column * 152,
                        contentToScreen(contentY + row * 26), 148, 22, candidate, selected,
                        button -> {
                            captainVoteSelection = candidate.uuid();
                            captainVoteAbstain = false;
                            action(ClientActionPacket.Action.CAPTAIN_VOTE, candidate.uuid());
                        }));
            }
            contentY += ((snapshot.captainCandidates().size() + 1) / 2) * VOTE_ROW_HEIGHT;
            addBodyWidget(new VoteAbstainButton(center - 75, contentToScreen(contentY), 150, VOTE_ABSTAIN_HEIGHT,
                    captainVoteAbstain,
                    button -> {
                        captainVoteAbstain = true;
                        captainVoteSelection = null;
                        action(ClientActionPacket.Action.CAPTAIN_ABSTAIN, "");
                    }));
            contentY += VOTE_ABSTAIN_HEIGHT + VOTE_SECTION_GAP;
        }
        if (showAnchorElection) {
            anchorVoteHeadingX = center - 150;
            anchorVoteHeadingY = visibleHeadingY(contentY);
            contentY += 16;
            for (int i = 0; i < snapshot.anchorCaptainCandidates().size(); i++) {
                MatchSnapshot.CaptainCandidate candidate = snapshot.anchorCaptainCandidates().get(i);
                int column = i % 2;
                int row = i / 2;
                boolean selected = !anchorVoteAbstain && candidate.uuid().equals(anchorVoteSelection);
                addBodyWidget(new VoteCandidateButton(center - 150 + column * 152,
                        contentToScreen(contentY + row * 26), 148, 22, candidate, selected,
                        button -> {
                            anchorVoteSelection = candidate.uuid();
                            anchorVoteAbstain = false;
                            action(ClientActionPacket.Action.CAPTAIN_VOTE, candidate.uuid());
                        }));
            }
            contentY += ((snapshot.anchorCaptainCandidates().size() + 1) / 2) * VOTE_ROW_HEIGHT;
            addBodyWidget(new VoteAbstainButton(center - 75, contentToScreen(contentY), 150, VOTE_ABSTAIN_HEIGHT,
                    anchorVoteAbstain,
                    button -> {
                        anchorVoteAbstain = true;
                        anchorVoteSelection = null;
                        action(ClientActionPacket.Action.CAPTAIN_ABSTAIN, "");
                    }));
            contentY += VOTE_ABSTAIN_HEIGHT + VOTE_SECTION_GAP;
        }

        List<MatchSnapshot.ClassView> classPool = snapshot.captain()
                ? snapshot.captainClasses() : snapshot.classes();
        String pendingClass = snapshot.captain()
                ? snapshot.pendingCaptainClass() : snapshot.pendingClass();
        ClientActionPacket.Action classAction = snapshot.captain()
                ? ClientActionPacket.Action.SELECT_CAPTAIN_CLASS : ClientActionPacket.Action.SELECT_CLASS;
        classHeadingX = center - Math.min(240, Math.max(CLASS_CARD_SIZE, width - 40)) / 2;
        classHeadingY = visibleHeadingY(layout.classHeading());
        addClassCards(classPool, pendingClass, classAction, center, contentToScreen(layout.classStrip()));

        cardStripLeft = center - layout.contentWidth() / 2;
        cardStripRight = cardStripLeft + layout.contentWidth();
        if (layout.supplyHeading() >= 0) {
            supplyHeadingX = cardStripLeft;
            supplyHeadingY = visibleHeadingY(layout.supplyHeading());
            if (supplyCount > 0) {
                addSupplyCards(snapshot.supplyItems(), layout);
            } else {
                supplyEmptyX = cardStripLeft + layout.contentWidth() / 2;
                supplyEmptyY = contentToScreen(layout.supplyStart()) + (TALL_CARD_HEIGHT - 9) / 2;
            }
        }
        if (shopCount > 0) {
            shopHeadingX = cardStripLeft;
            shopHeadingY = visibleHeadingY(layout.shopHeading());
            addShopCards(snapshot.shopItems(), layout);
        }
        rebuilding = false;
    }

    static int voteSectionHeight(int candidates) {
        int rows = (candidates + 1) / 2;
        return 16 + rows * VOTE_ROW_HEIGHT + VOTE_ABSTAIN_HEIGHT + VOTE_SECTION_GAP;
    }

    private static int respawnGridWidth() {
        return RESPAWN_CARD_WIDTH * 2 + RESPAWN_CARD_GAP;
    }

    static int respawnSectionHeight(int options) {
        return 16 + respawnCardsHeight(options);
    }

    private static int respawnCardsHeight(int options) {
        return ((options + 1) / 2) * (RESPAWN_CARD_HEIGHT + RESPAWN_CARD_GAP) + 12;
    }

    static BodyLayout layoutBody(int width, int prefixHeight, int supplyCount, int shopCount) {
        int availableWidth = Math.max(TALL_CARD_WIDTH, Math.min(480, width - 40));
        int columns = Math.max(1, availableWidth / (TALL_CARD_WIDTH + TALL_CARD_GAP));
        int contentWidth = columns * TALL_CARD_WIDTH + (columns - 1) * TALL_CARD_GAP;
        int shopColumns = columns;
        int classHeading = prefixHeight;
        int classStrip = classHeading + 16;
        int cursor = classStrip + CLASS_CARD_SIZE + 16;
        int supplyHeading = -1;
        int supplyStart = -1;
        int supplyRows = 0;
        if (supplyCount > 0 || shopCount > 0) {
            supplyHeading = cursor;
            supplyStart = cursor + 16;
            supplyRows = Math.max(1, (supplyCount + columns - 1) / columns);
            cursor = supplyStart + supplyRows * TALL_CARD_HEIGHT
                    + Math.max(0, supplyRows - 1) * TALL_CARD_GAP + 16;
        }
        int shopHeading = -1;
        int shopStart = -1;
        int shopRows = 0;
        if (shopCount > 0) {
            shopHeading = cursor;
            shopStart = cursor + 16;
            shopRows = (shopCount + shopColumns - 1) / shopColumns;
            cursor = shopStart + shopRows * TALL_CARD_HEIGHT
                    + Math.max(0, shopRows - 1) * TALL_CARD_GAP + 4;
        }
        return new BodyLayout(classHeading, classStrip, supplyHeading, supplyStart, supplyRows,
                shopHeading, shopStart, shopRows, cursor, columns, shopColumns, contentWidth);
    }

    static int maxContentScroll(int contentHeight, int height) {
        return Math.max(0, contentHeight - Math.max(0, height - CONTENT_TOP - CONTENT_BOTTOM_MARGIN));
    }

    private int contentToScreen(int contentY) { return CONTENT_TOP + contentY - contentScrollOffset; }
    private int visibleHeadingY(int contentY) {
        if (contentY < 0) return -1;
        int y = contentToScreen(contentY);
        return y >= CONTENT_TOP && y + 9 <= height - CONTENT_BOTTOM_MARGIN ? y : -1;
    }
    private boolean fullyVisible(int y, int widgetHeight) {
        return y >= CONTENT_TOP && y + widgetHeight <= height - CONTENT_BOTTOM_MARGIN;
    }
    static boolean intersectsContentViewport(int y, int widgetHeight, int viewportBottom) {
        return y < viewportBottom && y + widgetHeight > CONTENT_TOP;
    }

    private boolean intersectsContentViewport(int y, int widgetHeight) {
        return intersectsContentViewport(y, widgetHeight, height - CONTENT_BOTTOM_MARGIN);
    }
    private void addBodyWidget(Button button) {
        if (fullyVisible(button.getY(), button.getHeight())) addRenderableWidget(button);
    }

    private void addSupplyCards(List<MatchSnapshot.SupplyView> items, BodyLayout layout) {
        for (int i = 0; i < items.size(); i++) {
            MatchSnapshot.SupplyView item = items.get(i);
            int x = cardStripLeft + i % layout.columns() * (TALL_CARD_WIDTH + TALL_CARD_GAP);
            int y = contentToScreen(layout.supplyStart()
                    + i / layout.columns() * (TALL_CARD_HEIGHT + TALL_CARD_GAP));
            TallCardButton card = TallCardButton.supply(x, y, item,
                    button -> action(ClientActionPacket.Action.SUPPLY_CLAIM, item.id()))
                    .clipTo(0, CONTENT_TOP, width, height - CONTENT_BOTTOM_MARGIN);
            if (intersectsContentViewport(y, TALL_CARD_HEIGHT)) {
                tallCards.add(card);
                addRenderableWidget(card);
            }
        }
    }

    private void addShopCards(List<MatchSnapshot.ShopView> items, BodyLayout layout) {
        int shopLeft = cardStripLeft;
        for (int i = 0; i < items.size(); i++) {
            MatchSnapshot.ShopView item = items.get(i);
            int x = shopLeft + i % layout.shopColumns() * (TALL_CARD_WIDTH + TALL_CARD_GAP);
            int y = contentToScreen(layout.shopStart()
                    + i / layout.shopColumns() * (TALL_CARD_HEIGHT + TALL_CARD_GAP));
            TallCardButton card = TallCardButton.shop(x, y, item,
                    button -> action(ClientActionPacket.Action.SHOP_BUY, item.id()))
                    .clipTo(0, CONTENT_TOP, width, height - CONTENT_BOTTOM_MARGIN);
            if (intersectsContentViewport(y, TALL_CARD_HEIGHT)) {
                tallCards.add(card);
                addRenderableWidget(card);
            }
        }
    }

    static record BodyLayout(int classHeading, int classStrip, int supplyHeading, int supplyStart,
                             int supplyRows, int shopHeading, int shopStart, int shopRows,
                             int contentHeight, int columns, int shopColumns, int contentWidth) { }

    private void addClassCards(List<MatchSnapshot.ClassView> classPool, String pendingClass,
                               ClientActionPacket.Action classAction, int center, int y) {
        totalClassCount = classPool.size();
        if (classPool.isEmpty()) {
            classScrollOffset = 0;
            return;
        }

        int availableWidth = Math.max(CLASS_CARD_SIZE, Math.min(480, width - 40));
        visibleClassCount = Math.max(1,
                Math.min(totalClassCount, (availableWidth + CLASS_CARD_GAP) / (CLASS_CARD_SIZE + CLASS_CARD_GAP)));
        int maxOffset = Math.max(0, totalClassCount - visibleClassCount);
        classScrollOffset = Math.max(0, Math.min(classScrollOffset, maxOffset));
        int contentWidth = visibleClassCount * CLASS_CARD_SIZE + (visibleClassCount - 1) * CLASS_CARD_GAP;

        classStripLeft = center - contentWidth / 2;
        classStripRight = classStripLeft + contentWidth;
        classStripY = fullyVisible(y, CLASS_CARD_SIZE) ? y : -1;
        if (classStripY < 0) return;
        for (int visibleIndex = 0; visibleIndex < visibleClassCount; visibleIndex++) {
            MatchSnapshot.ClassView view = classPool.get(classScrollOffset + visibleIndex);
            boolean selected = view.id().equals(pendingClass);
            int x = classStripLeft + visibleIndex * (CLASS_CARD_SIZE + CLASS_CARD_GAP);
            ClassCardButton card = new ClassCardButton(x, classStripY, view, selected,
                    button -> action(classAction, view.id()));
            classCards.add(card);
            addRenderableWidget(card);
        }
    }

    private void resetLayoutMarkers() {
        classHeadingY = -1;
        classStripY = -1;
        visibleClassCount = 0;
        totalClassCount = 0;
        classCards.clear();
        captainVoteHeadingY = -1;
        anchorVoteHeadingY = -1;
        respawnHeadingY = -1;
        supplyHeadingY = -1;
        supplyEmptyY = -1;
        shopHeadingY = -1;
        tallCards.clear();
    }

    static Component respawnLabel(MatchSnapshot.RespawnOption option) {
        return respawnLabel(option, 1, 1);
    }

    static Component respawnLabel(MatchSnapshot.RespawnOption option, int beaconNumber, int beaconCount) {
        return switch (option.type()) {
            case "base" -> Component.translatable("sfgame.respawn.base");
            case "squad" -> Component.translatable("sfgame.respawn.squad", option.targetName());
            case "captain" -> Component.translatable("sfgame.respawn.captain", option.targetName());
            case "beacon" -> beaconCount > 1
                    ? Component.translatable("sfgame.respawn.beacon_numbered", beaconNumber)
                    : Component.translatable("item.sfgame.respawn_beacon");
            case "point" -> Component.translatable("sfgame.respawn.point", option.targetName());
            default -> Component.literal(option.targetName());
        };
    }
    private void action(ClientActionPacket.Action action, String value) {
        SFGameNetwork.sendToServer(new ClientActionPacket(action, value));
        if (action == ClientActionPacket.Action.SELECT_RESPAWN && minecraft != null) {
            minecraft.setScreen(null);
            return;
        }
        requestRefresh();
    }

    private void requestRefresh() {
        SFGameNetwork.sendToServer(new ClientActionPacket(ClientActionPacket.Action.REQUEST_SNAPSHOT, ""));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        boolean overClass = totalClassCount > visibleClassCount && classStripY >= 0
                && mouseX >= classStripLeft - 8 && mouseX <= classStripRight + 8
                && mouseY >= classStripY - 4 && mouseY <= classStripY + CLASS_CARD_SIZE + 8;
        ScrollResult result = scrollOffsets(overClass, totalClassCount, visibleClassCount, classScrollOffset,
                contentScrollOffset, maxContentScroll(contentHeight, height), delta);
        if (result.classOffset() != classScrollOffset || result.contentOffset() != contentScrollOffset) {
            classScrollOffset = result.classOffset();
            contentScrollOffset = result.contentOffset();
            rebuild();
        }
        if (result.consumed()) return true;
        return super.mouseScrolled(mouseX, mouseY, delta);
    }
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        ScrollbarGeometry scrollbar = contentScrollbar(width, height, contentHeight, contentScrollOffset);
        if (button == 0 && scrollbar != null
                && mouseX >= scrollbar.trackX() - 4 && mouseX <= scrollbar.thumbX() + 4
                && mouseY >= scrollbar.top() && mouseY < scrollbar.bottom()) {
            int thumbHeight = scrollbar.thumbBottom() - scrollbar.thumbTop();
            contentScrollDragOffset = mouseY >= scrollbar.thumbTop() && mouseY < scrollbar.thumbBottom()
                    ? (int) mouseY - scrollbar.thumbTop() : thumbHeight / 2;
            draggingContentScrollBar = true;
            updateContentScrollFromPointer(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingContentScrollBar && button == 0) {
            updateContentScrollFromPointer(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingContentScrollBar) {
            draggingContentScrollBar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateContentScrollFromPointer(double mouseY) {
        int next = contentOffsetForScrollbarPointer(width, height, contentHeight,
                (int) Math.round(mouseY), contentScrollDragOffset);
        if (next != contentScrollOffset) {
            contentScrollOffset = next;
            rebuild();
        }
    }

    static int contentOffsetForScrollbarPointer(int width, int height, int contentHeight,
                                                int pointerY, int grabOffset) {
        ScrollbarGeometry scrollbar = contentScrollbar(width, height, contentHeight, 0);
        int maximum = maxContentScroll(contentHeight, height);
        if (scrollbar == null || maximum <= 0) return 0;
        int thumbHeight = scrollbar.thumbBottom() - scrollbar.thumbTop();
        int minTop = scrollbar.top();
        int maxTop = Math.max(minTop, scrollbar.bottom() - thumbHeight);
        int thumbTop = Math.max(minTop, Math.min(maxTop, pointerY - grabOffset));
        int travel = maxTop - minTop;
        return travel <= 0 ? 0 : Math.round((thumbTop - minTop) * maximum / (float) travel);
    }

    static ScrollResult scrollOffsets(boolean overClass, int totalClasses, int visibleClasses,
                                      int classOffset, int contentOffset, int maxContentOffset, double delta) {
        if (delta == 0) return new ScrollResult(classOffset, contentOffset, false);
        if (overClass && totalClasses > visibleClasses) {
            int next = Math.max(0, Math.min(totalClasses - visibleClasses,
                    classOffset + (delta < 0 ? 1 : -1)));
            return new ScrollResult(next, contentOffset, true);
        }
        if (maxContentOffset > 0) {
            int next = Math.max(0, Math.min(maxContentOffset,
                    contentOffset + (delta < 0 ? 24 : -24)));
            return new ScrollResult(classOffset, next, true);
        }
        return new ScrollResult(classOffset, contentOffset, false);
    }

    static record ScrollResult(int classOffset, int contentOffset, boolean consumed) { }
    static ScrollbarGeometry contentScrollbar(int width, int height, int contentHeight, int contentOffset) {
        int maximum = maxContentScroll(contentHeight, height);
        if (maximum <= 0) return null;
        int trackTop = CONTENT_TOP + 8;
        int trackBottom = Math.max(trackTop, height - CONTENT_BOTTOM_MARGIN - 8);
        int trackHeight = Math.max(1, trackBottom - trackTop);
        int thumbHeight = Math.max(18, (int) ((long) trackHeight * trackHeight
                / Math.max(1, trackHeight + maximum)));
        thumbHeight = Math.min(trackHeight, thumbHeight);
        int offset = Math.max(0, Math.min(maximum, contentOffset));
        int thumbTop = trackTop + (trackHeight - thumbHeight) * offset / maximum;
        int percent = (int) Math.round(offset * 100.0 / maximum);
        return new ScrollbarGeometry(Math.max(0, width - 4), Math.max(0, width - 5),
                trackTop, trackBottom, thumbTop, thumbTop + thumbHeight, percent);
    }

    static record ScrollbarGeometry(int trackX, int thumbX, int top, int bottom,
                                    int thumbTop, int thumbBottom, int percent) { }
    private void renderContentScrollBar(GuiGraphics graphics) {
        ScrollbarGeometry scrollbar = contentScrollbar(width, height, contentHeight, contentScrollOffset);
        if (scrollbar == null) return;
        graphics.fill(scrollbar.trackX(), scrollbar.top(), scrollbar.trackX() + 2,
                scrollbar.bottom(), 0xFF182231);
        graphics.fill(scrollbar.thumbX(), scrollbar.thumbTop(), scrollbar.thumbX() + 4,
                scrollbar.thumbBottom(), SFGameUi.ACCENT);
        String progress = scrollbar.percent() + "%";
        graphics.drawString(font, progress,
                Math.max(0, scrollbar.thumbX() - font.width(progress) - 5),
                scrollbar.top(), SFGameUi.MUTED, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        MatchSnapshot snapshot = ClientMatchState.snapshot();
        renderHeader(graphics, snapshot);
        if (snapshot != null && snapshot.economyEnabled()) {
            drawHeaderChip(graphics, 14, 8, SFGameUi.plain(Component.translatable("sfgame.menu.currency",
                    snapshot.currency())), SFGameUi.ACCENT);
        }
        if (respawnHeadingY >= 0) {
            SFGameUi.sectionHeading(graphics, font, Component.translatable("sfgame.respawn.choose"),
                    respawnHeadingX, respawnHeadingY, SFGameUi.INFO, false);
        }
        if (captainVoteHeadingY >= 0) {
            renderVoteHeading(graphics, captainVoteHeadingX, captainVoteHeadingY,
                    Component.translatable("sfgame.menu.vote.breakthrough_title"),
                    snapshot == null ? 0 : snapshot.electionSeconds(), SFGameUi.ACCENT);
        }
        if (anchorVoteHeadingY >= 0) {
            renderVoteHeading(graphics, anchorVoteHeadingX, anchorVoteHeadingY,
                    Component.translatable("sfgame.menu.vote.anchor_title"),
                    snapshot == null ? 0 : snapshot.anchorElectionSeconds(), SFGameUi.INFO);
        }
        if (classHeadingY >= 0) {
            SFGameUi.sectionHeading(graphics, font, Component.translatable("sfgame.menu.class_select"),
                    classHeadingX, classHeadingY, SFGameUi.ACCENT, false);
        }
        if (classStripY >= 0 && totalClassCount > visibleClassCount) {
            if (classScrollOffset > 0) {
                graphics.drawCenteredString(font, Component.literal("‹"), classStripLeft - 11,
                        classStripY + CLASS_CARD_SIZE / 2 - 4, SFGameUi.ACCENT);
            }
            if (classScrollOffset + visibleClassCount < totalClassCount) {
                graphics.drawCenteredString(font, Component.literal("›"), classStripRight + 11,
                        classStripY + CLASS_CARD_SIZE / 2 - 4, SFGameUi.ACCENT);
            }
        }
        if (supplyHeadingY >= 0) {
            SFGameUi.sectionHeading(graphics, font, Component.translatable("sfgame.menu.supply"),
                    supplyHeadingX, supplyHeadingY, SFGameUi.INFO, false);
        }
        if (supplyEmptyY >= 0) {
            graphics.enableScissor(0, CONTENT_TOP, width, height - CONTENT_BOTTOM_MARGIN);
            try {
                String empty = SFGameUi.plain(Component.translatable("sfgame.supply.empty"));
                graphics.drawCenteredString(font, empty, supplyEmptyX, supplyEmptyY, SFGameUi.MUTED);
            } finally {
                graphics.disableScissor();
            }
        }
        if (shopHeadingY >= 0) {
            SFGameUi.sectionHeading(graphics, font, Component.translatable("sfgame.menu.shop"),
                    shopHeadingX, shopHeadingY, SFGameUi.ACCENT, false);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderContentScrollBar(graphics);
        renderClassTooltip(graphics, mouseX, mouseY);
        renderTallCardTooltip(graphics, mouseX, mouseY);
    }

    private void renderHeader(GuiGraphics graphics, MatchSnapshot snapshot) {
        String titleText = SFGameUi.plain(title);
        int titleWidth = font.width(titleText);
        graphics.fill(width / 2 - Math.min(16, titleWidth / 2) - 6, 9,
                width / 2 - Math.min(16, titleWidth / 2), 10, SFGameUi.ACCENT);
        graphics.fill(width / 2 + Math.min(16, titleWidth / 2), 9,
                width / 2 + Math.min(16, titleWidth / 2) + 6, 10, SFGameUi.ACCENT);
        graphics.drawString(font, titleText, width / 2 - titleWidth / 2, 8, SFGameUi.TEXT, true);
        graphics.fill(width / 2 - 18, 18, width / 2 + 18, 19, SFGameUi.ACCENT);
        if (snapshot == null) return;
        List<HeaderChip> chips = new ArrayList<>();
        String modeName = Component.translatable("sfgame.mode." + snapshot.modeId()).getString();
        if ("breakthrough".equals(snapshot.modeId())) {
            chips.add(new HeaderChip(modeName, SFGameUi.ACCENT));
            chips.add(new HeaderChip(Component.translatable("sfgame.menu.header.attack",
                    teamName(snapshot.attacker())).getString(), SFGameUi.teamColor(snapshot.attacker())));
            chips.add(new HeaderChip(Component.translatable("sfgame.menu.header.defend",
                    teamName(snapshot.defender())).getString(), SFGameUi.teamColor(snapshot.defender())));
            String tickets = snapshot.attackerTickets() < 0
                    ? Component.translatable("sfgame.scoreboard.label.unlimited").getString()
                    : Integer.toString(snapshot.attackerTickets());
            chips.add(new HeaderChip(Component.translatable("sfgame.menu.header.tickets", tickets).getString(),
                    SFGameUi.TEXT));
            chips.add(new HeaderChip(Component.translatable("sfgame.menu.header.round",
                    snapshot.attackRoundsRemaining()).getString(), SFGameUi.MUTED));
        } else if ("ctf".equals(snapshot.modeId())) {
            String variant = snapshot.ctfVariant() == null ? ""
                    : translationOr("sfgame.admin.enum.ctfVariant." + snapshot.ctfVariant(), snapshot.ctfVariant());
            chips.add(new HeaderChip(variant.isBlank() ? modeName : modeName + " · " + variant, SFGameUi.ACCENT));
            appendTeamScoreChips(chips, snapshot);
        } else {
            chips.add(new HeaderChip(modeName, SFGameUi.ACCENT));
            appendTeamScoreChips(chips, snapshot);
        }
        drawHeaderChips(graphics, chips, 27);
    }

    private void appendTeamScoreChips(List<HeaderChip> chips, MatchSnapshot snapshot) {
        boolean any = false;
        for (TeamSide team : TeamSide.PLAYABLE) {
            if (snapshot.players(team) <= 0 && snapshot.score(team) <= 0) continue;
            any = true;
            chips.add(new HeaderChip(teamName(team) + "  " + snapshot.score(team), SFGameUi.teamColor(team)));
        }
        if (!any) {
            for (TeamSide team : TeamSide.PLAYABLE) {
                chips.add(new HeaderChip(teamName(team) + "  0", SFGameUi.teamColor(team)));
            }
        }
    }

    private void drawHeaderChips(GuiGraphics graphics, List<HeaderChip> chips, int startY) {
        int maxWidth = Math.max(120, width - 28);
        int index = 0;
        int row = 0;
        while (index < chips.size() && row < 2) {
            int rowStart = index;
            int rowWidth = 0;
            while (index < chips.size()) {
                int chipWidth = font.width(chips.get(index).text()) + 22;
                int extra = rowWidth == 0 ? 0 : 6;
                if (rowWidth + extra + chipWidth > maxWidth && index > rowStart) break;
                rowWidth += extra + chipWidth;
                index++;
            }
            int x = width / 2 - rowWidth / 2;
            int y = startY + row * 16;
            for (int i = rowStart; i < index; i++) {
                HeaderChip chip = chips.get(i);
                drawHeaderChip(graphics, x, y, chip.text(), chip.color());
                x += font.width(chip.text()) + 22 + 6;
            }
            row++;
        }
    }

    private void drawHeaderChip(GuiGraphics graphics, int x, int y, String text, int color) {
        int chipWidth = font.width(text) + 22;
        graphics.fill(x, y, x + chipWidth, y + 13, 0xCC101925);
        SFGameUi.outline(graphics, x, y, x + chipWidth, y + 13, (0x66 << 24) | (color & 0xFFFFFF));
        graphics.fill(x + 5, y + 5, x + 8, y + 8, color);
        graphics.drawString(font, text, x + 12, y + 3, color, false);
    }

    private void renderVoteHeading(GuiGraphics graphics, int x, int y, Component title, int seconds, int color) {
        SFGameUi.sectionHeading(graphics, font, title, x, y, color, false);
        String remaining = Component.translatable("sfgame.menu.vote.remaining", Math.max(0, seconds)).getString();
        int chipWidth = font.width(remaining) + 10;
        int chipX = x + 300 - chipWidth;
        graphics.fill(chipX, y - 3, chipX + chipWidth, y + 10, 0xD0101824);
        SFGameUi.outline(graphics, chipX, y - 3, chipX + chipWidth, y + 10, (0x77 << 24) | (color & 0xFFFFFF));
        graphics.drawString(font, remaining, chipX + 5, y - 1, color, false);
    }

    private static String teamName(TeamSide side) {
        return Component.translatable("sfgame.team." + side.id()).getString();
    }

    private static String translationOr(String key, String fallback) {
        String translated = Component.translatable(key).getString();
        return translated.equals(key) ? fallback : translated;
    }

    private record HeaderChip(String text, int color) { }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static ItemStack iconStack(String iconId) {
        return ItemStrings.stack(iconId, 1, new ItemStack(Items.BARRIER));
    }

    private static TextureCrop gunHud(ItemStack icon) {
        if (!(icon.getItem() instanceof IGun)) return null;
        ResourceLocation texture = TimelessAPI.getGunDisplay(icon)
                .map(display -> display.getHUDTexture())
                .orElse(null);
        return texture == null ? null : textureCrop(texture);
    }

    private static TextureCrop pngIcon(String textureId) {
        ResourceLocation texture = ResourceLocation.tryParse(textureId);
        if (texture == null) {
            SFGame.LOGGER.warn("Invalid profession icon texture: {}", textureId);
            return null;
        }
        return textureCrop(texture);
    }

    private static TextureCrop textureCrop(ResourceLocation texture) {
        try (InputStream input = Minecraft.getInstance().getResourceManager()
                .getResourceOrThrow(texture).open();
             NativeImage image = NativeImage.read(input)) {
            int minX = image.getWidth();
            int minY = image.getHeight();
            int maxX = -1;
            int maxY = -1;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    if ((image.getPixelRGBA(x, y) >>> 24) == 0) continue;
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
            if (maxX < minX || maxY < minY) return null;
            return new TextureCrop(texture, image.getWidth(), image.getHeight(),
                    minX, minY, maxX - minX + 1, maxY - minY + 1);
        } catch (IOException | RuntimeException exception) {
            SFGame.LOGGER.warn("Could not read profession icon texture {}", texture, exception);
            return null;
        }
    }

    private static void renderIcon(GuiGraphics graphics, ItemStack icon, TextureCrop texture,
                                   int x, int y, int size) {
        if (texture != null) {
            float scale = Math.min((float) size / texture.width(), (float) size / texture.height());
            int width = Math.max(1, Math.round(texture.width() * scale));
            int height = Math.max(1, Math.round(texture.height() * scale));
            graphics.blit(texture.texture(), x + (size - width) / 2, y + (size - height) / 2,
                    width, height, texture.x(), texture.y(), texture.width(), texture.height(),
                    texture.textureWidth(), texture.textureHeight());
            return;
        }

        float scale = size / 16.0F;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 100.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.renderItem(icon, 0, 0);
        graphics.pose().popPose();
        RenderSystem.applyModelViewMatrix();
    }


    private record TextureCrop(ResourceLocation texture, int textureWidth, int textureHeight,
                               int x, int y, int width, int height) {
    }

    private record PointPreview(ResourceLocation texture, int width, int height) {
    }


    private void renderClassTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        for (ClassCardButton card : classCards) {
            if (!card.isMouseOver(mouseX, mouseY)) continue;
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component line : card.tooltipLines) lines.addAll(font.split(line, 220));
            graphics.renderTooltip(font, lines, mouseX, mouseY);
            return;
        }
    }

    private void renderTallCardTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        for (TallCardButton card : tallCards) {
            if (!card.isMouseOver(mouseX, mouseY)) continue;
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component line : card.tooltipLines) lines.addAll(font.split(line, 220));
            graphics.renderTooltip(font, lines, mouseX, mouseY);
            return;
        }
    }

    private static List<Component> classTooltip(MatchSnapshot.ClassView view) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("sfgame.tooltip.name", view.name()));
        if (!view.description().isBlank()) lines.add(Component.literal(view.description()));
        if (!view.gunId().isBlank()) lines.add(Component.translatable("sfgame.tooltip.id", view.gunId()));
        return List.copyOf(lines);
    }

    private static List<Component> shopTooltip(MatchSnapshot.ShopView view) {
        return List.of(Component.translatable("sfgame.tooltip.name", view.name()),
                Component.translatable("sfgame.shop.price", view.price()).withStyle(net.minecraft.ChatFormatting.GOLD),
                Component.translatable("sfgame.shop.buy").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    private static List<Component> supplyTooltip(MatchSnapshot.SupplyView view) {
        return List.of(Component.translatable("sfgame.tooltip.name", view.name()),
                Component.translatable("sfgame.supply.quantity", view.quantity()).withStyle(net.minecraft.ChatFormatting.AQUA),
                Component.translatable("sfgame.supply.claim").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    static class DarkButton extends Button {
        DarkButton(int x, int y, int width, int height, Component message, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHoveredOrFocused();
            int background = !active ? 0xC8121922
                    : hovered ? SFGameUi.HOVER : 0xD8151F2D;
            int border = !active ? 0x802C394C : hovered ? SFGameUi.BORDER_BRIGHT : SFGameUi.BORDER;
            graphics.fill(getX(), getY(), getX() + width, getY() + height, background);
            graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + 2, 0x20FFFFFF);
            SFGameUi.outline(graphics, getX(), getY(), getX() + width, getY() + height, border);
            if (hovered && active) {
                graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, SFGameUi.ACCENT);
            }
            String text = SFGameUi.plain(getMessage());
            net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
            text = font.plainSubstrByWidth(text, width - 8);
            graphics.drawString(font, text, getX() + (width - font.width(text)) / 2,
                    getY() + (height - 8) / 2 + 1, active ? SFGameUi.TEXT : SFGameUi.MUTED, true);
        }
    }

    private static final class VoteCandidateButton extends DarkButton {
        private final UUID uuid;
        private final String name;
        private final boolean selected;

        private VoteCandidateButton(int x, int y, int width, int height,
                                    MatchSnapshot.CaptainCandidate candidate, boolean selected, OnPress onPress) {
            super(x, y, width, height, Component.literal(candidate.name()), onPress);
            this.uuid = parseUuid(candidate.uuid());
            this.name = candidate.name();
            this.selected = selected;
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("sfgame.menu.vote.tip", candidate.name())));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHoveredOrFocused();
            int background = !active ? 0xC8121922
                    : selected ? SFGameUi.SELECTED
                    : hovered ? SFGameUi.HOVER : 0xD8151F2D;
            int border = selected ? SFGameUi.ACCENT : hovered && active ? SFGameUi.BORDER_BRIGHT : SFGameUi.BORDER;
            graphics.fill(getX(), getY(), getX() + width, getY() + height, background);
            graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + 2, 0x22FFFFFF);
            SFGameUi.outline(graphics, getX(), getY(), getX() + width, getY() + height, border);
            if (selected) graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, SFGameUi.ACCENT);
            if (uuid != null) SquadScreen.drawMemberAvatar(graphics, uuid, getX() + 4, getY() + 3, 16);
            else graphics.fill(getX() + 4, getY() + 3, getX() + 20, getY() + 19, 0xFF243247);
            net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
            int textX = getX() + 24;
            int textWidth = Math.max(1, getX() + width - 6 - textX);
            String shown = font.plainSubstrByWidth(name, textWidth);
            graphics.drawString(font, shown, textX, getY() + 7, active ? SFGameUi.TEXT : SFGameUi.MUTED, true);
            if (selected) graphics.fill(getX() + width - 3, getY() + 3, getX() + width - 1, getY() + height - 3,
                    SFGameUi.ACCENT);
        }
    }

    private static final class VoteAbstainButton extends DarkButton {
        private final boolean selected;

        private VoteAbstainButton(int x, int y, int width, int height, boolean selected, OnPress onPress) {
            super(x, y, width, height, Component.translatable("sfgame.menu.vote.abstain"), onPress);
            this.selected = selected;
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("sfgame.menu.vote.abstain_tip")));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHoveredOrFocused();
            int background = selected ? 0xFF222E41 : hovered ? SFGameUi.HOVER : 0xD8141C27;
            int border = selected ? SFGameUi.ACCENT : hovered ? SFGameUi.BORDER_BRIGHT : SFGameUi.BORDER;
            graphics.fill(getX(), getY(), getX() + width, getY() + height, background);
            SFGameUi.outline(graphics, getX(), getY(), getX() + width, getY() + height, border);
            graphics.fill(getX() + 8, getY() + height / 2, getX() + 15, getY() + height / 2 + 1,
                    selected ? SFGameUi.ACCENT : SFGameUi.MUTED);
            String text = SFGameUi.plain(getMessage());
            net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
            graphics.drawString(font, text, getX() + (width - font.width(text)) / 2 + 4,
                    getY() + (height - 8) / 2 + 1, selected ? 0xFFFFF2C8 : SFGameUi.MUTED, true);
        }
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static final class RespawnOptionButton extends DarkButton {
        private final MatchSnapshot.RespawnOption option;
        private final Component title;
        private final Component target;
        private final ItemStack fallbackIcon;
        private final UUID skinUuid;
        private final PointPreview preview;

        private RespawnOptionButton(int x, int y, MatchSnapshot.RespawnOption option,
                                    int beaconNumber, int beaconCount, OnPress onPress) {
            super(x, y, RESPAWN_CARD_WIDTH, RESPAWN_CARD_HEIGHT,
                    respawnLabel(option, beaconNumber, beaconCount), onPress);
            this.option = option;
            this.skinUuid = optionUuid(option);
            this.preview = "point".equals(option.type()) ? loadPointPreview(option.previewTexture()) : null;
            String type = option.type();
            this.title = switch (type) {
                case "squad" -> Component.translatable("sfgame.respawn.squad_title");
                case "captain" -> Component.translatable("sfgame.respawn.captain_title");
                case "beacon" -> Component.translatable("sfgame.respawn.beacon_title");
                case "point" -> Component.translatable("sfgame.respawn.point_title");
                case "base" -> Component.translatable("sfgame.respawn.base");
                default -> respawnLabel(option, beaconNumber, beaconCount);
            };
            this.target = switch (type) {
                case "squad", "captain" -> Component.literal(option.targetName());
                case "beacon" -> beaconCount > 1
                        ? Component.translatable("sfgame.respawn.beacon_numbered", beaconNumber)
                        : Component.translatable("sfgame.respawn.beacon_detail");
                case "point" -> Component.literal(option.targetName());
                default -> null;
            };
            this.fallbackIcon = switch (type) {
                case "beacon" -> iconStack("sfgame:respawn_beacon");
                case "base" -> iconStack("minecraft:compass");
                case "point" -> null;
                case "squad", "captain" -> skinUuid == null ? iconStack("minecraft:player_head") : null;
                default -> iconStack("minecraft:paper");
            };
            Component tooltip = target == null ? title
                    : Component.empty().append(title).append(Component.literal(": ")).append(target);
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(tooltip));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHoveredOrFocused();
            if ("point".equals(option.type())) {
                if (preview != null) {
                    drawPointPreview(graphics, preview, getX(), getY(), width, height);
                } else {
                    drawPointFallback(graphics, getX(), getY(), width, height);
                }
            } else {
                int background = !active ? 0xC8121922 : hovered ? SFGameUi.HOVER : 0xD8151F2D;
                graphics.fill(getX(), getY(), getX() + width, getY() + height, background);
            }
            int border = hovered && active ? SFGameUi.ACCENT : SFGameUi.BORDER;
            graphics.fill(getX(), getY(), getX() + width, getY() + 1, border);
            graphics.fill(getX(), getY() + height - 1, getX() + width, getY() + height, border);
            graphics.fill(getX(), getY(), getX() + 1, getY() + height, border);
            graphics.fill(getX() + width - 1, getY(), getX() + width, getY() + height, border);

            var font = Minecraft.getInstance().font;
            int iconSize = 24;
            int iconX = getX() + 4;
            int iconY = getY() + 4;
            boolean hasAvatar = skinUuid != null;
            if (hasAvatar) {
                SquadScreen.drawMemberAvatar(graphics, skinUuid, iconX, iconY, iconSize);
            } else if (fallbackIcon != null) {
                renderIcon(graphics, fallbackIcon, null, iconX, iconY, iconSize);
            }

            int textX = hasAvatar || fallbackIcon != null ? getX() + 32 : getX() + 8;
            int textWidth = Math.max(1, getX() + width - 4 - textX);
            int titleColor = "point".equals(option.type()) ? 0xFFE0F2FE : 0xFFFFFFFF;
            String titleText = font.plainSubstrByWidth(title.getString(), textWidth);
            if (target == null) {
                graphics.drawString(font, titleText, textX, getY() + (height - 8) / 2,
                        titleColor, true);
            } else {
                graphics.drawString(font, titleText, textX, getY() + 6, titleColor, true);
                String targetText = font.plainSubstrByWidth(target.getString(), textWidth);
                graphics.drawString(font, targetText, textX, getY() + 19, 0xFFC7D2FE, true);
            }
        }
    }

    private static UUID optionUuid(MatchSnapshot.RespawnOption option) {
        String raw = option.targetUuid();
        if ((raw == null || raw.isBlank()) && option.id().startsWith("squad:")) {
            raw = option.id().substring("squad:".length());
        }
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static PointPreview loadPointPreview(String textureId) {
        if (textureId == null || textureId.isBlank()) return null;
        ResourceLocation texture = ResourceLocation.tryParse(textureId);
        if (texture == null) return null;
        try {
            var resource = Minecraft.getInstance().getResourceManager().getResource(texture).orElse(null);
            if (resource == null) return null;
            try (InputStream input = resource.open(); NativeImage image = NativeImage.read(input)) {
                if (image.getWidth() <= 0 || image.getHeight() <= 0) return null;
                return new PointPreview(texture, image.getWidth(), image.getHeight());
            }
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static void drawPointPreview(GuiGraphics graphics, PointPreview preview,
                                         int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xFF0D151B);
        graphics.enableScissor(x, y, x + width, y + height);
        try {
            float scale = Math.max(width / (float) preview.width(), height / (float) preview.height());
            int drawWidth = Math.max(1, Math.round(preview.width() * scale));
            int drawHeight = Math.max(1, Math.round(preview.height() * scale));
            graphics.blit(preview.texture(), x + (width - drawWidth) / 2, y + (height - drawHeight) / 2,
                    drawWidth, drawHeight, 0, 0, preview.width(), preview.height(),
                    preview.width(), preview.height());
        } finally {
            graphics.disableScissor();
        }
        graphics.fill(x, y, x + width, y + height, 0x88000000);
        graphics.fill(x, y, x + width, y + 3, 0x99000000);
        graphics.fill(x, y + height - 3, x + width, y + height, 0x99000000);
    }

    private static void drawPointFallback(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xFF0D151B);
        for (int gridX = x + 10; gridX < x + width - 6; gridX += 14) {
            graphics.fill(gridX, y + 2, gridX + 1, y + height - 2, 0x18FFFFFF);
        }
        for (int gridY = y + 8; gridY < y + height - 4; gridY += 10) {
            graphics.fill(x + 2, gridY, x + width - 2, gridY + 1, 0x18FFFFFF);
        }
        int centerX = x + width / 2;
        int centerY = y + height / 2;
        graphics.fill(centerX - 24, centerY - 7, centerX + 24, centerY + 7, 0x553B82F6);
        graphics.fill(centerX - 22, centerY - 5, centerX + 22, centerY + 5, 0x7740C4FF);
        graphics.fill(x, y, x + width, y + 3, 0x99000000);
        graphics.fill(x, y + height - 3, x + width, y + height, 0x99000000);
        graphics.fill(x, y, x + width, y + height, 0x44000000);
    }

    private static final class ClassCardButton extends DarkButton {
        private final ItemStack icon;
        private final TextureCrop texture;
        private final boolean selected;
        private final List<Component> tooltipLines;

        private ClassCardButton(int x, int y, MatchSnapshot.ClassView view, boolean selected, OnPress onPress) {
            super(x, y, CLASS_CARD_SIZE, CLASS_CARD_SIZE, Component.empty(), onPress);
            this.icon = iconStack(view.icon());
            this.texture = switch (view.iconRender()) {
                case "hud" -> gunHud(icon);
                case "png" -> pngIcon(view.iconTexture());
                default -> null;
            };
            this.selected = selected;
            this.tooltipLines = classTooltip(view);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHoveredOrFocused();
            int background = !active ? 0xC8121922
                    : selected ? 0xE022324A
                    : hovered ? SFGameUi.HOVER : 0xD8151F2D;
            int border = selected ? SFGameUi.ACCENT : hovered && active ? SFGameUi.BORDER_BRIGHT : SFGameUi.BORDER;
            graphics.fill(getX(), getY(), getX() + width, getY() + height, background);
            graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + 2, 0x28FFFFFF);
            graphics.fill(getX() + 4, getY() + height - 5, getX() + width - 4, getY() + height - 3, 0x30F4C453);
            SFGameUi.outline(graphics, getX(), getY(), getX() + width, getY() + height, border);
            renderIcon(graphics, icon, texture, getX() + 6, getY() + 6, 32);
            if (selected) {
                graphics.fill(getX(), getY(), getX() + width, getY() + 2, SFGameUi.ACCENT);
                graphics.fill(getX(), getY(), getX() + 2, getY() + height, SFGameUi.ACCENT);
                graphics.fill(getX() + width - 2, getY(), getX() + width, getY() + height, SFGameUi.ACCENT);
                graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, SFGameUi.ACCENT);
            } else if (hovered && active) {
                graphics.fill(getX(), getY() + height - 2, getX() + width, getY() + height, 0x88F4C453);
            }
        }
    }

    private static final class TallCardButton extends DarkButton {
        private final ItemStack icon;
        private final String name;
        private final Component detail;
        private final List<Component> tooltipLines;
        private boolean clipped;
        private int clipLeft;
        private int clipTop;
        private int clipRight;
        private int clipBottom;

        private TallCardButton(int x, int y, String icon, String name, Component detail,
                               List<Component> tooltipLines, OnPress onPress) {
            super(x, y, TALL_CARD_WIDTH, TALL_CARD_HEIGHT, Component.empty(), onPress);
            this.icon = iconStack(icon);
            this.name = name;
            this.detail = detail;
            this.tooltipLines = tooltipLines;
        }
        TallCardButton clipTo(int left, int top, int right, int bottom) {
            clipped = true;
            clipLeft = left;
            clipTop = top;
            clipRight = right;
            clipBottom = bottom;
            return this;
        }

        static TallCardButton shop(int x, int y, MatchSnapshot.ShopView view, OnPress onPress) {
            return new TallCardButton(x, y, view.icon(), view.name(),
                    Component.translatable("sfgame.shop.price", view.price()).withStyle(net.minecraft.ChatFormatting.GOLD),
                    shopTooltip(view), onPress);
        }

        static TallCardButton supply(int x, int y, MatchSnapshot.SupplyView view, OnPress onPress) {
            return new TallCardButton(x, y, view.icon(), view.name(),
                    Component.translatable("sfgame.supply.quantity", view.quantity()).withStyle(net.minecraft.ChatFormatting.AQUA),
                    supplyTooltip(view), onPress);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (clipped) graphics.enableScissor(clipLeft, clipTop, clipRight, clipBottom);
            try {
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
                renderIcon(graphics, icon, null, getX() + 20, getY() + 6, 32);
                String displayName = Minecraft.getInstance().font.plainSubstrByWidth(name, TALL_CARD_WIDTH - 6);
                Component nameText = Component.translatable("sfgame.tooltip.name", displayName);
                graphics.drawCenteredString(Minecraft.getInstance().font, nameText,
                        getX() + width / 2, getY() + 52, SFGameText.colorOf(nameText));
                graphics.drawCenteredString(Minecraft.getInstance().font, detail,
                        getX() + width / 2, getY() + 68, SFGameText.colorOf(detail));
            } finally {
                if (clipped) graphics.disableScissor();
            }
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return super.isMouseOver(mouseX, mouseY) && (!clipped
                    || mouseX >= clipLeft && mouseX < clipRight
                    && mouseY >= clipTop && mouseY < clipBottom);
        }
    }
}
