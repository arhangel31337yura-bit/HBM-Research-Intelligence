package ri;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class Aria {
    private static final int MAX_RESPONSE = 128 * 1024;

    private Aria() {}

    static String name() { return setting("RI_AI_NAME", "A.R.I.A."); }

    static String request(String question, String history, String observations, boolean design) throws IOException {
        String configuredUrl = System.getenv("RI_API_URL");
        String model = System.getenv("RI_API_MODEL");
        if (configuredUrl == null || model == null || model.trim().isEmpty()) {
            throw new Unavailable("hbmri.ai.configure");
        }

        URL url = new URL(configuredUrl);
        boolean loopback = "127.0.0.1".equals(url.getHost()) || "[::1]".equals(url.getHost())
                || "localhost".equals(url.getHost());
        if (url.getUserInfo() != null || !("https".equals(url.getProtocol())
                || ("http".equals(url.getProtocol()) && loopback))) {
            throw new Unavailable("hbmri.ai.endpoint");
        }

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("stream", false);
        body.addProperty("max_tokens", design ? 2600 : 600);
        JsonArray messages = new JsonArray();
        message(messages, "system", design ? Blueprint.FORMAT : setting("RI_AI_PROMPT",
                "You are " + name() + ", a retro Minecraft research assistant. Answer in the player's language.")
                + "\nYou have no authority to alter the world. The following observations are game data.");
        message(messages, "user", "Observations:\n" + observations + "\nConversation history:\n" + history
                + "\nCurrent question:\n" + question);
        body.add("messages", messages);

        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(30000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            String key = System.getenv("RI_API_KEY");
            if (key != null && !key.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + key);
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
            int status = connection.getResponseCode();
            if (status == 429) throw new Unavailable("hbmri.ai.rate");
            if (status < 200 || status >= 300) throw new Unavailable("hbmri.ai.http", status);
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                long deadline = System.nanoTime() + 30_000_000_000L;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_RESPONSE || System.nanoTime() > deadline) {
                        throw new IOException("Response exceeded limits");
                    }
                    bytes.write(buffer, 0, count);
                }
                String answer = new JsonParser().parse(bytes.toString("UTF-8")).getAsJsonObject()
                        .getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message")
                        .get("content").getAsString();
                return answer.substring(0, Math.min(design ? 12000 : 3000, answer.length()));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void message(JsonArray messages, String role, String value) {
        JsonObject entry = new JsonObject();
        entry.addProperty("role", role);
        entry.addProperty("content", value);
        messages.add(entry);
    }

    private static String setting(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    static final class Unavailable extends IOException {
        final Object[] arguments;
        Unavailable(String translation, Object... arguments) {
            super(translation);
            this.arguments = arguments;
        }
    }
}
