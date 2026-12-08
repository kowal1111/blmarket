package com.kowal.blmarket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/**
 * Cabinet login modal styled after https://bl-modern.ru/player-cabinet (.panel.auth-wrap).
 * The password is sent only over HTTPS to bl-modern.ru and is never stored on disk.
 */
public class LoginScreen extends Screen {
    private final Screen parent;
    private EditBox nick, pass;
    private boolean showPass;

    private int boxX, boxY, boxW, boxH;
    private int closeX, closeY;
    private int nickBoxX, nickBoxY, fieldW;
    private int passBoxX, passBoxY, eyeBtnX;
    private int loginBtnX, loginBtnY, loginBtnW, cancelBtnX, cancelBtnW;

    private String message = "";
    private boolean error;
    private boolean busy;

    public LoginScreen(Screen parent) {
        super(Component.literal("Вход в кабинет BL-Modern"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        if (parent instanceof MarketScreen ms) {
            ms.syncSizeIfNeeded(minecraft, width, height);
        }
        String prevNick = nick != null ? nick.getValue() : Minecraft.getInstance().getUser().getName();
        String prevPass = pass != null ? pass.getValue() : "";
        clearWidgets();

        boxW = Math.min(256, width - 24);
        boxH = 192;
        boxX = (width - boxW) / 2;
        boxY = Math.max(10, (height - boxH) / 2);

        closeX = boxX + boxW - 24;
        closeY = boxY + 10;

        fieldW = boxW - 28;
        nickBoxX = boxX + 14;
        nickBoxY = boxY + 56;

        passBoxX = boxX + 14;
        passBoxY = boxY + 98;
        eyeBtnX = passBoxX + fieldW - 20;

        nick = new EditBox(font, nickBoxX + 7, nickBoxY + 5, fieldW - 14, 10, Component.literal("Ник"));
        nick.setBordered(false);
        nick.setMaxLength(32);
        nick.setTextColor(Theme.TEXT_WHITE);
        nick.setValue(prevNick);
        addRenderableWidget(nick);

        pass = new EditBox(font, passBoxX + 7, passBoxY + 5, fieldW - 30, 10, Component.literal("Пароль"));
        pass.setBordered(false);
        pass.setMaxLength(128);
        pass.setTextColor(Theme.TEXT_WHITE);
        pass.setValue(prevPass);
        updatePassFormatter();
        addRenderableWidget(pass);

        int btnY = boxY + boxH - 28;
        cancelBtnW = (int) (fieldW * 0.36f);
        loginBtnW = fieldW - 6 - cancelBtnW;
        cancelBtnX = boxX + 14;
        loginBtnX = cancelBtnX + cancelBtnW + 6;
        loginBtnY = btnY;

        setInitialFocus(pass);
    }

    private void updatePassFormatter() {
        if (pass == null) return;
        if (showPass) {
            pass.setFormatter((s, pos) -> FormattedCharSequence.forward(s, Style.EMPTY));
        } else {
            pass.setFormatter((s, pos) -> FormattedCharSequence.forward("•".repeat(s.length()), Style.EMPTY));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (parent instanceof MarketScreen ms) ms.tick();
        if (nick != null) nick.tick();
        if (pass != null) pass.tick();
    }

    private void submit() {
        if (busy) return;
        String n = nick.getValue().trim();
        String p = pass.getValue();
        if (n.isEmpty() || p.isEmpty()) {
            message = "Введите игровой ник и пароль";
            error = true;
            return;
        }
        busy = true;
        message = "Авторизация на bl-modern.ru…";
        error = false;
        Theme.playClick();

        Session.login(n, p).thenAccept(err -> Minecraft.getInstance().execute(() -> {
            busy = false;
            if (err == null) {
                pass.setValue("");
                minecraft.setScreen(parent);
            } else {
                message = err;
                error = true;
            }
        }));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (parent instanceof MarketScreen ms) {
            ms.syncSizeIfNeeded(minecraft, width, height);
            ms.renderAsModalBackground(g, pt);
        } else {
            Theme.renderBackdrop(g, width, height, mx, my);
        }

        g.pose().pushPose();
        g.pose().translate(0, 0, 300);

        g.fill(0, 0, width, height, Theme.MODAL_VEIL);
        Theme.renderModalForegroundSnow(g, width, height);

        Theme.drawShadow(g, boxX, boxY, boxW, boxH);
        Theme.drawRoundedBox(g, boxX, boxY, boxW, boxH, Theme.MODAL_BG, Theme.BORDER_HOVER);
        Theme.drawSnowCap(g, boxX, boxY, boxW, 404, true);
        Theme.renderGarland(g, boxX + 6, boxX + boxW - 6, boxY + 37);

        // Cabinet header pill + subtitle
        Theme.drawRoundedBox(g, boxX + 14, boxY + 10, 20, 14, Theme.GOLD, Theme.GOLD_DARK);
        g.drawString(font, "BL", boxX + 18, boxY + 13, Theme.ON_GOLD, false);
        g.drawString(font, "Вход в кабинет", boxX + 39, boxY + 13, Theme.TEXT_WHITE, false);
        g.drawString(font, "Единый аккаунт сайта и серверов", boxX + 14, boxY + 26, Theme.TEXT_MUTED, false);

        boolean closeHov = Theme.inside(mx, my, closeX, closeY, 14, 14);
        Theme.drawRoundedBox(g, closeX, closeY, 14, 14,
                closeHov ? Theme.PILL_HOVER : Theme.PILL_BG,
                closeHov ? Theme.BORDER_HOVER : Theme.BORDER);
        g.drawCenteredString(font, "×", closeX + 7, closeY + 3, closeHov ? Theme.TEXT_WHITE : Theme.TEXT_MUTED);

        g.fill(boxX + 1, boxY + 37, boxX + boxW - 1, boxY + 38, Theme.BORDER);

        // Field 1: Nickname (.cabinet-field)
        g.drawString(font, "ИГРОВОЙ НИК", nickBoxX, nickBoxY - 10, Theme.TEXT_FAINT, false);
        boolean nickFoc = nick != null && nick.isFocused();
        Theme.drawRoundedBox(g, nickBoxX, nickBoxY, fieldW, 18, Theme.WELL_BG,
                nickFoc ? Theme.BORDER_GOLD : Theme.BORDER);

        // Field 2: Password + Eye toggle (.pass-toggle)
        g.drawString(font, "ПАРОЛЬ (КАК В /LOGIN)", passBoxX, passBoxY - 10, Theme.TEXT_FAINT, false);
        boolean passFoc = pass != null && pass.isFocused();
        Theme.drawRoundedBox(g, passBoxX, passBoxY, fieldW, 18, Theme.WELL_BG,
                passFoc ? Theme.BORDER_GOLD : Theme.BORDER);

        boolean eyeHov = Theme.inside(mx, my, eyeBtnX, passBoxY + 2, 18, 14);
        Theme.drawRoundedBox(g, eyeBtnX, passBoxY + 2, 18, 14,
                eyeHov ? Theme.PILL_HOVER : Theme.PILL_BG,
                showPass ? Theme.BORDER_AUCT : Theme.BORDER);
        g.drawCenteredString(font, showPass ? "Аа" : "••", eyeBtnX + 9, passBoxY + 5,
                showPass ? Theme.GOLD : Theme.TEXT_MUTED);

        // Status / Remember 30 days note
        int noteY = passBoxY + 24;
        if (!message.isEmpty()) {
            int nBg = error ? Theme.RED_BG : Theme.BLUE_BG;
            int nBd = error ? Theme.RED_BORDER : Theme.BLUE_BORDER;
            int nFg = error ? Theme.RED : Theme.TEXT_PRIMARY;
            Theme.drawRoundedBox(g, boxX + 14, noteY, fieldW, 15, nBg, nBd);
            g.drawCenteredString(font, font.plainSubstrByWidth(message, fieldW - 10), boxX + boxW / 2, noteY + 4, nFg);
        } else {
            g.drawString(font, "✓", boxX + 15, noteY + 4, Theme.GOLD, false);
            g.drawString(font, "Сессия на 30 дней · пароль не хранится", boxX + 25, noteY + 4, Theme.TEXT_MUTED, false);
        }

        // Footer buttons
        Theme.drawGhostButton(g, font, cancelBtnX, loginBtnY, cancelBtnW, 18, "Отмена",
                Theme.inside(mx, my, cancelBtnX, loginBtnY, cancelBtnW, 18), false, true, false, 0);
        Theme.drawGoldButton(g, font, loginBtnX, loginBtnY, loginBtnW, 18,
                busy ? "Вход…" : "Войти в кабинет",
                Theme.inside(mx, my, loginBtnX, loginBtnY, loginBtnW, 18), !busy, false, 405);

        super.render(g, mx, my, pt);

        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (Theme.inside(mx, my, closeX, closeY, 14, 14) || Theme.inside(mx, my, cancelBtnX, loginBtnY, cancelBtnW, 18)) {
                Theme.playClick();
                onClose();
                return true;
            }
            if (Theme.inside(mx, my, eyeBtnX, passBoxY + 2, 18, 14)) {
                Theme.playClick();
                showPass = !showPass;
                updatePassFormatter();
                return true;
            }
            if (Theme.inside(mx, my, nickBoxX, nickBoxY, fieldW, 18)) {
                super.mouseClicked(mx, my, button);
                nick.setFocused(true);
                pass.setFocused(false);
                setFocused(nick);
                return true;
            } else if (Theme.inside(mx, my, passBoxX, passBoxY, fieldW - 22, 18)) {
                super.mouseClicked(mx, my, button);
                pass.setFocused(true);
                nick.setFocused(false);
                setFocused(pass);
                return true;
            }
            if (Theme.inside(mx, my, loginBtnX, loginBtnY, loginBtnW, 18)) {
                submit();
                return true;
            }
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
            submit();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            boolean toPass = nick != null && nick.isFocused();
            if (nick != null) nick.setFocused(!toPass);
            if (pass != null) pass.setFocused(toPass);
            setFocused(toPass ? pass : nick);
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
