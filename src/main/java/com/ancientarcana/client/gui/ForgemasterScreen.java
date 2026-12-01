package com.ancientarcana.client.gui;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.forgemaster.ForgemasterMenu;
import com.ancientarcana.forgemaster.ForgemasterNetwork;
import com.ancientarcana.forgemaster.StartForgePacket;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public class ForgemasterScreen extends AbstractContainerScreen<ForgemasterMenu> {
    private static final ResourceLocation FORGE_BG = AncientArcana.id("textures/gui/ancient_forgemaster.png");

    private EditBox nameBox;
    private Button forgeButton;

    public ForgemasterScreen(ForgemasterMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 176;
        this.imageHeight = 190;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.nameBox = new EditBox(this.font, x + 28, y + 21, 120, 14, Component.translatable("gui.ancient_arcana.forgemaster.name_hint"));
        this.nameBox.setMaxLength(36);
        this.nameBox.setBordered(true);
        this.nameBox.setTextColor(0xF4D57A);
        this.nameBox.setHint(Component.translatable("gui.ancient_arcana.forgemaster.name_hint"));
        this.addRenderableWidget(this.nameBox);

        this.forgeButton = Button.builder(
                Component.translatable("gui.ancient_arcana.forgemaster.button"),
                btn -> {
                    if (this.menu.canStartForge()) {
                        ForgemasterNetwork.sendToServer(new StartForgePacket(this.nameBox.getValue()));
                    }
                }
        ).bounds(x + 62, y + 73, 52, 18).build();
        this.addRenderableWidget(this.forgeButton);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.nameBox.isFocused()) {
            if (keyCode == 256) { // Escape closes screen
                this.onClose();
                return true;
            }
            return this.nameBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        this.nameBox.tick();
        if (this.forgeButton != null) {
            this.forgeButton.active = this.menu.canStartForge();
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // Custom magical forge backdrop texture (176x190)
        graphics.blit(FORGE_BG, x, y, 0, 0, this.imageWidth, this.imageHeight, 176, 190);

        // Live diagonal split icon preview in the center anvil focal slot when 2 valid spells are placed
        AbstractSpell first = this.menu.getFirstSpell();
        AbstractSpell second = this.menu.getSecondSpell();
        if (first != null && second != null && !first.equals(second)) {
            ClientSplitIconRenderer.renderSplitSpellIcon(
                    graphics,
                    first.getSpellIconResource(),
                    second.getSpellIconResource(),
                    x + 78,
                    y + 46,
                    20,
                    20
            );
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawCenteredString(this.font, this.title, this.imageWidth / 2, 6, 0xF4D57A);
        graphics.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xCBD5F5, false);

        AbstractSpell first = this.menu.getFirstSpell();
        AbstractSpell second = this.menu.getSecondSpell();
        if (first != null && second != null && !first.equals(second)) {
            int maxA = Math.max(1, first.getMaxLevel());
            int maxB = Math.max(1, second.getMaxLevel());
            int totalMana = first.getManaCost(maxA) + second.getManaCost(maxB);
            int totalCd = first.getSpellCooldown() + second.getSpellCooldown();
            String stats = totalMana + " MP | " + Utils.timeFromTicks(totalCd, 1);
            graphics.drawCenteredString(this.font, stats, this.imageWidth / 2, 95, 0x67E8F9);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }
}
