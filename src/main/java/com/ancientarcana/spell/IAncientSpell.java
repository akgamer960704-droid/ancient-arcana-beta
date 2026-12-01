package com.ancientarcana.spell;

import net.minecraft.resources.ResourceLocation;

public interface IAncientSpell {
    /** True if this spell is an unstoppable long-chant Mythic ritual (locks caster in place, cannot be cancelled). */
    default boolean isUnstoppableMythic() {
        return false;
    }

    /** True if this spell is the final-page ultimate unlocked only after learning all other Ancient spells. */
    default boolean isForgemasterUltimate() {
        return false;
    }

    /** True if this spell was forged via Ancient Forgemaster (uses dynamic split icon, no voice chant). */
    default boolean isFusedSpell() {
        return false;
    }

    /** True if this spell uses separate Male/Female chant + spell-name voice clips. */
    default boolean usesVoiceChant() {
        return false;
    }

    /** Returns the pencil-sketch icon texture shown exclusively inside the Ancient Grimoire. */
    ResourceLocation getGrimoireSketchIcon();

    /** Short category label for Grimoire chapter tabs. */
    default String getGrimoireCategory() {
        return "annihilation";
    }
}
