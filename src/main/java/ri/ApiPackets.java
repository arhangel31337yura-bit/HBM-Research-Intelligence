package ri;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.util.UUID;

public final class ApiPackets {
    static final int SETUP = 0, KEY = 1, CLEAR = 2, REFRESH = 3;
    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("hbmri_api");

    private ApiPackets() {}

    static void register() {
        CHANNEL.registerMessage(ServerHandler.class, Action.class, 0, Side.SERVER);
        CHANNEL.registerMessage(ClientHandler.class, View.class, 1, Side.CLIENT);
    }

    static void show(net.minecraft.entity.player.EntityPlayerMP player, View view) { CHANNEL.sendTo(view, player); }

    static void submit(UUID token, String action, String value) {
        CHANNEL.sendToServer(new Action(token, action, value));
    }

    public static final class Action implements IMessage {
        UUID token;
        String action;
        String value;

        public Action() {}

        Action(UUID token, String action, String value) {
            this.token = token;
            this.action = action;
            this.value = value;
        }

        @Override public void toBytes(ByteBuf buffer) {
            PacketBuffer payload = new PacketBuffer(buffer);
            payload.writeUniqueId(token);
            payload.writeString(action);
            payload.writeString(value);
        }

        @Override public void fromBytes(ByteBuf buffer) {
            PacketBuffer payload = new PacketBuffer(buffer);
            token = payload.readUniqueId();
            action = payload.readString(24);
            value = payload.readString(512);
            if (buffer.isReadable()) throw new IllegalArgumentException("Invalid API action packet");
        }
    }

    public static final class View implements IMessage {
        int kind;
        UUID token;
        String provider;
        String url;
        String model;
        String status;
        boolean key;

        public View() {}

        View(int kind, UUID token, ApiService api) {
            ApiProfile profile = api.profile();
            this.kind = kind;
            this.token = token;
            provider = profile.provider.id();
            url = profile.endpoint;
            model = profile.model;
            status = api.status();
            key = api.hasKey();
        }

        @Override public void toBytes(ByteBuf buffer) {
            PacketBuffer payload = new PacketBuffer(buffer);
            payload.writeByte(kind);
            payload.writeUniqueId(token);
            payload.writeString(provider);
            payload.writeString(url);
            payload.writeString(model);
            payload.writeString(status);
            payload.writeBoolean(key);
        }

        @Override public void fromBytes(ByteBuf buffer) {
            PacketBuffer payload = new PacketBuffer(buffer);
            kind = payload.readUnsignedByte();
            token = payload.readUniqueId();
            provider = payload.readString(24);
            url = payload.readString(200);
            model = payload.readString(160);
            status = payload.readString(32);
            key = payload.readBoolean();
        }
    }

    public static final class ClientHandler implements IMessageHandler<View, IMessage> {
        @Override public IMessage onMessage(View view, MessageContext context) {
            ApiClient.receive(view);
            return null;
        }
    }

    public static final class ServerHandler implements IMessageHandler<Action, IMessage> {
        @Override public IMessage onMessage(Action message, MessageContext context) {
            net.minecraft.entity.player.EntityPlayerMP player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                ApiAdmin admin = Research.apiAdmin();
                if (admin != null) admin.handle(player, message);
                message.value = null;
            });
            return null;
        }
    }
}
