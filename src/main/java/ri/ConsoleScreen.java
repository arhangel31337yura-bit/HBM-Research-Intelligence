package ri;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

import java.io.IOException;

final class ConsoleScreen extends GuiScreen {
    private final boolean mainframe;
    private GuiTextField input;
    private int left;
    private int top;
    private int panelWidth;

    ConsoleScreen(boolean mainframe) { this.mainframe = mainframe; }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        panelWidth = Math.min(350, width - 18);
        left = (width - panelWidth) / 2;
        top = (height - 110) / 2;
        String previous = input == null ? "" : input.getText();
        input = new GuiTextField(0, fontRenderer, left + 13, top + 44, panelWidth - 26, 19);
        input.setMaxStringLength(245);
        input.setTextColor(0x9DE991);
        input.setText(previous);
        input.setFocused(true);
        int buttonWidth = (panelWidth - 34) / 2;
        addButton(new GuiButton(1, left + 13, top + 77, buttonWidth, 20,
                I18n.format(mainframe ? "hbmri.ui.calculate" : "hbmri.ui.ask")));
        addButton(new GuiButton(2, left + 21 + buttonWidth, top + 77, buttonWidth, 20,
                I18n.format(mainframe ? "hbmri.ui.history" : "hbmri.ui.design")));
    }

    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void updateScreen() { input.updateCursorCounter(); }

    @Override public void drawScreen(int mouseX, int mouseY, float delta) {
        drawDefaultBackground();
        drawRect(left, top, left + panelWidth, top + 110, 0xFF2C342A);
        drawRect(left + 6, top + 6, left + panelWidth - 6, top + 104, 0xFF06140D);
        for (int line = top + 7; line < top + 104; line += 3) {
            drawRect(left + 6, line, left + panelWidth - 6, line + 1, 0x261E6338);
        }
        drawString(fontRenderer, mainframe ? "РИ-01 / RI-01" : "A.R.I.A.", left + 13, top + 15, 0xA7F49B);
        drawString(fontRenderer, I18n.format(mainframe ? "hbmri.ui.expression" : "hbmri.ui.message"),
                left + 13, top + 31, 0x77B776);
        input.drawTextBox();
        super.drawScreen(mouseX, mouseY, delta);
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        super.mouseClicked(x, y, button);
        input.mouseClicked(x, y, button);
    }

    @Override protected void keyTyped(char c, int key) throws IOException {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) submit(1);
        else if (!input.textboxKeyTyped(c, key)) super.keyTyped(c, key);
    }

    @Override protected void actionPerformed(GuiButton button) { submit(button.id); }

    private void submit(int action) {
        String text = input.getText().replaceAll("[\\r\\n]", " ").trim();
        boolean history = mainframe && action == 2;
        if (!history && text.isEmpty()) return;
        String command = mainframe ? (history ? "/ri history" : "/ri calc ") : (action == 2 ? "/ri design " : "/ri ask ");
        mc.player.sendChatMessage(command + (history ? "" : text));
        mc.displayGuiScreen(null);
    }
}
