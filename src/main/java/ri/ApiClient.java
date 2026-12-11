package ri;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid = "hbmri", value = Side.CLIENT)
public final class ApiClient {
    private static final int MENU_BUTTON = 47031;

    private ApiClient() {}

    @SubscribeEvent public static void menu(GuiScreenEvent.InitGuiEvent.Post event) {
        Minecraft client = Minecraft.getMinecraft();
        if (!(event.getGui() instanceof GuiIngameMenu) || client.player == null) return;
        event.getButtonList().add(new GuiButton(MENU_BUTTON, event.getGui().width / 2 - 100,
                event.getGui().height - 24, 200, 20, I18n.format("hbmri.api.control")));
    }

    @SubscribeEvent public static void open(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (!(event.getGui() instanceof GuiIngameMenu) || event.getButton().id != MENU_BUTTON) return;
        event.setCanceled(true);
        Minecraft client = Minecraft.getMinecraft();
        if (client.player == null) return;
        client.displayGuiScreen(null);
        client.player.sendChatMessage("/ri api setup");
    }

    static void receive(ApiPackets.View view) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.player == null) return;
            if (view.kind == ApiPackets.REFRESH) {
                if (client.currentScreen instanceof ApiScreen) ((ApiScreen) client.currentScreen).refresh(view);
            } else {
                client.displayGuiScreen(new ApiScreen(view));
            }
        });
    }
}
