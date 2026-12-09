package com.kowal.blmarket;

import com.kowal.blmarket.MarketApi.BidEntry;
import com.kowal.blmarket.MarketApi.ChatMessage;
import com.kowal.blmarket.MarketApi.Lot;
import com.kowal.blmarket.MarketApi.PriceHistory;
import com.kowal.blmarket.MarketApi.PricePoint;
import com.kowal.blmarket.MarketApi.PriceSummary;
import com.kowal.blmarket.MarketApi.RecentDeal;
import com.kowal.blmarket.MarketApi.SimilarItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * In-game Lot Detail, Seller Description / Lot Chat, Auction Bids & 90-Day Price Analytics modal
 * recreating bl-modern.ru's "Цены и чат" / "Ставки и чат" (.mk-modal / .mk-mbox).
 */
public class LotDetailScreen extends Screen {
    private final MarketScreen parent;
    private final String pack;
    private Lot lot;
    private String lotStatus = "active";
    private final ItemStack icon;
    private String displayTitle;
    private final List<String> deliveryServers;
    private final String defaultTargetServer;

    private List<BidEntry> bids = new ArrayList<>();
    private List<ChatMessage> chat = new ArrayList<>();
    private PriceHistory history;
    private boolean loadingLot = true;
    private boolean loadingHistory = true;
    private String chatError = "";
    private boolean sendingChat;
    private boolean armedCancel;
    private long armedCancelUntilMs;
    private boolean cancelling;
    private int pollTicks;

    // Layout coordinates
    private int boxX, boxY, boxW, boxH;
    private int headH, topY, topH, midX, histY, histH;
    private int closeX, closeY, quickBuyX, quickBuyW, quickBuyY;
    private int bidsTop, bidsBot;
    private int chatTop, chatBot, chatBarX, chatBarY, chatBarW, sendBtnX, sendBtnW;
    private int chartTop, chartH, plotLeft, plotRight, plotTop, plotBot;
    private int recTop, recBot;

    private EditBox chatInput;
    private double bidsScroll, chatScroll, recScroll;
    private int maxBidsScroll, maxChatScroll, maxRecScroll;

    public LotDetailScreen(MarketScreen parent, Lot lot, String pack, List<String> deliveryServers, String defaultTargetServer) {
        super(Component.literal("Описание, цены и чат лота"));
        this.parent = parent;
        this.lot = lot;
        this.pack = pack;
        this.icon = MarketScreen.icon(lot.itemKey());
        this.displayTitle = MarketApi.displayName(lot, this.icon);
        this.deliveryServers = deliveryServers;
        this.defaultTargetServer = defaultTargetServer;
    }

    private boolean isMine() {
        String u = Session.user;
        return u != null && u.equalsIgnoreCase(lot.seller());
    }

    @Override
    protected void init() {
        if (parent != null) {
            parent.syncSizeIfNeeded(minecraft, width, height);
        }
        String prevMsg = chatInput != null ? chatInput.getValue() : "";
        boolean wasFocused = chatInput != null && chatInput.isFocused();
        clearWidgets();

        computeLayout();

        if (Session.loggedIn()) {
            chatInput = new EditBox(font, chatBarX + 6, chatBarY + 4, Math.max(30, chatBarW - 12), 10,
                    Component.literal("Написать по лоту"));
            chatInput.setBordered(false);
            chatInput.setMaxLength(500);
            chatInput.setTextColor(Theme.TEXT_WHITE);
            chatInput.setValue(prevMsg);
            addRenderableWidget(chatInput);
            if (wasFocused) setFocused(chatInput);
        } else {
            chatInput = null;
        }

        if (loadingLot && chat.isEmpty() && bids.isEmpty()) {
            fetchLot(false);
        }
        if (loadingHistory && history == null) {
            fetchHistory();
        }
    }

    private void computeLayout() {
        boxW = Math.min(448, width - 16);
        boxH = Math.min(352, height - 12);
        boxX = (width - boxW) / 2;
        boxY = Math.max(6, (height - boxH) / 2);

        headH = 38;
        closeX = boxX + boxW - 24;
        closeY = boxY + 11;

        quickBuyW = isMine()
                ? 76
                : (lot.isAuction() ? 64 : Math.min(110, font.width("Купить · " + MarketScreen.money(lot.price())) + 16));
        quickBuyX = closeX - 6 - quickBuyW;
        quickBuyY = boxY + 11;

        int remH = boxH - headH;
        topY = boxY + headH;
        topH = Math.max(96, (int) (remH * 0.44f));
        midX = boxX + (int) (boxW * 0.41f);

        bidsTop = topY + 30;
        bidsBot = topY + topH - 5;

        chatTop = topY + 19;
        chatBot = topY + topH - 23;
        sendBtnW = 22;
        sendBtnX = boxX + boxW - 8 - sendBtnW;
        chatBarX = midX + 8;
        chatBarY = topY + topH - 20;
        chatBarW = sendBtnX - 4 - chatBarX;

        histY = topY + topH;
        histH = (boxY + boxH) - histY;

        chartTop = histY + 28;
        int availBelowHeader = Math.max(54, histH - 33);
        chartH = Math.max(38, (int) (availBelowHeader * 0.58f));
        plotLeft = boxX + 44;
        plotRight = boxX + boxW - 12;
        plotTop = chartTop + 3;
        plotBot = chartTop + chartH - 11;

        recTop = chartTop + chartH + 2;
        recBot = boxY + boxH - 5;
    }

    private void fetchLot(boolean scrollToBottomAfter) {
        MarketApi.lotDetails(lot.id(), lot).whenComplete((det, err) -> Minecraft.getInstance().execute(() -> {
            loadingLot = false;
            if (det != null) {
                lot = det.lot();
                lotStatus = det.status();
                displayTitle = MarketApi.displayName(lot, icon);
                bids = det.bids();
                chat = det.chat();
                computeLayout();
                if (scrollToBottomAfter) {
                    chatScroll = 99999;
                }
            }
        }));
    }

    private void fetchHistory() {
        MarketApi.priceHistory(lot.itemKey(), pack).whenComplete((h, err) -> Minecraft.getInstance().execute(() -> {
            loadingHistory = false;
            if (h != null) {
                history = h;
            }
        }));
    }

    private void submitChat() {
        if (sendingChat || chatInput == null || !Session.loggedIn()) return;
        String text = chatInput.getValue().trim();
        if (text.isEmpty()) return;

        sendingChat = true;
        chatError = "";
        Theme.playClick();

        MarketApi.sendLotChat(lot.id(), text).whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
            sendingChat = false;
            if (err != null) {
                chatError = "Ошибка сети";
                return;
            }
            if (res.ok()) {
                chatInput.setValue("");
                fetchLot(true);
            } else {
                chatError = res.message("Не удалось отправить");
            }
        }));
    }

    @Override
    public void tick() {
        super.tick();
        if (chatInput != null) chatInput.tick();
        pollTicks++;
        if (pollTicks % 140 == 0 && !sendingChat) { // refresh chat & bids every 7s, matching bl-modern.ru
            fetchLot(false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (parent != null) {
            parent.syncSizeIfNeeded(minecraft, width, height);
            parent.renderAsModalBackground(g, pt);
        } else {
            Theme.renderBackdrop(g, width, height, mx, my);
        }

        // Rebuild chat widget if user just logged in from child LoginScreen
        if (Session.loggedIn() && chatInput == null) {
            init(minecraft, width, height);
        }

        g.pose().pushPose();
        g.pose().translate(0, 0, 300);

        g.fill(0, 0, width, height, Theme.MODAL_VEIL);
        Theme.renderModalForegroundSnow(g, width, height);

        // Main .mk-mbox container (#101a29)
        Theme.drawShadow(g, boxX, boxY, boxW, boxH);
        Theme.drawGradientRoundedBox(g, boxX, boxY, boxW, boxH, 0xFF111C2C, 0xFF0D1623, Theme.BORDER_HOVER);
        Theme.drawSnowCap(g, boxX, boxY, boxW, lot.id() + 555, true);
        Theme.renderGarland(g, boxX + 8, boxX + boxW - 8, boxY + headH);

        // 1. Header (.mk-mhead)
        renderHeader(g, mx, my);

        // 2. Top 2-Column Body (.mk-mbody: Left = Ставки, Right = Чат лота / Описание)
        g.fill(boxX + 1, topY, boxX + boxW - 1, topY + 1, Theme.BORDER);
        g.fill(midX, topY + 1, midX + 1, histY, Theme.BORDER);
        renderBidsColumn(g, mx, my);
        renderChatColumn(g, mx, my);

        // 3. Bottom Analytics Section (.mk-hist: 90-Day Price History Chart + Recent Deals)
        g.fill(boxX + 1, histY, boxX + boxW - 1, histY + 1, Theme.BORDER);
        List<Component> chartTip = renderHistorySection(g, mx, my);

        // Render borderless chatInput EditBox at z = +300
        super.render(g, mx, my, pt);

        // Tooltips (ItemStack hover or Interactive Chart Point hover)
        if (Theme.inside(mx, my, boxX + 10, boxY + 5, 28, 28)) {
            g.renderTooltip(font, icon, mx, my);
        } else if (chartTip != null) {
            g.renderTooltip(font, chartTip, Optional.empty(), mx, my);
        }

        g.pose().popPose();
    }

    private void renderHeader(GuiGraphics g, int mx, int my) {
        Theme.drawRoundedBox(g, boxX + 10, boxY + 5, 28, 28, Theme.WELL_BG,
                lot.isAuction() ? Theme.BORDER_AUCT : Theme.BORDER_HOVER);
        Theme.renderScaledItem(g, icon, boxX + 10, boxY + 5, 28, 1.25f);

        boolean activeLot = "active".equalsIgnoreCase(lotStatus);
        boolean canQuickAction = activeLot;
        int rightLimit = canQuickAction ? (quickBuyX - 8) : (closeX - 8);
        int maxTitleW = Math.max(40, rightLimit - (boxX + 44) - (lot.count() > 1 ? font.width(" ×" + lot.count()) : 0));
        String fitTitle = font.plainSubstrByWidth(displayTitle, maxTitleW);
        g.drawString(font, fitTitle, boxX + 44, boxY + 8, Theme.TEXT_WHITE, false);
        int afterTitleX = boxX + 44 + font.width(fitTitle);
        if (lot.count() > 1) {
            String cnt = " ×" + lot.count();
            g.drawString(font, cnt, afterTitleX, boxY + 8, Theme.BLUE, false);
            afterTitleX += font.width(cnt);
        }
        if (lot.freshness() != null && afterTitleX + 34 < rightLimit) {
            int f = lot.freshness();
            int fBg = f >= 70 ? Theme.GREEN_BG : (f >= 35 ? Theme.ORANGE_BG : Theme.RED_BG);
            int fBd = f >= 70 ? Theme.GREEN_BORDER : (f >= 35 ? Theme.ORANGE_BORDER : Theme.RED_BORDER);
            int fFg = f >= 70 ? Theme.GREEN : (f >= 35 ? Theme.ORANGE : Theme.RED);
            Theme.drawBadge(g, font, afterTitleX + 5, boxY + 7, "свеж. " + f + "%", fBg, fBd, fFg);
        }

        String sub = lot.seller() + " · " + MarketScreen.serverLabel(lot.originServer())
                + (lot.isAuction() ? " · ◷ " + MarketScreen.timeLeft(lot.endsIn()) : "");
        g.drawString(font, font.plainSubstrByWidth(sub, Math.max(40, rightLimit - (boxX + 44))),
                boxX + 44, boxY + 21, Theme.TEXT_MUTED, false);

        if (canQuickAction) {
            if (isMine()) {
                boolean armed = armedCancel && System.currentTimeMillis() < armedCancelUntilMs;
                String lbl = cancelling ? "…" : (armed ? "Точно?" : "Снять лот");
                Theme.drawDangerButton(g, font, quickBuyX, quickBuyY, quickBuyW, 16, lbl,
                        Theme.inside(mx, my, quickBuyX, quickBuyY, quickBuyW, 16), armed, !cancelling, lot.id());
            } else {
                String qbLabel = lot.isAuction() ? "Ставка" : ("Купить · " + MarketScreen.money(lot.price()));
                Theme.drawActionButton(g, font, quickBuyX, quickBuyY, quickBuyW, 16, qbLabel,
                        Theme.inside(mx, my, quickBuyX, quickBuyY, quickBuyW, 16), true, lot.isAuction(), false, lot.id());
            }
        }

        boolean closeHov = Theme.inside(mx, my, closeX, closeY, 16, 16);
        Theme.drawGhostButton(g, font, closeX, closeY, 16, 16, "×", closeHov, false, true, false, 991);
    }

    private void renderBidsColumn(GuiGraphics g, int mx, int my) {
        int colX = boxX + 10;
        int colW = midX - boxX - 18;

        g.drawString(font, "🔨 Ставки", colX, topY + 6, Theme.TEXT_WHITE, false);

        // Current price / bid state
        int stateY = topY + 18;
        if (!lot.isAuction()) {
            g.drawString(font, "Цена: ", colX, stateY, Theme.TEXT_MUTED, false);
            g.drawString(font, MarketScreen.money(lot.price()) + " мон.",
                    colX + font.width("Цена: "), stateY, Theme.GOLD, false);
        } else if (lot.currentBid() != null) {
            String p = MarketScreen.money(lot.currentBid());
            g.drawString(font, "Лидер: ", colX, stateY, Theme.TEXT_MUTED, false);
            g.drawString(font, font.plainSubstrByWidth(p + " · " + lot.topBidder(), Math.max(20, colW - 38)),
                    colX + font.width("Лидер: "), stateY, Theme.GOLD, false);
        } else {
            g.drawString(font, "Старт: ", colX, stateY, Theme.TEXT_MUTED, false);
            g.drawString(font, MarketScreen.money(lot.startPrice()) + " · ставок нет",
                    colX + font.width("Старт: "), stateY, Theme.GOLD, false);
        }

        int viewH = Math.max(10, bidsBot - bidsTop);
        int rowH = 14;
        maxBidsScroll = Math.max(0, bids.size() * rowH - viewH);
        bidsScroll = Math.max(0, Math.min(maxBidsScroll, bidsScroll));

        if (bids.isEmpty()) {
            g.drawString(font, loadingLot ? "Загрузка…" : "Ставок пока нет.", colX, bidsTop + 3, Theme.TEXT_MUTED, false);
            if (!lot.createdAt().isEmpty() && bidsTop + 20 < bidsBot) {
                g.drawString(font, "Лот #" + lot.id() + " · " + MarketScreen.date(lot.createdAt()),
                        colX, bidsTop + 17, Theme.TEXT_FAINT, false);
            }
            return;
        }

        g.enableScissor(colX - 2, bidsTop, midX - 2, bidsBot);
        for (int i = 0; i < bids.size(); i++) {
            int ry = bidsTop + i * rowH - (int) Math.round(bidsScroll);
            if (ry + rowH < bidsTop || ry > bidsBot) continue;
            BidEntry b = bids.get(i);
            boolean lead = i == 0;
            String amt = MarketScreen.money(b.amount());
            int amtW = font.width(amt);
            String prefix = lead ? "👑 " : "";
            String who = font.plainSubstrByWidth(prefix + b.bidder(), Math.max(16, colW - amtW - 8));
            g.drawString(font, who, colX, ry + 2, lead ? Theme.GOLD : Theme.TEXT_PRIMARY, false);
            g.drawString(font, amt, colX + colW - amtW, ry + 2, Theme.GOLD, false);
            g.fill(colX, ry + rowH - 1, colX + colW, ry + rowH, 0x10FFFFFF);
        }
        g.disableScissor();
    }

    private void renderChatColumn(GuiGraphics g, int mx, int my) {
        int colX = midX + 8;
        int colW = (boxX + boxW - 8) - colX;

        g.drawString(font, "💬 Чат лота", colX, topY + 6, Theme.TEXT_WHITE, false);
        if (!chatError.isEmpty()) {
            String fitErr = font.plainSubstrByWidth(chatError, Math.max(30, colW - 76));
            g.drawString(font, fitErr, colX + colW - font.width(fitErr), topY + 6, Theme.RED, false);
        }

        // Pre-wrap messages to compute scroll height cleanly
        record WrappedMsg(ChatMessage msg, boolean isSeller, List<FormattedCharSequence> lines, int height) {}
        List<WrappedMsg> wrapped = new ArrayList<>();
        int totalH = 0;
        int wrapW = Math.max(40, colW - 6);
        for (ChatMessage m : chat) {
            boolean seller = m.author().equalsIgnoreCase(lot.seller());
            List<FormattedCharSequence> lines = font.split(Component.literal(m.body()), wrapW);
            int mh = 12 + lines.size() * 10 + 5;
            wrapped.add(new WrappedMsg(m, seller, lines, mh));
            totalH += mh;
        }

        int viewH = Math.max(10, chatBot - chatTop);
        maxChatScroll = Math.max(0, totalH - viewH);
        chatScroll = Math.max(0, Math.min(maxChatScroll, chatScroll));

        if (wrapped.isEmpty()) {
            g.drawString(font, loadingLot ? "Загрузка чата…" : "Сообщений и описания пока нет.",
                    colX, chatTop + 4, Theme.TEXT_MUTED, false);
            if (!loadingLot && chatTop + 18 < chatBot) {
                g.drawString(font, "Напишите первым вопрос продавцу!", colX, chatTop + 16, Theme.TEXT_FAINT, false);
            }
        } else {
            g.enableScissor(colX - 2, chatTop, boxX + boxW - 6, chatBot);
            int cy = chatTop - (int) Math.round(chatScroll);
            for (WrappedMsg wm : wrapped) {
                if (cy + wm.height() >= chatTop && cy <= chatBot) {
                    int ax = colX;
                    g.drawString(font, wm.msg().author(), ax, cy + 1, Theme.GOLD, false);
                    ax += font.width(wm.msg().author()) + 4;
                    if (wm.isSeller()) {
                        g.drawString(font, "[автор]", ax, cy + 1, Theme.BLUE, false);
                        ax += font.width("[автор]") + 4;
                    }
                    String ago = timeAgo(wm.msg().age());
                    if (ax + font.width(ago) < colX + colW) {
                        g.drawString(font, ago, ax, cy + 1, Theme.TEXT_FAINT, false);
                    }
                    int ly = cy + 12;
                    for (FormattedCharSequence line : wm.lines()) {
                        g.drawString(font, line, colX, ly, wm.isSeller() ? Theme.TEXT_WHITE : Theme.TEXT_PRIMARY, false);
                        ly += 10;
                    }
                    g.fill(colX, cy + wm.height() - 2, colX + colW - 2, cy + wm.height() - 1, 0x14FFFFFF);
                }
                cy += wm.height();
            }
            g.disableScissor();

            // Thin chat scrollbar if overflowing
            if (maxChatScroll > 0) {
                int barH = Math.max(10, viewH * viewH / Math.max(1, totalH));
                int barY = chatTop + (int) ((viewH - barH) * (chatScroll / maxChatScroll));
                g.fill(boxX + boxW - 5, chatTop, boxX + boxW - 3, chatBot, 0x30000000);
                g.fill(boxX + boxW - 5, barY, boxX + boxW - 3, barY + barH, Theme.BORDER_HOVER);
            }
        }

        // Bottom Chat Input Bar (#mkChatBar)
        if (Session.loggedIn() && chatInput != null) {
            boolean foc = chatInput.isFocused();
            boolean hov = Theme.inside(mx, my, chatBarX, chatBarY, chatBarW, 16);
            int topBd = foc ? Theme.BORDER_GOLD : (hov ? Theme.BORDER_HOVER : Theme.BORDER);
            int botBd = foc ? Theme.GOLD_DARK : Theme.BORDER;
            g.fillGradient(chatBarX + 1, chatBarY + 1, chatBarX + chatBarW - 1, chatBarY + 15, 0xFF080E18, 0xFF0C1522);
            Theme.drawBeveledRoundedBorder(g, chatBarX, chatBarY, chatBarW, 16, topBd, botBd);
            if (chatInput.getValue().isEmpty() && !foc) {
                g.drawString(font, font.plainSubstrByWidth("Написать по лоту…", Math.max(20, chatBarW - 14)),
                        chatBarX + 6, chatBarY + 4, Theme.TEXT_FAINT, false);
            }
            boolean canSend = !sendingChat && !chatInput.getValue().trim().isEmpty();
            Theme.drawGoldButton(g, font, sendBtnX, chatBarY, sendBtnW, 16, "➤",
                    Theme.inside(mx, my, sendBtnX, chatBarY, sendBtnW, 16), canSend, false, 811);
        } else {
            int fullW = (boxX + boxW - 8) - chatBarX;
            boolean hov = Theme.inside(mx, my, chatBarX, chatBarY, fullW, 16);
            Theme.drawGhostButton(g, font, chatBarX, chatBarY, fullW, 16,
                    "Войти в кабинет, чтобы писать в чат", hov, false, true, false, 812);
        }
    }

    private List<Component> renderHistorySection(GuiGraphics g, int mx, int my) {
        int hx = boxX + 10;
        g.drawString(font, "📈 История цен", hx, histY + 5, Theme.TEXT_WHITE, false);
        g.drawString(font, "за 90 дней, цена за штуку",
                hx + font.width("📈 История цен") + 6, histY + 5, Theme.TEXT_FAINT, false);

        if (loadingHistory) {
            g.drawString(font, "Загрузка аналитики цен…", hx, histY + 18, Theme.TEXT_MUTED, false);
            return null;
        }

        if (history == null || history.points().isEmpty() || history.summary() == null || history.summary().deals() == 0) {
            g.drawString(font, "За 90 дней этот предмет ещё не продавали.", hx, histY + 18, Theme.TEXT_MUTED, false);
            if (history != null && !history.similar().isEmpty()) {
                g.drawString(font, "Похожие продажи:", hx, histY + 32, Theme.TEXT_FAINT, false);
                int sy = histY + 44;
                for (int i = 0; i < Math.min(3, history.similar().size()) && sy + 10 < boxY + boxH - 4; i++) {
                    SimilarItem si = history.similar().get(i);
                    String line = "• " + MarketApi.stripCodes(si.itemName()) + " — сред. "
                            + MarketScreen.money(si.avg()) + " мон. (" + si.deals() + " сд.)";
                    g.drawString(font, font.plainSubstrByWidth(line, boxW - 24), hx, sy, Theme.TEXT_PRIMARY, false);
                    sy += 12;
                }
            }
            return null;
        }

        // Summary line (.mk-hsum)
        PriceSummary sm = history.summary();
        int sx = hx;
        String avgTxt = MarketScreen.money(sm.avg());
        g.drawString(font, avgTxt, sx, histY + 17, Theme.GOLD, false);
        sx += font.width(avgTxt);
        String midTxt = " в среднем · от " + MarketScreen.money(sm.min())
                + " до " + MarketScreen.money(sm.max()) + " · сделок " + sm.deals();
        g.drawString(font, midTxt, sx, histY + 17, Theme.TEXT_MUTED, false);
        sx += font.width(midTxt);
        if (sm.trend() != null && sm.trend() != 0 && sx + 36 < boxX + boxW - 8) {
            int tr = sm.trend();
            String trTxt = (tr > 0 ? " · ↗ +" : " · ↘ ") + tr + "%";
            g.drawString(font, trTxt, sx, histY + 17, tr > 0 ? Theme.GREEN : Theme.RED, false);
        }

        // Vector Line + Range Chart (.mk-chart)
        List<Component> hoverTip = renderPriceChart(g, history.points(), mx, my);

        // Recent Deals List (.mk-hlist)
        List<RecentDeal> rec = history.recent();
        int viewH = Math.max(8, recBot - recTop);
        int rowH = 12;
        maxRecScroll = Math.max(0, rec.size() * rowH - viewH);
        recScroll = Math.max(0, Math.min(maxRecScroll, recScroll));

        if (!rec.isEmpty() && viewH >= 10) {
            g.enableScissor(hx - 2, recTop, boxX + boxW - 8, recBot);
            for (int i = 0; i < rec.size(); i++) {
                int ry = recTop + i * rowH - (int) Math.round(recScroll);
                if (ry + rowH < recTop || ry > recBot) continue;
                RecentDeal d = rec.get(i);
                g.fill(hx, ry, boxX + boxW - 10, ry + 1, 0x10FFFFFF);

                String dt = formatDateOnly(d.soldAt());
                g.drawString(font, dt, hx, ry + 2, Theme.TEXT_MUTED, false);
                if (d.count() > 1) {
                    g.drawString(font, " ×" + d.count(), hx + font.width(dt), ry + 2, Theme.BLUE, false);
                }

                String unitNum = MarketScreen.money(d.unit());
                String unitLbl = " за шт";
                int cx = boxX + boxW / 2 - (font.width(unitNum) + font.width(unitLbl)) / 2;
                g.drawString(font, unitNum, cx, ry + 2, Theme.TEXT_WHITE, false);
                g.drawString(font, unitLbl, cx + font.width(unitNum), ry + 2, Theme.TEXT_MUTED, false);

                String totTxt = MarketScreen.money(d.total()) + " всего";
                g.drawString(font, totTxt, boxX + boxW - 12 - font.width(totTxt), ry + 2, Theme.TEXT_FAINT, false);
            }
            g.disableScissor();
        }

        return hoverTip;
    }

    private List<Component> renderPriceChart(GuiGraphics g, List<PricePoint> pts, int mx, int my) {
        int pw = Math.max(40, plotRight - plotLeft);
        int ph = Math.max(16, plotBot - plotTop);

        long maxV = 1;
        long minV = Long.MAX_VALUE;
        for (PricePoint p : pts) {
            maxV = Math.max(maxV, Math.max(p.max(), p.avg()));
            minV = Math.min(minV, Math.min(p.min(), p.avg()));
        }
        if (minV == Long.MAX_VALUE) minV = 0;
        long span = Math.max(1, maxV - minV);
        long midV = minV + span / 2;

        // Horizontal gridlines + Y-axis labels
        int midY = plotTop + ph / 2;
        g.fill(plotLeft, plotTop, plotRight, plotTop + 1, 0x16FFFFFF);
        g.fill(plotLeft, midY, plotRight, midY + 1, 0x12FFFFFF);
        g.fill(plotLeft, plotBot, plotRight, plotBot + 1, 0x1AFFFFFF);

        drawRightAligned(g, compactAxisNum(maxV), plotLeft - 4, plotTop - 3, Theme.TEXT_MUTED);
        if (ph >= 26) {
            drawRightAligned(g, compactAxisNum(midV), plotLeft - 4, midY - 3, Theme.TEXT_MUTED);
        }
        drawRightAligned(g, compactAxisNum(minV), plotLeft - 4, plotBot - 4, Theme.TEXT_MUTED);

        int n = pts.size();
        int[] xs = new int[n];
        int[] yAvgs = new int[n];
        int[] yMins = new int[n];
        int[] yMaxs = new int[n];
        for (int i = 0; i < n; i++) {
            PricePoint p = pts.get(i);
            xs[i] = n == 1 ? (plotLeft + pw / 2) : (plotLeft + i * (pw - 1) / (n - 1));
            yAvgs[i] = valToY(p.avg(), minV, span, plotTop, ph);
            yMins[i] = valToY(p.min(), minV, span, plotTop, ph);
            yMaxs[i] = valToY(p.max(), minV, span, plotTop, ph);
        }

        // Shaded min-max gold polygon band (matching bl-modern.ru SVG polygon)
        for (int i = 0; i < n - 1; i++) {
            int x0 = xs[i], x1 = xs[i + 1];
            int dx = Math.max(1, x1 - x0);
            for (int x = x0; x <= x1; x++) {
                float t = (float) (x - x0) / dx;
                int topBand = Math.round(yMaxs[i] + (yMaxs[i + 1] - yMaxs[i]) * t);
                int botBand = Math.round(yMins[i] + (yMins[i + 1] - yMins[i]) * t);
                int avgY = Math.round(yAvgs[i] + (yAvgs[i + 1] - yAvgs[i]) * t);
                if (botBand > topBand) {
                    g.fill(x, topBand, x + 1, botBand + 1, 0x20F5CC00);
                }
                if (plotBot > avgY) {
                    g.fill(x, avgY, x + 1, plotBot, 0x0CF5CC00);
                }
            }
        }

        // Crisp 2px gold polyline for daily average prices
        for (int i = 0; i < n - 1; i++) {
            drawChartSegment(g, xs[i], yAvgs[i], xs[i + 1], yAvgs[i + 1], Theme.GOLD);
        }

        // Interactive hover detection across the chart
        int hoverIdx = -1;
        if (Theme.inside(mx, my, plotLeft - 4, plotTop - 4, pw + 8, ph + 10)) {
            int bestDist = 9999;
            for (int i = 0; i < n; i++) {
                int d = Math.abs(mx - xs[i]);
                if (d < bestDist) {
                    bestDist = d;
                    hoverIdx = i;
                }
            }
        }

        if (hoverIdx >= 0) {
            int hx = xs[hoverIdx];
            g.fill(hx, plotTop, hx + 1, plotBot + 1, 0x44F5CC00);
        }

        // Data point nodes
        for (int i = 0; i < n; i++) {
            int px = xs[i], py = yAvgs[i];
            if (i == hoverIdx) {
                g.fill(px - 2, py - 2, px + 3, py + 3, 0x66F5CC00);
                g.fill(px - 1, py - 1, px + 2, py + 2, Theme.TEXT_WHITE);
            } else {
                g.fill(px - 1, py - 1, px + 2, py + 2, Theme.GOLD);
            }
        }

        // Start & End X-axis dates
        String dStart = formatDateOnly(pts.get(0).date());
        String dEnd = formatDateOnly(pts.get(n - 1).date());
        g.drawString(font, dStart, plotLeft, plotBot + 3, Theme.TEXT_FAINT, false);
        if (n > 1) {
            g.drawString(font, dEnd, plotRight - font.width(dEnd), plotBot + 3, Theme.TEXT_FAINT, false);
        }

        if (hoverIdx >= 0) {
            PricePoint hp = pts.get(hoverIdx);
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(formatDateOnly(hp.date())).withStyle(ChatFormatting.WHITE));
            tip.add(Component.literal("Средняя: " + MarketScreen.money(hp.avg()) + " мон./шт.").withStyle(ChatFormatting.YELLOW));
            if (hp.min() != hp.max()) {
                tip.add(Component.literal("От " + MarketScreen.money(hp.min()) + " до " + MarketScreen.money(hp.max()) + " мон.").withStyle(ChatFormatting.GRAY));
            }
            tip.add(Component.literal("Сделок за день: " + hp.deals()).withStyle(ChatFormatting.AQUA));
            return tip;
        }
        return null;
    }

    private static int valToY(long val, long minV, long span, int top, int h) {
        float norm = (float) (val - minV) / span;
        norm = Math.max(0f, Math.min(1f, norm));
        return top + Math.round((1f - norm) * (h - 1));
    }

    private static void drawChartSegment(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        if (steps == 0) {
            g.fill(x0, y0, x0 + 2, y0 + 2, color);
            return;
        }
        for (int s = 0; s <= steps; s++) {
            int px = x0 + Math.round((x1 - x0) * (s / (float) steps));
            int py = y0 + Math.round((y1 - y0) * (s / (float) steps));
            g.fill(px, py, px + 2, py + 1, color);
        }
    }

    private void drawRightAligned(GuiGraphics g, String text, int rightX, int y, int color) {
        g.drawString(font, text, rightX - font.width(text), y, color, false);
    }

    private static String compactAxisNum(long n) {
        if (n >= 1_000_000) return (n / 100_000 / 10.0) + "M";
        return String.valueOf(n);
    }

    private static String formatDateOnly(String iso) {
        if (iso == null || iso.length() < 10) return iso == null ? "" : iso;
        // "2026-12-08..." -> "08.12.2026"
        return iso.substring(8, 10) + "." + iso.substring(5, 7) + "." + iso.substring(0, 4);
    }

    private static String timeAgo(long ageSec) {
        if (ageSec < 60) return "только что";
        long m = ageSec / 60;
        if (m < 60) return m + " мин назад";
        long h = m / 60;
        if (h < 24) return h + " ч назад";
        return (h / 24) + " дн назад";
    }

    // ---- Input Handling ----

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (Theme.inside(mx, my, boxX, topY, midX - boxX, topH)) {
            bidsScroll = Math.max(0, Math.min(maxBidsScroll, bidsScroll - delta * 18));
            return true;
        }
        if (Theme.inside(mx, my, midX, topY, (boxX + boxW) - midX, topH)) {
            chatScroll = Math.max(0, Math.min(maxChatScroll, chatScroll - delta * 22));
            return true;
        }
        if (Theme.inside(mx, my, boxX, recTop, boxW, recBot - recTop)) {
            recScroll = Math.max(0, Math.min(maxRecScroll, recScroll - delta * 16));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);

        if (Theme.inside(mx, my, closeX, closeY, 16, 16)) {
            Theme.playClick();
            onClose();
            return true;
        }

        boolean activeLot = "active".equalsIgnoreCase(lotStatus);
        if (activeLot && Theme.inside(mx, my, quickBuyX, quickBuyY, quickBuyW, 16)) {
            Theme.playClick();
            if (isMine()) {
                if (cancelling) return true;
                long now = System.currentTimeMillis();
                if (armedCancel && now < armedCancelUntilMs) {
                    cancelling = true;
                    armedCancel = false;
                    MarketApi.cancelLot(lot.id()).whenComplete((r, t) -> Minecraft.getInstance().execute(() -> {
                        cancelling = false;
                        if (t != null) {
                            chatError = "Ошибка сети";
                            return;
                        }
                        if (r.ok()) {
                            parent.afterCancel(lot, r.message("Лот #" + lot.id() + " снят, предмет вернётся в игру"));
                            minecraft.setScreen(parent);
                        } else {
                            chatError = r.message("Не удалось снять");
                        }
                    }));
                } else {
                    armedCancel = true;
                    armedCancelUntilMs = now + 4000L;
                    chatError = "Нажми «Точно?» для снятия";
                }
            } else if (!Session.loggedIn()) {
                minecraft.setScreen(new LoginScreen(this));
            } else {
                minecraft.setScreen(new BuyScreen(parent, lot, icon, deliveryServers, defaultTargetServer));
            }
            return true;
        }

        if (Session.loggedIn() && chatInput != null) {
            if (Theme.inside(mx, my, sendBtnX, chatBarY, sendBtnW, 16)) {
                submitChat();
                return true;
            }
            if (Theme.inside(mx, my, chatBarX, chatBarY, chatBarW, 16)) {
                super.mouseClicked(mx, my, button);
                chatInput.setFocused(true);
                setFocused(chatInput);
                return true;
            } else {
                chatInput.setFocused(false);
                if (getFocused() == chatInput) setFocused(null);
            }
        } else {
            int fullW = (boxX + boxW - 8) - chatBarX;
            if (Theme.inside(mx, my, chatBarX, chatBarY, fullW, 16)) {
                Theme.playClick();
                minecraft.setScreen(new LoginScreen(this));
                return true;
            }
        }

        if (!Theme.inside(mx, my, boxX, boxY, boxW, boxH)) {
            Theme.playClick();
            onClose();
            return true;
        }

        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)
                && chatInput != null && chatInput.isFocused()) {
            submitChat();
            return true;
        }
        if ((chatInput == null || !chatInput.isFocused()) && BlMarket.OPEN_KEY.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
