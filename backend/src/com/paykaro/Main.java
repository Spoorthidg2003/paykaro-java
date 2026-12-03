package com.paykaro;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;

/**
 * PayKaro: a dummy payment gateway API on the JDK's built-in HTTP server (Java 21, no dependencies).
 *
 * <p>Environment: PORT (default 8080), ALLOWED_ORIGIN (comma-separated, default *),
 * STATIC_DIR (frontend folder to serve, default "frontend").
 */
public final class Main {
    private static final int MAX_BODY_BYTES = 16 * 1024;

    private final Api api;
    private final Path staticDir;
    private final Set<String> origins;

    private Main(Api api, Path staticDir, Set<String> origins) {
        this.api = api;
        this.staticDir = staticDir;
        this.origins = origins;
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(env("PORT", "8080"));
        Path dir = Path.of(env("STATIC_DIR", "frontend")).toAbsolutePath().normalize();
        Set<String> origins = parseOrigins(env("ALLOWED_ORIGIN", "*"));
        HttpServer server = start(port, dir, origins, System::currentTimeMillis);
        System.out.println("PayKaro listening on port " + server.getAddress().getPort()
                + " | CORS: " + (origins.contains("*") ? "any origin" : origins)
                + " | frontend: " + (Files.isDirectory(dir) ? dir : "not served (API only)"));
    }

    static HttpServer start(int port, Path staticDir, Set<String> origins, LongSupplier clock) throws IOException {
        Main app = new Main(new Api(clock), staticDir, origins);
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", app::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        return server;
    }

    static Set<String> parseOrigins(String raw) {
        Set<String> out = new LinkedHashSet<>();
        for (String o : raw.split(",")) {
            String t = o.trim();
            while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
            if (!t.isEmpty()) out.add(t);
        }
        if (out.isEmpty()) out.add("*");
        return out;
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v.trim();
    }

    // ---------- Request handling ----------

    private void handle(HttpExchange ex) throws IOException {
        long t0 = System.nanoTime();
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        int status = 500;
        try {
            cors(ex);
            ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            if (path.equals("/api") || path.startsWith("/api/")) {
                if (method.equals("OPTIONS")) {
                    ex.sendResponseHeaders(204, -1);
                    status = 204;
                } else {
                    Api.Result r = api.route(method, path, ex.getRequestHeaders().getFirst("X-Client-Id"), () -> readBody(ex));
                    status = sendJson(ex, r.status(), r.body());
                }
            } else {
                status = staticFile(ex, method, path);
            }
        } catch (ApiException e) {
            status = sendJson(ex, e.status, e.body());
        } catch (Exception e) {
            e.printStackTrace();
            status = sendJson(ex, 500, new ApiException(500, "INTERNAL_ERROR", "Something went wrong on the server.").body());
        } finally {
            ex.close();
            System.out.printf("%s %s %d %dms%n", method, path, status, (System.nanoTime() - t0) / 1_000_000);
        }
    }

    private static Map<String, Object> readBody(HttpExchange ex) {
        try {
            byte[] raw = ex.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
            if (raw.length > MAX_BODY_BYTES) throw new ApiException(413, "PAYLOAD_TOO_LARGE", "The request body is too large.");
            String text = new String(raw, StandardCharsets.UTF_8).trim();
            return text.isEmpty() ? new LinkedHashMap<>() : Json.parseObject(text);
        } catch (IOException e) {
            throw new ApiException(400, "BAD_REQUEST", "Could not read the request body.");
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "BAD_REQUEST", "The request body must be a valid JSON object. (" + e.getMessage() + ")");
        }
    }

    private void cors(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null) return;
        Headers h = ex.getResponseHeaders();
        if (origins.contains("*")) {
            h.set("Access-Control-Allow-Origin", "*");
        } else if (origins.contains(origin)) {
            h.set("Access-Control-Allow-Origin", origin);
            h.add("Vary", "Origin");
        } else {
            return;
        }
        h.set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type, X-Client-Id");
        h.set("Access-Control-Max-Age", "86400");
    }

    private static int sendJson(HttpExchange ex, int status, Object body) throws IOException {
        byte[] bytes = Json.write(body).getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
        return status;
    }

    // ---------- Static frontend (optional) ----------

    private int staticFile(HttpExchange ex, String method, String path) throws IOException {
        boolean head = method.equals("HEAD");
        if (!method.equals("GET") && !head) throw new ApiException(405, "METHOD_NOT_ALLOWED", "Use GET.");
        if (staticDir == null || !Files.isDirectory(staticDir)) {
            if (path.equals("/")) return sendJson(ex, 200, Map.of("service", "PayKaro API", "health", "/api/health"));
            throw ApiException.notFound("NOT_FOUND", "Not found.");
        }
        String rel = path.equals("/") ? "index.html" : path.substring(1);
        Path file;
        try {
            file = staticDir.resolve(rel).normalize();
        } catch (InvalidPathException e) {
            throw ApiException.notFound("NOT_FOUND", "Not found.");
        }
        boolean hidden = rel.startsWith(".") || rel.contains("/.");
        if (hidden || !file.startsWith(staticDir) || !Files.isRegularFile(file)) {
            throw ApiException.notFound("NOT_FOUND", "Not found.");
        }
        byte[] bytes = Files.readAllBytes(file);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", contentType(file.getFileName().toString()));
        h.set("Cache-Control", "no-cache");
        if (head) {
            ex.sendResponseHeaders(200, -1);
        } else {
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        }
        return 200;
    }

    private static String contentType(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".html")) return "text/html; charset=utf-8";
        if (n.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (n.endsWith(".css")) return "text/css; charset=utf-8";
        if (n.endsWith(".json")) return "application/json; charset=utf-8";
        if (n.endsWith(".svg")) return "image/svg+xml";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".ico")) return "image/x-icon";
        if (n.endsWith(".txt") || n.endsWith(".md")) return "text/plain; charset=utf-8";
        return "application/octet-stream";
    }
}
