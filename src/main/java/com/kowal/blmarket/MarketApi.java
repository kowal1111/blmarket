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

    /** Balance and market settings for the logged-in player. */
    public static CompletableFuture<Http.Result> info() {
        return Http.get(API + "?action=info");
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
