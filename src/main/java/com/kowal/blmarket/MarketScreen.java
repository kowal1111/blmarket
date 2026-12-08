package com.kowal.blmarket;

import com.kowal.blmarket.MarketApi.Category;
import com.kowal.blmarket.MarketApi.Lot;
import com.kowal.blmarket.MarketApi.Packs;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * In-game BL-Modern Market UI styled after https://bl-modern.ru/app#/market
 * with responsive card grid, floating select popovers, and New Year / Winter atmosphere.
 */
public class MarketScreen extends Screen {
    private static final int CARD_H = 80;
    private static final int CARD_GAP = 6;
    private static final String[][] SORTS = {
            {"new", "Сначала новые", "Новые"},
            {"cheap", "Сначала дешёвые", "Дешёвые"},
            {"expensive", "Сначала дорогие", "Дорогие"}
    };
    private static final String[][] TYPES = {
            {"", "Витрина"},
            {"fixed", "Продажа"},
            {"auction", "Аукционы"}
    };

    // Persistent state across screen openings
    private static Packs packs;
    private static String pack;
    private static String query = "";
    private static int sortIdx = 0;
    private static int typeIdx = 0;
    private static String server = "";
    private static String cat = "";
    private static int page = 1;
    private static boolean helpOpen = false;
    private static List<Lot> lots = new ArrayList<>();
    private static List<Category> categories = new ArrayList<>();
    private static final Map<String, ItemStack> ICONS = new HashMap<>();
    private static final Map<Integer, String> LOT_TARGET_SERVER = new HashMap<>();

    private enum OpenMenu { NONE, PACK, SERVER, CATEGORY, SORT, ACCOUNT }

    private record MenuOption(String key, String label, String badge, boolean active) {}

    private EditBox search;
    private int left, right, contentW;
    private int tabsY, helpY, toolbarY, listTop, listBottom;
    private int cols, cardW, gridW;

    // Header hitboxes
    private int snowBtnX, siteBtnX, helpBtnX, accBtnX, accBtnW;
    // Toolbar hitboxes
    private int searchBoxX, searchBoxW, refreshBtnX;
    private int srvSelX, srvSelW, catSelX, catSelW, sortSelX, sortSelW;
    // Compact pack selector hitbox (used when screen is narrow)
    private boolean inlinePacks;
    private int packSelX, packSelW;
    private final List<int[]> inlinePackBounds = new ArrayList<>();
    private final List<String> inlinePackKeys = new ArrayList<>();
    private final int[][] tabBounds = new int[TYPES.length][4];
    // Help command pill hitboxes
    private int cmdSellX, cmdSellW, cmdAuctX, cmdAuctW, cmdPillY;
    // Footer hitboxes
    private int prevBtnX, prevBtnW, nextBtnX, nextBtnW, footerY;
    private int quickSellX, quickSellW, quickAuctX, quickAuctW;

    // Dropdown popover state
    private OpenMenu openMenu = OpenMenu.NONE;
    private int menuX, menuY, menuW;
    private double menuScroll;
    private List<MenuOption> menuOptions = List.of();

    // Smooth scrolling
    private double scroll;
    private double scrollTarget;

    private int generation;
    private boolean loading;
    private String status = "";
    private boolean statusError;
    private int searchDebounce = -1;
    private int ticks;
    private boolean initializedOnce;

    public MarketScreen() {
        super(Component.literal("Маркет BL-Modern"));
        if (pack == null) pack = detectPack();
    }

    private static String detectPack() {
        ServerData sd = Minecraft.getInstance().getCurrentServer();
        String ip = sd == null ? "" : sd.ip.toLowerCase(Locale.ROOT);
        for (String p : new String[]{"gtnh", "gto", "cte2", "start"}) {
            if (ip.contains(p)) return p;
        }
        return "tfgm";
    }

    @Override
    protected void init() {
        computeLayout();

        String prevText = search != null ? search.getValue() : query;
        boolean wasFocused = search != null && search.isFocused();
        clearWidgets();

        search = new EditBox(font, searchBoxX + 16, toolbarY + 5, Math.max(30, searchBoxW - 30), 10, Component.literal("Поиск"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(Theme.TEXT_WHITE);
        search.setValue(prevText);
        search.setResponder(v -> {
            if (!v.equals(query)) {
                query = v;
                searchDebounce = 8;
            }
        });
        addRenderableWidget(search);
        if (wasFocused) setFocused(search);

        if (!initializedOnce) {
            initializedOnce = true;
            if (!Session.checked) {
                Session.check();
            } else if (Session.loggedIn()) {
                Session.refreshInfo();
            }
            if (packs == null) {
                MarketApi.packs().whenComplete((p, err) -> Minecraft.getInstance().execute(() -> {
                    if (p != null) {
                        packs = p;
                        if (!packs.packLabels().isEmpty() && !packs.packLabels().containsKey(pack)) {
                            pack = packs.packLabels().keySet().iterator().next();
                        }
                        computeLayout();
                    }
                }));
            }
            loadCategories();
            reload(false);
        }
    }

    /** Called by child modals (BuyScreen/LoginScreen) when window size changes so background layout stays synced. */
    void syncSizeIfNeeded(Minecraft mc, int w, int h) {
        if (this.width != w || this.height != h) {
            this.minecraft = mc;
            this.font = mc.font;
            this.width = w;
            this.height = h;
            computeLayout();
            if (search != null) {
                search.setX(searchBoxX + 16);
                search.setY(toolbarY + 5);
                search.setWidth(Math.max(30, searchBoxW - 30));
            }
        }
    }

    private void computeLayout() {
        int maxW = 780;
        int margin = Math.max(10, (width - maxW) / 2);
        left = margin;
        right = width - margin;
        contentW = Math.max(200, right - left);

        // Header action buttons (top-right, y = 5, h = 16)
        snowBtnX = right - 18;
        siteBtnX = snowBtnX - 21;
        helpBtnX = siteBtnX - 21;
        if (Session.loggedIn()) {
            String nick = Session.user == null ? "Профиль" : Session.user;
            accBtnW = Math.min(96, font.width(nick) + 22);
        } else {
            accBtnW = 50;
        }
        accBtnX = helpBtnX - 4 - accBtnW;

        // Row 2: Tabs & Modpack bar
        tabsY = 32;
        int tx = left;
        for (int i = 0; i < TYPES.length; i++) {
            int tw = font.width(TYPES[i][1]) + 16;
            tabBounds[i][0] = tx;
            tabBounds[i][1] = tabsY;
            tabBounds[i][2] = tw;
            tabBounds[i][3] = 16;
            tx += tw + 4;
        }

        List<String> pKeys = packKeys();
        inlinePackBounds.clear();
        inlinePackKeys.clear();
        int availPacksW = right - (tx + 8);
        int neededInlineW = 0;
        for (String pk : pKeys) {
            neededInlineW += font.width(shortPackLabel(pk)) + 16 + 4;
        }
        inlinePacks = availPacksW >= neededInlineW && contentW >= 560;
        if (inlinePacks) {
            int px = right;
            for (int i = pKeys.size() - 1; i >= 0; i--) {
                String pk = pKeys.get(i);
                int pw = font.width(shortPackLabel(pk)) + 16;
                px -= pw;
                inlinePackBounds.add(0, new int[]{px, tabsY, pw, 16});
                inlinePackKeys.add(0, pk);
                px -= 4;
            }
        } else {
            String curLabel = "▲ " + packLabel(pack);
            packSelW = Math.min(Math.max(84, availPacksW), Math.max(96, font.width(curLabel) + 20));
            packSelX = right - packSelW;
        }

        // Optional collapsible .mk-help strip
        helpY = tabsY + 20;
        int afterTabsY = helpOpen ? (helpY + 34) : (tabsY + 20);

        // Row 3: Search & Select Toolbar (.mk-toolbar)
        toolbarY = afterTabsY;
        boolean compact = contentW < 520;
        sortSelW = compact ? 74 : 108;
        catSelW  = compact ? 88 : 128;
        srvSelW  = compact ? 76 : 108;

        sortSelX = right - sortSelW;
        catSelX  = sortSelX - 4 - catSelW;
        srvSelX  = catSelX - 4 - srvSelW;
        refreshBtnX = srvSelX - 4 - 18;
        searchBoxX = left;
        searchBoxW = Math.max(70, refreshBtnX - 4 - searchBoxX);

        // Grid area
        listTop = toolbarY + 22;
        listBottom = height - 23;

        cols = contentW >= 560 ? 3 : (contentW >= 360 ? 2 : 1);
        gridW = contentW - 6; // leave 6px clean lane on right for scrollbar
        cardW = (gridW - CARD_GAP * (cols - 1)) / cols;

        // Footer controls
        footerY = height - 19;
        prevBtnW = 54;
        nextBtnW = 58;
        int centerX = (left + right) / 2;
        prevBtnX = centerX - 44 - prevBtnW;
        nextBtnX = centerX + 44;

        quickSellX = left;
        quickSellW = 66;
        quickAuctX = quickSellX + quickSellW + 4;
        quickAuctW = 62;

        clampScroll();
    }

    private List<String> packKeys() {
        if (packs != null && !packs.packLabels().isEmpty()) {
            return new ArrayList<>(packs.packLabels().keySet());
        }
        return List.of("tfgm", "gto", "cte2", "start", "gtnh");
    }

    private String packLabel(String key) {
        if (packs != null && packs.packLabels().containsKey(key)) return packs.packLabels().get(key);
        return switch (key) {
            case "tfgm" -> "TerraFirmaGreg";
            case "gto" -> "GregTech Odyssey";
            case "cte2" -> "Craft to Exile 2";
            case "start" -> "Star Technology";
            case "gtnh" -> "GT New Horizons";
            default -> key;
        };
    }

    private String shortPackLabel(String key) {
        String full = packLabel(key);
        if (contentW >= 700) return full;
        return switch (key) {
            case "tfgm" -> "TerraFirmaGreg";
            case "gto" -> "GT Odyssey";
            case "cte2" -> "Craft to Exile 2";
            case "start" -> "Star Tech";
            case "gtnh" -> "GTNH";
            default -> full;
        };
    }

    static String serverLabel(String key) {
        if (packs != null && packs.serverLabels().containsKey(key)) return packs.serverLabels().get(key);
        return key;
    }

    static String shortServerLabel(String key) {
        String full = serverLabel(key);
        if (full.startsWith("BL-MODERN-")) return full.substring("BL-MODERN-".length());
        return full;
    }

    private List<String> currentPackServers() {
        if (packs != null && packs.packServers().containsKey(pack)) return packs.packServers().get(pack);
        if ("tfgm".equals(pack)) return List.of("tfgm1", "tfgm2");
        return List.of(pack);
    }

    private void selectPack(String newPack) {
        if (newPack.equals(pack)) return;
        pack = newPack;
        server = "";
        cat = "";
        categories = new ArrayList<>();
        computeLayout();
        loadCategories();
        reload(true);
    }

    private void loadCategories() {
        String forPack = pack;
        MarketApi.categories(forPack).whenComplete((c, err) -> Minecraft.getInstance().execute(() -> {
            if (c != null && forPack.equals(pack)) {
                categories = c;
            }
        }));
    }

    private void reload(boolean resetPage) {
        if (resetPage) page = 1;
        int gen = ++generation;
        loading = true;
        setStatus("Загрузка витрины…", false);
        MarketApi.Query q = new MarketApi.Query(pack, page, SORTS[sortIdx][0], query, server, TYPES[typeIdx][0], cat);
        MarketApi.list(q).whenComplete((result, err) -> Minecraft.getInstance().execute(() -> {
            if (gen != generation) return;
            loading = false;
            if (err != null) {
                Throwable t = err.getCause() != null ? err.getCause() : err;
                setStatus("Ошибка: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()), true);
                return;
            }
            lots = result;
            scroll = 0;
            scrollTarget = 0;
            setStatus(result.isEmpty()
                    ? (page > 1 ? "На этой странице лотов больше нет" : "По выбранным фильтрам лотов нет")
                    : "Показано лотов: " + result.size(), false);
        }));
    }

    private void setStatus(String s, boolean error) {
        status = s;
        statusError = error;
    }

    private static String packOf(String serverKey) {
        if (packs != null) {
            for (Map.Entry<String, List<String>> e : packs.packServers().entrySet()) {
                if (e.getValue().contains(serverKey)) return e.getKey();
            }
        }
        return pack;
    }

    private static List<String> deliveryServers(Lot l) {
        String p = packOf(l.originServer());
        if (packs != null && packs.packServers().containsKey(p) && !packs.packServers().get(p).isEmpty()) {
            return packs.packServers().get(p);
        }
        return "tfgm".equals(p) ? List.of("tfgm1", "tfgm2") : List.of(l.originServer());
    }

    private static String targetServerFor(Lot lot) {
        List<String> allowed = deliveryServers(lot);
        String saved = LOT_TARGET_SERVER.get(lot.id());
        if (saved != null && allowed.contains(saved)) return saved;
        String here = Session.currentServerKey();
        if (here != null && allowed.contains(here)) return here;
        return allowed.contains(lot.originServer()) ? lot.originServer() : allowed.get(0);
    }

    private static boolean mine(Lot l) {
        String u = Session.user;
        return u != null && u.equalsIgnoreCase(l.seller());
    }

    /** Called by BuyScreen after a successful purchase or bid. */
    void afterDeal(Lot lot, String message) {
        setStatus(message, false);
        if (!lot.isAuction()) {
            lots = new ArrayList<>(lots);
            lots.removeIf(x -> x.id() == lot.id());
            clampScroll();
        } else {
            reload(false);
        }
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal("[BL Market] " + message).withStyle(ChatFormatting.GREEN), false);
        }
    }

    static ItemStack icon(String key) {
        return ICONS.computeIfAbsent(key, k -> {
            ResourceLocation rl = ResourceLocation.tryParse(k);
            if (rl == null) return new ItemStack(Items.BARRIER);
            return BuiltInRegistries.ITEM.getOptional(rl).map(ItemStack::new).orElseGet(() -> new ItemStack(Items.BARRIER));
        });
    }

    static String money(long n) {
        return String.format(Locale.US, "%,d", n).replace(',', ' ');
    }

    static String timeLeft(Long sec) {
        if (sec == null) return "?";
        long s = Math.max(0, sec);
        if (s <= 0) return "завершается";
        long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60;
        if (d > 0) return d + "д " + h + "ч";
        if (h > 0) return h + "ч " + m + "м";
        return Math.max(1, m) + "м";
    }

    static String date(String created) {
        if (created == null || created.length() < 16) return created == null ? "" : created;
        return created.substring(8, 10) + "." + created.substring(5, 7) + " " + created.substring(11, 16);
    }

    private static long shownPrice(Lot l) {
        if (l.isAuction()) return l.currentBid() != null ? l.currentBid() : l.startPrice();
        return l.price();
    }

    @Override
    public void tick() {
        super.tick();
        if (search != null) search.tick();
        ticks++;
        if (searchDebounce > 0 && --searchDebounce == 0) {
            searchDebounce = -1;
            reload(true);
        }
        if (ticks % 600 == 0 && !loading) reload(false);
    }

    private int totalRows() {
        return lots.isEmpty() ? 0 : (lots.size() + cols - 1) / cols;
    }

    private int contentHeight() {
        int rows = totalRows();
        return rows == 0 ? 0 : rows * CARD_H + (rows - 1) * CARD_GAP + 6;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight() - Math.max(1, listBottom - listTop));
    }

    private void clampScroll() {
        int max = maxScroll();
        scrollTarget = Math.max(0, Math.min(max, scrollTarget));
        scroll = Math.max(0, Math.min(max, scroll));
    }

    // ---- Rendering ----

    /** Used by child modals (BuyScreen / LoginScreen) to render MarketScreen cleanly behind a dimmed veil. */
    void renderAsModalBackground(GuiGraphics g, float pt) {
        renderInternal(g, -1000, -1000, pt, true);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderInternal(g, mx, my, pt, false);
    }

    private void renderInternal(GuiGraphics g, int mx, int my, float pt, boolean asBackground) {
        // Recompute header layout dynamically if login state changed asynchronously
        computeLayout();
        if (search != null) {
            search.setX(searchBoxX + 16);
            search.setY(toolbarY + 5);
            search.setWidth(Math.max(30, searchBoxW - 30));
        }

        // Smooth exponential scroll interpolation
        scroll += (scrollTarget - scroll) * 0.28;
        if (Math.abs(scrollTarget - scroll) < 0.25) scroll = scrollTarget;

        boolean menuActive = !asBackground && openMenu != OpenMenu.NONE;
        int effMx = menuActive ? -1000 : mx;
        int effMy = menuActive ? -1000 : my;

        // 1. Deep #080e18 mountain & winter snowfall backdrop
        Theme.renderBackdrop(g, width, height, asBackground ? -1000 : mx, asBackground ? -1000 : my);

        // 2. Sticky Top Bar (.hub-top) + Festive Glowing Garland
        renderTopBar(g, effMx, effMy);

        // 3. Row 2: Pill Tabs (.mk-tabs) & Modpacks (.mk-packs)
        renderTabsAndPacks(g, effMx, effMy);

        // 4. Optional Collapsible Help Box (.mk-help)
        if (helpOpen) {
            renderHelpStrip(g, effMx, effMy);
        }

        // 5. Search & Select Filter Toolbar (.mk-toolbar)
        renderToolbar(g, effMx, effMy);
        super.render(g, effMx, effMy, pt); // renders borderless search EditBox text/cursor

        // 6. Responsive Lot Card Grid (.mk-grid)
        Lot hoverLot = null;
        ItemStack hoverStack = null;
        String customTip = null;

        g.enableScissor(left - 2, listTop, right + 2, listBottom);
        int startY = listTop + 3 - (int) Math.round(scroll);
        for (int i = 0; i < lots.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            int cx = left + col * (cardW + CARD_GAP);
            int cy = startY + row * (CARD_H + CARD_GAP);
            if (cy + CARD_H < listTop || cy > listBottom) continue;

            Lot lot = lots.get(i);
            boolean cardHovered = !menuActive && !asBackground
                    && mx >= left && mx < right && my >= listTop && my < listBottom
                    && Theme.inside(mx, my, cx, cy, cardW, CARD_H);

            ItemStack st = renderLotCard(g, lot, cx, cy, cardW, CARD_H, effMx, effMy, cardHovered);
            if (cardHovered) {
                if (Theme.inside(mx, my, cx + 6, cy + 6, 30, 30)) {
                    hoverStack = st;
                } else {
                    hoverLot = lot;
                }
            }
        }
        g.disableScissor();

        // Empty / loading / error center state
        if (lots.isEmpty()) {
            int cy = (listTop + listBottom) / 2 - 12;
            int boxW = Math.min(280, contentW - 20);
            int boxX = left + (contentW - boxW) / 2;
            Theme.drawRoundedBox(g, boxX, cy - 8, boxW, 30, Theme.CARD_BG, statusError ? Theme.RED_BORDER : Theme.BORDER);
            String msg = loading ? spinnerPrefix() + " Загрузка лотов…" : status;
            g.drawCenteredString(font, font.plainSubstrByWidth(msg, boxW - 16), left + contentW / 2, cy + 3,
                    statusError ? Theme.RED : Theme.TEXT_MUTED);
        }

        // Modern rounded scrollbar thumb
        int max = maxScroll();
        if (max > 0) {
            int trackX = right - 3;
            int trackH = listBottom - listTop;
            int barH = Math.max(16, trackH * trackH / Math.max(1, contentHeight()));
            int barY = listTop + (int) ((trackH - barH) * (scroll / max));
            boolean barHover = !asBackground && Theme.inside(mx, my, trackX - 2, listTop, 6, trackH);
            Theme.drawRoundedBox(g, trackX, listTop, 3, trackH, 0x4409101B, 0);
            Theme.drawRoundedBox(g, trackX, barY, 3, barH, barHover ? Theme.GOLD : Theme.BORDER_HOVER, 0);
        }

        // 7. Footer Bar (Quick sell commands + Pagination + Status)
        renderFooter(g, effMx, effMy);

        // 8. Floating Select Dropdown Menu (z = +260 so 3D item icons never bleed through)
        if (menuActive) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 260);
            renderDropdownPopover(g, mx, my);
            g.pose().popPose();
        } else if (!asBackground) {
            // Header button tooltips
            if (Theme.inside(mx, my, snowBtnX, 5, 18, 16)) {
                customTip = "Новогодняя атмосфера: " + (Theme.winterMode ? "ВКЛ ❄" : "ВЫКЛ");
            } else if (Theme.inside(mx, my, siteBtnX, 5, 18, 16)) {
                customTip = "Открыть витрину на сайте bl-modern.ru ↗";
            } else if (Theme.inside(mx, my, helpBtnX, 5, 18, 16)) {
                customTip = "Как выставить предмет на продажу";
            } else if (Theme.inside(mx, my, refreshBtnX, toolbarY, 18, 18)) {
                customTip = "Обновить список лотов";
            }

            if (hoverStack != null) {
                g.renderTooltip(font, hoverStack, mx, my);
            } else if (hoverLot != null) {
                g.renderTooltip(font, lotTooltip(hoverLot), Optional.empty(), mx, my);
            } else if (customTip != null) {
                g.renderTooltip(font, Component.literal(customTip), mx, my);
            }
        }
    }

    private void renderTopBar(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, width, 25, Theme.TOPBAR_BG);
        g.fill(0, 25, width, 26, Theme.BORDER);
        Theme.renderGarland(g, left, right, 25);

        // Brand emblem + title
        Theme.drawRoundedBox(g, left, 5, 20, 16, Theme.GOLD, Theme.GOLD_DARK);
        g.drawString(font, "BL", left + 4, 9, Theme.ON_GOLD, false);
        Theme.drawSnowCap(g, left, 5, 20, 11, false);

        g.drawString(font, "Маркет", left + 25, 9, Theme.TEXT_WHITE, false);
        if (contentW >= 500) {
            int subX = left + 25 + font.width("Маркет") + 6;
            g.drawString(font, "· " + packLabel(pack), subX, 9, Theme.TEXT_MUTED, false);
        }

        // Right icon buttons: Snow toggle (❄), Site link (↗), Help (?)
        boolean snowHov = Theme.inside(mx, my, snowBtnX, 5, 18, 16);
        Theme.drawRoundedBox(g, snowBtnX, 5, 18, 16,
                Theme.winterMode ? (snowHov ? 0x38F5CC00 : 0x22F5CC00) : (snowHov ? Theme.PILL_HOVER : Theme.PILL_BG),
                Theme.winterMode ? Theme.BORDER_AUCT : (snowHov ? Theme.BORDER_HOVER : Theme.BORDER));
        g.drawCenteredString(font, "❄", snowBtnX + 9, 9, Theme.winterMode ? Theme.GOLD : Theme.TEXT_MUTED);

        boolean siteHov = Theme.inside(mx, my, siteBtnX, 5, 18, 16);
        Theme.drawGhostButton(g, font, siteBtnX, 5, 18, 16, "↗", siteHov, false, true, false, 0);

        boolean helpHov = Theme.inside(mx, my, helpBtnX, 5, 18, 16);
        Theme.drawGhostButton(g, font, helpBtnX, 5, 18, 16, "?", helpHov, helpOpen, true, false, 0);

        // User pill / Login CTA
        boolean accHov = Theme.inside(mx, my, accBtnX, 5, accBtnW, 16);
        if (Session.loggedIn()) {
            Theme.drawRoundedBox(g, accBtnX, 5, accBtnW, 16,
                    accHov || openMenu == OpenMenu.ACCOUNT ? Theme.PILL_HOVER : Theme.PILL_BG,
                    openMenu == OpenMenu.ACCOUNT ? Theme.BORDER_GOLD : (accHov ? Theme.BORDER_HOVER : Theme.BORDER));
            // Online green dot
            g.fill(accBtnX + 5, 11, accBtnX + 8, 14, Theme.GREEN);
            String nick = font.plainSubstrByWidth(Session.user, Math.max(20, accBtnW - 18));
            g.drawString(font, nick, accBtnX + 12, 9, Theme.TEXT_WHITE, false);
            Theme.drawSnowCap(g, accBtnX, 5, accBtnW, 31, false);
        } else {
            Theme.drawGoldButton(g, font, accBtnX, 5, accBtnW, 16, "Войти", accHov, true, true, 31);
        }

        // Balance chip(s) (.mk-bchip) to the left of user pill
        int chipRight = accBtnX - 5;
        if (Session.loggedIn() && Session.balance != null) {
            String num = money(Session.balance);
            String unit = " рын.";
            int cw = 14 + font.width(num) + font.width(unit) + 8;
            int cx = chipRight - cw;
            if (cx > left + 90) {
                Theme.drawRoundedBox(g, cx, 5, cw, 16, Theme.CARD_BG, Theme.BORDER);
                g.drawString(font, "⛃", cx + 5, 9, Theme.GOLD, false);
                g.drawString(font, num, cx + 14, 9, Theme.TEXT_WHITE, false);
                g.drawString(font, unit, cx + 14 + font.width(num), 9, Theme.TEXT_MUTED, false);
                Theme.drawSnowCap(g, cx, 5, cw, 53, false);
                chipRight = cx - 4;
            }
            if (Session.blCoins != null && contentW >= 540) {
                String bNum = money(Session.blCoins);
                String bUnit = " BL";
                int bw = 13 + font.width(bNum) + font.width(bUnit) + 8;
                int bx = chipRight - bw;
                if (bx > left + 120) {
                    Theme.drawRoundedBox(g, bx, 5, bw, 16, Theme.CARD_BG, Theme.BORDER);
                    g.drawString(font, "◈", bx + 5, 9, Theme.GOLD, false);
                    g.drawString(font, bNum, bx + 13, 9, Theme.TEXT_WHITE, false);
                    g.drawString(font, bUnit, bx + 13 + font.width(bNum), 9, Theme.TEXT_MUTED, false);
                }
            }
        } else if (!Session.loggedIn() && contentW >= 460) {
            String hint = Session.checked ? "/login в игре или →" : "проверка сессии…";
            int hx = chipRight - font.width(hint) - 2;
            if (hx > left + 90) {
                g.drawString(font, hint, hx, 9, Theme.TEXT_MUTED, false);
            }
        }
    }

    private void renderTabsAndPacks(GuiGraphics g, int mx, int my) {
        // Left sale-type pill tabs (.mk-tabs)
        for (int i = 0; i < TYPES.length; i++) {
            int bx = tabBounds[i][0], by = tabBounds[i][1], bw = tabBounds[i][2], bh = tabBounds[i][3];
            boolean hov = Theme.inside(mx, my, bx, by, bw, bh);
            boolean active = typeIdx == i;
            if (active) {
                Theme.drawGoldButton(g, font, bx, by, bw, bh, TYPES[i][1], hov, true, true, 100 + i * 17);
            } else {
                Theme.drawGhostButton(g, font, bx, by, bw, bh, TYPES[i][1], hov, false, true, false, 0);
            }
        }

        // Right modpack selector (.mk-packs)
        if (inlinePacks) {
            for (int i = 0; i < inlinePackKeys.size(); i++) {
                String pk = inlinePackKeys.get(i);
                int[] b = inlinePackBounds.get(i);
                boolean active = pk.equals(pack);
                boolean hov = Theme.inside(mx, my, b[0], b[1], b[2], b[3]);
                int bg = hov ? Theme.WELL_HOVER : Theme.WELL_BG;
                int border = active ? Theme.BORDER_GOLD : (hov ? Theme.BORDER_HOVER : Theme.BORDER);
                Theme.drawRoundedBox(g, b[0], b[1], b[2], b[3], bg, border);
                String lbl = shortPackLabel(pk);
                int tx = b[0] + (b[2] - font.width(lbl)) / 2;
                g.drawString(font, lbl, tx, b[1] + 4, active ? Theme.TEXT_WHITE : (hov ? Theme.TEXT_PRIMARY : Theme.TEXT_MUTED), false);
                if (active) {
                    Theme.drawSnowCap(g, b[0], b[1], b[2], 200 + i * 23, false);
                }
            }
        } else {
            boolean hov = Theme.inside(mx, my, packSelX, tabsY, packSelW, 16);
            Theme.drawSelectButton(g, font, packSelX, tabsY, packSelW, 16,
                    "▲ " + packLabel(pack), hov, openMenu == OpenMenu.PACK, true);
            Theme.drawSnowCap(g, packSelX, tabsY, packSelW, 211, false);
        }
    }

    private void renderHelpStrip(GuiGraphics g, int mx, int my) {
        Theme.drawGradientRoundedBox(g, left, helpY, contentW, 30, 0x20F5CC00, 0x080E1724, Theme.BORDER_AUCT);
        g.drawString(font, "ℹ Выставить предмет из руки прямо на сервере (кликни, чтобы открыть чат):",
                left + 7, helpY + 4, Theme.TEXT_PRIMARY, false);

        cmdPillY = helpY + 15;
        String c1 = "/market sell <цена>";
        cmdSellX = left + 7;
        cmdSellW = font.width(c1) + 10;
        boolean h1 = Theme.inside(mx, my, cmdSellX, cmdPillY, cmdSellW, 12);
        Theme.drawRoundedBox(g, cmdSellX, cmdPillY, cmdSellW, 12, Theme.WELL_BG, h1 ? Theme.GOLD : Theme.BORDER);
        g.drawString(font, c1, cmdSellX + 5, cmdPillY + 2, Theme.GOLD, false);

        String c2 = "/market auction <старт> [часы]";
        cmdAuctX = cmdSellX + cmdSellW + 8;
        cmdAuctW = font.width(c2) + 10;
        if (cmdAuctX + cmdAuctW < right - 6) {
            boolean h2 = Theme.inside(mx, my, cmdAuctX, cmdPillY, cmdAuctW, 12);
            Theme.drawRoundedBox(g, cmdAuctX, cmdPillY, cmdAuctW, 12, Theme.WELL_BG, h2 ? Theme.GOLD : Theme.BORDER);
            g.drawString(font, c2, cmdAuctX + 5, cmdPillY + 2, Theme.GOLD, false);
        }
    }

    private void renderToolbar(GuiGraphics g, int mx, int my) {
        // Custom styled search box container (#0b1320 well with gold focus ring)
        boolean searchFocused = search != null && search.isFocused();
        boolean searchHov = Theme.inside(mx, my, searchBoxX, toolbarY, searchBoxW, 18);
        int sBorder = searchFocused ? Theme.BORDER_GOLD : (searchHov ? Theme.BORDER_HOVER : Theme.BORDER);
        Theme.drawRoundedBox(g, searchBoxX, toolbarY, searchBoxW, 18, Theme.WELL_BG, sBorder);
        g.drawString(font, "⌕", searchBoxX + 6, toolbarY + 5, searchFocused ? Theme.GOLD : Theme.TEXT_MUTED, false);

        if ((search == null || search.getValue().isEmpty()) && !searchFocused) {
            g.drawString(font, font.plainSubstrByWidth("Поиск предмета…", Math.max(20, searchBoxW - 26)),
                    searchBoxX + 16, toolbarY + 5, Theme.TEXT_FAINT, false);
        } else if (search != null && !search.getValue().isEmpty()) {
            // Clear '×' button on right side of search box
            int cx = searchBoxX + searchBoxW - 13;
            boolean clrHov = Theme.inside(mx, my, cx - 2, toolbarY + 2, 13, 14);
            g.drawString(font, "×", cx + 2, toolbarY + 5, clrHov ? Theme.TEXT_WHITE : Theme.TEXT_MUTED, false);
        }

        // Refresh button
        boolean refHov = Theme.inside(mx, my, refreshBtnX, toolbarY, 18, 18);
        Theme.drawRoundedBox(g, refreshBtnX, toolbarY, 18, 18,
                refHov ? Theme.WELL_HOVER : Theme.WELL_BG,
                loading ? Theme.BORDER_AUCT : (refHov ? Theme.BORDER_HOVER : Theme.BORDER));
        g.drawCenteredString(font, loading ? spinnerPrefix() : "↻", refreshBtnX + 9, toolbarY + 5,
                loading ? Theme.GOLD : (refHov ? Theme.TEXT_WHITE : Theme.TEXT_PRIMARY));

        // 3 Filter Selects: Server, Category, Sort
        String srvLbl = server.isEmpty() ? "Все серверы" : shortServerLabel(server);
        Theme.drawSelectButton(g, font, srvSelX, toolbarY, srvSelW, 18, srvLbl,
                Theme.inside(mx, my, srvSelX, toolbarY, srvSelW, 18), openMenu == OpenMenu.SERVER, !server.isEmpty());

        String catLbl = "Все категории";
        for (Category c : categories) {
            if (c.key().equals(cat)) {
                catLbl = c.label();
                break;
            }
        }
        Theme.drawSelectButton(g, font, catSelX, toolbarY, catSelW, 18, catLbl,
                Theme.inside(mx, my, catSelX, toolbarY, catSelW, 18), openMenu == OpenMenu.CATEGORY, !cat.isEmpty());

        String sortLbl = contentW < 520 ? SORTS[sortIdx][2] : SORTS[sortIdx][1];
        Theme.drawSelectButton(g, font, sortSelX, toolbarY, sortSelW, 18, sortLbl,
                Theme.inside(mx, my, sortSelX, toolbarY, sortSelW, 18), openMenu == OpenMenu.SORT, sortIdx != 0);
    }

    private ItemStack renderLotCard(GuiGraphics g, Lot l, int cx, int cy, int cw, int ch,
                                    int mx, int my, boolean cardHover) {
        boolean auction = l.isAuction();
        int bg = auction
                ? (cardHover ? 0xFF162438 : Theme.CARD_AUCTION)
                : (cardHover ? Theme.CARD_HOVER : Theme.CARD_BG);
        int border = auction
                ? (cardHover ? Theme.BORDER_GOLD : Theme.BORDER_AUCT)
                : (cardHover ? Theme.BORDER_HOVER : Theme.BORDER);

        Theme.drawRoundedBox(g, cx, cy, cw, ch, bg, border);

        // Top-right corner gold ribbon badge on Auction cards (.mk-badge)
        int ribbonW = 0;
        if (auction) {
            String badge = "🔨 Аукцион";
            ribbonW = font.width(badge) + 10;
            int rx = cx + cw - ribbonW;
            Theme.drawRoundedBox(g, rx, cy, ribbonW, 12, Theme.GOLD, Theme.GOLD_DARK);
            g.drawString(font, badge, rx + 5, cy + 2, Theme.ON_GOLD, false);
            Theme.drawSnowCap(g, rx, cy, ribbonW, l.id(), false);
        } else if (cardHover && Theme.winterMode) {
            Theme.drawSnowCap(g, cx + 6, cy, Math.min(cw - 12, 56), l.id(), false);
        }

        // 30x30 Dark Icon Well (.mk-ic) with 1.35x scaled real ItemStack
        ItemStack stack = icon(l.itemKey());
        int wellBorder = auction ? 0x55F5CC00 : (cardHover ? Theme.BORDER_HOVER : Theme.BORDER);
        Theme.drawRoundedBox(g, cx + 6, cy + 6, 30, 30, Theme.WELL_BG, wellBorder);
        Theme.renderScaledItem(g, stack, cx + 6, cy + 6, 30, 1.35f);

        // Item Title + Blue Stack Count (×16)
        int textX = cx + 41;
        String countStr = l.count() > 1 ? " ×" + l.count() : "";
        int countW = countStr.isEmpty() ? 0 : font.width(countStr);
        int titleMaxW = Math.max(24, cw - 47 - ribbonW - countW);
        String dispName = MarketApi.displayName(l, stack);
        String fitName = font.plainSubstrByWidth(dispName, titleMaxW);
        if (fitName.length() < dispName.length() && fitName.length() > 1) {
            fitName = fitName.substring(0, fitName.length() - 1) + "…";
        }
        g.drawString(font, fitName, textX, cy + 7, Theme.TEXT_WHITE, false);
        if (!countStr.isEmpty()) {
            g.drawString(font, countStr, textX + font.width(fitName), cy + 7, Theme.BLUE, false);
        }

        // Sub-line: Seller + Freshness Pill (.mk-fresh) or Bid count / Timestamp
        int subY = cy + 20;
        if (l.freshness() != null) {
            int f = l.freshness();
            String fTxt = f + "%";
            int fBg = f >= 70 ? Theme.GREEN_BG : (f >= 35 ? Theme.ORANGE_BG : Theme.RED_BG);
            int fBd = f >= 70 ? Theme.GREEN_BORDER : (f >= 35 ? Theme.ORANGE_BORDER : Theme.RED_BORDER);
            int fFg = f >= 70 ? Theme.GREEN : (f >= 35 ? Theme.ORANGE : Theme.RED);
            int pillW = font.width(fTxt) + 8;
            int sellerMax = Math.max(20, cw - 47 - pillW - 4);
            String fitSeller = font.plainSubstrByWidth(l.seller(), sellerMax);
            g.drawString(font, fitSeller, textX, subY + 1, Theme.TEXT_MUTED, false);
            Theme.drawBadge(g, font, textX + font.width(fitSeller) + 4, subY, fTxt, fBg, fBd, fFg);
        } else {
            String extra = auction
                    ? (l.currentBid() != null ? " · ставок: " + l.bidCount() : " · старт")
                    : "";
            String sub = font.plainSubstrByWidth(l.seller() + extra, Math.max(24, cw - 47));
            g.drawString(font, sub, textX, subY + 1, Theme.TEXT_MUTED, false);
        }

        // Middle Row: Gold Price (.mk-price) + Server / Auction Timer Pill (.mk-srv)
        int midY = cy + 41;
        String priceTxt = money(shownPrice(l)) + " мон.";
        g.drawString(font, "⛃", cx + 6, midY + 1, Theme.GOLD, false);
        g.drawString(font, priceTxt, cx + 15, midY + 1, Theme.GOLD, false);

        String pillTxt = auction ? ("◷ " + timeLeft(l.endsIn())) : shortServerLabel(l.originServer());
        int pillW = font.width(pillTxt) + 8;
        int pillX = cx + cw - 6 - pillW;
        if (pillX > cx + 18 + font.width(priceTxt)) {
            boolean urgent = auction && l.endsIn() != null && l.endsIn() < 3600;
            Theme.drawBadge(g, font, pillX, midY, pillTxt, Theme.WELL_BG,
                    urgent ? Theme.ORANGE_BORDER : Theme.BORDER,
                    urgent ? Theme.ORANGE : Theme.TEXT_MUTED);
        }

        // Bottom Row: Delivery Server Selector + Gold CTA Button ("Купить" / "Ставка")
        int botY = cy + 57;
        int botH = 17;
        if (mine(l)) {
            Theme.drawRoundedBox(g, cx + 6, botY, cw - 12, botH, Theme.PILL_BG, Theme.BORDER);
            g.drawCenteredString(font, "Ваш лот", cx + cw / 2, botY + 4, Theme.TEXT_MUTED);
        } else {
            int ctaW = Math.min(62, Math.max(48, cw / 3));
            int ctaX = cx + cw - 6 - ctaW;
            int srvW = ctaX - 4 - (cx + 6);
            String targetSrv = shortServerLabel(targetServerFor(l));
            boolean srvHov = cardHover && Theme.inside(mx, my, cx + 6, botY, srvW, botH);
            List<String> srvOptions = deliveryServers(l);
            if (srvOptions.size() > 1) {
                Theme.drawSelectButton(g, font, cx + 6, botY, srvW, botH, "→ " + targetSrv, srvHov, false, false);
            } else {
                Theme.drawRoundedBox(g, cx + 6, botY, srvW, botH, Theme.WELL_BG, Theme.BORDER);
                String fitSrv = font.plainSubstrByWidth("→ " + targetSrv, Math.max(12, srvW - 10));
                g.drawString(font, fitSrv, cx + 11, botY + 4, Theme.TEXT_MUTED, false);
            }

            boolean ctaHov = cardHover && Theme.inside(mx, my, ctaX, botY, ctaW, botH);
            Theme.drawGoldButton(g, font, ctaX, botY, ctaW, botH,
                    auction ? "Ставка" : "Купить", ctaHov, true, false, l.id());
        }
        return stack;
    }

    private void renderFooter(GuiGraphics g, int mx, int my) {
        g.fill(0, height - 22, width, height - 21, Theme.BORDER);
        g.fill(0, height - 21, width, height, Theme.TOPBAR_BG);

        // Quick sell buttons on the left (when player is in a world)
        boolean inWorld = minecraft != null && minecraft.player != null;
        if (inWorld && prevBtnX > quickAuctX + quickAuctW + 8) {
            Theme.drawGhostButton(g, font, quickSellX, footerY, quickSellW, 15, "+ Продать",
                    Theme.inside(mx, my, quickSellX, footerY, quickSellW, 15), false, true, false, 0);
            Theme.drawGhostButton(g, font, quickAuctX, footerY, quickAuctW, 15, "+ Аукцион",
                    Theme.inside(mx, my, quickAuctX, footerY, quickAuctW, 15), false, true, false, 0);
        }

        // Center pagination controls
        boolean hasPrev = page > 1;
        boolean hasNext = lots.size() >= MarketApi.PAGE_SIZE;
        Theme.drawGhostButton(g, font, prevBtnX, footerY, prevBtnW, 15, "← Назад",
                hasPrev && Theme.inside(mx, my, prevBtnX, footerY, prevBtnW, 15), false, hasPrev, false, 0);

        String pgPill = "Стр. " + page;
        int centerX = (left + right) / 2;
        Theme.drawRoundedBox(g, centerX - 38, footerY, 76, 15, Theme.WELL_BG, Theme.BORDER);
        g.drawCenteredString(font, pgPill, centerX, footerY + 4, Theme.GOLD);

        Theme.drawGhostButton(g, font, nextBtnX, footerY, nextBtnW, 15, "Дальше →",
                hasNext && Theme.inside(mx, my, nextBtnX, footerY, nextBtnW, 15), false, hasNext, false, 0);

        // Right-aligned status summary
        if (!status.isEmpty() && right - (nextBtnX + nextBtnW) > 65) {
            int avail = right - (nextBtnX + nextBtnW) - 8;
            String st = font.plainSubstrByWidth(status, avail);
            g.drawString(font, st, right - font.width(st), footerY + 4,
                    statusError ? Theme.RED : Theme.TEXT_MUTED, false);
        }
    }

    private void renderDropdownPopover(GuiGraphics g, int mx, int my) {
        int maxVis = Math.min(9, menuOptions.size());
        int rowH = 16;
        int popH = maxVis * rowH + 6;
        int popY = menuY;
        if (popY + popH > height - 6) {
            popY = Math.max(6, height - 6 - popH);
        }

        Theme.drawShadow(g, menuX, popY, menuW, popH);
        Theme.drawRoundedBox(g, menuX, popY, menuW, popH, Theme.DROPDOWN_BG, Theme.BORDER_HOVER);
        Theme.drawSnowCap(g, menuX, popY, menuW, 777, false);

        int maxMenuScroll = Math.max(0, menuOptions.size() * rowH - maxVis * rowH);
        menuScroll = Math.max(0, Math.min(maxMenuScroll, menuScroll));

        g.enableScissor(menuX + 1, popY + 3, menuX + menuW - 1, popY + popH - 3);
        for (int i = 0; i < menuOptions.size(); i++) {
            int ry = popY + 3 + i * rowH - (int) Math.round(menuScroll);
            if (ry + rowH < popY + 3 || ry > popY + popH - 3) continue;
            MenuOption opt = menuOptions.get(i);
            boolean hov = Theme.inside(mx, my, menuX + 3, Math.max(ry, popY + 3), menuW - 6, rowH);
            if (opt.active()) {
                Theme.drawRoundedBox(g, menuX + 3, ry, menuW - 6, rowH - 1, 0x24F5CC00, 0x55F5CC00);
            } else if (hov) {
                Theme.drawRoundedBox(g, menuX + 3, ry, menuW - 6, rowH - 1, Theme.PILL_HOVER, 0);
            }
            int badgeW = opt.badge().isEmpty() ? 0 : font.width(opt.badge()) + 6;
            String lbl = font.plainSubstrByWidth(opt.label(), Math.max(20, menuW - 18 - badgeW));
            g.drawString(font, lbl, menuX + 8, ry + 4, opt.active() ? Theme.GOLD : Theme.TEXT_WHITE, false);
            if (!opt.badge().isEmpty()) {
                g.drawString(font, opt.badge(), menuX + menuW - 8 - font.width(opt.badge()), ry + 4, Theme.TEXT_MUTED, false);
            }
        }
        g.disableScissor();
    }

    private void openPopover(OpenMenu type, int anchorX, int anchorY, int minW, List<MenuOption> opts) {
        if (openMenu == type) {
            openMenu = OpenMenu.NONE;
            return;
        }
        openMenu = type;
        menuOptions = opts;
        menuScroll = 0;
        int widest = minW;
        for (MenuOption o : opts) {
            int w = font.width(o.label()) + (o.badge().isEmpty() ? 0 : font.width(o.badge()) + 10) + 22;
            widest = Math.max(widest, w);
        }
        menuW = Math.min(220, widest);
        menuX = Math.max(6, Math.min(width - menuW - 6, anchorX));
        menuY = anchorY;
        Theme.playClick();
    }

    // ---- Input Handling ----

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (openMenu != OpenMenu.NONE) {
            int maxVis = Math.min(9, menuOptions.size());
            int maxMenuScroll = Math.max(0, (menuOptions.size() - maxVis) * 16);
            menuScroll = Math.max(0, Math.min(maxMenuScroll, menuScroll - delta * 16));
            return true;
        }
        if (my >= listTop && my < listBottom) {
            scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget - delta * 36));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);

        // 1. Active Dropdown Popover intercept
        if (openMenu != OpenMenu.NONE) {
            int maxVis = Math.min(9, menuOptions.size());
            int rowH = 16;
            int popH = maxVis * rowH + 6;
            int popY = menuY + popH > height - 6 ? Math.max(6, height - 6 - popH) : menuY;
            if (Theme.inside(mx, my, menuX, popY, menuW, popH)) {
                int idx = (int) ((my - (popY + 3) + Math.round(menuScroll)) / rowH);
                if (idx >= 0 && idx < menuOptions.size()) {
                    handleMenuPick(openMenu, menuOptions.get(idx).key());
                }
                openMenu = OpenMenu.NONE;
                return true;
            }
            openMenu = OpenMenu.NONE;
            return true;
        }

        // 2. Top Header buttons
        if (Theme.inside(mx, my, snowBtnX, 5, 18, 16)) {
            Theme.toggleWinter();
            return true;
        }
        if (Theme.inside(mx, my, siteBtnX, 5, 18, 16)) {
            Theme.playClick();
            Util.getPlatform().openUri(MarketApi.marketUrl(pack));
            return true;
        }
        if (Theme.inside(mx, my, helpBtnX, 5, 18, 16)) {
            Theme.playClick();
            helpOpen = !helpOpen;
            computeLayout();
            return true;
        }
        if (Theme.inside(mx, my, accBtnX, 5, accBtnW, 16)) {
            if (Session.loggedIn()) {
                List<MenuOption> opts = List.of(
                        new MenuOption("refresh", "↻ Обновить баланс", "", false),
                        new MenuOption("site", "↗ Личный кабинет", "", false),
                        new MenuOption("logout", "Выйти из аккаунта", "", false)
                );
                openPopover(OpenMenu.ACCOUNT, accBtnX + accBtnW - 140, 23, 140, opts);
            } else {
                Theme.playClick();
                minecraft.setScreen(new LoginScreen(this));
            }
            return true;
        }

        // 3. Tabs & Modpack buttons
        for (int i = 0; i < TYPES.length; i++) {
            int[] b = tabBounds[i];
            if (Theme.inside(mx, my, b[0], b[1], b[2], b[3])) {
                if (typeIdx != i) {
                    Theme.playClick();
                    typeIdx = i;
                    reload(true);
                }
                return true;
            }
        }
        if (inlinePacks) {
            for (int i = 0; i < inlinePackKeys.size(); i++) {
                int[] b = inlinePackBounds.get(i);
                if (Theme.inside(mx, my, b[0], b[1], b[2], b[3])) {
                    Theme.playClick();
                    selectPack(inlinePackKeys.get(i));
                    return true;
                }
            }
        } else if (Theme.inside(mx, my, packSelX, tabsY, packSelW, 16)) {
            List<MenuOption> opts = new ArrayList<>();
            for (String pk : packKeys()) {
                opts.add(new MenuOption(pk, packLabel(pk), "", pk.equals(pack)));
            }
            openPopover(OpenMenu.PACK, packSelX, tabsY + 18, packSelW, opts);
            return true;
        }

        // 4. Collapsible Help Command Pills
        if (helpOpen) {
            if (Theme.inside(mx, my, cmdSellX, cmdPillY, cmdSellW, 12)) {
                openCommandInChat("/market sell ");
                return true;
            }
            if (Theme.inside(mx, my, cmdAuctX, cmdPillY, cmdAuctW, 12)) {
                openCommandInChat("/market auction ");
                return true;
            }
        }

        // 5. Toolbar: Search box, clear button, refresh, 3 dropdown selects
        if (search != null && !search.getValue().isEmpty()) {
            int cx = searchBoxX + searchBoxW - 15;
            if (Theme.inside(mx, my, cx, toolbarY + 2, 14, 14)) {
                Theme.playClick();
                search.setValue("");
                search.setFocused(true);
                setFocused(search);
                return true;
            }
        }
        if (Theme.inside(mx, my, searchBoxX, toolbarY, searchBoxW, 18)) {
            super.mouseClicked(mx, my, button);
            if (search != null) {
                search.setFocused(true);
                setFocused(search);
            }
            return true;
        } else if (search != null) {
            search.setFocused(false);
            if (getFocused() == search) setFocused(null);
        }

        if (Theme.inside(mx, my, refreshBtnX, toolbarY, 18, 18)) {
            Theme.playClick();
            if (Session.loggedIn()) Session.refreshInfo();
            reload(false);
            return true;
        }
        if (Theme.inside(mx, my, srvSelX, toolbarY, srvSelW, 18)) {
            List<MenuOption> opts = new ArrayList<>();
            opts.add(new MenuOption("", "Все серверы", "", server.isEmpty()));
            for (String sk : currentPackServers()) {
                opts.add(new MenuOption(sk, serverLabel(sk), "", sk.equals(server)));
            }
            openPopover(OpenMenu.SERVER, srvSelX, toolbarY + 20, srvSelW, opts);
            return true;
        }
        if (Theme.inside(mx, my, catSelX, toolbarY, catSelW, 18)) {
            List<MenuOption> opts = new ArrayList<>();
            opts.add(new MenuOption("", "Все категории", "", cat.isEmpty()));
            for (Category c : categories) {
                opts.add(new MenuOption(c.key(), c.label(), String.valueOf(c.count()), c.key().equals(cat)));
            }
            openPopover(OpenMenu.CATEGORY, catSelX, toolbarY + 20, catSelW, opts);
            return true;
        }
        if (Theme.inside(mx, my, sortSelX, toolbarY, sortSelW, 18)) {
            List<MenuOption> opts = new ArrayList<>();
            for (int i = 0; i < SORTS.length; i++) {
                opts.add(new MenuOption(String.valueOf(i), SORTS[i][1], "", sortIdx == i));
            }
            openPopover(OpenMenu.SORT, sortSelX, toolbarY + 20, sortSelW, opts);
            return true;
        }

        // 6. Card Grid clicks
        if (mx >= left && mx < right && my >= listTop && my < listBottom) {
            int startY = listTop + 3 - (int) Math.round(scroll);
            for (int i = 0; i < lots.size(); i++) {
                int row = i / cols;
                int col = i % cols;
                int cx = left + col * (cardW + CARD_GAP);
                int cy = startY + row * (CARD_H + CARD_GAP);
                if (Theme.inside(mx, my, cx, cy, cardW, CARD_H)) {
                    Lot lot = lots.get(i);
                    if (mine(lot)) {
                        setStatus("Это ваш собственный лот", true);
                        return true;
                    }
                    int botY = cy + 57;
                    int ctaW = Math.min(62, Math.max(48, cardW / 3));
                    int ctaX = cx + cardW - 6 - ctaW;
                    int srvW = ctaX - 4 - (cx + 6);
                    List<String> srvOptions = deliveryServers(lot);
                    if (srvOptions.size() > 1 && Theme.inside(mx, my, cx + 6, botY, srvW, 17)) {
                        // Cycle delivery server directly on the card
                        Theme.playClick();
                        String cur = targetServerFor(lot);
                        int next = (srvOptions.indexOf(cur) + 1) % srvOptions.size();
                        LOT_TARGET_SERVER.put(lot.id(), srvOptions.get(next));
                        return true;
                    }
                    if (Theme.inside(mx, my, ctaX, botY, ctaW, 17)) {
                        Theme.playClick();
                        openBuyModal(lot);
                        return true;
                    }
                    return true;
                }
            }
        }

        // 7. Footer buttons
        boolean inWorld = minecraft != null && minecraft.player != null;
        if (inWorld && prevBtnX > quickAuctX + quickAuctW + 8) {
            if (Theme.inside(mx, my, quickSellX, footerY, quickSellW, 15)) {
                openCommandInChat("/market sell ");
                return true;
            }
            if (Theme.inside(mx, my, quickAuctX, footerY, quickAuctW, 15)) {
                openCommandInChat("/market auction ");
                return true;
            }
        }
        if (page > 1 && Theme.inside(mx, my, prevBtnX, footerY, prevBtnW, 15)) {
            Theme.playClick();
            page--;
            reload(false);
            return true;
        }
        if (lots.size() >= MarketApi.PAGE_SIZE && Theme.inside(mx, my, nextBtnX, footerY, nextBtnW, 15)) {
            Theme.playClick();
            page++;
            reload(false);
            return true;
        }

        return super.mouseClicked(mx, my, button);
    }

    private void handleMenuPick(OpenMenu menu, String key) {
        Theme.playClick();
        switch (menu) {
            case PACK -> selectPack(key);
            case SERVER -> {
                if (!server.equals(key)) {
                    server = key;
                    reload(true);
                }
            }
            case CATEGORY -> {
                if (!cat.equals(key)) {
                    cat = key;
                    reload(true);
                }
            }
            case SORT -> {
                int idx = Integer.parseInt(key);
                if (sortIdx != idx) {
                    sortIdx = idx;
                    reload(true);
                }
            }
            case ACCOUNT -> {
                switch (key) {
                    case "refresh" -> {
                        Session.refreshInfo();
                        setStatus("Баланс обновлён", false);
                    }
                    case "site" -> Util.getPlatform().openUri(Http.SITE + "/app");
                    case "logout" -> Session.logout().thenRun(() -> Minecraft.getInstance().execute(() -> {
                        setStatus("Вы вышли из кабинета", false);
                        computeLayout();
                    }));
                }
            }
            default -> {}
        }
    }

    private void openCommandInChat(String prefix) {
        Theme.playClick();
        if (minecraft != null && minecraft.player != null) {
            minecraft.setScreen(new ChatScreen(prefix));
        } else {
            setStatus("Зайди на сервер, чтобы выставить предмет командой " + prefix.trim(), false);
        }
    }

    private void openBuyModal(Lot lot) {
        if (!Session.loggedIn()) {
            setStatus("Войди в кабинет (или введи /login на сервере)", true);
            minecraft.setScreen(new LoginScreen(this));
            return;
        }
        List<String> servers = deliveryServers(lot);
        String target = targetServerFor(lot);
        minecraft.setScreen(new BuyScreen(this, lot, icon(lot.itemKey()), servers, target));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && openMenu != OpenMenu.NONE) {
            openMenu = OpenMenu.NONE;
            return true;
        }
        if ((search == null || !search.isFocused()) && BlMarket.OPEN_KEY.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private String spinnerPrefix() {
        String[] frames = {"⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"};
        int idx = (int) ((Theme.time() * 12f) % frames.length);
        return frames[Math.max(0, idx)];
    }

    private List<Component> lotTooltip(Lot l) {
        ItemStack st = icon(l.itemKey());
        String local = MarketApi.displayName(l, st);
        String raw = MarketApi.stripCodes(l.itemName()).trim();

        List<Component> t = new ArrayList<>();
        t.add(Component.literal(local).withStyle(ChatFormatting.WHITE));
        if (!raw.isEmpty() && !raw.equalsIgnoreCase(local)) {
            t.add(Component.literal(raw).withStyle(ChatFormatting.GRAY));
        }
        t.add(Component.literal(l.itemKey()).withStyle(ChatFormatting.DARK_GRAY));
        t.add(Component.literal("Количество: " + l.count() + " шт.").withStyle(ChatFormatting.BLUE));
        if (l.freshness() != null) {
            ChatFormatting fc = l.freshness() >= 70 ? ChatFormatting.GREEN
                    : (l.freshness() >= 35 ? ChatFormatting.GOLD : ChatFormatting.RED);
            t.add(Component.literal("Свежесть: " + l.freshness() + "%").withStyle(fc));
        }
        if (l.isAuction()) {
            t.add(Component.literal("Аукцион · старт " + money(l.startPrice()) + " рын. монет").withStyle(ChatFormatting.YELLOW));
            if (l.currentBid() != null) {
                t.add(Component.literal("Текущая ставка: " + money(l.currentBid()) + " мон. (" + l.bidCount() + " ставок"
                        + (l.topBidder().isEmpty() ? "" : ", лидер " + l.topBidder()) + ")").withStyle(ChatFormatting.AQUA));
            } else {
                t.add(Component.literal("Ставок пока нет").withStyle(ChatFormatting.GRAY));
            }
            t.add(Component.literal("Осталось: " + timeLeft(l.endsIn())).withStyle(ChatFormatting.GRAY));
        } else {
            t.add(Component.literal("Цена: " + money(l.price()) + " рын. монет").withStyle(ChatFormatting.YELLOW));
        }
        t.add(Component.literal("Продавец: " + l.seller()).withStyle(ChatFormatting.GRAY));
        t.add(Component.literal("Сервер лота: " + serverLabel(l.originServer())).withStyle(ChatFormatting.GRAY));
        t.add(Component.literal("Доставка на: " + serverLabel(targetServerFor(l))).withStyle(ChatFormatting.GREEN));
        t.add(Component.literal("Выставлен: " + date(l.createdAt()) + " · #" + l.id()).withStyle(ChatFormatting.DARK_GRAY));
        return t;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
