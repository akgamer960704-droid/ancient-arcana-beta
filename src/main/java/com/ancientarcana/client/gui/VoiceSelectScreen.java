package com.ancientarcana.client.gui;

import com.ancientarcana.data.VoiceProfile;
import com.ancientarcana.network.ModNetwork;
import com.ancientarcana.network.packet.SetVoiceProfilePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class VoiceSelectScreen extends Screen {
    private static final int PANEL_WIDTH = 270;
    private static final int PANEL_HEIGHT = 152;

    public VoiceSelectScreen() {
        super(Component.translatable("gui.ancient_arcana.voice_select.title"));
    }

    @Override
    protected void init() {
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.ancient_arcana.voice.male"),
                btn -> selectVoice(VoiceProfile.MALE)
        ).bounds(left + 26, top + 84, 100, 26).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.ancient_arcana.voice.female"),
                btn -> selectVoice(VoiceProfile.FEMALE)
        ).bounds(left + PANEL_WIDTH - 126, top + 84, 100, 26).build());
    }

    private void selectVoice(VoiceProfile profile) {
        ModNetwork.sendToServer(new SetVoiceProfilePacket(profile));
        this.onClose();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;

        // Royal indigo panel with antique gold border and inner starlight trim
        graphics.fill(left - 2, top - 2, left + PANEL_WIDTH + 2, top + PANEL_HEIGHT + 2, 0xFFD4AF37);
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xF014132B);
        graphics.fill(left + 4, top + 4, left + PANEL_WIDTH - 4, top + 5, 0x8867E8F9);
        graphics.fill(left + 4, top + PANEL_HEIGHT - 5, left + PANEL_WIDTH - 4, top + PANEL_HEIGHT - 4, 0x8867E8F9);

        graphics.drawCenteredString(this.font, this.title, this.width / 2, top + 18, 0xF4D57A);
        graphics.drawWordWrap(
                this.font,
                Component.translatable("gui.ancient_arcana.voice_select.subtitle"),
                left + 20,
                top + 40,
                PANEL_WIDTH - 40,
                0xCBD5F5
        );

        graphics.drawCenteredString(
                this.font,
                Component.translatable("gui.ancient_arcana.voice_select.hint"),
                this.width / 2,
                top + PANEL_HEIGHT - 22,
                0x8FA3C8
        );

        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
