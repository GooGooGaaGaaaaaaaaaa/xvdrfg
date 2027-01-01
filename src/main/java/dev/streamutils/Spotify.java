package dev.streamutils;

import com.google.gson.JsonObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Consumer;

/** Spotify PKCE login and playback controls. */
class Spotify {
    private static final String REDIRECT = "http://127.0.0.1:8888/callback";
    private String clientId, access, refresh;
    private long expires;

    /** Blocking: waits up to 3 minutes for the browser redirect. */
    void login(String id, Consumer<String> openUrl) throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] bytes = new byte[48];
        random.nextBytes(bytes);
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String verifier = b64.encodeToString(bytes);
        String challenge = b64.encodeToString(MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        random.nextBytes(bytes);
        String state = b64.encodeToString(bytes);
        String code = null;
        try (ServerSocket server = new ServerSocket(8888, 5, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(180_000);
            openUrl.accept("https://accounts.spotify.com/authorize?" + Web.form(
                    "response_type", "code", "client_id", id, "redirect_uri", REDIRECT, "state", state,
                    "scope", "user-read-currently-playing user-modify-playback-state",
                    "code_challenge_method", "S256", "code_challenge", challenge));
            while (code == null) {
                try (Socket s = server.accept()) {
                    String line = new BufferedReader(new InputStreamReader(s.getInputStream())).readLine();
                    Map<String, String> q = new HashMap<>();
                    if (line != null && line.contains("?")) {
                        for (String p : line.substring(line.indexOf('?') + 1, line.lastIndexOf(' ')).split("&")) {
                            String[] kv = p.split("=", 2);
                            if (kv.length == 2) q.put(kv[0], kv[1]);
                        }
                    }
                    if (state.equals(q.get("state"))) code = q.get("code");
                    s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\n"
                            + (code != null ? "Done. Go back to Minecraft." : "Waiting.")).getBytes());
                    if (q.containsKey("error")) throw new IOException("Spotify: " + q.get("error"));
                }
            }
        }
        clientId = id;
        token(Web.form("grant_type", "authorization_code", "code", code, "redirect_uri", REDIRECT,
                "client_id", id, "code_verifier", verifier));
    }

    private void token(String body) throws Exception {
        Web.Reply r = Web.send("POST", "https://accounts.spotify.com/api/token", body, null);
        if (r.status() != 200) throw new IOException("Spotify login failed: " + r.json());
        access = r.json().get("access_token").getAsString();
        if (r.json().has("refresh_token")) refresh = r.json().get("refresh_token").getAsString();
        expires = System.currentTimeMillis() + (r.json().get("expires_in").getAsLong() - 60) * 1000;
    }

    private synchronized Web.Reply api(String method, String path) throws Exception {
        if (access == null) throw new IOException("Run /stream spotify login first");
        if (System.currentTimeMillis() > expires)
            token(Web.form("grant_type", "refresh_token", "refresh_token", refresh, "client_id", clientId));
        return Web.send(method, "https://api.spotify.com/v1/me/player/" + path, null, "Bearer " + access);
    }

    void control(String action) throws Exception {
        String method = action.equals("next") ? "POST" : "PUT";
        int status = api(method, action).status();
        if (status >= 300) throw new IOException("Spotify returned " + status + " (needs Premium and an active device)");
    }

    String nowPlaying() throws Exception {
        JsonObject j = api("GET", "currently-playing").json();
        if (!j.has("item") || j.get("item").isJsonNull()) return "Nothing playing";
        JsonObject item = j.getAsJsonObject("item");
        String name = item.get("name").getAsString();
        if (!item.has("artists")) return name;
        return name + " by " + item.getAsJsonArray("artists").get(0).getAsJsonObject().get("name").getAsString();
    }
}
