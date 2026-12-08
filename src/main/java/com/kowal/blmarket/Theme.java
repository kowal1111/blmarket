package com.kowal.blmarket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.Random;

/**
 * Visual design tokens from bl-modern.ru (theme.css) + enhanced New Year / Winter atmosphere
 * (3-layer parallax snowfall with cursor breeze, glowing twinkling garland, sculpted snow caps & icicles).
 */
public final class Theme {
    // ---- Core Surfaces (theme.css :root) ----
    public static final int BG_TOP        = 0xF2050A12;
    public static final int BG_MID        = 0xF6080E18; // --bg: #080e18
    public static final int BG_BOT        = 0xF80B1422;
    public static final int TOPBAR_BG     = 0xF50A101A; // rgba(10, 16, 26, 0.96)
    public static final int CARD_BG       = 0xFF0E1724; // --s1 over #080e18
    public static final int CARD_HOVER    = 0xFF132032;
    public static final int CARD_AUCTION  = 0xFF111B2A;
    public static final int WELL_BG       = 0xFF09101B; // #0b1320 inset inputs / icon wells / dropdowns
    public static final int WELL_HOVER    = 0xFF0E1828;
    public static final int PILL_BG       = 0xFF121C2B; // --s2
    public static final int PILL_HOVER    = 0xFF1A283D; // --s3
    public static final int MODAL_VEIL    = 0xCC03080F; // rgba(3, 8, 15, 0.80)
    public static final int MODAL_BG      = 0xFF101A29; // .social-dialog #101a29
    public static final int DROPDOWN_BG   = 0xFF0F1928;

    // ---- Borders ----
    public static final int BORDER        = 0xFF1C293A; // rgba(255,255,255,0.08)
    public static final int BORDER_HOVER  = 0xFF2C4059; // rgba(255,255,255,0.15)
    public static final int BORDER_GOLD   = 0xFFF5CC00;
    public static final int BORDER_AUCT   = 0x8CF5CC00; // rgba(245, 204, 0, 0.55)
    public static final int BORDER_FROST  = 0x44B8DCFF;

    // ---- Typography ----
    public static final int TEXT_WHITE    = 0xFFFFFFFF;
    public static final int TEXT_PRIMARY  = 0xFFDCE8F4; // --text
    public static final int TEXT_MUTED    = 0xFF6E8DA6; // --muted
    public static final int TEXT_FAINT    = 0xFF4A647D; // --faint boosted for MC font
    public static final int ON_GOLD       = 0xFF0A1119; // crisp dark text on #f5cc00

    // ---- Brand & Semantic Accents ----
    public static final int GOLD          = 0xFFF5CC00; // --gold
    public static final int GOLD_HOVER    = 0xFFFFDC38;
    public static final int GOLD_DARK     = 0xFFC9A700; // --gold-d
    public static final int GOLD_TINT_TOP = 0x26F5CC00;
    public static final int GOLD_TINT_BOT = 0x0DF5CC00;

    public static final int GREEN         = 0xFF18D98A; // --green
    public static final int GREEN_BG      = 0x2218D98A;
    public static final int GREEN_BORDER  = 0x6618D98A;

    public static final int ORANGE        = 0xFFFF9F43; // --orange / mid freshness / season
    public static final int ORANGE_BG     = 0x22FF9F43;
    public static final int ORANGE_BORDER = 0x66FF9F43;

    public static final int RED           = 0xFFE04060; // --red
    public static final int RED_BG        = 0x22E04060;
    public static final int RED_BORDER    = 0x66E04060;

    public static final int BLUE          = 0xFF5FB0FF; // --blue
    public static final int BLUE_BG       = 0x1A5FB0FF;
    public static final int BLUE_BORDER   = 0x485FB0FF;

    // ---- Holiday / Winter State ----
    public static boolean winterMode = true;

    private static final int FLAKE_COUNT = 110;
    private static final float[] FX = new float[FLAKE_COUNT];
    private static final float[] FY = new float[FLAKE_COUNT];
    private static final float[] FVX = new float[FLAKE_COUNT];
    private static final float[] FSPEED = new float[FLAKE_COUNT];
    private static final float[] FPHASE = new float[FLAKE_COUNT];
    private static final int[] FLAYER = new int[FLAKE_COUNT]; // 0 = far, 1 = mid, 2 = near crystal
    private static boolean snowInit;
    private static long lastNano = System.nanoTime();
    private static float animTime;
    private static float lastMx = -1000, lastMy = -1000;

    // Garland bulb palette: Warm Gold, Amber, Ice Cyan, Emerald, Berry Rose
    private static final int[] BULB_COLORS = {
            0xFFFFD84D, 0xFFFF9636, 0xFF5CE1FF, 0xFF24E090, 0xFFF2496B
    };

    private Theme() {}

    public static float time() {
        return animTime;
    }

    public static void toggleWinter() {
        winterMode = !winterMode;
        playClick();
        if (winterMode) {
            // Spawn a festive burst of fresh snowflakes from the top
            Random rng = new Random();
            for (int i = 0; i < FLAKE_COUNT; i += 3) {
                FY[i] = -rng.nextFloat() * 0.25f;
                FVX[i] = (rng.nextFloat() - 0.5f) * 0.08f;
            }
        }
    }

    public static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private static void ensureSnow() {
        if (snowInit) return;
        snowInit = true;
        Random rng = new Random(20261225L);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            FX[i] = rng.nextFloat();
            FY[i] = rng.nextFloat();
            int layer = i < 48 ? 0 : (i < 92 ? 1 : 2);
            FLAYER[i] = layer;
            FSPEED[i] = switch (layer) {
                case 0 -> 0.022f + rng.nextFloat() * 0.020f;
                case 1 -> 0.045f + rng.nextFloat() * 0.035f;
                default -> 0.075f + rng.nextFloat() * 0.045f;
            };
            FPHASE[i] = rng.nextFloat() * 6.28318f;
        }
    }

    /** Updates smooth frame delta time and renders the midnight bl-modern.ru canvas + winter atmosphere. */
    public static void renderBackdrop(GuiGraphics g, int w, int h, int mx, int my) {
        ensureSnow();
        long now = System.nanoTime();
        float dt = (now - lastNano) / 1_000_000_000.0f;
        lastNano = now;
        if (dt < 0f || dt > 0.1f) dt = 0.016f;
        animTime += dt;

        // Deep midnight navy gradient (#050a12 -> #080e18 -> #0b1422)
        int midY = h * 2 / 3;
        g.fillGradient(0, 0, w, midY, BG_TOP, BG_MID);
        g.fillGradient(0, midY, w, h, BG_MID, BG_BOT);

        if (winterMode) {
            // Subtle frosty aurora glow at top-center & warm golden holiday glow near header
            float pulse = 0.5f + 0.5f * (float) Math.sin(animTime * 0.9f);
            int auroraAlpha = (int) (14 + 8 * pulse);
            g.fillGradient(0, 0, w, Math.min(h, 95), (auroraAlpha << 24) | 0x3A88D8, 0x00080E18);
            g.fillGradient(w / 5, 0, w * 4 / 5, Math.min(h, 58), (10 << 24) | 0xF5CC00, 0x00080E18);
        } else {
            // Subtle year-round gold ambient header glow
            g.fillGradient(w / 4, 0, w * 3 / 4, Math.min(h, 55), 0x10F5CC00, 0x00080E18);
        }

        // Minimalist bl-modern cabinet mountain ridge silhouettes along the bottom horizon
        drawMountains(g, w, h);

        if (winterMode) {
            updateAndRenderSnow(g, w, h, mx, my, dt, false);
        }
    }

    /** Renders subtle foreground bokeh snowflakes over modal dialogs when winterMode is active. */
    public static void renderModalForegroundSnow(GuiGraphics g, int w, int h) {
        if (!winterMode) return;
        ensureSnow();
        for (int i = 0; i < FLAKE_COUNT; i++) {
            if (FLAYER[i] != 2 || (i & 1) == 0) continue;
            int px = (int) (FX[i] * w);
            int py = (int) (FY[i] * h);
            float tw = 0.65f + 0.35f * (float) Math.sin(animTime * 3.1f + FPHASE[i]);
            drawCrystalFlake(g, px, py, tw * 0.75f);
        }
    }

    private static void drawMountains(GuiGraphics g, int w, int h) {
        int base = h - 21;
        if (base < 60) base = h;
        // Far mountain range (stepped clean dark silhouettes)
        int[] peaksFar = {14, 38, 20, 56, 34, 48, 22, 62, 32, 46, 18};
        drawRidge(g, w, base, peaksFar, 0x3A0E1C30, winterMode ? 0x20B8DCFF : 0x08FFFFFF);
        // Near mountain range
        int[] peaksNear = {10, 24, 9, 36, 16, 28, 11, 33, 15, 24, 12};
        drawRidge(g, w, base, peaksNear, 0x58060D18, winterMode ? 0x2CD6ECFF : 0x00000000);

        if (winterMode && w >= 320) {
            // Cozy winter pine silhouettes on the left & right flanks with snow-dusted branches
            drawSpruce(g, 16, base, 22, true);
            drawSpruce(g, 32, base, 15, false);
            drawSpruce(g, w - 20, base, 24, true);
            drawSpruce(g, w - 36, base, 16, false);
        }
    }

    private static void drawSpruce(GuiGraphics g, int cx, int baseY, int treeH, boolean star) {
        int tiers = 3;
        for (int t = 0; t < tiers; t++) {
            int tierTop = baseY - treeH + t * (treeH / 4);
            int tierBot = tierTop + treeH / 2;
            for (int y = tierTop; y < Math.min(baseY, tierBot); y += 2) {
                int halfW = 1 + (y - tierTop) * (4 + t * 2) / Math.max(1, tierBot - tierTop);
                g.fill(cx - halfW, y, cx + halfW + 1, Math.min(baseY, y + 2), 0x78071322);
                if (y + 2 >= tierBot - 1) {
                    // Snow resting on branch tips
                    g.fill(cx - halfW, y, cx - halfW + 2, y + 1, 0x38DCEEFF);
                    g.fill(cx + halfW - 1, y, cx + halfW + 1, y + 1, 0x38DCEEFF);
                }
            }
        }
        if (star) {
            float tw = 0.55f + 0.45f * (float) Math.sin(animTime * 3.2f + cx);
            int sa = (int) (130 + 110 * tw);
            int ga = (int) (35 + 45 * tw);
            int topY = baseY - treeH - 2;
            g.fill(cx - 2, topY - 1, cx + 3, topY + 3, (ga << 24) | 0xFFD54F);
            g.fill(cx, topY, cx + 1, topY + 2, (sa << 24) | 0xFFE875);
        }
    }

    private static void drawRidge(GuiGraphics g, int w, int base, int[] heights, int fill, int crestColor) {
        int segs = heights.length - 1;
        int step = Math.max(4, w / 96);
        for (int x = 0; x < w; x += step) {
            float pos = (float) x / Math.max(1, w) * segs;
            int idx = Math.min(segs - 1, (int) pos);
            float frac = pos - idx;
            int mh = (int) (heights[idx] * (1f - frac) + heights[idx + 1] * frac);
            int x2 = Math.min(w, x + step);
            int top = base - mh;
            g.fill(x, top, x2, base, fill);
            if (crestColor != 0) {
                g.fill(x, top, x2, top + 1, crestColor);
            }
        }
    }

    private static void updateAndRenderSnow(GuiGraphics g, int w, int h, int mx, int my, float dt, boolean fgOnly) {
        float mouseDx = (lastMx > -500 && mx > -500) ? (mx - lastMx) : 0f;
        lastMx = mx;
        lastMy = my;

        for (int i = 0; i < FLAKE_COUNT; i++) {
            int layer = FLAYER[i];
            if (fgOnly && layer < 2) continue;

            FY[i] += FSPEED[i] * dt;
            float sway = (float) Math.sin(animTime * (1.1f + layer * 0.45f) + FPHASE[i]) * (0.012f + layer * 0.008f);
            FX[i] += (sway + FVX[i]) * dt;
            FVX[i] *= (float) Math.pow(0.18f, dt);

            // Gentle cursor breeze interaction
            if (mx >= 0 && my >= 0 && w > 0 && h > 0) {
                float px = FX[i] * w;
                float py = FY[i] * h;
                float dx = px - mx;
                float dy = py - my;
                float dist2 = dx * dx + dy * dy;
                float radius = 48f + layer * 16f;
                if (dist2 < radius * radius && dist2 > 1f) {
                    float push = (1f - (float) Math.sqrt(dist2) / radius);
                    FVX[i] += (dx / radius * 0.09f + mouseDx * 0.003f) * push;
                }
            }

            if (FY[i] > 1.03f) {
                FY[i] = -0.02f;
                FX[i] = (FX[i] + 0.37f) % 1.0f;
            }
            if (FX[i] < -0.03f) FX[i] += 1.06f;
            else if (FX[i] > 1.03f) FX[i] -= 1.06f;

            int px = (int) (FX[i] * w);
            int py = (int) (FY[i] * h);
            float twinkle = 0.65f + 0.35f * (float) Math.sin(animTime * 2.8f + FPHASE[i]);

            if (layer == 0) {
                int a = (int) (55 * twinkle);
                g.fill(px, py, px + 1, py + 1, (a << 24) | 0xC8E0FF);
            } else if (layer == 1) {
                int a = (int) (125 * twinkle);
                int c = (a << 24) | 0xE6F3FF;
                if ((i & 1) == 0) {
                    g.fill(px, py, px + 2, py + 2, c);
                } else {
                    // Tiny 3px plus-flake
                    g.fill(px, py, px + 1, py + 1, c);
                    int arm = ((a / 2) << 24) | 0xB8DCFF;
                    g.fill(px - 1, py, px, py + 1, arm);
                    g.fill(px + 1, py, px + 2, py + 1, arm);
                    g.fill(px, py - 1, px + 1, py, arm);
                    g.fill(px, py + 1, px + 1, py + 2, arm);
                }
            } else {
                drawCrystalFlake(g, px, py, twinkle);
            }
        }
    }

    private static void drawCrystalFlake(GuiGraphics g, int px, int py, float twinkle) {
        int coreA = Math.min(255, (int) (220 * twinkle));
        int midA  = Math.min(255, (int) (125 * twinkle));
        int diagA = Math.min(255, (int) (75 * twinkle));
        int glowA = Math.min(255, (int) (38 * twinkle));
        // Soft bokeh halo
        g.fill(px - 2, py - 2, px + 3, py + 3, (glowA << 24) | 0x8CC8FF);
        // Axial crystal arms
        int arm = (midA << 24) | 0xDCF0FF;
        g.fill(px - 2, py, px + 3, py + 1, arm);
        g.fill(px, py - 2, px + 1, py + 3, arm);
        // Delicate diagonal crystal tips
        int diag = (diagA << 24) | 0xBCE0FF;
        g.fill(px - 1, py - 1, px, py, diag);
        g.fill(px + 1, py - 1, px + 2, py, diag);
        g.fill(px - 1, py + 1, px, py + 2, diag);
        g.fill(px + 1, py + 1, px + 2, py + 2, diag);
        // Bright crystal core
        g.fill(px, py, px + 1, py + 1, (coreA << 24) | 0xFFFFFF);
    }

    /**
     * Renders a festive glowing garland wire with warm twinkling lights along y (under top bar or modal header).
     */
    public static void renderGarland(GuiGraphics g, int x1, int x2, int y) {
        if (!winterMode || x2 - x1 < 40) return;
        int span = 28;
        int bulbIdx = 0;
        for (int sx = x1 + 6; sx < x2 - 10; sx += span) {
            int ex = Math.min(x2 - 6, sx + span);
            int len = ex - sx;
            if (len < 10) break;
            // Delicate sagging dark cord
            for (int dx = 0; dx < len; dx += 2) {
                float t = (float) dx / len;
                int sag = (int) (Math.sin(t * Math.PI) * 2.4f);
                g.fill(sx + dx, y + sag, sx + Math.min(len, dx + 2), y + sag + 1, 0x881A2738);
            }
            // Glowing bulb at the lowest point of the catenary arc
            int bx = sx + len / 2;
            int by = y + 3;
            int rgb = BULB_COLORS[bulbIdx % BULB_COLORS.length] & 0x00FFFFFF;
            float wave = 0.52f + 0.48f * (float) Math.sin(animTime * 2.4f + bulbIdx * 1.35f);
            int outerA = (int) (24 + 26 * wave);
            int midA   = (int) (60 + 65 * wave);
            int coreA  = (int) (185 + 70 * wave);

            // Socket
            g.fill(bx, by - 1, bx + 2, by, 0xFF263547);
            // 3-layer soft radial light halo
            g.fill(bx - 3, by - 2, bx + 5, by + 5, (outerA << 24) | rgb);
            g.fill(bx - 1, by - 1, bx + 3, by + 3, (midA << 24) | rgb);
            g.fill(bx, by, bx + 2, by + 2, (coreA << 24) | rgb);
            // Specular white sparkle
            if (wave > 0.72f) {
                g.fill(bx, by, bx + 1, by + 1, 0xCCFFFFFF);
            }
            bulbIdx++;
        }
    }

    /**
     * Sculpted multi-tone organic snowdrift sitting along the top edge of a button, pill, card, or modal.
     */
    public static void drawSnowCap(GuiGraphics g, int x, int y, int w, int seed, boolean icicles) {
        if (!winterMode || w < 14) return;
        int start = x + 2;
        int end = x + w - 2;
        for (int px = start; px < end; px += 2) {
            int rel = px - start;
            int rem = end - px;
            // Taper smoothly at left & right edges
            float edge = Math.min(1f, Math.min(rel, rem) / 5.0f);
            double wave = Math.sin(rel * 0.23 + seed * 1.7) * 0.9 + Math.cos(rel * 0.11 - seed * 0.8) * 0.7;
            int thickness = Math.max(1, Math.round((2.1f + (float) wave * 0.85f) * edge));
            int wStep = Math.min(2, end - px);
            int topY = y - (thickness > 2 ? 2 : 1);
            int botY = topY + thickness;
            // Bright snow crest
            g.fill(px, topY, px + wStep, botY, 0xFFF2F8FF);
            // Cool ice-blue shadow underside where snow rests on the surface
            g.fill(px, botY, px + wStep, botY + 1, 0xCC9EC0E2);
        }
        if (icicles && w >= 40) {
            // Cute miniature translucent icicles near left and right corners
            drawIcicle(g, x + 5 + (Math.abs(seed) % 5), y + 1, 4);
            drawIcicle(g, x + 8 + (Math.abs(seed) % 5), y + 1, 2);
            drawIcicle(g, x + w - 7 - (Math.abs(seed * 3) % 5), y + 1, 5);
            drawIcicle(g, x + w - 10 - (Math.abs(seed * 3) % 5), y + 1, 3);
        }
    }

    private static void drawIcicle(GuiGraphics g, int x, int y, int len) {
        g.fill(x, y, x + 2, y + Math.max(1, len / 2), 0xCCE2F2FF);
        g.fill(x, y + Math.max(1, len / 2), x + 1, y + len, 0x99A8D2F8);
    }

    // ---- Crisp Chamfered Rounded Rectangles & Shadows ----

    public static void drawShadow(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x - 1, y + 1, x + w + 1, y + h + 2, 0x36000000);
        g.fill(x - 2, y + 2, x + w + 2, y + h + 4, 0x22000000);
        g.fill(x - 3, y + 3, x + w + 3, y + h + 6, 0x12000000);
    }

    public static void drawRoundedBox(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        if (w <= 2 || h <= 2) {
            g.fill(x, y, x + w, y + h, fill);
            return;
        }
        // 1px chamfered rounded interior
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        if (border == 0) {
            g.fill(x + 1, y, x + w - 1, y + 1, fill);
            g.fill(x + 1, y + h - 1, x + w - 1, y + h, fill);
            g.fill(x, y + 1, x + 1, y + h - 1, fill);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, fill);
        } else {
            drawRoundedBorder(g, x, y, w, h, border);
        }
    }

    public static void drawGradientRoundedBox(GuiGraphics g, int x, int y, int w, int h, int fillTop, int fillBot, int border) {
        if (w <= 2 || h <= 2) return;
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, fillTop, fillBot);
        if (border != 0) {
            drawRoundedBorder(g, x, y, w, h, border);
        }
    }

    public static void drawRoundedBorder(GuiGraphics g, int x, int y, int w, int h, int border) {
        g.fill(x + 1, y, x + w - 1, y + 1, border);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
        g.fill(x, y + 1, x + 1, y + h - 1, border);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
        // Sub-pixel inner corner anti-aliasing for silky smooth curves
        int aa = (((border >>> 24) * 110 / 255) << 24) | (border & 0x00FFFFFF);
        g.fill(x + 1, y + 1, x + 2, y + 2, aa);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, aa);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, aa);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, aa);
    }

    /** Primary bl-modern.ru Gold CTA button (.btn: #f5cc00 bg, #0a1119 dark bold text). */
    public static void drawGoldButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                      String label, boolean hovered, boolean enabled, boolean snowCap, int seed) {
        int bg = !enabled ? 0xFF6B5B14 : (hovered ? GOLD_HOVER : GOLD);
        int border = !enabled ? 0xFF7D6B1D : (hovered ? 0xFFFFEA75 : GOLD_DARK);
        drawRoundedBox(g, x, y, w, h, bg, border);
        if (enabled) {
            // Subtle glossy top highlight
            g.fill(x + 2, y + 1, x + w - 2, y + 2, 0x35FFFFFF);
        }
        int fg = enabled ? ON_GOLD : 0xFF262210;
        String fit = font.plainSubstrByWidth(label, Math.max(8, w - 8));
        int tx = x + (w - font.width(fit)) / 2;
        int ty = y + (h - 8) / 2;
        g.drawString(font, fit, tx, ty, fg, false);
        if (snowCap && enabled) {
            drawSnowCap(g, x, y, w, seed, false);
        }
    }

    /** Secondary bl-modern.ru Ghost / Pill button (.btn.ghost). */
    public static void drawGhostButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                       String label, boolean hovered, boolean activeBorder, boolean enabled,
                                       boolean snowCap, int seed) {
        int bg = !enabled ? 0xFF0B121D : (hovered ? PILL_HOVER : PILL_BG);
        int border = activeBorder ? BORDER_GOLD : (!enabled ? 0xFF152030 : (hovered ? BORDER_HOVER : BORDER));
        drawRoundedBox(g, x, y, w, h, bg, border);
        int fg = !enabled ? TEXT_FAINT : (activeBorder ? TEXT_WHITE : (hovered ? TEXT_WHITE : TEXT_PRIMARY));
        String fit = font.plainSubstrByWidth(label, Math.max(8, w - 8));
        int tx = x + (w - font.width(fit)) / 2;
        int ty = y + (h - 8) / 2;
        g.drawString(font, fit, tx, ty, fg, false);
        if (snowCap) {
            drawSnowCap(g, x, y, w, seed, false);
        }
    }

    /** Toolbar select / dropdown button (.mk-toolbar select: #0b1320 bg, border, label + caret). */
    public static void drawSelectButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String label, boolean hovered, boolean open, boolean highlighted) {
        int bg = open || hovered ? WELL_HOVER : WELL_BG;
        int border = open ? BORDER_GOLD : (highlighted ? 0x88F5CC00 : (hovered ? BORDER_HOVER : BORDER));
        drawRoundedBox(g, x, y, w, h, bg, border);
        String caret = open ? "▴" : "▾";
        int caretW = font.width(caret);
        int maxTextW = Math.max(10, w - 12 - caretW);
        String fit = font.plainSubstrByWidth(label, maxTextW);
        int ty = y + (h - 8) / 2;
        g.drawString(font, fit, x + 6, ty, highlighted || open ? TEXT_WHITE : TEXT_PRIMARY, false);
        g.drawString(font, caret, x + w - 5 - caretW, ty, open || highlighted ? GOLD : TEXT_MUTED, false);
    }

    /** Compact rounded pill badge (returns rendered width). */
    public static int drawBadge(GuiGraphics g, Font font, int x, int y, String text, int bg, int border, int fg) {
        int pw = font.width(text) + 8;
        drawRoundedBox(g, x, y, pw, 11, bg, border);
        g.drawString(font, text, x + 4, y + 2, fg, false);
        return pw;
    }

    /** Renders a scaled ItemStack centered inside a (boxX, boxY, boxSize, boxSize) well. */
    public static void renderScaledItem(GuiGraphics g, ItemStack stack, int boxX, int boxY, int boxSize, float scale) {
        g.pose().pushPose();
        float cx = boxX + (boxSize - 16f * scale) / 2f;
        float cy = boxY + (boxSize - 16f * scale) / 2f;
        g.pose().translate(cx, cy, 0f);
        g.pose().scale(scale, scale, 1f);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
    }

    /** Draws scaled text cleanly via PoseStack. */
    public static void drawScaledCenteredString(GuiGraphics g, Font font, String text, int cx, int y, float scale, int color) {
        g.pose().pushPose();
        float tw = font.width(text) * scale;
        g.pose().translate(cx - tw / 2f, y, 0f);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    public static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
