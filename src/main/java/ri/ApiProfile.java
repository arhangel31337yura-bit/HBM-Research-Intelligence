package ri;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

final class ApiProfile {
    enum Provider {
        GEMINI("https://generativelanguage.googleapis.com/v1beta/openai"),
        OPENAI("https://api.openai.com/v1"),
        OPENROUTER("https://openrouter.ai/api/v1"),
        OLLAMA("http://127.0.0.1:11434/v1"),
        LMSTUDIO("http://127.0.0.1:1234/v1");

        final String endpoint;

        Provider(String endpoint) { this.endpoint = endpoint; }

        String id() { return name().toLowerCase(Locale.ROOT); }

        static Provider parse(String name) { return valueOf(name.toUpperCase(Locale.ROOT)); }
    }

    final Provider provider;
    final String endpoint;
    final String model;
    final boolean environmentKey;

    ApiProfile(Provider provider, String endpoint, String model, boolean environmentKey) {
        this.provider = provider;
        this.endpoint = normalize(endpoint);
        this.model = validateModel(model);
        this.environmentKey = environmentKey;
    }

    private static String validateModel(String model) {
        if (!model.isEmpty() && !model.matches("[A-Za-z0-9][A-Za-z0-9._:/@+~-]{0,159}")) {
            throw new IllegalArgumentException();
        }
        return model;
    }

    private static String normalize(String text) {
        if (text.length() > 200) throw new IllegalArgumentException();
        try {
            URI uri = new URI(text);
            String host = uri.getHost();
            if (host == null || uri.getScheme() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getPort() > 65535 || uri.getPort() == 0) {
                throw new IllegalArgumentException();
            }
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            host = host.toLowerCase(Locale.ROOT);
            boolean loopback = "127.0.0.1".equals(host) || "[::1]".equals(host) || "localhost".equals(host);
            if (!"https".equals(scheme) && !("http".equals(scheme) && loopback)) throw new IllegalArgumentException();
            String path = uri.getRawPath();
            if (!path.matches("[A-Za-z0-9._~/-]*") || !uri.normalize().getRawPath().equals(path)) {
                throw new IllegalArgumentException();
            }
            while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            if (path.endsWith("/chat/completions")) path = path.substring(0, path.length() - 17);
            return new URI(scheme, null, host, uri.getPort(), path, null, null).toASCIIString();
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException();
        }
    }

    boolean matches(Provider provider, String endpoint) {
        return this.provider == provider && this.endpoint.equals(endpoint);
    }
}
