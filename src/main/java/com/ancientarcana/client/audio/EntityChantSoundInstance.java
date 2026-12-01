package com.ancientarcana.client.audio;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

public class EntityChantSoundInstance extends AbstractTickableSoundInstance {
    private final Entity caster;

    public EntityChantSoundInstance(SoundEvent soundEvent, Entity caster, float volume) {
        super(soundEvent, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.caster = caster;
        this.looping = false;
        this.delay = 0;
        this.volume = volume;
        this.pitch = 1.0F;
        this.x = caster.getX();
        this.y = caster.getY() + 1.4D;
        this.z = caster.getZ();
        this.attenuation = Attenuation.LINEAR;
    }

    @Override
    public void tick() {
        if (this.caster == null || this.caster.isRemoved() || !this.caster.isAlive()) {
            this.stop();
            return;
        }
        this.x = this.caster.getX();
        this.y = this.caster.getY() + 1.4D;
        this.z = this.caster.getZ();
    }

    public void forceStop() {
        this.stop();
    }
}
