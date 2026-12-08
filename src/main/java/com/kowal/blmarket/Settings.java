package com.kowal.blmarket;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client preferences persisted in config/blmarket/settings.json:
 * - per-modpack default delivery server ("" = auto: current server if on same pack, else lot's server)
 * - winter / New Year visual toggle
 */
public final class Settings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, String> DEFAULT_DELIVERY = new HashMap<>();
    private static boolean loaded;

    private Settings() {}

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("blmarket").resolve("settings.json");
    }

    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("winter_mode") && root.get("winter_mode").isJsonPrimitive()) {
                Theme.winterMode = root.get("winter_mode").getAsBoolean();
            }
            if (root.has("default_delivery") && root.get("default_delivery").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("default_delivery").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) {
                        DEFAULT_DELIVERY.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            }
        } catch (Exception e) {
            Http.LOG.warn("Could not read blmarket settings.json", e);
        }
    }

    public static synchronized void save() {
        try {
            JsonObject root = new JsonObject();
            root.addProperty("winter_mode", Theme.winterMode);
            JsonObject del = new JsonObject();
            for (Map.Entry<String, String> e : DEFAULT_DELIVERY.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    del.addProperty(e.getKey(), e.getValue());
                }
            }
            root.add("default_delivery", del);
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Http.LOG.warn("Could not save blmarket settings.json", e);
        }
    }

    /** Configured delivery server key for a pack, or "" for Auto. */
    public static synchronized String configuredDelivery(String pack) {
        load();
        return DEFAULT_DELIVERY.getOrDefault(pack, "");
    }

    public static synchronized void setConfiguredDelivery(String pack, String serverKey) {
        load();
        if (serverKey == null || serverKey.isEmpty()) {
            DEFAULT_DELIVERY.remove(pack);
        } else {
            DEFAULT_DELIVERY.put(pack, serverKey);
        }
        save();
    }

    /**
     * Resolves the effective delivery server for a lot given the pack's allowed servers:
     * 1) Explicit user choice for this pack (if valid for this pack)
     * 2) Current connected BL-Modern server (if part of this pack)
     * 3) Lot's origin server (or first server of the pack)
     */
    public static String resolveDelivery(String pack, List<String> allowedServers, String originServer) {
        String pref = configuredDelivery(pack);
        if (!pref.isEmpty() && allowedServers.contains(pref)) {
            return pref;
        }
        String here = Session.currentServerKey();
        if (here != null && allowedServers.contains(here)) {
            return here;
        }
        if (originServer != null && allowedServers.contains(originServer)) {
            return originServer;
        }
        return allowedServers.isEmpty() ? (originServer == null ? "" : originServer) : allowedServers.get(0);
    }
}
