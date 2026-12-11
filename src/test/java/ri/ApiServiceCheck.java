package ri;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class ApiServiceCheck {
    private static final String FAKE_TOKEN = "fixture-test-credential";
    private static final AtomicReference<String> AUTHORIZATION = new AtomicReference<>();
    private static final AtomicReference<String> MODEL = new AtomicReference<>();
    private static final AtomicInteger REDIRECTS = new AtomicInteger();

    private ApiServiceCheck() {}

    public static void main(String[] args) throws Exception {
        Path config = Files.createTempDirectory("ri-api-test-");
        HttpServer provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/", ApiServiceCheck::respond);
        provider.start();
        try {
            String origin = "http://127.0.0.1:" + provider.getAddress().getPort();
            ApiService api = new ApiService(config);
            for (ApiProfile.Provider p : ApiProfile.Provider.values()) {
                api.change(new ApiProfile(p, origin + "/v1/chat/completions", "available", false));
                check(api.profile().endpoint.equals(origin + "/v1"));
                check(api.models().equals(Arrays.asList("available", "other:latest")));
            }
            invalid("http://external.example/v1");
            invalid("https://user@example.com/v1");
            invalid("https://example.com/v1?key=secret");
            invalid("//localhost/v1");
            api.change(new ApiProfile(ApiProfile.Provider.OLLAMA, origin + "/v1", "available", false));
            api.setKey(FAKE_TOKEN);
            check(Files.readAllLines(config.resolve("connection.properties")).stream().noneMatch(s -> s.contains(FAKE_TOKEN)));
            if (Files.getFileAttributeView(config, PosixFileAttributeView.class) != null) {
                check(Files.getPosixFilePermissions(config.resolve("credential.properties"))
                        .equals(PosixFilePermissions.fromString("rw-------")));
            }
            check("hello [redacted]".equals(api.chat(new JsonObject())));
            check("available".equals(MODEL.get()));
            check(("Bearer " + FAKE_TOKEN).equals(AUTHORIZATION.get()));
            api.reload();
            api.test();
            check(new ApiService(config).hasKey());
            api.change(new ApiProfile(ApiProfile.Provider.OLLAMA, origin + "/alternate", "available", false));
            api.test();
            check(AUTHORIZATION.get() == null);
            api.change(new ApiProfile(ApiProfile.Provider.OLLAMA, origin + "/v1", "available", false));
            api.test();
            check(("Bearer " + FAKE_TOKEN).equals(AUTHORIZATION.get()));
            api.change(new ApiProfile(ApiProfile.Provider.GEMINI, origin + "/v1", "available", false));
            api.test();
            check(AUTHORIZATION.get() == null);
            for (String[] row : new String[][] {{"auth", "auth"}, {"rate", "rate"},
                    {"missing", "model_unavailable"}, {"invalid-model", "model_unavailable"},
                    {"redirect", "http"}, {"format", "format"}}) {
                api.change(new ApiProfile(ApiProfile.Provider.OLLAMA, origin + "/v1", row[0], false));
                expectFailure(api, row[1]);
            }
            check(REDIRECTS.get() == 0);
            api.clearKey();
            check(!Files.exists(config.resolve("credential.properties")));
            api.reload();
            check(!api.hasKey());
            provider.stop(0);
            expectFailure(api, "network");
            System.out.println("PASS: all provider profiles, models, credential scoping/redaction/reload/clear, HTTP failures and redirect blocking");
        } finally {
            provider.stop(0);
            try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(config)) {
                for (Path file : files) Files.delete(file);
            }
            Files.delete(config);
        }
    }

    private static void invalid(String url) {
        try {
            new ApiProfile(ApiProfile.Provider.OPENAI, url, "available", false);
            throw new AssertionError("Invalid endpoint accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    private static void expectFailure(ApiService api, String expected) throws Exception {
        try {
            api.test();
            throw new AssertionError("Expected " + expected);
        } catch (ApiService.Failure failure) {
            check(expected.equals(failure.reason));
        }
    }

    private static void respond(HttpExchange exchange) throws IOException {
        AUTHORIZATION.set(exchange.getRequestHeaders().getFirst("Authorization"));
        String path = exchange.getRequestURI().getPath();
        try {
            if (path.equals("/other")) {
                REDIRECTS.incrementAndGet();
                write(exchange, 500, "{}");
            } else if (path.endsWith("/models")) {
                write(exchange, 200, "{\"data\":[{\"id\":\"available\"},{\"id\":\"other:latest\"}]}");
            } else {
                JsonObject body = new JsonParser().parse(new java.io.InputStreamReader(
                        exchange.getRequestBody(), StandardCharsets.UTF_8)).getAsJsonObject();
                String model = body.get("model").getAsString();
                MODEL.set(model);
                switch (model) {
                    case "auth": write(exchange, 401, "{}"); break;
                    case "rate": write(exchange, 429, "{}"); break;
                    case "missing": write(exchange, 404, "{}"); break;
                    case "invalid-model": write(exchange, 400, "{\"error\":{\"code\":\"model_not_found\"}}"); break;
                    case "format": write(exchange, 200, "{}"); break;
                    case "redirect":
                        exchange.getResponseHeaders().set("Location", "/other");
                        write(exchange, 307, "{}");
                        break;
                    default: write(exchange, 200,
                            "{\"choices\":[{\"message\":{\"content\":\"hello " + FAKE_TOKEN + "\"}}]}");
                }
            }
        } finally {
            exchange.close();
        }
    }

    private static void write(HttpExchange exchange, int code, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, body.length);
        exchange.getResponseBody().write(body);
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError("API assertion failed");
    }
}
