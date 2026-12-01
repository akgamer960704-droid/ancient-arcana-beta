package com.ancientarcana.client.gui;

import com.ancientarcana.client.ClientAncientState;
import com.ancientarcana.network.ModNetwork;
import com.ancientarcana.network.packet.LearnAncientSpellPacket;
import com.ancientarcana.registry.ModSounds;
import com.ancientarcana.spell.IAncientSpell;
import com.ancientarcana.util.AncientSpellHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 3D-animated Ancient Grimoire journal UI:
 * - Forces 1st-person perspective while open
 * - Smooth 3D book opening, category bookmark tabs, and 3D curved page-turning
 * - Strictly 1 spell per page (2 per open spread) in hand-sketched graphite-on-parchment style
 * - Click-and-hold 1.0s on a sketched spell icon with cyan/gold shimmer to learn & trigger disintegration
 */
public class AncientGrimoireScreen extends Screen {
    private static final int BOOK_W = 336;
    private static final int BOOK_H = 216;
    private static final int PAGE_W = 152;
    private static final int PAGE_H = 192;
    private static final int SKETCH_SIZE = 54;

    private static final float OPEN_ANIM_DURATION = 11.0F;      // ~0.55s
    private static final float FLIP_ANIM_DURATION = 7.0F;       // ~0.35s
    private static final float HOLD_REQUIRED_TICKS = 20.0F;     // 1.0s click-and-hold
    private static final float DISINTEGRATE_DURATION = 24.0F;   // ~1.2s

    private static final int COLOR_INDIGO_COVER = 0xFF1A173B;
    private static final int COLOR_INDIGO_INNER = 0xFF231F52;
    private static final int COLOR_GOLD = 0xFFD4AF37;
    private static final int COLOR_GOLD_DARK = 0xFF8C6E1F;
    private static final int COLOR_PARCHMENT = 0xFFE9DEC2;
    private static final int COLOR_PARCHMENT_EDGE = 0xFFD5C49E;
    private static final int COLOR_SPINE_SHADOW = 0x66403220;
    private static final int COLOR_GRAPHITE = 0xFF33302B;
    private static final int COLOR_GRAPHITE_LIGHT = 0xFF5C564C;

    private final InteractionHand hand;
    private final List<AbstractSpell> spells = new ArrayList<>();
    private final List<CategoryBookmark> bookmarks = new ArrayList<>();

    private int currentSpread = 0; // Each spread shows spells[spread*2] (left) and spells[spread*2 + 1] (right)
    private float openTicks = 0.0F;

    // 3D Page-turn animation state
    private boolean flipping = false;
    private int flipDirection = 1; // +1 forward, -1 backward
    private float flipTicks = 0.0F;
    private int targetSpread = 0;

    // 1-second click-and-hold learn state
    private AbstractSpell holdingSpell = null;
    private float holdTicks = 0.0F;

    // 3D Disintegration ritual state
    private boolean disintegrating = false;
    private float disintegrateTicks = 0.0F;
    private final List<Mote> motes = new ArrayList<>();

    private record CategoryBookmark(String key, int spreadIndex, int color) {}

    private static class Mote {
        float x, y, vx, vy, size, life, maxLife;
        int color;

        Mote(float x, float y, float vx, float vy, float size, float maxLife, int color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.size = size;
            this.life = 0.0F;
            this.maxLife = maxLife;
            this.color = color;
        }
    }

    public AncientGrimoireScreen(InteractionHand hand) {
        super(Component.translatable("item.ancient_arcana.ancient_grimoire"));
        this.hand = hand;
    }

    @Override
    protected void init() {
        super.init();
        this.spells.clear();
        this.spells.addAll(AncientSpellHelper.getGrimoireSpells());
        buildCategoryBookmarks();

        if (this.openTicks == 0.0F) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.GRIMOIRE_OPEN.get(), 1.0F, 0.85F)
            );
        }
    }

    private void buildCategoryBookmarks() {
        this.bookmarks.clear();
        Map<String, Integer> firstSpreadByCategory = new LinkedHashMap<>();
        for (int i = 0; i < this.spells.size(); i++) {
            AbstractSpell spell = this.spells.get(i);
            String cat = (spell instanceof IAncientSpell ancient) ? ancient.getGrimoireCategory() : "ancient";
            firstSpreadByCategory.putIfAbsent(cat, i / 2);
        }
        int[] ribbonPalette = {0xFF3A2F7A, 0xFF7A1830, 0xFF28557A, 0xFF6B4E1A};
        int idx = 0;
        for (Map.Entry<String, Integer> entry : firstSpreadByCategory.entrySet()) {
            this.bookmarks.add(new CategoryBookmark(entry.getKey(), entry.getValue(), ribbonPalette[idx % ribbonPalette.length]));
            idx++;
        }
    }

    private int getTotalSpreads() {
        return Math.max(1, (this.spells.size() + 1) / 2);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !this.disintegrating;
    }

    @Override
    public void onClose() {
        ClientAncientState.unlockGrimoireCamera();
        super.onClose();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.openTicks < OPEN_ANIM_DURATION) {
            this.openTicks = Math.min(OPEN_ANIM_DURATION, this.openTicks + 1.0F);
        }

        if (this.flipping) {
            this.flipTicks += 1.0F;
            if (this.flipTicks >= FLIP_ANIM_DURATION * 0.5F && this.currentSpread != this.targetSpread) {
                this.currentSpread = this.targetSpread;
            }
            if (this.flipTicks >= FLIP_ANIM_DURATION) {
                this.flipping = false;
                this.flipTicks = 0.0F;
            }
        }

        if (this.holdingSpell != null && !this.disintegrating) {
            this.holdTicks += 1.0F;
            if (this.holdTicks >= HOLD_REQUIRED_TICKS) {
                triggerLearnRitual(this.holdingSpell);
                this.holdingSpell = null;
                this.holdTicks = 0.0F;
            }
        }

        if (this.disintegrating) {
            this.disintegrateTicks += 1.0F;
            for (Mote m : this.motes) {
                m.x += m.vx;
                m.y += m.vy;
                m.vy -= 0.14F;
                m.life += 1.0F;
            }
            if (this.disintegrateTicks >= DISINTEGRATE_DURATION) {
                this.onClose();
            }
        }
    }

    private void triggerLearnRitual(AbstractSpell spell) {
        this.disintegrating = true;
        this.disintegrateTicks = 0.0F;
        ModNetwork.sendToServer(new LearnAncientSpellPacket(spell.getSpellId(), this.hand));
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.GRIMOIRE_DISINTEGRATE.get(), 1.0F, 1.0F)
        );

        int bx = (this.width - BOOK_W) / 2;
        int by = (this.height - BOOK_H) / 2;
        int[] palette = {0xFF67E8F9, 0xFFD4AF37, 0xFF4F46E5, 0xFFFDF8E6};
        for (int i = 0; i < 85; i++) {
            float mx = bx + (float) (Math.random() * BOOK_W);
            float my = by + (float) (Math.random() * BOOK_H);
            float vx = (float) ((Math.random() - 0.5D) * 4.2D);
            float vy = (float) (-1.0D - Math.random() * 2.5D);
            float size = 2.0F + (float) (Math.random() * 3.5D);
            float maxLife = 16.0F + (float) (Math.random() * 14.0F);
            this.motes.add(new Mote(mx, my, vx, vy, size, maxLife, palette[i % palette.length]));
        }
    }

    private void startPageFlip(int newSpread) {
        if (this.disintegrating || this.flipping) {
            return;
        }
        int clamped = Mth.clamp(newSpread, 0, getTotalSpreads() - 1);
        if (clamped == this.currentSpread) {
            return;
        }
        this.targetSpread = clamped;
        this.flipDirection = clamped > this.currentSpread ? 1 : -1;
        this.flipping = true;
        this.flipTicks = 0.0F;
        this.holdingSpell = null;
        this.holdTicks = 0.0F;
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.GRIMOIRE_PAGE_TURN.get(), 0.95F + (float) Math.random() * 0.1F, 0.85F)
        );
    }

    private int getBookLeft() {
        return (this.width - BOOK_W) / 2;
    }

    private int getBookTop() {
        return (this.height - BOOK_H) / 2;
    }

    private boolean isInSketchBox(double mouseX, double mouseY, boolean isLeftPage) {
        int pageX = getBookLeft() + (isLeftPage ? 12 : (BOOK_W / 2 + 4));
        int pageY = getBookTop() + 12;
        int sx = pageX + 10;
        int sy = pageY + 12;
        return mouseX >= sx && mouseX <= sx + SKETCH_SIZE && mouseY >= sy && mouseY <= sy + SKETCH_SIZE;
    }

    private AbstractSpell getSpellForSide(boolean isLeftPage) {
        int index = this.currentSpread * 2 + (isLeftPage ? 0 : 1);
        return (index >= 0 && index < this.spells.size()) ? this.spells.get(index) : null;
    }

    private boolean canBeginLearning(AbstractSpell spell) {
        if (spell == null || this.minecraft == null || this.minecraft.player == null) {
            return false;
        }
        if (AncientSpellHelper.isSpellLearned(this.minecraft.player, spell)) {
            return false;
        }
        if (AncientSpellHelper.isForgemasterSpell(spell)
                && !AncientSpellHelper.hasLearnedAllPrerequisiteAncientSpells(this.minecraft.player)) {
            return false;
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || this.disintegrating || this.openTicks < OPEN_ANIM_DURATION) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int bx = getBookLeft();
        int by = getBookTop();

        // Category bookmark tabs on the right edge
        for (int i = 0; i < this.bookmarks.size(); i++) {
            int tx = bx + BOOK_W - 2;
            int ty = by + 20 + i * 28;
            if (mouseX >= tx && mouseX <= tx + 64 && mouseY >= ty && mouseY <= ty + 20) {
                startPageFlip(this.bookmarks.get(i).spreadIndex());
                return true;
            }
        }

        // Prev / Next arrow buttons
        if (this.currentSpread > 0 && mouseX >= bx - 24 && mouseX <= bx - 4 && mouseY >= by + BOOK_H / 2 - 12 && mouseY <= by + BOOK_H / 2 + 12) {
            startPageFlip(this.currentSpread - 1);
            return true;
        }
        if (this.currentSpread < getTotalSpreads() - 1 && mouseX >= bx + BOOK_W + 4 && mouseX <= bx + BOOK_W + 24 && mouseY >= by + BOOK_H / 2 - 12 && mouseY <= by + BOOK_H / 2 + 12) {
            startPageFlip(this.currentSpread + 1);
            return true;
        }

        // Click-and-hold on Left or Right pencil-sketched spell icon
        for (boolean leftSide : new boolean[]{true, false}) {
            if (isInSketchBox(mouseX, mouseY, leftSide)) {
                AbstractSpell spell = getSpellForSide(leftSide);
                if (canBeginLearning(spell)) {
                    this.holdingSpell = spell;
                    this.holdTicks = 0.0F;
                    return true;
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            this.holdingSpell = null;
            this.holdTicks = 0.0F;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta < 0) {
            startPageFlip(this.currentSpread + 1);
            return true;
        } else if (delta > 0) {
            startPageFlip(this.currentSpread - 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Left/A or Right/D page turns
        if (keyCode == 263 || keyCode == 65) {
            startPageFlip(this.currentSpread - 1);
            return true;
        }
        if (keyCode == 262 || keyCode == 68) {
            startPageFlip(this.currentSpread + 1);
            return true;
        }
        // Block F5 perspective toggle while the Grimoire is open
        if (this.minecraft != null && this.minecraft.options.keyTogglePerspective.matches(keyCode, scanCode)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Subtle arcane vignette without obscuring the 1st-person world completely
        graphics.fill(0, 0, this.width, this.height, 0x88080716);

        float openProgress = Mth.clamp((this.openTicks + partialTick) / OPEN_ANIM_DURATION, 0.0F, 1.0F);
        float easeOpen = 1.0F - (float) Math.pow(1.0F - openProgress, 3.0D);

        float disintegrateProgress = this.disintegrating
                ? Mth.clamp((this.disintegrateTicks + partialTick) / DISINTEGRATE_DURATION, 0.0F, 1.0F)
                : 0.0F;

        int bx = getBookLeft();
        int by = getBookTop();

        PoseStack pose = graphics.pose();
        pose.pushPose();

        // 3D book rise, unfold scale, and disintegration shake
        float centerX = this.width * 0.5F;
        float centerY = this.height * 0.5F;
        float yLift = (1.0F - easeOpen) * 90.0F;
        float shakeX = this.disintegrating ? (float) (Math.sin((this.disintegrateTicks + partialTick) * 3.2F) * 4.5F * (1.0F - disintegrateProgress)) : 0.0F;
        float shakeY = this.disintegrating ? (float) (Math.cos((this.disintegrateTicks + partialTick) * 4.1F) * 3.0F * (1.0F - disintegrateProgress)) : 0.0F;

        pose.translate(centerX + shakeX, centerY + yLift + shakeY, 80.0F);
        float tiltDeg = (1.0F - easeOpen) * 24.0F;
        pose.mulPose(Axis.XP.rotationDegrees(tiltDeg));
        float scaleX = 0.25F + 0.75F * easeOpen;
        float scaleY = 0.75F + 0.25F * easeOpen;
        if (this.disintegrating) {
            float shrink = 1.0F - disintegrateProgress * 0.35F;
            scaleX *= shrink;
            scaleY *= shrink;
        }
        pose.scale(scaleX, scaleY, 1.0F);
        pose.translate(-centerX, -centerY, 0.0F);

        if (disintegrateProgress < 0.85F) {
            float alpha = this.disintegrating ? (1.0F - disintegrateProgress * 1.15F) : 1.0F;
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, Mth.clamp(alpha, 0.0F, 1.0F));

            renderBookmarks(graphics, bx, by, mouseX, mouseY);
            renderBookBody(graphics, bx, by);

            // Fade page ink cleanly during the midpoint of a 3D page flip
            float pageInkAlpha = 1.0F;
            if (this.flipping) {
                float p = Mth.clamp((this.flipTicks + partialTick) / FLIP_ANIM_DURATION, 0.0F, 1.0F);
                pageInkAlpha = Math.abs(p - 0.5F) * 2.0F;
            }
            if (pageInkAlpha > 0.12F) {
                renderSpellPage(graphics, bx + 12, by + 12, getSpellForSide(true), true, mouseX, mouseY, partialTick);
                renderSpellPage(graphics, bx + BOOK_W / 2 + 4, by + 12, getSpellForSide(false), false, mouseX, mouseY, partialTick);
            }

            // 3D turning page sheet across the spine
            if (this.flipping) {
                renderTurningPageSheet(graphics, bx, by, partialTick);
            }

            renderPageArrows(graphics, bx, by, mouseX, mouseY);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }

        pose.popPose();

        // Render disintegration glow motes above the book
        if (this.disintegrating) {
            for (Mote m : this.motes) {
                float a = 1.0F - Mth.clamp(m.life / m.maxLife, 0.0F, 1.0F);
                if (a <= 0.02F) {
                    continue;
                }
                int col = ((int) (a * 255) << 24) | (m.color & 0x00FFFFFF);
                int s = Math.max(1, Math.round(m.size * a));
                graphics.fill((int) m.x, (int) m.y, (int) m.x + s, (int) m.y + s, col);
            }
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderBookmarks(GuiGraphics graphics, int bx, int by, int mouseX, int mouseY) {
        for (int i = 0; i < this.bookmarks.size(); i++) {
            CategoryBookmark bm = this.bookmarks.get(i);
            int tx = bx + BOOK_W - 2;
            int ty = by + 20 + i * 28;
            boolean hovered = mouseX >= tx && mouseX <= tx + 64 && mouseY >= ty && mouseY <= ty + 20;
            int extend = hovered ? 6 : 0;

            graphics.fill(tx, ty - 1, tx + 58 + extend, ty + 21, COLOR_GOLD);
            graphics.fill(tx, ty, tx + 57 + extend, ty + 20, bm.color());
            Component label = Component.translatable("category.ancient_arcana." + bm.key());
            graphics.drawString(this.font, label, tx + 6, ty + 6, 0xFFF8E7, false);
        }
    }

    private void renderBookBody(GuiGraphics graphics, int bx, int by) {
        // Outer antique-gold metal trim & royal-indigo leather cover
        graphics.fill(bx - 3, by - 3, bx + BOOK_W + 3, by + BOOK_H + 3, COLOR_GOLD_DARK);
        graphics.fill(bx - 2, by - 2, bx + BOOK_W + 2, by + BOOK_H + 2, COLOR_GOLD);
        graphics.fill(bx, by, bx + BOOK_W, by + BOOK_H, COLOR_INDIGO_COVER);
        graphics.fill(bx + 4, by + 4, bx + BOOK_W - 4, by + BOOK_H - 4, COLOR_INDIGO_INNER);

        // Corner gold clasps
        int clasp = 10;
        graphics.fill(bx, by, bx + clasp, by + clasp, COLOR_GOLD);
        graphics.fill(bx + BOOK_W - clasp, by, bx + BOOK_W, by + clasp, COLOR_GOLD);
        graphics.fill(bx, by + BOOK_H - clasp, bx + clasp, by + BOOK_H, COLOR_GOLD);
        graphics.fill(bx + BOOK_W - clasp, by + BOOK_H - clasp, bx + BOOK_W, by + BOOK_H, COLOR_GOLD);

        // Left & right worn parchment page stacks
        int leftX = bx + 12;
        int rightX = bx + BOOK_W / 2 + 4;
        int pageY = by + 12;

        // Subtle stacked-page depth edges
        graphics.fill(leftX - 3, pageY + 2, leftX + PAGE_W, pageY + PAGE_H + 3, COLOR_PARCHMENT_EDGE);
        graphics.fill(rightX, pageY + 2, rightX + PAGE_W + 3, pageY + PAGE_H + 3, COLOR_PARCHMENT_EDGE);

        graphics.fill(leftX, pageY, leftX + PAGE_W, pageY + PAGE_H, COLOR_PARCHMENT);
        graphics.fill(rightX, pageY, rightX + PAGE_W, pageY + PAGE_H, COLOR_PARCHMENT);

        // Center spine crease & shading
        int spineX = bx + BOOK_W / 2;
        graphics.fill(spineX - 5, pageY, spineX + 5, pageY + PAGE_H, COLOR_SPINE_SHADOW);
        graphics.fill(spineX - 1, by + 4, spineX + 1, by + BOOK_H - 4, COLOR_GOLD_DARK);
    }

    private void renderSpellPage(
            GuiGraphics graphics,
            int pageX,
            int pageY,
            AbstractSpell spell,
            boolean isLeftPage,
            int mouseX,
            int mouseY,
            float partialTick) {
        // Hand-sketched graphite page border
        drawGraphiteRect(graphics, pageX + 4, pageY + 4, PAGE_W - 8, PAGE_H - 8, 0x66443F36);

        int pageNumber = this.currentSpread * 2 + (isLeftPage ? 1 : 2);
        String pageNumStr = String.valueOf(pageNumber);
        graphics.drawString(this.font, pageNumStr, pageX + (PAGE_W - this.font.width(pageNumStr)) / 2, pageY + PAGE_H - 13, COLOR_GRAPHITE_LIGHT, false);

        if (spell == null) {
            Component empty = Component.translatable("gui.ancient_arcana.grimoire.blank_page");
            graphics.drawCenteredString(this.font, empty, pageX + PAGE_W / 2, pageY + PAGE_H / 2 - 4, COLOR_GRAPHITE_LIGHT);
            return;
        }

        boolean learned = this.minecraft != null && this.minecraft.player != null
                && AncientSpellHelper.isSpellLearned(this.minecraft.player, spell);
        boolean lockedUltimate = AncientSpellHelper.isForgemasterSpell(spell)
                && (this.minecraft == null || this.minecraft.player == null
                || !AncientSpellHelper.hasLearnedAllPrerequisiteAncientSpells(this.minecraft.player));

        // Top-Left: Clickable pencil-sketched spell icon box
        int sx = pageX + 10;
        int sy = pageY + 12;
        boolean hovered = isInSketchBox(mouseX, mouseY, isLeftPage) && !this.disintegrating;
        boolean isHoldingThis = this.holdingSpell == spell;
        float holdProgress = isHoldingThis ? Mth.clamp((this.holdTicks + partialTick) / HOLD_REQUIRED_TICKS, 0.0F, 1.0F) : 0.0F;

        // Rough hand-drawn graphite sketch frame
        graphics.fill(sx - 2, sy - 2, sx + SKETCH_SIZE + 2, sy + SKETCH_SIZE + 2, 0xFFDFD1B0);
        drawGraphiteRect(graphics, sx - 2, sy - 2, SKETCH_SIZE + 4, SKETCH_SIZE + 4, COLOR_GRAPHITE);

        ResourceLocation sketchTex = (spell instanceof IAncientSpell ancient)
                ? ancient.getGrimoireSketchIcon()
                : spell.getSpellIconResource();

        RenderSystem.enableBlend();
        if (lockedUltimate) {
            RenderSystem.setShaderColor(0.55F, 0.52F, 0.48F, 0.75F);
        } else {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        graphics.blit(sketchTex, sx, sy, 0, 0, SKETCH_SIZE, SKETCH_SIZE, SKETCH_SIZE, SKETCH_SIZE);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // Starlight-cyan & gold hover / 1-second hold shimmer border
        if (!learned && !lockedUltimate && (hovered || isHoldingThis)) {
            float pulse = 0.55F + 0.45F * Mth.sin((this.openTicks + partialTick) * 0.25F);
            int glowAlpha = (int) ((isHoldingThis ? 235 : 140 * pulse));
            int glowColor = (glowAlpha << 24) | (isHoldingThis ? 0x67E8F9 : 0xD4AF37);
            drawGraphiteRect(graphics, sx - 3, sy - 3, SKETCH_SIZE + 6, SKETCH_SIZE + 6, glowColor);

            if (isHoldingThis) {
                int fillH = Math.round(SKETCH_SIZE * holdProgress);
                graphics.fill(sx, sy + SKETCH_SIZE - fillH, sx + SKETCH_SIZE, sy + SKETCH_SIZE, 0x5567E8F9);
                int barW = Math.round((SKETCH_SIZE + 4) * holdProgress);
                graphics.fill(sx - 2, sy + SKETCH_SIZE + 3, sx - 2 + barW, sy + SKETCH_SIZE + 6, 0xFF67E8F9);
                graphics.fill(sx - 2, sy + SKETCH_SIZE + 3, sx - 2 + barW, sy + SKETCH_SIZE + 4, 0xFFD4AF37);
            }
        }

        // Top-Right (beside icon): Name, Cooldown, and Mana Cost written in graphite
        int metaX = sx + SKETCH_SIZE + 7;
        int metaMaxW = (pageX + PAGE_W - 8) - metaX;

        Component nameComp = Component.translatable("spell." + spell.getSpellResource().getNamespace() + "." + spell.getSpellResource().getPath());
        List<FormattedCharSequence> nameLines = this.font.split(nameComp, metaMaxW);
        int cursorY = sy + 1;
        for (int i = 0; i < Math.min(2, nameLines.size()); i++) {
            graphics.drawString(this.font, nameLines.get(i), metaX, cursorY, COLOR_GRAPHITE, false);
            cursorY += 10;
        }

        cursorY += 2;
        String manaStr = String.format("%,d", spell.getManaCost(1));
        Component manaLine = Component.translatable("gui.ancient_arcana.grimoire.mana", manaStr);
        graphics.drawString(this.font, manaLine, metaX, cursorY, COLOR_GRAPHITE_LIGHT, false);
        cursorY += 10;

        String cdStr = Utils.timeFromTicks(spell.getSpellCooldown(), 1);
        Component cdLine = Component.translatable("gui.ancient_arcana.grimoire.cooldown", cdStr);
        graphics.drawString(this.font, cdLine, metaX, cursorY, COLOR_GRAPHITE_LIGHT, false);
        cursorY += 11;

        if (learned) {
            graphics.drawString(this.font, Component.translatable("gui.ancient_arcana.grimoire.learned"), metaX, cursorY, 0xFF2E5B45, false);
        } else if (lockedUltimate) {
            graphics.drawString(this.font, Component.translatable("gui.ancient_arcana.grimoire.sealed"), metaX, cursorY, 0xFF7A1830, false);
        } else {
            graphics.drawString(this.font, Component.translatable("gui.ancient_arcana.grimoire.hold_hint"), metaX, cursorY, 0xFF4A426E, false);
        }

        // Hand-drawn graphite horizontal divider
        int dividerY = sy + SKETCH_SIZE + 10;
        graphics.fill(pageX + 10, dividerY, pageX + PAGE_W - 10, dividerY + 1, COLOR_GRAPHITE_LIGHT);
        graphics.fill(pageX + 24, dividerY + 2, pageX + PAGE_W - 24, dividerY + 3, 0x55443F36);

        // Bottom half: Full description written in graphite
        Component descComp = lockedUltimate
                ? Component.translatable("gui.ancient_arcana.grimoire.forgemaster_locked_desc")
                : Component.translatable("spell." + spell.getSpellResource().getNamespace() + "." + spell.getSpellResource().getPath() + ".guide");

        List<FormattedCharSequence> descLines = this.font.split(descComp, PAGE_W - 22);
        int descY = dividerY + 8;
        int maxLines = (pageY + PAGE_H - 18 - descY) / 9;
        for (int i = 0; i < Math.min(maxLines, descLines.size()); i++) {
            graphics.drawString(this.font, descLines.get(i), pageX + 11, descY + i * 9, COLOR_GRAPHITE, false);
        }
    }

    private void renderTurningPageSheet(GuiGraphics graphics, int bx, int by, float partialTick) {
        float t = Mth.clamp((this.flipTicks + partialTick) / FLIP_ANIM_DURATION, 0.0F, 1.0F);
        float angle = (this.flipDirection > 0 ? t : (1.0F - t)) * (float) Math.PI;
        float cos = Mth.cos(angle);
        int sheetW = Math.max(4, Math.round(Math.abs(cos) * PAGE_W));
        int spineX = bx + BOOK_W / 2;
        int pageY = by + 12;

        int sheetLeft = cos >= 0 ? spineX : (spineX - sheetW);
        int shade = (int) (220 - 35 * Mth.sin(angle));
        int sheetColor = (0xFF << 24) | (shade << 16) | ((shade - 12) << 8) | (shade - 36);

        graphics.fill(sheetLeft, pageY - 2, sheetLeft + sheetW, pageY + PAGE_H + 2, sheetColor);
        drawGraphiteRect(graphics, sheetLeft, pageY - 2, sheetW, PAGE_H + 4, COLOR_GOLD_DARK);
    }

    private void renderPageArrows(GuiGraphics graphics, int bx, int by, int mouseX, int mouseY) {
        int midY = by + BOOK_H / 2;
        if (this.currentSpread > 0) {
            boolean hoverL = mouseX >= bx - 24 && mouseX <= bx - 4 && mouseY >= midY - 12 && mouseY <= midY + 12;
            graphics.fill(bx - 24, midY - 12, bx - 4, midY + 12, hoverL ? COLOR_GOLD : COLOR_INDIGO_COVER);
            graphics.drawCenteredString(this.font, "<", bx - 14, midY - 4, hoverL ? 0xFF14132B : 0xFFF4D57A);
        }
        if (this.currentSpread < getTotalSpreads() - 1) {
            boolean hoverR = mouseX >= bx + BOOK_W + 4 && mouseX <= bx + BOOK_W + 24 && mouseY >= midY - 12 && mouseY <= midY + 12;
            graphics.fill(bx + BOOK_W + 4, midY - 12, bx + BOOK_W + 24, midY + 12, hoverR ? COLOR_GOLD : COLOR_INDIGO_COVER);
            graphics.drawCenteredString(this.font, ">", bx + BOOK_W + 14, midY - 4, hoverR ? 0xFF14132B : 0xFFF4D57A);
        }
    }

    private void drawGraphiteRect(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }
}
