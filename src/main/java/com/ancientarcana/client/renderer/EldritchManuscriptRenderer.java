package com.ancientarcana.client.renderer;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.client.manuscript.EldritchManuscriptClientInteract;
import com.ancientarcana.client.manuscript.EldritchManuscriptHitbox;
import com.ancientarcana.client.manuscript.EldritchSketchIconManager;
import com.ancientarcana.client.model.EldritchManuscriptModel;
import com.ancientarcana.entity.EldritchManuscriptEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import java.util.List;
import java.util.Locale;

/**
 * GeckoLib 4 renderer for the 3D Eldritch Manuscript:
 * - Spell Names: Deutsche Uncialis Bold (ancient_arcana:manuscript).
 * - Spell Descriptions: Noto Serif Medium (ancient_arcana:manuscript_desc) — pairs with Uncial headings while staying effortlessly legible.
 * - All other details (school/rarity, mana cost, cast time, cooldown, PRESS TO LEARN): crisp normal font.
 * - Open Main Page: Continuously moving/rotating Eldritch spiral arms beneath 6 static spell medallions,
 *   paired with an animated blinking Central Eldritch Eye.
 */
public class EldritchManuscriptRenderer extends GeoEntityRenderer<EldritchManuscriptEntity> {
    private static final float PAGE_SCALE = EldritchManuscriptHitbox.PAGE_SCALE;

    public static final ResourceLocation MANUSCRIPT_FONT = AncientArcana.id("manuscript");
    public static final ResourceLocation MANUSCRIPT_DESC_FONT = AncientArcana.id("manuscript_desc");
    public static final Style UNCIAL_BOLD = Style.EMPTY.withFont(MANUSCRIPT_FONT).withBold(true);
    public static final Style DESC_SERIF = Style.EMPTY.withFont(MANUSCRIPT_DESC_FONT);

    private static final ResourceLocation OVERLAY_SPIRAL_FRAME =
            AncientArcana.id("textures/gui/manuscript/manuscript_spiral_frame.png");
    private static final ResourceLocation OVERLAY_SPIRAL_ARMS =
            AncientArcana.id("textures/gui/manuscript/manuscript_spiral_arms.png");
    private static final ResourceLocation OVERLAY_CENTER_EYE_SHEET =
            AncientArcana.id("textures/gui/manuscript/manuscript_center_eye_sheet.png");
    private static final ResourceLocation OVERLAY_DETAIL =
            AncientArcana.id("textures/gui/manuscript/manuscript_detail_overlay.png");
    private static final ResourceLocation WHITE_PIXEL =
            AncientArcana.id("textures/gui/grimoire/white_pixel.png");

    // Exact 1:1 virtual Y coordinates mapped from 448x640 manuscript_detail_overlay.png
    private static final float PY_TITLE     = EldritchManuscriptHitbox.texY(82.0F);
    private static final float PY_SUBTITLE  = EldritchManuscriptHitbox.texY(128.0F);
    private static final float PY_MEDALLION = EldritchManuscriptHitbox.texY(224.0F);
    private static final float PY_STATS     = EldritchManuscriptHitbox.texY(354.0F);
    private static final float PY_DESC_MID  = EldritchManuscriptHitbox.texY(448.0F);
    private static final float PY_LEARN_BTN = EldritchManuscriptHitbox.texY(544.0F);

    // Spiral arms (360x360) and center eye (96x96 per frame) virtual half-extents mapped from 448x640 parchment
    private static final float SPIRAL_HALF_W = (180.0F / 448.0F) * 104.0F;
    private static final float SPIRAL_HALF_H = (180.0F / 640.0F) * 152.0F;
    private static final float EYE_HALF_W    = (48.0F / 448.0F) * 104.0F;
    private static final float EYE_HALF_H    = (48.0F / 640.0F) * 152.0F;

    private Matrix4f capturedSheetMatrix = null;
    private float capturedSheetScaleX = 1.0F;
    private float capturedSheetScaleY = 15.2F;
    private float capturedSheetScaleZ = 1.0F;
    private Matrix4f entityToWorldMatrix = null;

    public EldritchManuscriptRenderer(EntityRendererProvider.Context context) {
        super(context, new EldritchManuscriptModel());
        this.shadowRadius = 0.36F;
    }

    @Override
    public RenderType getRenderType(
            EldritchManuscriptEntity animatable,
            ResourceLocation texture,
            @Nullable MultiBufferSource bufferSource,
            float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public void renderCubesOfBone(
            PoseStack poseStack,
            GeoBone bone,
            VertexConsumer buffer,
            int packedLight,
            int packedOverlay,
            float red,
            float green,
            float blue,
            float alpha) {
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        if ("scroll_sheet".equals(bone.getName())) {
            this.capturedSheetMatrix = new Matrix4f(poseStack.last().pose());
            this.capturedSheetScaleX = Math.max(0.01F, Math.abs(bone.getScaleX()));
            this.capturedSheetScaleY = Math.max(0.01F, Math.abs(bone.getScaleY()));
            this.capturedSheetScaleZ = Math.max(0.01F, Math.abs(bone.getScaleZ()));
        }
    }

    @Override
    public void render(
            EldritchManuscriptEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        this.capturedSheetMatrix = null;

        Matrix4f camRelativeBefore = new Matrix4f(poseStack.last().pose());
        Matrix4f invBefore = new Matrix4f(camRelativeBefore).invert();
        this.entityToWorldMatrix = new Matrix4f().translation(
                (float) Mth.lerp(partialTick, entity.xOld, entity.getX()),
                (float) Mth.lerp(partialTick, entity.yOld, entity.getY()),
                (float) Mth.lerp(partialTick, entity.zOld, entity.getZ())
        ).mul(invBefore);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - entity.getPlacedYaw()));
        super.render(entity, 0.0F, partialTick, poseStack, bufferSource, packedLight);
        poseStack.popPose();

        if (!entity.isSurfaceReadable() || this.capturedSheetMatrix == null) {
            EldritchManuscriptHitbox.removeEntity(entity.getId());
            return;
        }

        float inkAlpha = 1.0F;
        if (entity.getScrollState() == EldritchManuscriptEntity.STATE_REVEALING) {
            float p = Mth.clamp((entity.getStateTicks() + partialTick) / (float) EldritchManuscriptEntity.REVEAL_DURATION_TICKS, 0.0F, 1.0F);
            inkAlpha = Mth.clamp((p - 0.18F) / 0.72F, 0.0F, 1.0F);
        }
        if (inkAlpha <= 0.03F) {
            return;
        }

        renderParchmentSurface(entity, partialTick, this.capturedSheetMatrix, bufferSource, inkAlpha);
    }

    private void renderParchmentSurface(
            EldritchManuscriptEntity entity,
            float partialTick,
            Matrix4f sheetCamMatrix,
            MultiBufferSource bufferSource,
            float inkAlpha) {
        Matrix4f pageMat = new Matrix4f(sheetCamMatrix);
        pageMat.translate(0.0F, 2.0F / 16.0F, 0.22F / 16.0F);
        pageMat.scale(1.0F / this.capturedSheetScaleX, 1.0F / this.capturedSheetScaleY, 1.0F / this.capturedSheetScaleZ);
        pageMat.scale(PAGE_SCALE, -PAGE_SCALE, -PAGE_SCALE);

        if (entity.getScrollState() == EldritchManuscriptEntity.STATE_OPEN && this.entityToWorldMatrix != null) {
            Matrix4f worldPageMat = new Matrix4f(this.entityToWorldMatrix).mul(pageMat);
            EldritchManuscriptHitbox.updatePlane(entity.getId(), worldPageMat);
        }

        PoseStack ps = new PoseStack();
        ps.last().pose().set(pageMat);
        ps.last().normal().set(new Matrix3f(pageMat).invert().transpose());

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        Font font = mc.font;

        EldritchManuscriptHitbox.ScrollHit hit = EldritchManuscriptClientInteract.getCurrentHit();
        boolean hitThis = hit.entityId() == entity.getId();

        if (entity.hasSelectedSpell()) {
            renderSpellDetailView(entity, ps, bufferSource, font, player, hitThis, hit, inkAlpha);
        } else {
            renderSpiralMainView(entity, partialTick, ps, bufferSource, font, player, hitThis, hit, inkAlpha);
        }
    }

    private void renderSpiralMainView(
            EldritchManuscriptEntity entity,
            float partialTick,
            PoseStack ps,
            MultiBufferSource bufferSource,
            Font font,
            @Nullable Player player,
            boolean hitThis,
            EldritchManuscriptHitbox.ScrollHit hit,
            float inkAlpha) {
        float animTime = entity.tickCount + partialTick;

        // 1. Animated Moving Eldritch Spiral Arms gliding continuously underneath the 6 static medallions!
        float spinDeg = (animTime * 0.72F) % 360.0F;
        float pulse = 1.0F + 0.022F * Mth.sin(animTime * 0.075F);
        ps.pushPose();
        ps.mulPose(Axis.ZP.rotationDegrees(spinDeg));
        ps.scale(pulse, pulse, 1.0F);
        drawTexturedQuadUV(ps, bufferSource, OVERLAY_SPIRAL_ARMS,
                -SPIRAL_HALF_W, -SPIRAL_HALF_H, SPIRAL_HALF_W, SPIRAL_HALF_H, -0.03F,
                0.0F, 0.0F, 1.0F, 1.0F,
                1.0F, 1.0F, 1.0F, inkAlpha, LightTexture.FULL_BRIGHT);
        ps.popPose();

        // 2. Static Astrolabe Oval & 6 Parchment-Backed Circular Medallions (masks the moving spiral behind sketches!)
        drawTexturedQuad(ps, bufferSource, OVERLAY_SPIRAL_FRAME,
                -52.0F, -76.0F, 52.0F, 76.0F, -0.05F,
                1.0F, 1.0F, 1.0F, inkAlpha, LightTexture.FULL_BRIGHT);

        // 3. Animated Blinking Central Eldritch Eye (4-frame vertical sprite sheet: Open -> Half -> Narrow -> Closed)
        int eyeFrame = computeEyeBlinkFrame(entity.tickCount, entity.getId());
        float v0 = eyeFrame * 0.25F;
        float v1 = v0 + 0.25F;
        drawTexturedQuadUV(ps, bufferSource, OVERLAY_CENTER_EYE_SHEET,
                -EYE_HALF_W, -EYE_HALF_H, EYE_HALF_W, EYE_HALF_H, -0.07F,
                0.0F, v0, 1.0F, v1,
                1.0F, 1.0F, 1.0F, inkAlpha, LightTexture.FULL_BRIGHT);

        // Interactive Center Eye cyan ring when hovered (if more spells exist) OR pupil glint glancing at hovered spell
        boolean eyeHovered = hitThis && hit.type() == EldritchManuscriptHitbox.HitType.CENTER_EYE && entity.hasMultiplePages();
        if (eyeHovered) {
            drawCircleRing(ps, bufferSource, 0.0F, 0.0F, 7.6F, 8.9F, -0.09F, 0.22F, 0.90F, 0.96F, 0.88F * inkAlpha);
        } else if (eyeFrame == 0 && hitThis && hit.type() == EldritchManuscriptHitbox.HitType.SPIRAL_SLOT && hit.slotIndex() >= 0) {
            float tx = EldritchManuscriptHitbox.SPIRAL_CENTERS[hit.slotIndex()][0];
            float ty = EldritchManuscriptHitbox.SPIRAL_CENTERS[hit.slotIndex()][1];
            float dist = Math.max(1.0F, Mth.sqrt(tx * tx + ty * ty));
            float gx = (tx / dist) * 1.45F;
            float gy = (ty / dist) * 1.05F;
            drawColoredQuad(ps, bufferSource, gx - 0.85F, gy - 0.85F, gx + 0.85F, gy + 0.85F, -0.095F,
                    0.78F, 0.99F, 1.0F, 0.85F * inkAlpha, LightTexture.FULL_BRIGHT);
        }

        int textAlpha = Math.max(8, Math.round(inkAlpha * 255.0F));
        int inkHover = (textAlpha << 24) | 0x0A5E68;
        int inkKnown = (textAlpha << 24) | 0x126646;

        // 4. Render up to 6 Eldritch spells on the balanced symmetrical spiral
        for (int slot = 0; slot < EldritchManuscriptEntity.VISIBLE_SPIRAL_SLOTS; slot++) {
            AbstractSpell spell = entity.getSpellAtSpiralSlot(slot);
            if (spell == null) {
                continue;
            }
            float cx = EldritchManuscriptHitbox.SPIRAL_CENTERS[slot][0];
            float cy = EldritchManuscriptHitbox.SPIRAL_CENTERS[slot][1];
            boolean hovered = hitThis && hit.type() == EldritchManuscriptHitbox.HitType.SPIRAL_SLOT && hit.slotIndex() == slot;
            boolean learned = player != null && ClientMagicData.getSyncedSpellData(player).isSpellLearned(spell);

            if (hovered) {
                drawCircleFill(ps, bufferSource, cx, cy, 10.4F, -0.065F, 0.14F, 0.78F, 0.84F, 0.24F * inkAlpha);
                drawCircleRing(ps, bufferSource, cx, cy, 10.1F, 11.2F, -0.08F, 0.16F, 0.82F, 0.88F, 0.92F * inkAlpha);
            }

            ResourceLocation sketchTex = EldritchSketchIconManager.getOrCreateSketch(spell);
            float halfIcon = 9.2F;
            drawTexturedQuad(ps, bufferSource, sketchTex,
                    cx - halfIcon, cy - halfIcon, cx + halfIcon, cy + halfIcon, -0.10F,
                    1.0F, 1.0F, 1.0F, (learned ? 0.82F : 0.98F) * inkAlpha, LightTexture.FULL_BRIGHT);

            // Show Spell Name ONLY when the player is looking directly at this spell icon!
            if (hovered) {
                Component nameComp = Component.literal(spell.getDisplayName(player).getString()).withStyle(UNCIAL_BOLD);
                int rawW = Math.max(1, font.width(nameComp));
                float scale = Math.min(0.48F, 32.0F / rawW);
                float halfBg = (rawW * scale) * 0.5F + 1.6F;
                float labelY = cy + 13.8F;
                drawColoredQuad(ps, bufferSource, cx - halfBg, labelY - 2.5F, cx + halfBg, labelY + 2.5F, -0.11F,
                        0.79F, 0.75F, 0.67F, 0.90F * inkAlpha, LightTexture.FULL_BRIGHT);
                drawCenteredFit(ps, bufferSource, font, nameComp, cx, labelY, 32.0F, 0.48F, -0.14F,
                        learned ? inkKnown : inkHover, LightTexture.FULL_BRIGHT);
            }
        }
    }

    /**
     * Natural organic blink cadence (~4.5s per blink, with an occasional double-blink every 3rd cycle).
     * Returns 0 (Open), 1 (Half), 2 (Narrow Slit), or 3 (Fully Closed).
     */
    private static int computeEyeBlinkFrame(int tickCount, int entitySeed) {
        int shifted = Math.abs(tickCount + entitySeed * 19);
        int cycleIdx = shifted / 90;
        int phase = shifted % 90;

        int f = blinkPulse(phase, 74);
        if (f != 0) {
            return f;
        }
        // Subtle natural double-blink on every 3rd cycle
        if (cycleIdx % 3 == 2) {
            return blinkPulse(phase, 82);
        }
        return 0;
    }

    private static int blinkPulse(int phase, int startTick) {
        int dt = phase - startTick;
        if (dt < 0 || dt > 6) {
            return 0;
        }
        return switch (dt) {
            case 0, 6 -> 1;
            case 1, 5 -> 2;
            case 2, 3, 4 -> 3;
            default -> 0;
        };
    }

    private void renderSpellDetailView(
            EldritchManuscriptEntity entity,
            PoseStack ps,
            MultiBufferSource bufferSource,
            Font font,
            @Nullable Player player,
            boolean hitThis,
            EldritchManuscriptHitbox.ScrollHit hit,
            float inkAlpha) {
        AbstractSpell spell = entity.getSelectedSpell();
        if (spell == null) {
            return;
        }
        boolean hoveredLearn = hitThis && hit.type() == EldritchManuscriptHitbox.HitType.LEARN_BUTTON;
        boolean learned = player != null && ClientMagicData.getSyncedSpellData(player).isSpellLearned(spell);

        drawTexturedQuad(ps, bufferSource, OVERLAY_DETAIL,
                -52.0F, -76.0F, 52.0F, 76.0F, -0.04F,
                1.0F, 1.0F, 1.0F, inkAlpha, LightTexture.FULL_BRIGHT);

        int textAlpha = Math.max(8, Math.round(inkAlpha * 255.0F));
        int inkDark = (textAlpha << 24) | 0x141012;
        int inkTeal = (textAlpha << 24) | 0x0E606A;
        int brightIvory = (textAlpha << 24) | 0xF0FFFF;
        int brightCyan = (textAlpha << 24) | 0x8CF6FF;
        int brightKnown = (textAlpha << 24) | 0x7CF5B8;

        // 1. Spell Name -> Deutsche Uncialis BOLD
        Component titleComp = Component.literal(spell.getDisplayName(player).getString()).withStyle(UNCIAL_BOLD);
        drawCenteredFit(ps, bufferSource, font, titleComp, 0.0F, PY_TITLE, 74.0F, 0.84F, -0.12F,
                inkDark, LightTexture.FULL_BRIGHT);

        // 2. School & Rarity detail -> Normal font
        String rarityName = spell.getRarity(1).name().toUpperCase(Locale.ROOT);
        drawCenteredFit(ps, bufferSource, font, Component.literal("ELDRITCH SCHOOL  •  " + rarityName),
                0.0F, PY_SUBTITLE, 72.0F, 0.44F, -0.12F, inkTeal, LightTexture.FULL_BRIGHT);

        // 3. Large Centered Anime-Manuscript Sketch inside Medallion
        ResourceLocation sketchTex = EldritchSketchIconManager.getOrCreateSketch(spell);
        drawTexturedQuad(ps, bufferSource, sketchTex,
                -17.2F, PY_MEDALLION - 17.2F, 17.2F, PY_MEDALLION + 17.2F, -0.10F,
                1.0F, 1.0F, 1.0F, 0.98F * inkAlpha, LightTexture.FULL_BRIGHT);

        // 4. Mana / Cast / Cooldown details -> Normal font
        String statsLine = buildEldritchStats(spell);
        drawCenteredFit(ps, bufferSource, font, Component.literal(statsLine), 0.0F, PY_STATS, 72.0F, 0.56F, -0.14F,
                brightIvory, LightTexture.FULL_BRIGHT);

        // 5. Spell Description -> Noto Serif Medium (classic book serif matching Deutsche Uncialis heading!)
        ResourceLocation sid = spell.getSpellResource();
        String guideKey = "spell." + sid.getNamespace() + "." + sid.getPath() + ".guide";
        Component guideComp = Component.translatable(guideKey).withStyle(DESC_SERIF);
        float descScale = 0.52F;
        int wrapPx = Math.round(72.0F / descScale);
        List<FormattedCharSequence> descLines = font.split(guideComp, wrapPx);
        int maxLines = Math.min(4, descLines.size());
        float lineStep = 10.4F * descScale;
        float firstCenterY = PY_DESC_MID - ((maxLines - 1) * lineStep) / 2.0F;
        for (int i = 0; i < maxLines; i++) {
            FormattedCharSequence seq = descLines.get(i);
            int w = font.width(seq);
            ps.pushPose();
            ps.translate(-(w * descScale) * 0.5F, (firstCenterY + i * lineStep) - 3.5F * descScale, -0.12F);
            ps.scale(descScale, descScale, descScale);
            font.drawInBatch(seq, 0.0F, 0.0F, inkDark, false,
                    ps.last().pose(), bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            ps.popPose();
        }

        // 6. Action Button detail -> Normal font
        if (hoveredLearn && !learned) {
            drawColoredQuad(ps, bufferSource, -32.5F, PY_LEARN_BTN - 4.4F, 32.5F, PY_LEARN_BTN + 4.4F, -0.09F,
                    0.18F, 0.84F, 0.90F, 0.34F * inkAlpha, LightTexture.FULL_BRIGHT);
        }
        String btnText = learned ? "LEARNED" : "PRESS TO LEARN";
        int btnColor = learned ? brightKnown : (hoveredLearn ? brightCyan : brightIvory);
        drawCenteredFit(ps, bufferSource, font, Component.literal(btnText), 0.0F, PY_LEARN_BTN, 64.0F, 0.64F, -0.15F,
                btnColor, LightTexture.FULL_BRIGHT);
    }

    private static String buildEldritchStats(AbstractSpell spell) {
        int minMana = spell.getManaCost(1);
        int maxLvl = Math.max(1, spell.getMaxLevel());
        int maxMana = spell.getManaCost(maxLvl);
        String manaStr = (minMana == maxMana)
                ? String.format(Locale.US, "%,d MP", minMana)
                : String.format(Locale.US, "%,d-%,d MP", minMana, maxMana);

        String castStr;
        if (spell.getCastType() == CastType.INSTANT) {
            castStr = "Instant";
        } else if (spell.getCastType() == CastType.CONTINUOUS) {
            castStr = "Channel";
        } else {
            castStr = Utils.timeFromTicks(spell.getCastTime(1), 0) + " Cast";
        }
        String cdStr = Utils.timeFromTicks(spell.getSpellCooldown(), 0) + " CD";
        return manaStr + "  |  " + castStr + "  |  " + cdStr;
    }

    private static void drawCenteredFit(
            PoseStack ps,
            MultiBufferSource bufferSource,
            Font font,
            Component text,
            float centerX,
            float centerY,
            float maxWidth,
            float maxScale,
            float z,
            int color,
            int light) {
        int rawW = Math.max(1, font.width(text));
        float scale = Math.min(maxScale, maxWidth / rawW);
        ps.pushPose();
        ps.translate(centerX - (rawW * scale) * 0.5F, centerY - 3.5F * scale, z);
        ps.scale(scale, scale, scale);
        font.drawInBatch(text, 0.0F, 0.0F, color, false,
                ps.last().pose(), bufferSource, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
    }

    private static void drawTexturedQuad(
            PoseStack ps, MultiBufferSource bufferSource, ResourceLocation tex,
            float x0, float y0, float x1, float y1, float z,
            float r, float g, float b, float a, int light) {
        drawTexturedQuadUV(ps, bufferSource, tex, x0, y0, x1, y1, z, 0.0F, 0.0F, 1.0F, 1.0F, r, g, b, a, light);
    }

    private static void drawTexturedQuadUV(
            PoseStack ps, MultiBufferSource bufferSource, ResourceLocation tex,
            float x0, float y0, float x1, float y1, float z,
            float u0, float v0, float u1, float v1,
            float r, float g, float b, float a, int light) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(tex));
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 0, -1).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 0, -1).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 0, -1).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 0, -1).endVertex();
    }

    private static void drawColoredQuad(
            PoseStack ps, MultiBufferSource bufferSource,
            float x0, float y0, float x1, float y1, float z,
            float r, float g, float b, float a, int light) {
        drawTexturedQuad(ps, bufferSource, WHITE_PIXEL, x0, y0, x1, y1, z, r, g, b, a, light);
    }

    private static void drawCircleRing(
            PoseStack ps, MultiBufferSource bufferSource,
            float cx, float cy, float rIn, float rOut, float z,
            float r, float g, float b, float a) {
        int segs = 32;
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_PIXEL));
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        for (int i = 0; i < segs; i++) {
            float a0 = (float) ((i / (double) segs) * Math.PI * 2.0D);
            float a1 = (float) (((i + 1) / (double) segs) * Math.PI * 2.0D);
            vc.vertex(m, cx + Mth.cos(a0) * rOut, cy + Mth.sin(a0) * rOut, z).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(n, 0, 0, -1).endVertex();
            vc.vertex(m, cx + Mth.cos(a0) * rIn,  cy + Mth.sin(a0) * rIn,  z).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(n, 0, 0, -1).endVertex();
            vc.vertex(m, cx + Mth.cos(a1) * rIn,  cy + Mth.sin(a1) * rIn,  z).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(n, 0, 0, -1).endVertex();
            vc.vertex(m, cx + Mth.cos(a1) * rOut, cy + Mth.sin(a1) * rOut, z).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(n, 0, 0, -1).endVertex();
        }
    }

    private static void drawCircleFill(
            PoseStack ps, MultiBufferSource bufferSource,
            float cx, float cy, float radius, float z,
            float r, float g, float b, float a) {
        drawCircleRing(ps, bufferSource, cx, cy, 0.0F, radius, z, r, g, b, a);
    }
}
