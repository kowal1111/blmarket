package com.kowal.blmarket;

import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Site login state. One account works for the site, the launcher and all BL-Modern servers, so the
 * password typed in {@code /login} / {@code /register} on a BL-Modern server also logs the mod into the
 * site. The password is only sent to bl-modern.ru over HTTPS and is never stored; only session cookies are.
 */
public final class Session {
    private static final String AUTH = Http.SITE + "/api/index.php";

    /** Logged-in site nick, or null. */
    public static volatile String user;
    public static volatile boolean checked;
    public static volatile Long balance;
    public static volatile Long blCoins;
    public static volatile long minIncrement = 1;
    public static volatile boolean marketEnabled = true;

    private Session() {}

    public static boolean loggedIn() {
        return user != null;
    }

    /** Ask the site whether the saved cookies are still a valid session; also refreshes balance. */
    public static CompletableFuture<Boolean> check() {
        return Http.get(AUTH + "?action=check").thenCompose(r -> {
            checked = true;
            boolean auth = r.json().has("authenticated") && r.json().get("authenticated").getAsBoolean();
            if (!auth) {
                user = null;
                balance = null;
                blCoins = null;
                return CompletableFuture.completedFuture(false);
            }
            user = nameFrom(r.json(), user);
            extractCoins(r.json());
            Http.saveCookies();
            return refreshInfo().thenApply(x -> true);
        }).exceptionally(t -> {
            checked = true;
            return loggedIn();
        });
    }

    public static CompletableFuture<Void> refreshInfo() {
        return MarketApi.info().thenAccept(r -> {
            if (!r.ok()) return;
            JsonObject j = r.json();
            if (j.has("market_balance") && !j.get("market_balance").isJsonNull()) balance = j.get("market_balance").getAsLong();
            extractCoins(j);
            if (j.has("min_increment") && !j.get("min_increment").isJsonNull()) minIncrement = Math.max(1, j.get("min_increment").getAsLong());
            if (j.has("enabled") && !j.get("enabled").isJsonNull()) marketEnabled = j.get("enabled").getAsBoolean();
        }).exceptionally(t -> null);
    }

    private static void extractCoins(JsonObject j) {
        try {
            if (j.has("bl_balance") && !j.get("bl_balance").isJsonNull()) blCoins = j.get("bl_balance").getAsLong();
            else if (j.has("bl_coins") && !j.get("bl_coins").isJsonNull()) blCoins = j.get("bl_coins").getAsLong();
            else if (j.has("coins") && !j.get("coins").isJsonNull()) blCoins = j.get("coins").getAsLong();
            else if (j.has("user") && j.get("user").isJsonObject()) {
                JsonObject u = j.getAsJsonObject("user");
                if (u.has("bl_balance") && !u.get("bl_balance").isJsonNull()) blCoins = u.get("bl_balance").getAsLong();
                else if (u.has("bl_coins") && !u.get("bl_coins").isJsonNull()) blCoins = u.get("bl_coins").getAsLong();
                else if (u.has("coins") && !u.get("coins").isJsonNull()) blCoins = u.get("coins").getAsLong();
            }
        } catch (Exception ignored) {
        }
    }

    /** Completes with null on success or with an error message. */
    public static CompletableFuture<String> login(String nick, String password) {
        JsonObject body = new JsonObject();
        body.addProperty("username", nick);
        body.addProperty("password", password);
        body.addProperty("remember", true);
        return Http.post(AUTH + "?action=login", body).thenCompose(r -> {
            if (!r.ok()) return CompletableFuture.completedFuture(r.message("Не удалось войти (HTTP " + r.status() + ")"));
            user = nameFrom(r.json(), nick);
            extractCoins(r.json());
            checked = true;
            Http.saveCookies();
            return refreshInfo().thenApply(x -> (String) null);
        }).exceptionally(t -> "Нет связи с сайтом: " + rootMessage(t));
    }

    public static CompletableFuture<Void> logout() {
        return Http.post(AUTH + "?action=logout", new JsonObject()).handle((r, t) -> {
            user = null;
            balance = null;
            blCoins = null;
            Http.clearCookies();
            return null;
        });
    }

    private static String nameFrom(JsonObject j, String fallback) {
        try {
            if (j.has("user") && j.get("user").isJsonObject() && j.getAsJsonObject("user").has("username")) {
                return j.getAsJsonObject("user").get("username").getAsString();
            }
            if (j.has("username")) return j.get("username").getAsString();
        } catch (Exception ignored) {
        }
        return fallback;
    }

    static String rootMessage(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    // ---- servers ----

    private static String currentHost() {
        ServerData sd = Minecraft.getInstance().getCurrentServer();
        if (sd == null || sd.ip == null) return "";
        String host = sd.ip.trim().toLowerCase(Locale.ROOT);
        int colon = host.indexOf(':');
        if (colon >= 0) host = host.substring(0, colon);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host;
    }

    public static boolean onBlModern() {
        String host = currentHost();
        return host.equals("bl-modern.ru") || host.endsWith(".bl-modern.ru");
    }

    /** Market server key of the server the player is on (tfgm1, tfgm2, gto, ...), or null. */
    public static String currentServerKey() {
        if (!onBlModern()) return null;
        String host = currentHost();
        for (String k : new String[]{"tfgm2", "tfgm1", "stoneblock4", "aero", "gto", "cte2", "start", "gtnh"}) {
            if (host.contains(k)) return k;
        }
        if (host.startsWith("play.")) return "tfgm1";
        return null;
    }

    // ---- auto login from /login and /register ----

    /** Called for every command the player sends (without the leading slash). */
    public static void onCommand(String command) {
        try {
            if (!onBlModern()) return;
            String[] p = command.trim().split("\\s+");
            if (p.length < 2) return;
            String cmd = p[0].toLowerCase(Locale.ROOT);
            boolean login = cmd.equals("login") || cmd.equals("l") || cmd.equals("log");
            boolean register = cmd.equals("register") || cmd.equals("reg");
            if (!login && !register) return;
            String password = p[1];
            String nick = Minecraft.getInstance().getUser().getName();
            CompletableFuture.runAsync(() -> {
                if (register) {
                    try {
                        Thread.sleep(3000);
                    } catch (InterruptedException ignored) {
                    }
                }
            }).thenCompose(x -> login(nick, password)).thenAccept(err -> Minecraft.getInstance().execute(() -> {
                var player = Minecraft.getInstance().player;
                if (player == null) return;
                if (err == null) {
                    player.displayClientMessage(Component.literal("[BL Market] Вход на сайт выполнен"
                            + (balance != null ? ", баланс " + MarketScreen.money(balance) + " рын. монет" : "")
                            + " — маркет на M").withStyle(ChatFormatting.GREEN), false);
                } else {
                    player.displayClientMessage(Component.literal("[BL Market] Не удалось войти на сайт: " + err)
                            .withStyle(ChatFormatting.RED), false);
                }
            }));
        } catch (Exception e) {
            Http.LOG.warn("auto login failed", e);
        }
    }
}
