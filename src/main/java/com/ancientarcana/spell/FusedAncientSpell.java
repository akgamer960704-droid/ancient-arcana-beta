package com.ancientarcana.spell;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.forgemaster.DelayedCastScheduler;
import com.ancientarcana.registry.ModSchools;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ICastData;
import io.redspace.ironsspellbooks.api.spells.SchoolType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Dynamic Level 1 Ancient School spell created by fusing 2 max-level Legendary spells in Ancient Forgemaster.
 * - Additive mana cost, additive cooldown, additive cast time.
 * - Balanced dual-cast orchestration for Instant, Long, and Continuous combinations.
 * - Diagonal split icon in the Spell Wheel via IFusedSpellInfo; no voice chant.
 */
public class FusedAncientSpell extends AbstractSpell implements IAncientSpell, IFusedSpellInfo {
    private static final ResourceLocation FALLBACK_SKETCH = AncientArcana.id("textures/gui/grimoire/ancient_forgemaster_sketch.png");

    private final ResourceLocation fusedId;
    private final AbstractSpell firstSpell;
    private final AbstractSpell secondSpell;
    private final int firstMaxLevel;
    private final int secondMaxLevel;
    private final CastType combinedCastType;
    private final DefaultConfig config;
    private String customName;

    public static class FusedCastData implements ICastData {
        public boolean firedOneShot = false;
        public int channelTicks = 0;
        public MagicData firstSubData;
        public MagicData secondSubData;

        @Override
        public void reset() {
            this.firedOneShot = false;
            this.channelTicks = 0;
            this.firstSubData = null;
            this.secondSubData = null;
        }
    }

    public FusedAncientSpell(ResourceLocation fusedId, AbstractSpell firstSpell, AbstractSpell secondSpell, @Nullable String customName) {
        this.fusedId = fusedId;
        this.firstSpell = firstSpell;
        this.secondSpell = secondSpell;
        this.firstMaxLevel = Math.max(1, firstSpell.getMaxLevel());
        this.secondMaxLevel = Math.max(1, secondSpell.getMaxLevel());
        this.customName = (customName != null && !customName.isBlank()) ? customName.trim() : null;
        this.combinedCastType = resolveCombinedCastType(firstSpell.getCastType(), secondSpell.getCastType());

        this.baseManaCost = firstSpell.getManaCost(firstMaxLevel) + secondSpell.getManaCost(secondMaxLevel);
        this.manaCostPerLevel = 0;
        this.baseSpellPower = 100;
        this.spellPowerPerLevel = 0;
        this.castTime = resolveCombinedCastTime();

        double combinedCooldownSec = (firstSpell.getSpellCooldown() + secondSpell.getSpellCooldown()) / 20.0D;
        this.config = new DefaultConfig()
                .setMinRarity(SpellRarity.LEGENDARY)
                .setSchoolResource(ModSchools.ANCIENT_RESOURCE)
                .setMaxLevel(1)
                .setCooldownSeconds(Math.max(1.0D, combinedCooldownSec))
                .setAllowCrafting(false)
                .build();
    }

    private static CastType resolveCombinedCastType(CastType a, CastType b) {
        if (a == CastType.CONTINUOUS || b == CastType.CONTINUOUS) {
            return CastType.CONTINUOUS;
        }
        if (a == CastType.LONG || b == CastType.LONG) {
            return CastType.LONG;
        }
        return CastType.INSTANT;
    }

    private int resolveCombinedCastTime() {
        CastType a = firstSpell.getCastType();
        CastType b = secondSpell.getCastType();
        if (a == CastType.CONTINUOUS && b == CastType.CONTINUOUS) {
            return Math.max(firstSpell.getCastTime(firstMaxLevel), secondSpell.getCastTime(secondMaxLevel));
        }
        return firstSpell.getCastTime(firstMaxLevel) + secondSpell.getCastTime(secondMaxLevel);
    }

    public AbstractSpell getFirstSpell() {
        return this.firstSpell;
    }

    public AbstractSpell getSecondSpell() {
        return this.secondSpell;
    }

    public void setCustomName(@Nullable String name) {
        this.customName = (name != null && !name.isBlank()) ? name.trim() : null;
    }

    @Override
    public ResourceLocation getSpellResource() {
        return this.fusedId;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return this.config;
    }

    @Override
    public SchoolType getSchoolType() {
        return ModSchools.ANCIENT.get();
    }

    @Override
    public CastType getCastType() {
        return this.combinedCastType;
    }

    @Override
    public int getMaxLevel() {
        return 1;
    }

    @Override
    public int getMinRarity() {
        return SpellRarity.LEGENDARY.getValue();
    }

    @Override
    public SpellRarity getRarity(int level) {
        return SpellRarity.LEGENDARY;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public boolean allowLooting() {
        return false;
    }

    @Override
    public boolean allowCrafting() {
        return false;
    }

    @Override
    public boolean requiresLearning() {
        return false;
    }

    @Override
    public boolean isFusedSpell() {
        return true;
    }

    @Override
    public boolean usesVoiceChant() {
        return false;
    }

    @Override
    public ResourceLocation getGrimoireSketchIcon() {
        return FALLBACK_SKETCH;
    }

    @Override
    @Nullable
    public ResourceLocation getFirstSpellIcon() {
        return this.firstSpell.getSpellIconResource();
    }

    @Override
    @Nullable
    public ResourceLocation getSecondSpellIcon() {
        return this.secondSpell.getSpellIconResource();
    }

    @Override
    public ResourceLocation getSpellIconResource() {
        return this.firstSpell.getSpellIconResource();
    }

    @Override
    public int getManaCost(int level) {
        return this.firstSpell.getManaCost(this.firstMaxLevel) + this.secondSpell.getManaCost(this.secondMaxLevel);
    }

    @Override
    public int getSpellCooldown() {
        return this.firstSpell.getSpellCooldown() + this.secondSpell.getSpellCooldown();
    }

    @Override
    public int getCastTime(int spellLevel) {
        return resolveCombinedCastTime();
    }

    @Override
    public MutableComponent getDisplayName(Player player) {
        if (this.customName != null && !this.customName.isEmpty()) {
            return Component.literal(this.customName);
        }
        return this.firstSpell.getDisplayName(player)
                .copy()
                .append(Component.literal(" + "))
                .append(this.secondSpell.getDisplayName(player));
    }

    @Override
    public Optional<SoundEvent> getCastStartSound() {
        return this.firstSpell.getCastStartSound().isPresent()
                ? this.firstSpell.getCastStartSound()
                : this.secondSpell.getCastStartSound();
    }

    @Override
    public Optional<SoundEvent> getCastFinishSound() {
        return this.firstSpell.getCastFinishSound().isPresent()
                ? this.firstSpell.getCastFinishSound()
                : this.secondSpell.getCastFinishSound();
    }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        List<MutableComponent> info = new ArrayList<>();
        info.add(Component.translatable("ui.ancient_arcana.fused_components",
                firstSpell.getDisplayName(caster instanceof Player p ? p : null),
                secondSpell.getDisplayName(caster instanceof Player p ? p : null)));
        return info;
    }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData) {
        FusedCastData data = new FusedCastData();
        data.firstSubData = (entity instanceof ServerPlayer sp) ? new MagicData(sp) : new MagicData();
        data.secondSubData = (entity instanceof ServerPlayer sp) ? new MagicData(sp) : new MagicData();

        boolean firstOk = this.firstSpell.checkPreCastConditions(level, this.firstMaxLevel, entity, data.firstSubData);
        boolean secondOk = this.secondSpell.checkPreCastConditions(level, this.secondMaxLevel, entity, data.secondSubData);
        if (!firstOk && !secondOk) {
            return false;
        }
        playerMagicData.setAdditionalCastData(data);
        return true;
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        FusedCastData data = (playerMagicData.getAdditionalCastData() instanceof FusedCastData fcd) ? fcd : new FusedCastData();
        if (data.firstSubData == null) {
            data.firstSubData = (entity instanceof ServerPlayer sp) ? new MagicData(sp) : new MagicData();
        }
        if (data.secondSubData == null) {
            data.secondSubData = (entity instanceof ServerPlayer sp) ? new MagicData(sp) : new MagicData();
        }

        CastType typeA = this.firstSpell.getCastType();
        CastType typeB = this.secondSpell.getCastType();

        if (this.combinedCastType == CastType.CONTINUOUS) {
            // Continuous + Continuous: channel both cleanly up to each spell's own max duration
            if (typeA == CastType.CONTINUOUS && typeB == CastType.CONTINUOUS) {
                int maxA = Math.max(10, this.firstSpell.getCastTime(this.firstMaxLevel));
                int maxB = Math.max(10, this.secondSpell.getCastTime(this.secondMaxLevel));
                if (data.channelTicks <= maxA) {
                    this.firstSpell.onCast(level, this.firstMaxLevel, entity, castSource, data.firstSubData);
                }
                if (data.channelTicks <= maxB) {
                    this.secondSpell.onCast(level, this.secondMaxLevel, entity, castSource, data.secondSubData);
                }
            } else {
                // Continuous + Instant/Long: fire the Instant/Long spell ONCE on start, then channel the Continuous spell
                if (!data.firedOneShot) {
                    data.firedOneShot = true;
                    if (typeA != CastType.CONTINUOUS) {
                        this.firstSpell.onCast(level, this.firstMaxLevel, entity, castSource, data.firstSubData);
                    } else {
                        this.secondSpell.onCast(level, this.secondMaxLevel, entity, castSource, data.secondSubData);
                    }
                }
                if (typeA == CastType.CONTINUOUS) {
                    this.firstSpell.onCast(level, this.firstMaxLevel, entity, castSource, data.firstSubData);
                } else if (typeB == CastType.CONTINUOUS) {
                    this.secondSpell.onCast(level, this.secondMaxLevel, entity, castSource, data.secondSubData);
                }
            }
            data.channelTicks += 10;
        } else {
            // Instant+Instant or Long+Long / Long+Instant: fire Spell A now, Spell B 2 ticks later so projectiles never self-collide
            this.firstSpell.onCast(level, this.firstMaxLevel, entity, castSource, data.firstSubData);
            if (entity instanceof ServerPlayer serverPlayer && !level.isClientSide) {
                DelayedCastScheduler.schedule(serverPlayer, this.secondSpell, this.secondMaxLevel, castSource, 2);
            } else {
                this.secondSpell.onCast(level, this.secondMaxLevel, entity, castSource, data.secondSubData);
            }
        }

        super.onCast(level, spellLevel, entity, castSource, playerMagicData);
    }
}
