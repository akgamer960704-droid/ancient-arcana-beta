package com.ancientarcana.client.gui;

import com.ancientarcana.client.ClientAncientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

public class ForgemasterHudOverlay implements IGuiOverlay {
    public static final ForgemasterHudOverlay INSTANCE = new ForgemasterHudOverlay();

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        if (!ClientAncientState.isForgeActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        int total = ClientAncientState.getForgeTotalTicks();
        int remaining = ClientAncientState.getForgeTicksRemaining();
        float progress = Math.max(0.0F, Math.min(1.0F, 1.0F - (remaining / (float) total)));
        int secondsLeft = (int) Math.ceil(remaining / 20.0D);

        int barWidth = 176;
        int barHeight = 32;
        int x = screenWidth - barWidth - 12;
        int y = 12;

        // Royal indigo backdrop with antique gold frame
        graphics.fill(x - 1, y - 1, x + barWidth + 1, y + barHeight + 1, 0xFFD4AF37);
        graphics.fill(x, y, x + barWidth, y + barHeight, 0xDC14132B);

        String label = ClientAncientState.getForgeLabel();
        Component title = label.isEmpty()
                ? Component.translatable("hud.ancient_arcana.forging")
                : Component.translatable("hud.ancient_arcana.forging_named", label);

        graphics.drawString(mc.font, title, x + 7, y + 5, 0xF4D57A, false);

        String timeText = String.format("%d:%02d", secondsLeft / 60, secondsLeft % 60);
        int timeWidth = mc.font.width(timeText);
        graphics.drawString(mc.font, timeText, x + barWidth - timeWidth - 7, y + 5, 0x67E8F9, false);

        // Progress track
        int trackX = x + 7;
        int trackY = y + 19;
        int trackW = barWidth - 14;
        int trackH = 6;
        graphics.fill(trackX, trackY, trackX + trackW, trackY + trackH, 0xFF0A0918);
        int fillW = Math.round(trackW * progress);
        if (fillW > 0) {
            graphics.fill(trackX, trackY, trackX + fillW, trackY + trackH, 0xFFD4AF37);
            graphics.fill(trackX, trackY, trackX + fillW, trackY + 2, 0xFF67E8F9);
        }
    }
}
