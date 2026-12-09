package com.kowal.blmarket;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Client for the bl-modern.ru market API. */
public final class MarketApi {
    public static final String SITE = "https://bl-modern.ru";
    private static final String API = SITE + "/api/market.php";
    public static final int PAGE_SIZE = 30;

    private MarketApi() {}

    public record Lot(int id, String seller, String originServer, String itemKey, String itemName, int count,
                      long price, String createdAt, String category, Integer freshness, String saleType,
                      long startPrice, Long currentBid, String topBidder, int bidCount, Long endsIn) {
        public boolean isAuction() {
            return "auction".equals(saleType);
        }
    }

    public record Category(String key, String label, int count) {}

    public record Packs(Map<String, String> packLabels, Map<String, List<String>> packServers,
                        Map<String, String> serverLabels) {}

    public record Query(String pack, int page, String sort, String q, String server, String type, String cat) {}

    public record BidEntry(String bidder, long amount, long age) {}

    public record ChatMessage(int id, String author, String body, long age) {}

    public record LotDetails(Lot lot, String status, List<BidEntry> bids, List<ChatMessage> chat) {}

    public record PricePoint(String date, int deals, long avg, long min, long max) {}

    public record RecentDeal(String soldAt, int count, long total, long unit) {}

    public record PriceSummary(long avg, long min, long max, int deals, Integer trend) {}

    public record SimilarItem(String itemKey, String itemName, long avg, int deals) {}

    public record PriceHistory(List<PricePoint> points, List<RecentDeal> recent,
                               PriceSummary summary, List<SimilarItem> similar) {}

    /**
     * Resolves a clean localized display name (Russian when the player's client uses ru_ru, matching the website),
     * while preserving custom Cyrillic anvil names if present in server itemName.
     */
    public static String displayName(Lot lot, ItemStack stack) {
        String raw = stripCodes(lot.itemName()).trim();
        if (hasCyrillic(raw)) return raw;
        if (stack != null && !stack.isEmpty() && stack.getItem() != Items.BARRIER) {
            String local = stripCodes(stack.getHoverName().getString()).trim();
            if (!local.isEmpty() && !local.startsWith("item.") && !local.startsWith("block.")) {
                return local;
            }
        }
        return raw.isEmpty() ? lot.itemKey() : raw;
    }

    public static String stripCodes(String s) {
        if (s == null || s.isEmpty()) return "";
        String stripped = ChatFormatting.stripFormatting(s);
        return stripped == null ? s : stripped;
    }

    private static boolean hasCyrillic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0400' && c <= '\u04FF') return true;
        }
        return false;
    }

    public static CompletableFuture<List<Lot>> list(Query query) {
        StringBuilder url = new StringBuilder(API).append("?action=list")
                .append("&page=").append(query.page())
                .append("&sort=").append(enc(query.sort()))
                .append("&q=").append(enc(query.q()));
        if (!query.server().isEmpty()) url.append("&server=").append(enc(query.server()));
        if (!query.type().isEmpty()) url.append("&type=").append(enc(query.type()));
        if (!query.cat().isEmpty()) url.append("&cat=").append(enc(query.cat()));
        url.append("&pack=").append(enc(query.pack()));
        return getJson(url.toString()).thenApply(root -> {
            List<Lot> out = new ArrayList<>();
            JsonArray items = root.has("items") && root.get("items").isJsonArray() ? root.getAsJsonArray("items") : new JsonArray();
            for (JsonElement e : items) {
                if (!e.isJsonObject()) continue;
                JsonObject o = e.getAsJsonObject();
                out.add(new Lot(
                        i(o, "id"), s(o, "seller"), s(o, "origin_server"), s(o, "item_key"), s(o, "item_name"),
                        Math.max(1, i(o, "item_count")), l(o, "price"), s(o, "created_at"), s(o, "category"),
                        iOrNull(o, "freshness"), s(o, "sale_type"), l(o, "start_price"), lOrNull(o, "current_bid"),
                        s(o, "top_bidder"), i(o, "bid_count"), lOrNull(o, "ends_in")));
            }
            return out;
        });
    }

    public static CompletableFuture<List<Category>> categories(String pack) {
        return getJson(API + "?action=categories&pack=" + enc(pack)).thenApply(root -> {
            List<Category> out = new ArrayList<>();
            if (root.has("items") && root.get("items").isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray("items")) {
                    JsonObject o = e.getAsJsonObject();
                    out.add(new Category(s(o, "key"), s(o, "label"), i(o, "count")));
                }
            }
            return out;
        });
    }

    public static CompletableFuture<Packs> packs() {
        return getJson(SITE + "/api/market_packs.php").thenApply(root -> {
            Map<String, String> labels = new LinkedHashMap<>();
            Map<String, List<String>> servers = new LinkedHashMap<>();
            Map<String, String> serverLabels = new LinkedHashMap<>();
            if (root.has("modpacks") && root.get("modpacks").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("modpacks").entrySet()) {
                    JsonObject o = e.getValue().getAsJsonObject();
                    labels.put(e.getKey(), s(o, "label"));
                    List<String> srv = new ArrayList<>();
                    if (o.has("servers") && o.get("servers").isJsonArray()) {
                        for (JsonElement x : o.getAsJsonArray("servers")) srv.add(x.getAsString());
                    }
                    servers.put(e.getKey(), srv);
                }
            }
            if (root.has("server_labels") && root.get("server_labels").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("server_labels").entrySet()) {
                    serverLabels.put(e.getKey(), e.getValue().getAsString());
                }
            }
            return new Packs(labels, servers, serverLabels);
        });
    }

    /** Market page of the site for a pack (the hub reads ?pack= from location.search). */
    public static String marketUrl(String pack) {
        return SITE + "/app?pack=" + enc(pack) + "#/market";
    }

    private static CompletableFuture<JsonObject> getJson(String url) {
        return Http.get(url).thenApply(r -> {
            if (!r.ok()) throw new IllegalStateException(r.message("HTTP " + r.status()));
            return r.json();
        });
    }

    /** Buy a fixed-price lot. Needs a site session. */
    public static CompletableFuture<Http.Result> buy(int listingId, String targetServer) {
        JsonObject body = new JsonObject();
        body.addProperty("listing_id", listingId);
        body.addProperty("target_server", targetServer);
        return Http.post(API + "?action=buy", body);
    }

    /** Place a bid on an auction lot. Needs a site session. */
    public static CompletableFuture<Http.Result> bid(int listingId, long amount, String targetServer) {
        JsonObject body = new JsonObject();
        body.addProperty("listing_id", listingId);
        body.addProperty("amount", amount);
        body.addProperty("target_server", targetServer);
        return Http.post(API + "?action=bid", body);
    }

    /** Cancel player's own active listing (returns item; food deposit is forfeited). */
    public static CompletableFuture<Http.Result> cancelLot(int listingId) {
        JsonObject body = new JsonObject();
        body.addProperty("listing_id", listingId);
        return Http.post(API + "?action=cancel", body);
    }

    /** Balance and market settings for the logged-in player. */
    public static CompletableFuture<Http.Result> info() {
        return Http.get(API + "?action=info");
    }

    /** Full lot state including auction bids and lot chat / seller description. */
    public static CompletableFuture<LotDetails> lotDetails(int lotId, Lot fallbackLot) {
        return getJson(API + "?action=lot&id=" + lotId).thenApply(root -> {
            Lot parsedLot = fallbackLot;
            String status = "active";
            if (root.has("lot") && root.get("lot").isJsonObject()) {
                JsonObject o = root.getAsJsonObject("lot");
                status = s(o, "status").isEmpty() ? "active" : s(o, "status");
                parsedLot = new Lot(
                        i(o, "id"), s(o, "seller"), s(o, "origin_server"), s(o, "item_key"), s(o, "item_name"),
                        Math.max(1, i(o, "item_count")), l(o, "price"),
                        s(o, "created_at").isEmpty() && fallbackLot != null ? fallbackLot.createdAt() : s(o, "created_at"),
                        s(o, "category"), iOrNull(o, "freshness"), s(o, "sale_type"), l(o, "start_price"),
                        lOrNull(o, "current_bid"), s(o, "top_bidder"), i(o, "bid_count"), lOrNull(o, "ends_in"));
            }
            List<BidEntry> bids = new ArrayList<>();
            if (root.has("bids") && root.get("bids").isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray("bids")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject b = e.getAsJsonObject();
                    bids.add(new BidEntry(s(b, "bidder"), l(b, "amount"), l(b, "age")));
                }
            }
            List<ChatMessage> chat = new ArrayList<>();
            if (root.has("chat") && root.get("chat").isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray("chat")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject m = e.getAsJsonObject();
                    chat.add(new ChatMessage(i(m, "id"), s(m, "author"), s(m, "body"), l(m, "age")));
                }
            }
            return new LotDetails(parsedLot, status, bids, chat);
        });
    }

    /** Post a message / description into a lot's chat (max 500 chars, requires site session). */
    public static CompletableFuture<Http.Result> sendLotChat(int listingId, String messageBody) {
        JsonObject body = new JsonObject();
        body.addProperty("listing_id", listingId);
        body.addProperty("body", messageBody);
        return Http.post(API + "?action=lot_say", body);
    }

    /** 90-day unit price analytics, chart points, and recent sales for an item. */
    public static CompletableFuture<PriceHistory> priceHistory(String itemKey, String pack) {
        String url = API + "?action=price_history&days=90&item_key=" + enc(itemKey)
                + (pack == null || pack.isEmpty() ? "" : "&pack=" + enc(pack));
        return getJson(url).thenApply(root -> {
            List<PricePoint> points = new ArrayList<>();
            if (root.has("points") && root.get("points").isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray("points")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject p = e.getAsJsonObject();
                    points.add(new PricePoint(s(p, "d"), i(p, "n"), l(p, "avg"), l(p, "min"), l(p, "max")));
                }
            }
            List<RecentDeal> recent = new ArrayList<>();
            if (root.has("recent") && root.get("recent").isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray("recent")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject r = e.getAsJsonObject();
                    recent.add(new RecentDeal(s(r, "sold_at"), Math.max(1, i(r, "count")), l(r, "total"), l(r, "unit")));
                }
            }
            PriceSummary summary = null;
            if (root.has("summary") && root.get("summary").isJsonObject()) {
                JsonObject sm = root.getAsJsonObject("summary");
                summary = new PriceSummary(l(sm, "avg"), l(sm, "min"), l(sm, "max"), i(sm, "deals"), iOrNull(sm, "trend"));
            }
            List<SimilarItem> similar = new ArrayList<>();
            if (root.has("similar") && root.get("similar").isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray("similar")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject si = e.getAsJsonObject();
                    similar.add(new SimilarItem(s(si, "item_key"), s(si, "item_name"), l(si, "avg"), i(si, "deals")));
                }
            }
            return new PriceHistory(points, recent, summary, similar);
        });
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static String s(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static int i(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try {
            return e == null || e.isJsonNull() ? 0 : e.getAsInt();
        } catch (Exception ex) {
            return 0;
        }
    }

    private static Integer iOrNull(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try {
            return e == null || e.isJsonNull() ? null : e.getAsInt();
        } catch (Exception ex) {
            return null;
        }
    }

    private static long l(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try {
            return e == null || e.isJsonNull() ? 0 : e.getAsLong();
        } catch (Exception ex) {
            return 0;
        }
    }

    private static Long lOrNull(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try {
            return e == null || e.isJsonNull() ? null : e.getAsLong();
        } catch (Exception ex) {
            return null;
        }
    }
}
