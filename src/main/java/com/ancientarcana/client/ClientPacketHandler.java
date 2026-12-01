package com.ancientarcana.client;

import com.ancientarcana.client.audio.AncientChantAudioManager;
import com.ancientarcana.client.gui.AncientGrimoireScreen;
import com.ancientarcana.client.gui.VoiceSelectScreen;
import com.ancientarcana.data.VoiceProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;

public class ClientPacketHandler {

    public static void openGrimoire(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        ClientAncientState.lockGrimoireFirstPerson();
        mc.setScreen(new AncientGrimoireScreen(hand));
    }

    public static void openVoiceSelect() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            mc.setScreen(new VoiceSelectScreen());
        }
    }

    public static void handleSyncVoice(VoiceProfile profile) {
        ClientAncientState.setVoiceProfile(profile);
    }

    public static void handleRitualLock(boolean locked, double x, double y, double z) {
        ClientAncientState.setRitualLocked(locked, x, y, z);
        if (locked) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null) {
                mc.setScreen(null);
            }
        }
    }

    public static void handleChantAudio(int entityId, ResourceLocation soundId, float volume, boolean stopOnly) {
        if (stopOnly) {
            AncientChantAudioManager.stopForEntity(entityId);
        } else {
            AncientChantAudioManager.playForEntity(entityId, soundId, volume);
        }
    }

    public static void handleSyncForgeState(boolean active, int ticksRemaining, int totalTicks, String label) {
        ClientAncientState.updateForgeState(active, ticksRemaining, totalTicks, label);
        AncientChantAudioManager.syncForgemasterMusic(active && ticksRemaining > 0);
    }
}
