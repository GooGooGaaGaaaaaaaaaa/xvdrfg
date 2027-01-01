package dev.streamutils;

import com.google.gson.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Web {
    static final HttpClient HTTP = HttpClient.newHttpClient();

    record Reply(int status, JsonObject json) {}

    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    static String form(String... kv) {
        StringJoiner j = new StringJoiner("&");
        for (int i = 0; i < kv.length; i += 2) j.add(kv[i] + "=" + enc(kv[i + 1]));
        return j.toString();
    }

    static Reply send(String method, String url, String formBody, String auth) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url));
        if (auth != null) b.header("Authorization", auth);
        if (formBody != null) b.header("Content-Type", "application/x-www-form-urlencoded");
        b.method(method, formBody == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(formBody));
        HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
        String body = r.body().trim();
        return new Reply(r.statusCode(), body.startsWith("{") ? JsonParser.parseString(body).getAsJsonObject() : new JsonObject());
    }
}
