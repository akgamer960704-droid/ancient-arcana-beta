package com.ancientarcana.client.audio;

import com.ancientarcana.client.ClientAncientState;
import com.ancientarcana.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

public class ForgemasterAmbientSoundInstance extends AbstractTickableSoundInstance {
    private static final float TARGET_VOLUME = 0.72F;
    private static final float FADE_STEP = 0.025F;
    private boolean fadingOut = false;

    public ForgemasterAmbientSoundInstance() {
        super(ModSounds.FORGEMASTER_AMBIENT.get(), SoundSource.MUSIC, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01F;
        this.pitch = 1.0F;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
    }

    @Override
    public void tick() {
        if (!ClientAncientState.isForgeActive()) {
            this.fadingOut = true;
        }
        if (this.fadingOut) {
            this.volume = Math.max(0.0F, this.volume - FADE_STEP);
            if (this.volume <= 0.005F) {
                this.stop();
            }
        } else {
            if (this.volume < TARGET_VOLUME) {
                this.volume = Math.min(TARGET_VOLUME, this.volume + FADE_STEP);
            }
        }
    }

    public void beginFadeOut() {
        this.fadingOut = true;
    }
}
