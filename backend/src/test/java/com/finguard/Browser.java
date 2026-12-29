package com.finguard;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/** Behaves like our frontend: keeps cookies, and returns the CSRF cookie as a header. */
public class Browser {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public final Map<String, String> cookies = new TreeMap<>();
    private final String baseUrl;
    private String forwardedFor;

    public Browser(int port) {
        this.baseUrl = "http://127.0.0.1:" + port;
    }

    /** Adds the header that a proxy uses to pass on the address of the visitor. */
    public Browser forwardedFor(String address) {
        forwardedFor = address;
        return this;
    }

    public Response get(String path) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET());
    }

    public Response post(String path, String json) {
        return send("POST", path, json);
    }

    public Response put(String path, String json) {
        return send("PUT", path, json);
    }

    public Response delete(String path) {
        return send("DELETE", path, "");
    }

    /** Fetches a CSRF token first if there is none, as the frontend does. */
    public Response send(String method, String path, String json) {
        if (method.equals("GET")) {
            return get(path);
        }
        if (!cookies.containsKey("XSRF-TOKEN")) {
            get("/api/v1/auth/me");
        }
        return send(method, path, json, cookies.get("XSRF-TOKEN"));
    }

    public Response send(String method, String path, String json, String csrfHeader) {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .method(method, BodyPublishers.ofString(json));
        if (csrfHeader != null) {
            request.header("X-XSRF-TOKEN", csrfHeader);
        }
        if (path.endsWith("/payments") || path.endsWith("/expenses") || path.endsWith("/credit-notes")
                || path.endsWith("/tds-deductions")) {
            request.header("Idempotency-Key", UUID.randomUUID().toString());
        }
        return send(request);
    }

    /** Records a payment or expense with a chosen key, such as when a form is sent twice. */
    public Response postWithKey(String path, String json, String key) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN")).header("Idempotency-Key", key)
                .POST(BodyPublishers.ofString(json)));
    }

    /** Sends a file as a form does. {@code fields} has pairs of a name and a value. */
    public Response upload(String path, byte[] file, String key, String... fields) {
        if (!cookies.containsKey("XSRF-TOKEN")) {
            get("/api/v1/auth/me");
        }
        var content = new ByteArrayOutputStream();
        for (int i = 0; i < fields.length; i += 2) {
            content.writeBytes(("--BOUNDARY\r\nContent-Disposition: form-data; name=\"" + fields[i] + "\"\r\n\r\n"
                    + fields[i + 1] + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        content.writeBytes("--BOUNDARY\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.csv\"\r\n\r\n"
                .getBytes(StandardCharsets.UTF_8));
        content.writeBytes(file);
        content.writeBytes("\r\n--BOUNDARY--\r\n".getBytes(StandardCharsets.UTF_8));
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "multipart/form-data; boundary=BOUNDARY")
                .header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN")).header("Idempotency-Key", key)
                .POST(BodyPublishers.ofByteArray(content.toByteArray())));
    }

    private Response send(HttpRequest.Builder request) {
        if (forwardedFor != null) {
            request.header("X-Forwarded-For", forwardedFor);
        }
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookies.entrySet().stream()
                    .map(c -> c.getKey() + "=" + c.getValue()).collect(Collectors.joining("; ")));
        }
        try {
            var response = HTTP.send(request.build(), BodyHandlers.ofString());
            var setCookies = response.headers().allValues("Set-Cookie");
            for (var cookie : setCookies) {
                var pair = cookie.split(";", 2)[0].split("=", 2);
                if (pair[1].isEmpty() || cookie.contains("Max-Age=0")) {
                    cookies.remove(pair[0]);
                } else {
                    cookies.put(pair[0], pair[1]);
                }
            }
            return new Response(response, setCookies);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    public record Response(HttpResponse<String> raw, List<String> setCookies) {

        public int status() {
            return raw.statusCode();
        }

        public String body() {
            return raw.body();
        }

        public <T> T json(String path) {
            return JsonPath.read(raw.body(), path);
        }

        public String setCookie(String name) {
            return setCookies.stream().filter(c -> c.startsWith(name + "=")).reduce((a, b) -> b).orElse(null);
        }
    }
}
