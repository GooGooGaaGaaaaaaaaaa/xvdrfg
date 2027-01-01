package dev.streamutils;

import com.google.gson.JsonObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.*;
import javax.net.ssl.SSLSocketFactory;

/** Twitch device-code login plus chat over IRC. */
class Twitch {
    interface Chat { void message(String user, String text); }

    private final Consumer<String> log;
    private final Chat chat;
    private volatile Writer out;
    private volatile BufferedReader in;
    private volatile String channel;
    private volatile int session;

    Twitch(Consumer<String> log, Chat chat) { this.log = log; this.chat = chat; }

    /** Blocking: run off the game thread. */
    void login(String clientId) throws Exception {
        String scopes = "chat:read chat:edit";
        Web.Reply start = Web.send("POST", "https://id.twitch.tv/oauth2/device",
                Web.form("client_id", clientId, "scopes", scopes), null);
        if (start.status() != 200) throw new IOException("Twitch refused the client ID: " + start.json());
        JsonObject d = start.json();
        log.accept("Open " + d.get("verification_uri").getAsString() + " and approve code " + d.get("user_code").getAsString());
        long deadline = System.currentTimeMillis() + d.get("expires_in").getAsLong() * 1000;
        long wait = d.get("interval").getAsLong() * 1000;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(wait);
            Web.Reply r = Web.send("POST", "https://id.twitch.tv/oauth2/token", Web.form(
                    "client_id", clientId, "scopes", scopes, "device_code", d.get("device_code").getAsString(),
                    "grant_type", "urn:ietf:params:oauth:grant-type:device_code"), null);
            if (r.status() == 200) {
                connect(r.json().get("access_token").getAsString());
                return;
            }
        }
        throw new IOException("Login code expired");
    }

    private void connect(String token) throws Exception {
        Web.Reply v = Web.send("GET", "https://id.twitch.tv/oauth2/validate", null, "OAuth " + token);
        if (v.status() != 200) throw new IOException("Token check failed");
        String name = v.json().get("login").getAsString();
        var socket = SSLSocketFactory.getDefault().createSocket("irc.chat.twitch.tv", 6697);
        int mine = ++session;
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
        channel = name;
        raw("PASS oauth:" + token);
        raw("NICK " + name);
        raw("JOIN #" + name);
        log.accept("Connected to #" + name);
        BufferedReader reader = in;
        Thread t = new Thread(() -> read(reader, mine), "streamutils-chat");
        t.setDaemon(true);
        t.start();
    }

    private void read(BufferedReader reader, int mine) {
        try (reader) {
            String line;
            while (mine == session && (line = reader.readLine()) != null) {
                if (line.startsWith("PING")) { raw("PONG" + line.substring(4)); continue; }
                int cmd = line.indexOf(" PRIVMSG #");
                int bang = line.indexOf('!');
                int text = cmd < 0 ? -1 : line.indexOf(" :", cmd);
                if (text > 0 && bang > 1 && bang < cmd) chat.message(line.substring(1, bang), line.substring(text + 2).trim());
            }
        } catch (IOException e) {
            log.accept("Chat error: " + e.getMessage());
        }
        if (mine == session) log.accept("Chat disconnected. Run /stream login again.");
    }

    synchronized void say(String text) {
        if (channel != null) raw("PRIVMSG #" + channel + " :" + text);
    }

    private synchronized void raw(String line) {
        try {
            out.write(line.replaceAll("[\\r\\n]", " ") + "\r\n");
            out.flush();
        } catch (IOException e) {
            log.accept("Chat send failed: " + e.getMessage());
        }
    }
}
