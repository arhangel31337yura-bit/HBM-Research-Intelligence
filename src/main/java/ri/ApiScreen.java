package ri;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.Arrays;

final class ApiScreen extends GuiScreen {
    private static final String PREFIX = "hbmri.api.";
    private static final int TEXT_COLOR = 0x9DE991;
    private static final int PROVIDER = 1, APPLY_URL = 2, APPLY_MODEL = 3, KEY = 4, CLEAR = 5,
            MODELS = 6, TEST = 7, RELOAD = 8, SUBMIT = 9, CLOSE = 10;
    private final char[] password = new char[512];
    private int passwordLength;
    private ApiPackets.View view;
    private GuiTextField url;
    private GuiTextField model;
    private GuiButton provider;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private boolean submitting;

    ApiScreen(ApiPackets.View view) { this.view = view; }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        panelWidth = Math.min(420, width - 16);
        panelHeight = view.kind == ApiPackets.SETUP ? 196 : 116;
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int half = (panelWidth - 30) / 2;
        if (view.kind == ApiPackets.SETUP) {
            String urlText = url == null ? view.url : url.getText();
            String modelText = model == null ? view.model : model.getText();
            provider = button(PROVIDER, 12, 27, panelWidth - 24, providerLabel());
            url = field(urlText, 62, 200);
            model = field(modelText, 97, 160);
            button(APPLY_URL, panelWidth - 69, 61, 57, t("apply"));
            button(APPLY_MODEL, panelWidth - 69, 96, 57, t("apply"));
            button(KEY, 12, 122, half, t("enter_key"));
            button(CLEAR, 18 + half, 122, half, t("clear_key"));
            button(MODELS, 12, 146, half, t("models_button"));
            button(TEST, 18 + half, 146, half, t("test_button"));
            button(RELOAD, 12, 170, half, t("reload_button"));
            button(CLOSE, 18 + half, 170, half, t("close_button"));
        } else {
            button(SUBMIT, 12, 84, half, t(view.kind == ApiPackets.KEY ? "save_key" : "confirm_clear"));
            button(CLOSE, 18 + half, 84, half, t("cancel"));
        }
    }

    private GuiButton button(int id, int x, int y, int width, String label) {
        return addButton(new GuiButton(id, left + x, top + y, width, 20, label));
    }

    private GuiTextField field(String text, int y, int limit) {
        GuiTextField result = new GuiTextField(y, fontRenderer, left + 12, top + y, panelWidth - 87, 18);
        result.setMaxStringLength(limit);
        result.setTextColor(TEXT_COLOR);
        result.setText(text);
        return result;
    }

    void refresh(ApiPackets.View latest) {
        if (view.kind != ApiPackets.SETUP || !view.token.equals(latest.token)) return;
        if (!view.url.equals(latest.url)) url.setText(latest.url);
        if (!view.model.equals(latest.model)) model.setText(latest.model);
        latest.kind = ApiPackets.SETUP;
        view = latest;
        provider.displayString = providerLabel();
    }

    private String providerLabel() { return t("provider_label", t("provider." + view.provider)); }

    @Override public void onGuiClosed() {
        clearPassword();
        Keyboard.enableRepeatEvents(false);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void updateScreen() {
        if (url != null) {
            url.updateCursorCounter();
            model.updateCursorCounter();
        }
    }

    @Override public void drawScreen(int mouseX, int mouseY, float delta) {
        drawDefaultBackground();
        drawRect(left, top, left + panelWidth, top + panelHeight, 0xFF293229);
        drawRect(left + 5, top + 5, left + panelWidth - 5, top + panelHeight - 5, 0xFF102019);
        drawString(fontRenderer, t("control"), left + 12, top + 10, TEXT_COLOR);
        if (view.kind == ApiPackets.SETUP) {
            String status = t("state." + view.status) + " / " + t(view.key ? "key_present" : "key_absent");
            drawString(fontRenderer, fontRenderer.trimStringToWidth(status, panelWidth - 25), left + 12, top + 18, 0x78BA7B);
            drawString(fontRenderer, t("url_label"), left + 12, top + 51, TEXT_COLOR);
            drawString(fontRenderer, t("model_label"), left + 12, top + 86, TEXT_COLOR);
            url.drawTextBox();
            model.drawTextBox();
        } else if (view.kind == ApiPackets.KEY) {
            drawString(fontRenderer, t("enter_key"), left + 12, top + 26, TEXT_COLOR);
            drawString(fontRenderer, fontRenderer.trimStringToWidth(view.url, panelWidth - 25),
                    left + 12, top + 38, 0x78BA7B);
            drawRect(left + 12, top + 52, left + panelWidth - 12, top + 75, 0xFF050C08);
            int visible = Math.min(passwordLength, (panelWidth - 36) / fontRenderer.getCharWidth('*'));
            char[] mask = new char[visible];
            Arrays.fill(mask, '*');
            drawString(fontRenderer, new String(mask), left + 17, top + 60, TEXT_COLOR);
        } else {
            fontRenderer.drawSplitString(t("clear_prompt"), left + 12, top + 30, panelWidth - 24, TEXT_COLOR);
        }
        super.drawScreen(mouseX, mouseY, delta);
    }

    @Override protected void mouseClicked(int x, int y, int mouseButton) throws IOException {
        super.mouseClicked(x, y, mouseButton);
        if (url != null) {
            url.mouseClicked(x, y, mouseButton);
            model.mouseClicked(x, y, mouseButton);
        }
    }

    @Override protected void keyTyped(char character, int code) throws IOException {
        if (code == Keyboard.KEY_ESCAPE) {
            super.keyTyped(character, code);
            return;
        }
        if (view.kind == ApiPackets.KEY && !submitting) {
            if (code == Keyboard.KEY_RETURN || code == Keyboard.KEY_NUMPADENTER) submitSecret();
            else if (isCtrlKeyDown() && code == Keyboard.KEY_V) {
                String pasted = getClipboardString().trim();
                if (pasted.matches("[!-~]{1,512}")) {
                    clearPassword();
                    pasted.getChars(0, pasted.length(), password, 0);
                    passwordLength = pasted.length();
                }
            } else if (isCtrlKeyDown() && code == Keyboard.KEY_A) clearPassword();
            else if (code == Keyboard.KEY_BACK && passwordLength > 0) password[--passwordLength] = 0;
            else if (!isCtrlKeyDown() && character >= 33 && character <= 126 && passwordLength < password.length) {
                password[passwordLength++] = character;
            }
        } else if (view.kind == ApiPackets.SETUP && !url.textboxKeyTyped(character, code)
                && !model.textboxKeyTyped(character, code)) {
            super.keyTyped(character, code);
        }
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case PROVIDER:
                ApiProfile.Provider[] values = ApiProfile.Provider.values();
                int index = ApiProfile.Provider.parse(view.provider).ordinal();
                send("provider", values[(index + 1) % values.length].id());
                break;
            case APPLY_URL: send("url", url.getText()); break;
            case APPLY_MODEL: send("model", model.getText()); break;
            case KEY: send("key", ""); break;
            case CLEAR: send("clear", ""); break;
            case MODELS:
                send("models", "");
                mc.displayGuiScreen(null);
                break;
            case TEST: send("test", ""); break;
            case RELOAD: send("reload", ""); break;
            case SUBMIT:
                if (view.kind == ApiPackets.KEY) submitSecret();
                else if (!submitting) {
                    submitting = true;
                    send("confirm_clear", "");
                }
                break;
            case CLOSE: mc.displayGuiScreen(null); break;
            default: break;
        }
    }

    private void submitSecret() {
        if (submitting || passwordLength == 0) return;
        submitting = true;
        send("save_key", new String(password, 0, passwordLength));
        clearPassword();
    }

    private void clearPassword() {
        Arrays.fill(password, '\0');
        passwordLength = 0;
    }

    private void send(String action, String value) { ApiPackets.submit(view.token, action, value); }

    private static String t(String key, Object... args) { return I18n.format(PREFIX + key, args); }
}
