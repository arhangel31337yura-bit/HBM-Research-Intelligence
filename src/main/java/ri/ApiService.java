package ri;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

final class ApiService {
    private static final String PREFIX = "hbmri.api.";
    private final ApiStore store;
    private final ApiProfile defaults;
    private volatile Connection current;
    private volatile String status = "untested";

    ApiService(Path path) {
        store = new ApiStore(path);
        defaults = defaults();
        current = new Connection(defaults, environmentKey(defaults));
        try {
            reload();
        } catch (IOException | RuntimeException ex) {
            current = new Connection(new ApiProfile(ApiProfile.Provider.OPENAI, ApiProfile.Provider.OPENAI.endpoint, "", false), null);
            status = "storage";
        }
    }

    private static ApiProfile defaults() {
        String url = System.getenv("RI_API_URL"), model = System.getenv("RI_API_MODEL");
        try {
            return new ApiProfile(ApiProfile.Provider.OPENAI,
                    url == null ? ApiProfile.Provider.OPENAI.endpoint : url, model == null ? "" : model, true);
        } catch (IllegalArgumentException ex) {
            return new ApiProfile(ApiProfile.Provider.OPENAI, ApiProfile.Provider.OPENAI.endpoint, "", false);
        }
    }

    private String environmentKey(ApiProfile profile) {
        String key = System.getenv("RI_API_KEY");
        return profile.environmentKey && defaults.environmentKey && profile.matches(defaults.provider, defaults.endpoint)
                && validKey(key) ? key : null;
    }

    private static boolean validKey(String key) { return key != null && key.matches("[!-~]{1,512}"); }

    ApiProfile profile() { return current.profile; }
    boolean hasKey() { return current.key != null; }
    String status() { return status; }

    void reload() throws IOException {
        ApiProfile profile = store.loadProfile(defaults);
        current = new Connection(profile, credential(profile));
        status = "untested";
    }

    void change(ApiProfile profile) throws IOException {
        String key = credential(profile);
        store.saveProfile(profile);
        current = new Connection(profile, key);
        status = "untested";
    }

    void setKey(String key) throws IOException {
        if (!validKey(key)) throw new IllegalArgumentException();
        ApiProfile profile = profile();
        store.saveSecret(profile, key);
        current = new Connection(profile, key);
        status = "untested";
    }

    void clearKey() throws IOException {
        ApiProfile profile = profile();
        ApiProfile disabled = new ApiProfile(profile.provider, profile.endpoint, profile.model, false);
        store.saveProfile(disabled);
        store.deleteSecret();
        current = new Connection(disabled, null);
        status = "untested";
    }

    private String credential(ApiProfile profile) throws IOException {
        Properties stored = store.loadSecret();
        if (!stored.isEmpty()) {
            String key = stored.getProperty("credential");
            return profile.provider.id().equals(stored.getProperty("provider"))
                    && profile.endpoint.equals(stored.getProperty("endpoint")) && validKey(key) ? key : null;
        }
        return environmentKey(profile);
    }

    String chat(JsonObject body) throws Failure {
        Connection snapshot = current;
        if (snapshot.profile.model.isEmpty()) throw new Failure("model_missing");
        body.addProperty("model", snapshot.profile.model);
        if (snapshot.profile.matches(ApiProfile.Provider.OPENAI, ApiProfile.Provider.OPENAI.endpoint)
                && body.has("max_tokens")) {
            body.add("max_completion_tokens", body.remove("max_tokens"));
        }
        try {
            JsonElement value = exchange(snapshot, "/chat/completions", body).getAsJsonObject()
                    .getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message").get("content");
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                throw new Failure("format");
            }
            return snapshot.redact(value.getAsString());
        } catch (RuntimeException ex) {
            throw new Failure("format");
        }
    }

    List<String> models() throws Failure {
        Connection snapshot = current;
        try {
            JsonArray data = exchange(snapshot, "/models", null).getAsJsonObject().getAsJsonArray("data");
            List<String> result = new ArrayList<>();
            for (JsonElement element : data) {
                String id = element.getAsJsonObject().get("id").getAsString();
                if (id.matches("[A-Za-z0-9][A-Za-z0-9._:/@+~-]{0,159}") && id.equals(snapshot.redact(id))) {
                    result.add(id);
                    if (result.size() == 100) break;
                }
            }
            return result;
        } catch (RuntimeException ex) {
            throw new Failure("format");
        }
    }

    void test() throws Failure {
        JsonObject body = new JsonObject();
        JsonArray messages = new JsonArray();
        JsonObject input = new JsonObject();
        input.addProperty("role", "user");
        input.addProperty("content", "Reply with OK.");
        messages.add(input);
        body.add("messages", messages);
        body.addProperty("max_tokens", 64);
        body.addProperty("stream", false);
        chat(body);
    }

    Object revision() { return current; }

    void report(Object revision, String outcome) {
        if (revision == current) status = outcome;
    }

    private JsonElement exchange(Connection snapshot, String suffix, JsonObject body) throws Failure {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(snapshot.profile.endpoint + suffix);
            connection = (HttpURLConnection) ("http".equals(url.getProtocol())
                    ? url.openConnection(Proxy.NO_PROXY) : url.openConnection());
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("Accept", "application/json");
            if (snapshot.key != null) connection.setRequestProperty("Authorization", "Bearer " + snapshot.key);
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream output = connection.getOutputStream()) { output.write(payload); }
            }
            int code = connection.getResponseCode();
            if (code == 401 || code == 403) throw new Failure("auth", code);
            if (code == 429) throw new Failure("rate", code);
            if (code == 404 || body != null && (code == 400 || code == 422) && isModelError(connection)) {
                throw new Failure(body == null ? "models_unavailable" : "model_unavailable", code);
            }
            if (code < 200 || code >= 300) throw new Failure("http", code);
            try (InputStream input = connection.getInputStream()) {
                return new JsonParser().parse(read(input, body == null ? 1_048_576 : 131_072));
            }
        } catch (Failure ex) {
            throw ex;
        } catch (SocketTimeoutException ex) {
            throw new Failure("timeout");
        } catch (IOException ex) {
            throw new Failure("network");
        } catch (RuntimeException ex) {
            throw new Failure("format");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static boolean isModelError(HttpURLConnection connection) {
        try (InputStream body = connection.getErrorStream()) {
            if (body == null) return false;
            JsonObject error = new JsonParser().parse(read(body, 8192)).getAsJsonObject().getAsJsonObject("error");
            for (String field : new String[] {"code", "param", "message"}) {
                JsonElement value = error.get(field);
                if (value != null && value.isJsonPrimitive()) {
                    String text = value.getAsString().toLowerCase(java.util.Locale.ROOT);
                    if ("model".equals(text) || text.contains("model_not_found") || text.contains("model not found")
                            || text.contains("model does not exist") || text.contains("unknown model")) return true;
                }
            }
        } catch (IOException | RuntimeException ex) {
            // Provider error bodies are never exposed to the player or to the log.
        }
        return false;
    }

    private static String read(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        long deadline = System.nanoTime() + 20_000_000_000L;
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (System.nanoTime() > deadline) throw new SocketTimeoutException();
            if (bytes.size() + count > limit) throw new Failure("format");
            bytes.write(buffer, 0, count);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static final class Connection {
        final ApiProfile profile;
        private final String key;

        Connection(ApiProfile profile, String key) { this.profile = profile; this.key = key; }
        String redact(String text) { return key == null ? text : text.replace(key, "[redacted]"); }
    }

    static final class Failure extends IOException {
        final String reason;
        final Object[] arguments;

        Failure(String reason, Object... arguments) {
            super(PREFIX + reason);
            this.reason = reason;
            this.arguments = arguments;
        }
    }
}
