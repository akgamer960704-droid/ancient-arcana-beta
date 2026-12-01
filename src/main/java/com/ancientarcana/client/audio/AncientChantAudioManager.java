package com.ancientarcana.client.audio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AncientChantAudioManager {
    private static final Map<Integer, EntityChantSoundInstance> ACTIVE_CHANTS = new ConcurrentHashMap<>();
    private static ForgemasterAmbientSoundInstance activeForgeMusic = null;

    public static void playForEntity(int entityId, ResourceLocation soundId, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = mc.level.getEntity(entityId);
        if (entity == null) {
            return;
        }
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(soundId);
        if (sound == null) {
            return;
        }
        stopForEntity(entityId);
        EntityChantSoundInstance instance = new EntityChantSoundInstance(sound, entity, volume);
        ACTIVE_CHANTS.put(entityId, instance);
        mc.getSoundManager().play(instance);
    }

    public static void stopForEntity(int entityId) {
        EntityChantSoundInstance previous = ACTIVE_CHANTS.remove(entityId);
        if (previous != null) {
            previous.forceStop();
            Minecraft.getInstance().getSoundManager().stop(previous);
        }
    }

    public static void syncForgemasterMusic(boolean active) {
        Minecraft mc = Minecraft.getInstance();
        SoundManager soundManager = mc.getSoundManager();
        if (active) {
            if (activeForgeMusic == null || !soundManager.isActive(activeForgeMusic)) {
                mc.getMusicManager().stopPlaying();
                activeForgeMusic = new ForgemasterAmbientSoundInstance();
                soundManager.play(activeForgeMusic);
            }
        } else if (activeForgeMusic != null) {
            activeForgeMusic.beginFadeOut();
            activeForgeMusic = null;
        }
    }

    public static void stopAll() {
        SoundManager soundManager = Minecraft.getInstance().getSoundManager();
        for (EntityChantSoundInstance inst : ACTIVE_CHANTS.values()) {
            inst.forceStop();
            soundManager.stop(inst);
        }
        ACTIVE_CHANTS.clear();
        if (activeForgeMusic != null) {
            soundManager.stop(activeForgeMusic);
            activeForgeMusic = null;
        }
    }
}
