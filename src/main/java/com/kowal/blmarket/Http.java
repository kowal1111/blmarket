package com.kowal.blmarket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Shared HTTP client for bl-modern.ru with a cookie jar. Only the site's session cookies are persisted
 * (config/blmarket/session.json) — never the password.
 */
public final class Http {
    public static final Logger LOG = LoggerFactory.getLogger("BL Market");
    public static final String SITE = "https://bl-modern.ru";
    private static final URI SITE_URI = URI.create(SITE + "/");
    private static final Gson GSON = new Gson();

    private static final CookieManager COOKIES = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .cookieHandler(COOKIES)
            .build();
    private static boolean loaded;

    private Http() {}

    public record Result(int status, JsonObject json) {
        public boolean ok() {
            return status >= 200 && status < 300 && (!json.has("success") || json.get("success").getAsBoolean());
        }

        public String message(String fallback) {
            return json.has("message") && !json.get("message").isJsonNull() ? json.get("message").getAsString() : fallback;
        }
    }

    public static CompletableFuture<Result> get(String url) {
        loadCookies();
        return send(base(url).GET().build());
    }

    public static CompletableFuture<Result> post(String url, JsonObject body) {
        loadCookies();
        return send(base(url)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build());
    }

    private static HttpRequest.Builder base(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("User-Agent", "BLMarket-Mod/1.1");
    }

    private static CompletableFuture<Result> send(HttpRequest req) {
        return CLIENT.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenApply(resp -> {
            JsonObject json;
            try {
                JsonElement el = JsonParser.parseString(resp.body());
                json = el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
            } catch (Exception e) {
                json = new JsonObject();
                json.addProperty("success", false);
                json.addProperty("message", "Сайт ответил не JSON (HTTP " + resp.statusCode() + ")");
            }
            return new Result(resp.statusCode(), json);
        });
    }

    // ---- cookie persistence ----

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("blmarket").resolve("session.json");
    }

    private static synchronized void loadCookies() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonArray arr = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonArray();
            long now = System.currentTimeMillis() / 1000;
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                long expires = o.get("expires").getAsLong();
                if (expires > 0 && expires <= now) continue;
                HttpCookie c = new HttpCookie(o.get("name").getAsString(), o.get("value").getAsString());
                c.setPath(o.has("path") ? o.get("path").getAsString() : "/");
                if (o.has("domain") && !o.get("domain").getAsString().isEmpty()) c.setDomain(o.get("domain").getAsString());
                c.setSecure(o.has("secure") && o.get("secure").getAsBoolean());
                c.setHttpOnly(true);
                c.setVersion(0);
                c.setMaxAge(expires > 0 ? expires - now : -1);
                COOKIES.getCookieStore().add(SITE_URI, c);
            }
        } catch (Exception e) {
            LOG.warn("Could not read saved site session", e);
        }
    }

    public static synchronized void saveCookies() {
        try {
            long now = System.currentTimeMillis() / 1000;
            JsonArray arr = new JsonArray();
            for (HttpCookie c : COOKIES.getCookieStore().get(SITE_URI)) {
                if (c.hasExpired()) continue;
                JsonObject o = new JsonObject();
                o.addProperty("name", c.getName());
                o.addProperty("value", c.getValue());
                o.addProperty("path", c.getPath() == null ? "/" : c.getPath());
                o.addProperty("domain", c.getDomain() == null ? "" : c.getDomain());
                o.addProperty("secure", c.getSecure());
                // session cookies (maxAge -1) are kept for 30 days on our side; the server decides if they are still valid
                o.addProperty("expires", c.getMaxAge() > 0 ? now + c.getMaxAge() : now + 30L * 86400);
                arr.add(o);
            }
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, GSON.toJson(arr), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.warn("Could not save site session", e);
        }
    }

    public static synchronized void clearCookies() {
        COOKIES.getCookieStore().removeAll();
        try {
            Files.deleteIfExists(file());
        } catch (Exception e) {
            LOG.warn("Could not delete saved site session", e);
        }
    }
}
