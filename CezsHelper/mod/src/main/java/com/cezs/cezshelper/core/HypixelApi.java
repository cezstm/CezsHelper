package com.cezs.cezshelper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.zip.GZIPInputStream;

/** Thin blocking client for api.hypixel.net v2 (call from a background thread). */
public final class HypixelApi {
    public static final String BASE = "https://api.hypixel.net/v2";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

    public static final class ApiException extends IOException {
        public ApiException(String m) { super(m); }
    }

    private HypixelApi() {}

    public static JsonObject get(String url, String apiKey) throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept-Encoding", "gzip")
                .header("User-Agent", "CezsHelper/1.0");
        if (apiKey != null && !apiKey.isBlank()) b.header("API-Key", apiKey.trim());
        HttpResponse<byte[]> r;
        try {
            r = HTTP.send(b.GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException("Interrupted");
        }
        byte[] body = r.body();
        if (r.headers().firstValue("Content-Encoding").map(v -> v.contains("gzip")).orElse(false)) {
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) { body = in.readAllBytes(); }
        }
        String text = new String(body, StandardCharsets.UTF_8);
        JsonObject json = null;
        try {
            JsonElement el = JsonParser.parseString(text);
            if (el.isJsonObject()) json = el.getAsJsonObject();
        } catch (Exception ignored) {}
        int code = r.statusCode();
        if (code == 403) throw new ApiException("Invalid API key - make a new one at developer.hypixel.net");
        if (code == 429) throw new ApiException("Hypixel rate limit hit - wait a minute");
        if (code >= 400 || json == null || (json.has("success") && !json.get("success").getAsBoolean())) {
            String cause = json != null && json.has("cause") ? json.get("cause").getAsString() : "HTTP " + code;
            throw new ApiException(cause);
        }
        return json;
    }

    public static JsonObject profiles(String uuid, String key) throws IOException {
        return get(BASE + "/skyblock/profiles?uuid=" + uuid.replace("-", ""), key);
    }
    public static JsonObject bazaar() throws IOException { return get(BASE + "/skyblock/bazaar", null); }
    public static JsonObject auctions(int page) throws IOException { return get(BASE + "/skyblock/auctions?page=" + page, null); }
    public static JsonObject auctionsEnded() throws IOException { return get(BASE + "/skyblock/auctions_ended", null); }
    public static JsonObject skills() throws IOException { return get(BASE + "/resources/skyblock/skills", null); }
}
