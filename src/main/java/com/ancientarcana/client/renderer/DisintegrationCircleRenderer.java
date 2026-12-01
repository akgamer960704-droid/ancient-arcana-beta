package com.ancientarcana.client.renderer;

import com.ancientarcana.entity.DisintegrationCircleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Custom 3D geometric renderer for Disintegration:
 * - Phase 1 (0–5s): 5x5 (2.5-block radius) rotating ground magic circle & inscribed star polygons
 * - Phase 2 (5–16s): Rising concentric Sacred Prism rings around the trapped target
 * - Phase 3 (16–28s): Mirrored sky seal directly overhead + vertical spiritron light streams
 * - Phase 4 (28–30.5s): Accelerated alignment & core convergence
 * - Phase 5 (Impact): Colossal blinding white-gold annihilation pillar + expanding shockwave ring
 */
public class DisintegrationCircleRenderer extends EntityRenderer<DisintegrationCircleEntity> {
    private static final ResourceLocation WHITE_TEX = new ResourceLocation("minecraft", "textures/misc/white.png");
    private static final float SKY_SEAL_HEIGHT = 18.0F;

    public DisintegrationCircleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(DisintegrationCircleEntity entity, Frustum frustum, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(
            DisintegrationCircleEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight) {
        float age = entity.getRitualAge() + partialTick;
        float duration = Math.max(1.0F, entity.getDurationTicks());
        float progress = Mth.clamp(age / duration, 0.0F, 1.0F);
        boolean executed = entity.isExecuted();
        float impactAge = entity.getImpactAge() + partialTick;

        float overallAlpha = 1.0F;
        if (executed) {
            overallAlpha = 1.0F - Mth.clamp(impactAge / (float) DisintegrationCircleEntity.POST_IMPACT_VISUAL_TICKS, 0.0F, 1.0F);
            if (overallAlpha <= 0.01F) {
                return;
            }
        }

        VertexConsumer vc = bufferSource.getBuffer(RenderType.lightning());
        float baseRadius = DisintegrationCircleEntity.CIRCLE_RADIUS; // 2.5 blocks = 5x5 total
        float spinSpeed = 1.0F + progress * 3.8F;
        float spinAngle = age * 1.4F * spinSpeed;

        poseStack.pushPose();

        // ------------------------------------------------------------------
        // PHASE 1: Ground Magic Circle (0s -> 5s etch-in, stays throughout)
        // ------------------------------------------------------------------
        float etchFactor = Mth.clamp(age / 100.0F, 0.0F, 1.0F);
        float groundAlpha = etchFactor * overallAlpha;
        float rOuter = baseRadius * (0.25F + 0.75F * etchFactor);

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.06F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(spinAngle));
        drawRing(vc, poseStack.last().pose(), rOuter, 0.14F, 48, 1.0F, 0.92F, 0.52F, 0.85F * groundAlpha);
        drawRing(vc, poseStack.last().pose(), rOuter * 0.84F, 0.07F, 48, 0.65F, 0.94F, 1.0F, 0.75F * groundAlpha);
        drawPolygonStar(vc, poseStack.last().pose(), rOuter * 0.92F, 6, 0.07F, 1.0F, 0.96F, 0.78F, 0.72F * groundAlpha);
        poseStack.mulPose(Axis.YP.rotationDegrees(-spinAngle * 2.1F));
        drawPolygonStar(vc, poseStack.last().pose(), rOuter * 0.66F, 8, 0.06F, 0.70F, 0.95F, 1.0F, 0.68F * groundAlpha);
        poseStack.popPose();

        // ------------------------------------------------------------------
        // PHASE 2: Rising Concentric Sacred Prism Rings (5s -> 16s)
        // ------------------------------------------------------------------
        if (age > 90.0F) {
            float prismFactor = Mth.clamp((age - 90.0F) / 210.0F, 0.0F, 1.0F);
            int ringCount = 5;
            for (int i = 0; i < ringCount; i++) {
                float ringDelay = i / (float) ringCount;
                float local = Mth.clamp((prismFactor - ringDelay * 0.65F) / 0.35F, 0.0F, 1.0F);
                if (local <= 0.01F) {
                    continue;
                }
                float yOffset = 0.45F + i * 0.85F * local + Mth.sin(age * 0.08F + i) * 0.08F;
                float ringRad = baseRadius * (1.0F - i * 0.04F);
                poseStack.pushPose();
                poseStack.translate(0.0F, yOffset, 0.0F);
                poseStack.mulPose(Axis.YP.rotationDegrees((i % 2 == 0 ? 1 : -1) * spinAngle * (1.1F + i * 0.15F)));
                drawRing(vc, poseStack.last().pose(), ringRad, 0.065F, 40,
                        i % 2 == 0 ? 1.0F : 0.72F,
                        i % 2 == 0 ? 0.93F : 0.95F,
                        i % 2 == 0 ? 0.60F : 1.0F,
                        0.62F * local * overallAlpha);
                poseStack.popPose();
            }

            // Translucent cylindrical prism wall shimmer
            drawCylinderWall(vc, poseStack.last().pose(), baseRadius, 0.08F, 4.2F * prismFactor, 24,
                    0.82F, 0.94F, 1.0F, 0.16F * prismFactor * overallAlpha);
        }

        // ------------------------------------------------------------------
        // PHASE 3 & 4: Mirrored Sky Seal & Convergence Beams (16s -> climax)
        // ------------------------------------------------------------------
        if (age > 300.0F) {
            float skyFactor = Mth.clamp((age - 300.0F) / 220.0F, 0.0F, 1.0F);
            float climaxFactor = Mth.clamp((age - 540.0F) / 80.0F, 0.0F, 1.0F);
            float skyRadius = baseRadius * (1.15F + 0.35F * skyFactor) * (1.0F - climaxFactor * 0.15F);

            poseStack.pushPose();
            poseStack.translate(0.0F, SKY_SEAL_HEIGHT, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(-spinAngle * 1.35F));
            drawRing(vc, poseStack.last().pose(), skyRadius, 0.22F, 48, 1.0F, 0.95F, 0.65F, 0.90F * skyFactor * overallAlpha);
            drawRing(vc, poseStack.last().pose(), skyRadius * 0.72F, 0.12F, 48, 0.75F, 0.96F, 1.0F, 0.80F * skyFactor * overallAlpha);
            drawPolygonStar(vc, poseStack.last().pose(), skyRadius * 0.94F, 8, 0.10F, 1.0F, 0.98F, 0.85F, 0.82F * skyFactor * overallAlpha);

            // Blinding core sphere-disc gathering at the sky seal center
            float coreRad = 0.25F + 0.95F * climaxFactor;
            drawRing(vc, poseStack.last().pose(), coreRad * 0.5F, coreRad * 0.5F, 24, 1.0F, 1.0F, 0.96F, 0.92F * skyFactor * overallAlpha);
            poseStack.popPose();

            // Vertical fine spiritron streams connecting upper & lower seals
            int streams = 8;
            for (int i = 0; i < streams; i++) {
                float theta = (float) (i * (Math.PI * 2.0D / streams)) + (spinAngle * 0.017453292F * 0.4F);
                float sx = Mth.cos(theta) * baseRadius * 0.92F;
                float sz = Mth.sin(theta) * baseRadius * 0.92F;
                drawVerticalBeam(vc, poseStack.last().pose(), sx, sz, 0.08F, SKY_SEAL_HEIGHT,
                        0.045F + climaxFactor * 0.04F, 1.0F, 0.96F, 0.78F, 0.38F * skyFactor * overallAlpha);
            }
        }

        // ------------------------------------------------------------------
        // PHASE 5: Annihilation Light Pillar & Expanding Shockwave
        // ------------------------------------------------------------------
        if (executed) {
            float blastRatio = Mth.clamp(impactAge / 6.0F, 0.0F, 1.0F);
            float fade = overallAlpha;
            float pillarRad = baseRadius * (0.98F + 0.12F * Mth.sin(impactAge * 0.9F));

            // Inner blinding white-core pillar
            drawCylinderWall(vc, poseStack.last().pose(), pillarRad * 0.58F * blastRatio, 0.0F, SKY_SEAL_HEIGHT + 10.0F, 24,
                    1.0F, 1.0F, 0.98F, 0.92F * fade);
            // Outer white-gold holy radiance sheath
            drawCylinderWall(vc, poseStack.last().pose(), pillarRad * blastRatio, 0.0F, SKY_SEAL_HEIGHT + 10.0F, 28,
                    1.0F, 0.90F, 0.45F, 0.58F * fade);
            // Starlight-cyan outer halo
            drawCylinderWall(vc, poseStack.last().pose(), pillarRad * 1.18F * blastRatio, 0.0F, SKY_SEAL_HEIGHT + 4.0F, 28,
                    0.62F, 0.93F, 1.0F, 0.30F * fade);

            // Ground shockwave ring pulsing outward
            float shockRad = baseRadius + impactAge * 0.32F;
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.12F, 0.0F);
            drawRing(vc, poseStack.last().pose(), shockRad, 0.35F, 48, 1.0F, 0.94F, 0.62F, 0.75F * fade);
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    private static void drawRing(VertexConsumer vc, Matrix4f mat, float radius, float thickness, int segments,
                                 float r, float g, float b, float a) {
        float inner = Math.max(0.01F, radius - thickness * 0.5F);
        float outer = radius + thickness * 0.5F;
        for (int i = 0; i < segments; i++) {
            float a0 = (float) (i * Math.PI * 2.0D / segments);
            float a1 = (float) ((i + 1) * Math.PI * 2.0D / segments);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            vc.vertex(mat, c0 * inner, 0.0F, s0 * inner).color(r, g, b, a).endVertex();
            vc.vertex(mat, c0 * outer, 0.0F, s0 * outer).color(r, g, b, a).endVertex();
            vc.vertex(mat, c1 * outer, 0.0F, s1 * outer).color(r, g, b, a).endVertex();
            vc.vertex(mat, c1 * inner, 0.0F, s1 * inner).color(r, g, b, a).endVertex();

            // Double-sided so visible from above and below
            vc.vertex(mat, c1 * inner, 0.0F, s1 * inner).color(r, g, b, a).endVertex();
            vc.vertex(mat, c1 * outer, 0.0F, s1 * outer).color(r, g, b, a).endVertex();
            vc.vertex(mat, c0 * outer, 0.0F, s0 * outer).color(r, g, b, a).endVertex();
            vc.vertex(mat, c0 * inner, 0.0F, s0 * inner).color(r, g, b, a).endVertex();
        }
    }

    private static void drawPolygonStar(VertexConsumer vc, Matrix4f mat, float radius, int points, float thickness,
                                        float r, float g, float b, float a) {
        int step = Math.max(2, points / 2 - 1);
        for (int i = 0; i < points; i++) {
            float a0 = (float) (i * Math.PI * 2.0D / points);
            float a1 = (float) (((i + step) % points) * Math.PI * 2.0D / points);
            float x0 = Mth.cos(a0) * radius;
            float z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius;
            float z1 = Mth.sin(a1) * radius;

            float dx = x1 - x0;
            float dz = z1 - z0;
            float len = Mth.sqrt(dx * dx + dz * dz);
            if (len < 0.001F) continue;
            float nx = (-dz / len) * thickness * 0.5F;
            float nz = (dx / len) * thickness * 0.5F;

            vc.vertex(mat, x0 - nx, 0.01F, z0 - nz).color(r, g, b, a).endVertex();
            vc.vertex(mat, x0 + nx, 0.01F, z0 + nz).color(r, g, b, a).endVertex();
            vc.vertex(mat, x1 + nx, 0.01F, z1 + nz).color(r, g, b, a).endVertex();
            vc.vertex(mat, x1 - nx, 0.01F, z1 - nz).color(r, g, b, a).endVertex();

            vc.vertex(mat, x1 - nx, 0.01F, z1 - nz).color(r, g, b, a).endVertex();
            vc.vertex(mat, x1 + nx, 0.01F, z1 + nz).color(r, g, b, a).endVertex();
            vc.vertex(mat, x0 + nx, 0.01F, z0 + nz).color(r, g, b, a).endVertex();
            vc.vertex(mat, x0 - nx, 0.01F, z0 - nz).color(r, g, b, a).endVertex();
        }
    }

    private static void drawCylinderWall(VertexConsumer vc, Matrix4f mat, float radius, float yMin, float yMax, int segments,
                                         float r, float g, float b, float a) {
        for (int i = 0; i < segments; i++) {
            float a0 = (float) (i * Math.PI * 2.0D / segments);
            float a1 = (float) ((i + 1) * Math.PI * 2.0D / segments);
            float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;

            vc.vertex(mat, x0, yMin, z0).color(r, g, b, a).endVertex();
            vc.vertex(mat, x1, yMin, z1).color(r, g, b, a).endVertex();
            vc.vertex(mat, x1, yMax, z1).color(r, g, b, a * 0.7F).endVertex();
            vc.vertex(mat, x0, yMax, z0).color(r, g, b, a * 0.7F).endVertex();

            vc.vertex(mat, x0, yMax, z0).color(r, g, b, a * 0.7F).endVertex();
            vc.vertex(mat, x1, yMax, z1).color(r, g, b, a * 0.7F).endVertex();
            vc.vertex(mat, x1, yMin, z1).color(r, g, b, a).endVertex();
            vc.vertex(mat, x0, yMin, z0).color(r, g, b, a).endVertex();
        }
    }

    private static void drawVerticalBeam(VertexConsumer vc, Matrix4f mat, float x, float z, float yMin, float yMax, float halfW,
                                         float r, float g, float b, float a) {
        vc.vertex(mat, x - halfW, yMin, z).color(r, g, b, a).endVertex();
        vc.vertex(mat, x + halfW, yMin, z).color(r, g, b, a).endVertex();
        vc.vertex(mat, x + halfW, yMax, z).color(r, g, b, a).endVertex();
        vc.vertex(mat, x - halfW, yMax, z).color(r, g, b, a).endVertex();

        vc.vertex(mat, x, yMin, z - halfW).color(r, g, b, a).endVertex();
        vc.vertex(mat, x, yMin, z + halfW).color(r, g, b, a).endVertex();
        vc.vertex(mat, x, yMax, z + halfW).color(r, g, b, a).endVertex();
        vc.vertex(mat, x, yMax, z - halfW).color(r, g, b, a).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(DisintegrationCircleEntity entity) {
        return WHITE_TEX;
    }
}
