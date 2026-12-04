package com.ancientarcana.client.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Native opt-in cinematic camera controller (automatic F1 HUD hide + clean restore).
 * Supports both Disintegration (1.0x scale, 3.2s impact) and Divine Judgement (chunk+ scale, 5.6s 3-phase impact).
 */
public class AncientCinematicCamera {
    private static boolean active = false;
    private static int targetEntityId = -1;
    private static int totalTicks = 640;
    private static int elapsedTicks = 0;
    private static boolean impactPhase = false;
    private static int impactTicks = 0;
    private static int maxImpactTicks = 64;
    private static float sceneScale = 1.0F;
    private static boolean savedHideGui = false;
    private static boolean savedHudStateValid = false;

    private static Vec3 cachedTargetBase = null;
    private static Vec3 smoothedCamPos = null;
    private static Vec3 smoothedLookAt = null;
    private static long lastFrameNanos = 0L;

    public static void start(int targetId, int durationTicks) {
        start(targetId, durationTicks, 1.0F, 64);
    }

    public static void start(int targetId, int durationTicks, float scale, int impactDurationTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (!savedHudStateValid) {
            savedHideGui = mc.options.hideGui;
            savedHudStateValid = true;
        }
        mc.options.hideGui = true;
        active = true;
        targetEntityId = targetId;
        totalTicks = Math.max(20, durationTicks);
        elapsedTicks = 0;
        impactPhase = false;
        impactTicks = 0;
        sceneScale = Math.max(1.0F, scale);
        maxImpactTicks = Math.max(40, impactDurationTicks);
        cachedTargetBase = null;
        smoothedCamPos = null;
        smoothedLookAt = null;
        lastFrameNanos = System.nanoTime();
    }

    public static void triggerImpact() {
        if (!active) {
            return;
        }
        impactPhase = true;
        impactTicks = 0;
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (savedHudStateValid) {
            mc.options.hideGui = savedHideGui;
            savedHudStateValid = false;
        }
        active = false;
        targetEntityId = -1;
        elapsedTicks = 0;
        impactPhase = false;
        impactTicks = 0;
        sceneScale = 1.0F;
        maxImpactTicks = 64;
        cachedTargetBase = null;
        smoothedCamPos = null;
        smoothedLookAt = null;
    }

    public static boolean isActive() {
        return active;
    }

    public static void tick() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive()) {
            stop();
            return;
        }
        if (impactPhase) {
            impactTicks++;
            if (impactTicks >= maxImpactTicks) {
                stop();
            }
        } else {
            elapsedTicks++;
            if (elapsedTicks > totalTicks + 80) {
                stop();
            }
        }
    }

    private static double smootherstep(double edge0, double edge1, double x) {
        double t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0D, 1.0D);
        return t * t * t * (t * (t * 6.0D - 15.0D) + 10.0D);
    }

    public record CameraTransform(Vec3 position, float yRot, float xRot) {}

    public static CameraTransform computeTransform(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Entity player = mc.player;
        if (player == null || mc.level == null) {
            return null;
        }

        Vec3 casterFeet = player.getPosition(partialTick);
        Entity target = targetEntityId >= 0 ? mc.level.getEntity(targetEntityId) : null;
        if (target != null && !target.isRemoved()) {
            cachedTargetBase = target.getPosition(partialTick);
        }
        Vec3 targetBase = cachedTargetBase != null
                ? cachedTargetBase
                : casterFeet.add(player.getViewVector(partialTick).multiply(1.0D, 0.0D, 1.0D).normalize().scale(8.0D * sceneScale));

        double dx = targetBase.x - casterFeet.x;
        double dz = targetBase.z - casterFeet.z;
        double horizDist = Math.hypot(dx, dz);
        Vec3 fwd;
        if (horizDist > 0.05D) {
            fwd = new Vec3(dx / horizDist, 0.0D, dz / horizDist);
        } else {
            Vec3 lookFlat = player.getViewVector(partialTick).multiply(1.0D, 0.0D, 1.0D);
            fwd = lookFlat.lengthSqr() > 1.0E-4D ? lookFlat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            horizDist = 8.0D * sceneScale;
        }
        Vec3 behind = fwd.scale(-1.0D);
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        double baseAngle = Math.atan2(behind.z, behind.x);

        double s = sceneScale;
        double backDist = Mth.clamp(18.0D * s - horizDist, 7.0D * Math.min(1.8D, s), 14.0D * s);
        Vec3 heroPos = casterFeet
                .add(behind.scale(backDist))
                .add(right.scale(1.45D * Math.min(1.6D, s)))
                .add(0.0D, 2.45D + (s - 1.0D) * 2.2D, 0.0D);
        Vec3 heroLook = targetBase.add(0.0D, 5.4D * Math.min(1.75D, s), 0.0D);

        Vec3 desiredPos;
        Vec3 desiredLook;
        Vec3 shakeOffset = Vec3.ZERO;

        if (impactPhase) {
            double it = Mth.clamp((impactTicks + partialTick) / (double) Math.max(1, maxImpactTicks - 2), 0.0D, 1.0D);
            double pull = (0.6D + smootherstep(0.0D, 1.0D, it) * 2.4D) * Math.min(2.0D, s);
            desiredPos = heroPos
                    .add(behind.scale(pull))
                    .add(0.0D, smootherstep(0.0D, 1.0D, it) * (0.65D * Math.min(1.8D, s)), 0.0D);
            desiredLook = heroLook.add(0.0D, -smootherstep(0.0D, 1.0D, it) * 0.9D, 0.0D);

            double shakeFade = Math.max(0.0D, 1.0D - ((impactTicks + partialTick) / 14.0D));
            if (shakeFade > 0.0D) {
                double phase = (impactTicks + partialTick) * 3.6D;
                double amp = 0.24D * Math.min(1.5D, s) * shakeFade * shakeFade;
                shakeOffset = right.scale(Math.sin(phase) * amp)
                        .add(0.0D, Math.cos(phase * 1.35D) * amp * 0.75D, 0.0D);
            }
        } else {
            double p = Mth.clamp((elapsedTicks + partialTick) / (double) totalTicks, 0.0D, 1.0D);
            double orbitT = smootherstep(0.0D, 0.86D, p);
            double ang = baseAngle - 0.35D + orbitT * (Math.PI * 2.0D + 0.35D);
            double orbitRadius = (6.8D + 2.4D * Math.sin(orbitT * Math.PI)) * s;
            double orbitHeight = (2.4D + 5.6D * Math.sin(orbitT * Math.PI)) * Math.min(1.8D, s);

            Vec3 orbitPos = targetBase.add(Math.cos(ang) * orbitRadius, orbitHeight, Math.sin(ang) * orbitRadius);
            Vec3 orbitLook = targetBase.add(0.0D, (2.2D + 3.4D * Math.sin(orbitT * Math.PI)) * Math.min(1.75D, s), 0.0D);

            Vec3 startPos = casterFeet.add(behind.scale(3.6D * Math.min(1.6D, s))).add(right.scale(1.4D)).add(0.0D, 2.0D, 0.0D);
            Vec3 startLook = casterFeet.add(0.0D, 1.5D, 0.0D).lerp(targetBase.add(0.0D, 1.4D * Math.min(1.6D, s), 0.0D), 0.65D);

            double endDrift = smootherstep(0.84D, 1.0D, p) * 0.6D * Math.min(1.8D, s);
            Vec3 endPos = heroPos.add(behind.scale(endDrift));
            Vec3 endLook = heroLook;

            double wStart = 1.0D - smootherstep(0.0D, 0.24D, p);
            double wEnd = smootherstep(0.66D, 0.88D, p);
            double wOrbit = Math.max(0.0D, 1.0D - wStart - wEnd);
            double wSum = Math.max(1.0E-5D, wStart + wOrbit + wEnd);

            desiredPos = startPos.scale(wStart / wSum)
                    .add(orbitPos.scale(wOrbit / wSum))
                    .add(endPos.scale(wEnd / wSum));
            desiredLook = startLook.scale(wStart / wSum)
                    .add(orbitLook.scale(wOrbit / wSum))
                    .add(endLook.scale(wEnd / wSum));
        }

        long now = System.nanoTime();
        double dt = lastFrameNanos > 0L ? Mth.clamp((now - lastFrameNanos) / 1.0E9D, 0.001D, 0.1D) : 0.016D;
        lastFrameNanos = now;
        double blend = 1.0D - Math.exp(-7.5D * dt);

        if (smoothedCamPos == null || smoothedLookAt == null) {
            smoothedCamPos = desiredPos;
            smoothedLookAt = desiredLook;
        } else {
            smoothedCamPos = smoothedCamPos.lerp(desiredPos, blend);
            smoothedLookAt = smoothedLookAt.lerp(desiredLook, blend);
        }

        Vec3 finalCamPos = smoothedCamPos.add(shakeOffset);
        Vec3 dir = smoothedLookAt.subtract(finalCamPos).normalize();
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * (180.0D / Math.PI)) - 90.0F;
        float pitch = (float) (-(Mth.atan2(dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180.0D / Math.PI)));
        return new CameraTransform(finalCamPos, yaw, pitch);
    }
}
