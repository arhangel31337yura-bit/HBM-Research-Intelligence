package ri;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.Properties;

final class ApiStore {
    private final Path folder;

    ApiStore(Path folder) { this.folder = folder; }

    ApiProfile loadProfile(ApiProfile defaults) throws IOException {
        Properties data = read("connection.properties");
        if (data.isEmpty()) return defaults;
        return new ApiProfile(ApiProfile.Provider.parse(data.getProperty("provider", "openai")),
                data.getProperty("endpoint", defaults.endpoint), data.getProperty("model", ""),
                Boolean.parseBoolean(data.getProperty("environmentKey", "false")));
    }

    void saveProfile(ApiProfile profile) throws IOException {
        Properties data = new Properties();
        data.setProperty("provider", profile.provider.id());
        data.setProperty("endpoint", profile.endpoint);
        data.setProperty("model", profile.model);
        data.setProperty("environmentKey", Boolean.toString(profile.environmentKey));
        write("connection.properties", data);
    }

    Properties loadSecret() throws IOException { return read("credential.properties"); }

    void saveSecret(ApiProfile profile, String key) throws IOException {
        Properties data = new Properties();
        data.setProperty("provider", profile.provider.id());
        data.setProperty("endpoint", profile.endpoint);
        data.setProperty("credential", key);
        write("credential.properties", data);
    }

    void deleteSecret() throws IOException {
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) protectDirectory();
        Files.deleteIfExists(folder.resolve("credential.properties"));
    }

    private Properties read(String name) throws IOException {
        Properties result = new Properties();
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) return result;
        protectDirectory();
        Path file = folder.resolve(name);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return result;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 8192) throw new IOException();
        restrict(file, false);
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) { result.load(input); }
        return result;
    }

    private void write(String name, Properties data) throws IOException {
        protectDirectory();
        Path temporary = Files.createTempFile(folder, ".api-", ".tmp");
        try {
            restrict(temporary, false);
            try (OutputStream output = Files.newOutputStream(temporary)) { data.store(output, null); }
            Files.move(temporary, folder.resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void protectDirectory() throws IOException {
        Files.createDirectories(folder);
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException();
        restrict(folder, true);
    }

    private static void restrict(Path path, boolean directory) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
            return;
        }
        AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) throw new IOException();
        AclEntry entry = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(view.getOwner())
                .setPermissions(AclEntryPermission.values()).build();
        view.setAcl(Collections.singletonList(entry));
    }
}
