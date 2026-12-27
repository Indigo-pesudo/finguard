package com.finguard.identity.internal;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Behaves like our frontend: keeps cookies, and returns the CSRF cookie as a header. */
class Browser {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    final Map<String, String> cookies = new TreeMap<>();
    private final String baseUrl;

    Browser(int port) {
        this.baseUrl = "http://127.0.0.1:" + port;
    }

    Response get(String path) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET());
    }

    /** Fetches a CSRF token first if there is none, as the frontend does. */
    Response post(String path, String json) {
        if (!cookies.containsKey("XSRF-TOKEN")) {
            get("/api/v1/auth/me");
        }
        return post(path, json, cookies.get("XSRF-TOKEN"));
    }

    Response post(String path, String json, String csrfHeader) {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(json));
        if (csrfHeader != null) {
            request.header("X-XSRF-TOKEN", csrfHeader);
        }
        return send(request);
    }

    private Response send(HttpRequest.Builder request) {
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

    record Response(HttpResponse<String> raw, List<String> setCookies) {

        int status() {
            return raw.statusCode();
        }

        String body() {
            return raw.body();
        }

        <T> T json(String path) {
            return JsonPath.read(raw.body(), path);
        }

        String setCookie(String name) {
            return setCookies.stream().filter(c -> c.startsWith(name + "=")).reduce((a, b) -> b).orElse(null);
        }
    }
}
