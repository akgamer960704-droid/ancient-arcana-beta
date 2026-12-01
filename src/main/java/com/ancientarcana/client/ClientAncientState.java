package com.ancientarcana.client;

import com.ancientarcana.data.VoiceProfile;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

public class ClientAncientState {
    private static boolean ritualLocked = false;
    private static double lockX, lockY, lockZ;
    private static VoiceProfile voiceProfile = VoiceProfile.MALE;

    private static boolean grimoireCameraLocked = false;
    private static CameraType savedCameraType = CameraType.FIRST_PERSON;

    private static boolean forgeActive = false;
    private static int forgeTicksRemaining = 0;
    private static int forgeTotalTicks = 1200;
    private static String forgeLabel = "";

    public static void setRitualLocked(boolean locked, double x, double y, double z) {
        ritualLocked = locked;
        lockX = x;
        lockY = y;
        lockZ = z;
    }

    public static boolean isRitualLocked() {
        return ritualLocked;
    }

    public static double getLockX() {
        return lockX;
    }

    public static double getLockY() {
        return lockY;
    }

    public static double getLockZ() {
        return lockZ;
    }

    public static VoiceProfile getVoiceProfile() {
        return voiceProfile;
    }

    public static void setVoiceProfile(VoiceProfile profile) {
        voiceProfile = profile == null ? VoiceProfile.MALE : profile;
    }

    public static void lockGrimoireFirstPerson() {
        Minecraft mc = Minecraft.getInstance();
        if (!grimoireCameraLocked) {
            savedCameraType = mc.options.getCameraType();
            grimoireCameraLocked = true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    public static void unlockGrimoireCamera() {
        if (grimoireCameraLocked) {
            Minecraft mc = Minecraft.getInstance();
            mc.options.setCameraType(savedCameraType);
            grimoireCameraLocked = false;
        }
    }

    public static boolean isGrimoireCameraLocked() {
        return grimoireCameraLocked;
    }

    public static void updateForgeState(boolean active, int remaining, int total, String label) {
        forgeActive = active;
        forgeTicksRemaining = Math.max(0, remaining);
        forgeTotalTicks = Math.max(1, total);
        forgeLabel = label == null ? "" : label;
    }

    public static boolean isForgeActive() {
        return forgeActive && forgeTicksRemaining > 0;
    }

    public static int getForgeTicksRemaining() {
        return forgeTicksRemaining;
    }

    public static int getForgeTotalTicks() {
        return forgeTotalTicks;
    }

    public static String getForgeLabel() {
        return forgeLabel;
    }

    public static void tickForgeCountdownClient() {
        if (forgeActive && forgeTicksRemaining > 0) {
            forgeTicksRemaining--;
            if (forgeTicksRemaining <= 0) {
                forgeActive = false;
            }
        }
    }

    public static void resetAll() {
        ritualLocked = false;
        unlockGrimoireCamera();
        forgeActive = false;
        forgeTicksRemaining = 0;
        forgeLabel = "";
    }
}
