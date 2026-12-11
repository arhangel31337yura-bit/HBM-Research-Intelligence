package ri;

import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

final class ApiAdmin implements AutoCloseable {
    private static final String PREFIX = "hbmri.api.";
    static final String[] ACTIONS = {"setup", "key", "provider", "model", "url", "models", "test", "status", "reload", "clear", "help"};
    private final MinecraftServer server;
    private final ApiService api;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private List<String> modelSuggestions = Collections.emptyList();
    private final ThreadPoolExecutor diagnostics = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), task -> {
                Thread thread = new Thread(task, "hbmri-api-diagnostics");
                thread.setDaemon(true);
                return thread;
            });

    ApiAdmin(MinecraftServer server, ApiService api) {
        this.server = server;
        this.api = api;
    }

    boolean authorized(ICommandSender sender) {
        if (!(sender instanceof EntityPlayerMP)) return false;
        EntityPlayerMP player = (EntityPlayerMP) sender;
        if (player.getServer() != server || server.getPlayerList().getPlayerByUUID(player.getUniqueID()) != player) return false;
        if (!server.isDedicatedServer()) {
            return player.getName().equals(server.getServerOwner()) && player.connection.netManager.isLocalChannel();
        }
        return server.isServerInOnlineMode() && player.canUseCommand(4, "ri")
                && player.connection.netManager.isEncrypted();
    }

    void execute(ICommandSender sender, String[] args) throws CommandException {
        if (!authorized(sender)) throw new CommandException(PREFIX + "permission");
        EntityPlayerMP player = (EntityPlayerMP) sender;
        if (args.length == 0) {
            send(player, "help");
            return;
        }
        if (args.length > 2 || args.length == 2 && !takesValue(args[0])) throw new CommandException(PREFIX + "help");
        action(player, args[0], args.length == 2 ? args[1] : "");
    }

    List<String> modelsForCompletion() { return modelSuggestions; }

    static List<String> providers() {
        List<String> ids = new ArrayList<>();
        for (ApiProfile.Provider provider : ApiProfile.Provider.values()) ids.add(provider.id());
        return ids;
    }

    private static boolean takesValue(String action) {
        return "provider".equals(action) || "model".equals(action) || "url".equals(action);
    }

    void handle(EntityPlayerMP player, ApiPackets.Action packet) {
        if (!authorized(player)) return;
        Session session = sessions.get(player.getUniqueID());
        if (session == null || !session.token.equals(packet.token)
                || session.kind != ApiPackets.SETUP && System.nanoTime() - session.opened > TimeUnit.MINUTES.toNanos(2)) return;
        try {
            switch (session.kind) {
                case ApiPackets.KEY:
                    if (!"save_key".equals(packet.action) || session.revision != api.revision()) throw new CommandException(PREFIX + "expired");
                    sessions.remove(player.getUniqueID());
                    api.setKey(packet.value);
                    modelSuggestions = Collections.emptyList();
                    send(player, "key_saved");
                    open(player, ApiPackets.SETUP);
                    refresh();
                    return;
                case ApiPackets.CLEAR:
                    if (!"confirm_clear".equals(packet.action) || session.revision != api.revision()) throw new CommandException(PREFIX + "expired");
                    sessions.remove(player.getUniqueID());
                    api.clearKey();
                    modelSuggestions = Collections.emptyList();
                    send(player, "key_cleared");
                    open(player, ApiPackets.SETUP);
                    refresh();
                    return;
                default:
                    action(player, packet.action, packet.value);
            }
        } catch (IllegalArgumentException ex) {
            send(player, "invalid");
            if (session.kind != ApiPackets.SETUP) open(player, session.kind);
        } catch (IOException ex) {
            send(player, "storage");
            if (session.kind != ApiPackets.SETUP) open(player, session.kind);
        } catch (CommandException ex) {
            player.sendMessage(new TextComponentTranslation(ex.getMessage(), ex.getErrorObjects()));
        }
    }

    private void action(EntityPlayerMP player, String action, String value) throws CommandException {
        ApiProfile profile = api.profile();
        try {
            switch (action) {
                case "setup": open(player, ApiPackets.SETUP); return;
                case "key": open(player, ApiPackets.KEY); return;
                case "clear": open(player, ApiPackets.CLEAR); return;
                case "provider":
                    ApiProfile.Provider provider = ApiProfile.Provider.parse(value);
                    if (provider != profile.provider) api.change(new ApiProfile(provider, provider.endpoint, "", profile.environmentKey));
                    break;
                case "url":
                    api.change(new ApiProfile(profile.provider, value, profile.model, profile.environmentKey));
                    break;
                case "model":
                    if (value.isEmpty()) throw new IllegalArgumentException();
                    api.change(new ApiProfile(profile.provider, profile.endpoint, value, profile.environmentKey));
                    break;
                case "reload": api.reload(); break;
                case "models":
                case "test":
                    diagnostic(player, "models".equals(action));
                    return;
                case "status":
                    send(player, "summary", profile.provider.id(), profile.model.isEmpty() ? "—" : profile.model,
                            new TextComponentTranslation(PREFIX + (api.hasKey() ? "key_present" : "key_absent")),
                            new TextComponentTranslation(PREFIX + "state." + api.status()));
                    return;
                case "help": send(player, "help"); return;
                default: throw new CommandException(PREFIX + "help");
            }
        } catch (IllegalArgumentException ex) {
            throw new CommandException(PREFIX + "invalid");
        } catch (IOException ex) {
            throw new CommandException(PREFIX + "storage");
        }
        if (!"model".equals(action)) modelSuggestions = Collections.emptyList();
        send(player, "saved");
        refresh();
    }

    private void diagnostic(EntityPlayerMP player, boolean models) throws CommandException {
        Object revision = api.revision();
        try {
            diagnostics.execute(() -> {
                if (revision != api.revision()) return;
                ApiService.Failure failure = null;
                List<String> ids = Collections.emptyList();
                try {
                    if (models) ids = api.models();
                    else api.test();
                } catch (ApiService.Failure ex) {
                    failure = ex;
                }
                List<String> result = ids;
                ApiService.Failure error = failure;
                server.addScheduledTask(() -> {
                    if (revision != api.revision() || !authorized(player)) return;
                    if (!models) api.report(revision, error == null ? "ok" : error.reason);
                    if (error != null) player.sendMessage(new TextComponentTranslation(error.getMessage(), error.arguments));
                    else if (!models) send(player, "test_ok");
                    else {
                        modelSuggestions = result;
                        send(player, "model_count", result.size(), Math.min(result.size(), 20));
                        if (!result.isEmpty()) player.sendMessage(new TextComponentString(
                                result.stream().limit(20).collect(Collectors.joining("\n"))));
                    }
                    refresh();
                });
            });
        } catch (RejectedExecutionException ex) {
            throw new CommandException(PREFIX + "busy");
        }
        send(player, "checking");
    }

    private void open(EntityPlayerMP player, int kind) {
        sessions.entrySet().removeIf(entry -> server.getPlayerList().getPlayerByUUID(entry.getKey()) == null);
        Session session = new Session(kind, api.revision());
        sessions.put(player.getUniqueID(), session);
        ApiPackets.show(player, new ApiPackets.View(kind, session.token, api));
    }

    private void refresh() {
        sessions.entrySet().removeIf(entry -> {
            EntityPlayerMP player = server.getPlayerList().getPlayerByUUID(entry.getKey());
            if (!authorized(player)) return true;
            Session session = entry.getValue();
            if (session.kind == ApiPackets.SETUP) ApiPackets.show(player, new ApiPackets.View(ApiPackets.REFRESH, session.token, api));
            return false;
        });
    }

    private static void send(EntityPlayerMP player, String key, Object... args) {
        player.sendMessage(new TextComponentTranslation(PREFIX + key, args));
    }

    @Override public void close() {
        sessions.clear();
        diagnostics.shutdownNow();
    }

    private static final class Session {
        final UUID token = UUID.randomUUID();
        final long opened = System.nanoTime();
        final int kind;
        final Object revision;
        Session(int kind, Object revision) { this.kind = kind; this.revision = revision; }
    }
}
