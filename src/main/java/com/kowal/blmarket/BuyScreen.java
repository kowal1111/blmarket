package com.kowal.blmarket;

import com.kowal.blmarket.MarketApi.Lot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Purchase / Bid confirmation modal dialog styled directly after bl-modern.ru (.social-dialog.mk-cf-d).
 */
public class BuyScreen extends Screen {
    private final MarketScreen parent;
    private final Lot lot;
    private final ItemStack icon;
    private final String displayTitle;
    private final List<String> servers;
    private int serverIdx;

    private EditBox amount;
    private int boxX, boxY, boxW, boxH;
    private int closeX, closeY;
    private int sumX, sumY, sumW, sumH;
    private int inputBoxX, inputBoxY, inputBoxW;
    private final int[][] chipBounds = new int[4][4];
    private final long[] chipDeltas = {0, 100, 500, 1000};
    private final String[] chipLabels = {"Мин.", "+100", "+500", "+1к"};
    private int srvBtnX, srvBtnY, srvBtnW, srvBtnH;
    private int cancelX, cancelW, okX, okW, btnY, btnH;

    private String message = "";
    private boolean error;
    private boolean busy;

    public BuyScreen(MarketScreen parent, Lot lot, ItemStack icon, List<String> servers, String defaultServer) {
        super(Component.literal(lot.isAuction() ? "Подтвердите ставку" : "Подтвердите покупку"));
        this.parent = parent;
        this.lot = lot;
        this.icon = icon;
        this.displayTitle = MarketApi.displayName(lot, icon);
        this.servers = servers.isEmpty() ? List.of(lot.originServer()) : servers;
        this.serverIdx = Math.max(0, this.servers.indexOf(defaultServer));
    }

    private long minBid() {
        return lot.currentBid() != null ? lot.currentBid() + Session.minIncrement : Math.max(1, lot.startPrice());
    }

    private long cost() {
        if (!lot.isAuction()) return lot.price();
        if (amount == null) return minBid();
        try {
            return Long.parseLong(amount.getValue().trim());
        } catch (Exception e) {
            return -1;
        }
    }

    @Override
    protected void init() {
        if (parent != null) {
            parent.syncSizeIfNeeded(minecraft, width, height);
        }
        String prevVal = amount != null ? amount.getValue() : String.valueOf(minBid());
        clearWidgets();

        boxW = Math.min(284, width - 20);
        boxH = lot.isAuction() ? 236 : 194;
        boxX = (width - boxW) / 2;
        boxY = Math.max(8, (height - boxH) / 2);

        closeX = boxX + boxW - 24;
        closeY = boxY + 10;

        sumX = boxX + 12;
        sumY = boxY + 46;
        sumW = boxW - 24;
        sumH = lot.isAuction() ? 58 : 42;

        if (lot.isAuction()) {
            inputBoxW = 112;
            inputBoxX = sumX + 8;
            inputBoxY = sumY + 34;

            amount = new EditBox(font, inputBoxX + 14, inputBoxY + 5, inputBoxW - 20, 10, Component.literal("Ставка"));
            amount.setBordered(false);
            amount.setFilter(s -> s.matches("\\d{0,12}"));
            amount.setTextColor(Theme.GOLD);
            amount.setValue(prevVal);
            addRenderableWidget(amount);
            setInitialFocus(amount);

            int cx = inputBoxX + inputBoxW + 5;
            int availW = (sumX + sumW - 8) - cx;
            int cw = Math.max(24, (availW - 9) / 4);
            for (int i = 0; i < 4; i++) {
                chipBounds[i][0] = cx + i * (cw + 3);
                chipBounds[i][1] = inputBoxY + 1;
                chipBounds[i][2] = cw;
                chipBounds[i][3] = 16;
            }
        }

        int rowsStart = sumY + sumH + 8;
        int srvRowY = lot.isAuction() ? rowsStart + 32 : rowsStart + 16;
        srvBtnW = Math.min(138, boxW / 2 + 12);
        srvBtnH = 14;
        srvBtnX = boxX + boxW - 12 - srvBtnW;
        srvBtnY = srvRowY - 2;

        btnH = 18;
        btnY = boxY + boxH - 28;
        int totalBtnW = boxW - 24;
        cancelW = (int) (totalBtnW * 0.37f);
        okW = totalBtnW - 6 - cancelW;
        cancelX = boxX + 12;
        okX = cancelX + cancelW + 6;
    }

    @Override
    public void tick() {
        super.tick();
        if (parent != null) parent.tick();
        if (amount != null) amount.tick();
    }

    private void confirm() {
        if (busy) return;
        long c = cost();
        if (lot.isAuction()) {
            long min = minBid();
            if (c < min) {
                message = "Минимальная ставка: " + MarketScreen.money(min) + " рын. монет";
                error = true;
                return;
            }
        }
        if (Session.balance != null && c > Session.balance) {
            message = "Недостаточно рыночных монет на балансе";
            error = true;
            return;
        }

        String target = servers.get(serverIdx);
        busy = true;
        message = "Отправка запроса…";
        error = false;
        Theme.playClick();

        var future = lot.isAuction() ? MarketApi.bid(lot.id(), c, target) : MarketApi.buy(lot.id(), target);
        future.whenComplete((r, t) -> Minecraft.getInstance().execute(() -> {
            busy = false;
            if (t != null) {
                message = "Нет связи с сайтом: " + Session.rootMessage(t);
                error = true;
                return;
            }
            if (r.json().has("market_balance") && !r.json().get("market_balance").isJsonNull()) {
                Session.balance = r.json().get("market_balance").getAsLong();
            }
            if (r.ok()) {
                String okMsg = r.message(lot.isAuction()
                        ? "Ставка " + MarketScreen.money(c) + " мон. принята!"
                        : "Куплено! Доставка на " + MarketScreen.shortServerLabel(target));
                parent.afterDeal(lot, okMsg);
                minecraft.setScreen(parent);
            } else {
                String m = r.message("Ошибка (HTTP " + r.status() + ")");
                if (m.contains("Требуется вход")) {
                    Session.user = null;
                    minecraft.setScreen(new LoginScreen(this));
                    return;
                }
                message = m;
                error = true;
            }
        }));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (parent != null) {
            parent.syncSizeIfNeeded(minecraft, width, height);
            parent.renderAsModalBackground(g, pt);
        } else {
            Theme.renderBackdrop(g, width, height, mx, my);
        }

        // Elevate modal above all background 3D item icons (which render around z = 150)
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);

        // Dark modal backdrop (.social-modal.mk-cf) + drifting foreground crystals behind dialog card
        g.fill(0, 0, width, height, Theme.MODAL_VEIL);
        Theme.renderModalForegroundSnow(g, width, height);

        // Modal dialog box (.social-dialog.mk-cf-d: #101a29)
        Theme.drawShadow(g, boxX, boxY, boxW, boxH);
        Theme.drawRoundedBox(g, boxX, boxY, boxW, boxH, Theme.MODAL_BG, Theme.BORDER_HOVER);
        Theme.drawSnowCap(g, boxX, boxY, boxW, lot.id() + 901, true);
        Theme.renderGarland(g, boxX + 6, boxX + boxW - 6, boxY + 41);

        // Header (.social-dialog-head): Gold-tinted 30x30 icon box + Title + Item subtitle + Close ×
        Theme.drawRoundedBox(g, boxX + 12, boxY + 9, 28, 28, 0x1CF5CC00, 0x50F5CC00);
        Theme.renderScaledItem(g, icon, boxX + 12, boxY + 9, 28, 1.25f);

        g.drawString(font, title, boxX + 46, boxY + 11, Theme.TEXT_WHITE, false);
        String subItem = font.plainSubstrByWidth(displayTitle, boxW - 88)
                + (lot.count() > 1 ? " ×" + lot.count() : "");
        g.drawString(font, subItem, boxX + 46, boxY + 23, Theme.TEXT_PRIMARY, false);

        boolean closeHov = Theme.inside(mx, my, closeX, closeY, 14, 14);
        Theme.drawRoundedBox(g, closeX, closeY, 14, 14,
                closeHov ? Theme.PILL_HOVER : Theme.PILL_BG,
                closeHov ? Theme.BORDER_HOVER : Theme.BORDER);
        g.drawCenteredString(font, "×", closeX + 7, closeY + 3, closeHov ? Theme.TEXT_WHITE : Theme.TEXT_MUTED);

        g.fill(boxX + 1, boxY + 41, boxX + boxW - 1, boxY + 42, Theme.BORDER);

        // Gold Price / Bid Summary Box (.mk-cf-sum)
        Theme.drawGradientRoundedBox(g, sumX, sumY, sumW, sumH, Theme.GOLD_TINT_TOP, Theme.GOLD_TINT_BOT, Theme.BORDER_AUCT);
        String cap = lot.isAuction() ? "ВАША СТАВКА (МИН. " + MarketScreen.money(minBid()) + ")" : "ЦЕНА ЛОТА";
        g.drawCenteredString(font, cap, boxX + boxW / 2, sumY + 5, Theme.GOLD_DARK);

        long c = cost();
        if (!lot.isAuction()) {
            String bigNum = MarketScreen.money(lot.price()) + " рын. монет";
            Theme.drawScaledCenteredString(g, font, bigNum, boxX + boxW / 2, sumY + 19, 1.35f, Theme.GOLD);
        } else {
            String preview = (c > 0 ? MarketScreen.money(c) : "—") + " рын. монет";
            g.drawCenteredString(font, preview, boxX + boxW / 2, sumY + 18, Theme.GOLD);

            boolean inpFoc = amount != null && amount.isFocused();
            Theme.drawRoundedBox(g, inputBoxX, inputBoxY, inputBoxW, 18, Theme.WELL_BG,
                    inpFoc ? Theme.BORDER_GOLD : Theme.BORDER);
            g.drawString(font, "⛃", inputBoxX + 5, inputBoxY + 5, Theme.GOLD, false);

            for (int i = 0; i < 4; i++) {
                int[] b = chipBounds[i];
                boolean chHov = Theme.inside(mx, my, b[0], b[1], b[2], b[3]);
                Theme.drawGhostButton(g, font, b[0], b[1], b[2], b[3], chipLabels[i], chHov, false, true, false, 0);
            }
        }

        // Key-Value Detail Rows (dl.mk-cf-rows)
        int ry = sumY + sumH + 8;
        drawDetailRow(g, ry, "Продавец", lot.seller(), Theme.TEXT_WHITE, true);
        ry += 16;

        if (lot.isAuction()) {
            String curBid = (lot.currentBid() != null ? MarketScreen.money(lot.currentBid()) + " мон." : "нет ставок")
                    + " · ◷ " + MarketScreen.timeLeft(lot.endsIn());
            drawDetailRow(g, ry, "Сейчас / До конца", curBid, Theme.BLUE, true);
            ry += 16;
        }

        // Delivery server row with interactive selector
        g.drawString(font, lot.isAuction() ? "Доставка при победе" : "Сервер доставки", boxX + 14, ry + 1, Theme.TEXT_MUTED, false);
        String srvName = MarketScreen.shortServerLabel(servers.get(serverIdx));
        boolean srvHov = Theme.inside(mx, my, srvBtnX, srvBtnY, srvBtnW, srvBtnH);
        if (servers.size() > 1) {
            Theme.drawSelectButton(g, font, srvBtnX, srvBtnY, srvBtnW, srvBtnH, srvName, srvHov, false, true);
        } else {
            Theme.drawRoundedBox(g, srvBtnX, srvBtnY, srvBtnW, srvBtnH, Theme.WELL_BG, Theme.BORDER);
            g.drawCenteredString(font, srvName, srvBtnX + srvBtnW / 2, srvBtnY + 3, Theme.TEXT_WHITE);
        }
        g.fill(boxX + 14, ry + 13, boxX + boxW - 14, ry + 14, Theme.BORDER);
        ry += 16;

        // Balance after row
        Long bal = Session.balance;
        if (bal != null) {
            long after = bal - Math.max(0, c);
            String val = MarketScreen.money(bal) + (c > 0 ? " → " + MarketScreen.money(after) + " мон." : " мон.");
            drawDetailRow(g, ry, "Баланс после", val, after < 0 ? Theme.RED : Theme.GREEN, false);
        } else {
            drawDetailRow(g, ry, "Аккаунт", Session.user == null ? "—" : Session.user, Theme.TEXT_PRIMARY, false);
        }
        ry += 16;

        // Info / Error Banner (.mk-cf-note)
        int noteW = boxW - 24;
        if (!message.isEmpty()) {
            int nBg = error ? Theme.RED_BG : Theme.BLUE_BG;
            int nBd = error ? Theme.RED_BORDER : Theme.BLUE_BORDER;
            int nFg = error ? Theme.RED : Theme.TEXT_PRIMARY;
            Theme.drawRoundedBox(g, boxX + 12, ry, noteW, 16, nBg, nBd);
            g.drawCenteredString(font, font.plainSubstrByWidth(message, noteW - 10), boxX + boxW / 2, ry + 4, nFg);
        } else {
            Theme.drawRoundedBox(g, boxX + 12, ry, noteW, 16, Theme.BLUE_BG, Theme.BLUE_BORDER);
            g.drawCenteredString(font, "ℹ Предмет придёт в игру на выбранный сервер", boxX + boxW / 2, ry + 4, 0xFFB9D6EE);
        }

        // Footer Buttons (.mk-cf-btns: 1fr : 1.6fr)
        Theme.drawGhostButton(g, font, cancelX, btnY, cancelW, btnH, "Отмена",
                Theme.inside(mx, my, cancelX, btnY, cancelW, btnH), false, true, false, 0);

        boolean canSubmit = !busy && (!lot.isAuction() || c >= minBid());
        String ctaText = busy ? "Отправка…" : (lot.isAuction()
                ? "Поставить " + (c > 0 ? MarketScreen.money(c) : "")
                : "Купить за " + MarketScreen.money(lot.price()));
        Theme.drawActionButton(g, font, okX, btnY, okW, btnH, ctaText,
                Theme.inside(mx, my, okX, btnY, okW, btnH), canSubmit, lot.isAuction(), false, lot.id());

        // Render borderless EditBox text at z = +300
        super.render(g, mx, my, pt);

        g.pose().popPose();
    }

    private void drawDetailRow(GuiGraphics g, int y, String label, String value, int valColor, boolean divider) {
        g.drawString(font, label, boxX + 14, y + 1, Theme.TEXT_MUTED, false);
        String fit = font.plainSubstrByWidth(value, Math.max(30, boxW - 36 - font.width(label)));
        g.drawString(font, fit, boxX + boxW - 14 - font.width(fit), y + 1, valColor, false);
        if (divider) {
            g.fill(boxX + 14, y + 13, boxX + boxW - 14, y + 14, Theme.BORDER);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (Theme.inside(mx, my, closeX, closeY, 14, 14) || Theme.inside(mx, my, cancelX, btnY, cancelW, btnH)) {
                Theme.playClick();
                onClose();
                return true;
            }
            if (servers.size() > 1 && Theme.inside(mx, my, srvBtnX, srvBtnY, srvBtnW, srvBtnH)) {
                Theme.playClick();
                serverIdx = (serverIdx + 1) % servers.size();
                return true;
            }
            if (lot.isAuction()) {
                for (int i = 0; i < 4; i++) {
                    int[] b = chipBounds[i];
                    if (Theme.inside(mx, my, b[0], b[1], b[2], b[3])) {
                        Theme.playClick();
                        long base = Math.max(minBid(), cost());
                        long nextVal = i == 0 ? minBid() : base + chipDeltas[i];
                        amount.setValue(String.valueOf(nextVal));
                        error = false;
                        message = "";
                        return true;
                    }
                }
                if (Theme.inside(mx, my, inputBoxX, inputBoxY, inputBoxW, 18) && amount != null) {
                    super.mouseClicked(mx, my, button);
                    amount.setFocused(true);
                    setFocused(amount);
                    return true;
                }
            }
            if (Theme.inside(mx, my, okX, btnY, okW, btnH)) {
                confirm();
                return true;
            }
            // Clicking outside the modal closes it cleanly
            if (!Theme.inside(mx, my, boxX, boxY, boxW, boxH)) {
                Theme.playClick();
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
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
