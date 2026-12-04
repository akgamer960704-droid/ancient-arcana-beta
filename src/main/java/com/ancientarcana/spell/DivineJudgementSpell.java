package com.ancientarcana.spell;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.data.PlayerAncientData;
import com.ancientarcana.data.VoiceProfile;
import com.ancientarcana.entity.DivineJudgementCircleEntity;
import com.ancientarcana.event.OverdrawEvents;
import com.ancientarcana.network.ModNetwork;
import com.ancientarcana.network.packet.PlayChantAudioPacket;
import com.ancientarcana.network.packet.SyncCinematicCameraPacket;
import com.ancientarcana.registry.ModSchools;
import com.ancientarcana.registry.ModSounds;
import com.ancientarcana.util.RealClockCooldownManager;
import com.ancientarcana.util.RitualLockManager;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.AutoSpellConfig;
import io.redspace.ironsspellbooks.api.spells.CastResult;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellAnimations;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.util.AnimationHolder;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Divine Judgement — Advanced Ancient School Mythic Ritual (Pages 3–4 of Ancient Grimoire).
 * - Cost: 100K Mana (triggers 8m Overdraw in Survival; free in Creative).
 * - Cooldown: 5 real-life hours persisted via RealClockCooldownManager (bypassed in Creative).
 * - Footprint: Minimum 1 chunk (16x16), automatically expands to fit giant bosses inside.
 * - Cast Flow:
 *     1. Expand & Fit (3.0s / 60 ticks) -> circle expands to chunk/boss scale.
 *     2. Safe Push -> if caster is inside the circle, safely teleports them 10 blocks OUTSIDE the circle
 *        onto open non-solid ground BEFORE the chant & cinematic camera begin.
 *     3. 1-Minute Chant (60s / 1200 ticks) + shared chant BG music + scaled Cinematic Camera.
 *     4. Impact (5.4s 3-phase: gold beam -> chains break & fall -> top circles fall) -> kills all foes
 *        inside with full loot drops and 0 XP.
 */
@AutoSpellConfig
public class DivineJudgementSpell extends AbstractSpell implements IAncientSpell {
    private static final ResourceLocation SPELL_ID = AncientArcana.id("divine_judgement");
    private static final ResourceLocation SKETCH_ICON = AncientArcana.id("textures/gui/grimoire/divine_judgement_sketch.png");

    public static final int DIVINE_MANA_COST = 100_000;          // 100K Mana
    public static final int DIVINE_COOLDOWN_SECONDS = 18_000;    // 5 real-life hours
    public static final int EXPAND_TICKS = 60;                   // 3.0s circle expand_lock phase
    public static final int RITUAL_CHANT_TICKS = 1200;           // 60.0s (1 minute) chant phase
    public static final int TOTAL_CAST_TICKS = EXPAND_TICKS + RITUAL_CHANT_TICKS; // 1260 ticks
    private static final int SECOND_CHANT_TICK = EXPAND_TICKS + 600;
    private static final int NAME_SHOUT_TICK = TOTAL_CAST_TICKS - 36;
    private static final float TARGET_RANGE = 48.0F;
    private static final double MIN_RADIUS = 8.0D;               // 16x16 = 1 chunk
    private static final double EXTRA_PUSH_BLOCKS = 10.0D;       // Pushed 10 blocks beyond circle border

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.LEGENDARY)
            .setSchoolResource(ModSchools.ANCIENT_RESOURCE)
            .setMaxLevel(1)
            .setCooldownSeconds(DIVINE_COOLDOWN_SECONDS)
            .setAllowCrafting(true)
            .build();

    public DivineJudgementSpell() {
        this.baseManaCost = DIVINE_MANA_COST;
        this.manaCostPerLevel = 0;
        this.baseSpellPower = 100;
        this.spellPowerPerLevel = 0;
        this.castTime = TOTAL_CAST_TICKS;
    }

    @Override
    public ResourceLocation getSpellResource() {
        return SPELL_ID;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return this.defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.LONG;
    }

    @Override
    public int getEffectiveCastTime(int spellLevel, LivingEntity entity) {
        return TOTAL_CAST_TICKS;
    }

    @Override
    public int getGrimoireDisplayCastTicks(int fallbackTicks) {
        return RITUAL_CHANT_TICKS; // Shows clean "1m Cast" in the Grimoire stats plaque
    }

    @Override
    public boolean isUnstoppableMythic() {
        return true;
    }

    @Override
    public boolean usesVoiceChant() {
        return true;
    }

    @Override
    public boolean usesCinematicCamera() {
        return true;
    }

    @Override
    public ResourceLocation getGrimoireSketchIcon() {
        return SKETCH_ICON;
    }

    @Override
    public String getGrimoireSubtitle() {
        return "ANCIENT SCHOOL  \u2022  MYTHIC HOLY RITUAL";
    }

    @Override
    public String getGrimoireRightHeader() {
        return "DIVINE RETRIBUTION";
    }

    @Override
    public String getGrimoireCategory() {
        return "annihilation";
    }

    @Override
    public boolean allowLooting() {
        return false;
    }

    @Override
    public boolean requiresLearning() {
        return true;
    }

    @Override
    public boolean canBeCraftedBy(Player player) {
        return isLearned(player);
    }

    @Override
    public boolean isLearned(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide) {
            return ClientMagicData.getSyncedSpellData(player).isSpellLearned(this);
        }
        return MagicData.getPlayerMagicData(player).getSyncedData().isSpellLearned(this);
    }

    @Override
    public boolean canBeInterrupted(Player player) {
        return false;
    }

    @Override
    public boolean stopSoundOnCancel() {
        return false;
    }

    @Override
    public Optional<SoundEvent> getCastStartSound() {
        return Optional.empty();
    }

    @Override
    public Optional<SoundEvent> getCastFinishSound() {
        return Optional.empty();
    }

    @Override
    public AnimationHolder getCastStartAnimation() {
        return SpellAnimations.ANIMATION_CONTINUOUS_OVERHEAD;
    }

    @Override
    public AnimationHolder getCastFinishAnimation() {
        return SpellAnimations.ANIMATION_LONG_CAST_FINISH;
    }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(
                Component.translatable("ui.ancient_arcana.sanctuary_size", "16x16"),
                Component.translatable("ui.ancient_arcana.target_area"),
                Component.translatable("ui.ancient_arcana.ritual_duration", "1m")
        );
    }

    @Override
    public CastResult canBeCastedBy(int spellLevel, CastSource castSource, MagicData playerMagicData, Player player) {
        if (player != null && player.getAbilities().instabuild) {
            return new CastResult(CastResult.Type.SUCCESS);
        }
        if (player != null && !player.level().isClientSide && RealClockCooldownManager.isOnCooldown(player, this)) {
            long rem = RealClockCooldownManager.getRemainingMs(player, this);
            if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        Component.translatable("message.ancient_arcana.real_cooldown",
                                getDisplayName(sp),
                                RealClockCooldownManager.formatRemaining(rem)).withStyle(ChatFormatting.RED),
                        true
                );
            }
            return new CastResult(CastResult.Type.FAILURE);
        }
        return super.canBeCastedBy(spellLevel, castSource, playerMagicData, player);
    }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData) {
        Vec3 centerPos;
        double maxEntityWidth = 0.0D;

        HitResult hit = Utils.raycastForEntity(level, entity, TARGET_RANGE, true, 0.5F);
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity target && target.isAlive()) {
            centerPos = target.position();
            maxEntityWidth = Math.max(target.getBbWidth(), target.getBbHeight() * 0.65D);
            if (entity instanceof ServerPlayer sp) {
                Utils.sendTargetedNotification(sp, target, this);
            }
        } else {
            HitResult blockHit = entity.pick(TARGET_RANGE, 1.0F, false);
            if (blockHit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                centerPos = bhr.getLocation();
            } else {
                // Cast centered on caster's position (caster will be safely pushed 10 blocks outside before chant!)
                centerPos = entity.position();
            }
        }

        // Scan the minimum 1-chunk zone for any colossal boss larger than a chunk so the Sanctuary auto-scales to fit!
        AABB scanBox = new AABB(
                centerPos.x - 16.0D, centerPos.y - 8.0D, centerPos.z - 16.0D,
                centerPos.x + 16.0D, centerPos.y + 28.0D, centerPos.z + 16.0D
        );
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, scanBox,
                e -> e != null && e.isAlive() && e != entity);
        for (LivingEntity e : nearby) {
            double dim = Math.max(e.getBbWidth(), e.getBbHeight() * 0.65D);
            if (dim > maxEntityWidth) {
                maxEntityWidth = dim;
            }
        }

        double dynamicRadius = Math.max(MIN_RADIUS, (maxEntityWidth * 0.5D) + 3.0D);
        float circleScale = (float) Math.max(1.0D, dynamicRadius / MIN_RADIUS);

        playerMagicData.setAdditionalCastData(new DivineJudgementCastData(centerPos, circleScale, dynamicRadius));
        return true;
    }

    @Override
    public void onServerPreCast(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData) {
        super.onServerPreCast(level, spellLevel, entity, playerMagicData);
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(playerMagicData.getAdditionalCastData() instanceof DivineJudgementCastData castData)) {
            return;
        }

        // Spawn the Sanctuary in PHASE_EXPAND (3.0s expand_lock) BEFORE chant & camera begin!
        DivineJudgementCircleEntity circle = new DivineJudgementCircleEntity(
                serverLevel,
                entity,
                castData.getCenterPos(),
                castData.getCircleScale(),
                castData.getCircleRadius()
        );
        serverLevel.addFreshEntity(circle);
        castData.setCircleEntityUUID(circle.getUUID());

        serverLevel.playSound(null, circle.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2.0F, 0.82F);

        if (entity instanceof ServerPlayer serverPlayer) {
            RitualLockManager.lockPlayer(serverPlayer);
        }
    }

    @Override
    public void onServerCastTick(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData) {
        super.onServerCastTick(level, spellLevel, entity, playerMagicData);
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel) || !(entity instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (!(playerMagicData.getAdditionalCastData() instanceof DivineJudgementCastData castData)) {
            return;
        }

        int elapsed = playerMagicData.getCastDuration() - playerMagicData.getCastDurationRemaining();

        // Step 1 (Right as expand_lock completes, BEFORE chant & camera):
        // If caster is anywhere inside the circle, safely push/teleport them 10 blocks outside onto open ground!
        if (!castData.isCasterSafelyPositioned() && elapsed >= EXPAND_TICKS - 4) {
            castData.markCasterSafelyPositioned();
            pushCasterSafelyOutsideCircle(serverLevel, serverPlayer, castData.getCenterPos(), castData.getCircleRadius());
        }

        // Step 2 (At tick 60, circle locked & caster safely outside):
        // Start the 1-minute chant, shared chant BG music, and scaled Cinematic Camera!
        if (!castData.isChantStarted() && elapsed >= EXPAND_TICKS) {
            castData.markChantStarted();
            Entity circleObj = castData.getCircleEntityUUID() != null ? serverLevel.getEntity(castData.getCircleEntityUUID()) : null;
            int cameraTargetId = circleObj != null ? circleObj.getId() : serverPlayer.getId();
            if (circleObj instanceof DivineJudgementCircleEntity circle) {
                circle.setPhase(DivineJudgementCircleEntity.PHASE_RITUAL);
            }

            VoiceProfile profile = PlayerAncientData.getVoiceProfile(serverPlayer);
            ResourceLocation chantId = (profile == VoiceProfile.FEMALE)
                    ? ModSounds.DISINTEGRATION_CHANT_FEMALE.getId()
                    : ModSounds.DISINTEGRATION_CHANT_MALE.getId();
            ModNetwork.sendToTrackingAndSelf(
                    serverPlayer,
                    PlayChantAudioPacket.playWithAmbient(serverPlayer.getId(), chantId, 1.0F)
            );

            if (this.usesCinematicCamera()) {
                ModNetwork.sendToPlayer(
                        serverPlayer,
                        SyncCinematicCameraPacket.startScaled(
                                cameraTargetId,
                                RITUAL_CHANT_TICKS,
                                Math.max(1.85F, castData.getCircleScale() * 1.85F),
                                DivineJudgementCircleEntity.POST_IMPACT_TICKS
                        )
                );
            }
        }

        // Continue chant voice smoothly through the second half of the 1-minute ritual (same BG music stays active)
        if (castData.isChantStarted() && !castData.isSecondChantStarted() && elapsed >= SECOND_CHANT_TICK) {
            castData.markSecondChantStarted();
            VoiceProfile profile = PlayerAncientData.getVoiceProfile(serverPlayer);
            ResourceLocation chantId = (profile == VoiceProfile.FEMALE)
                    ? ModSounds.DISINTEGRATION_CHANT_FEMALE.getId()
                    : ModSounds.DISINTEGRATION_CHANT_MALE.getId();
            ModNetwork.sendToTrackingAndSelf(
                    serverPlayer,
                    PlayChantAudioPacket.play(serverPlayer.getId(), chantId, 1.0F)
            );
        }

        // Final commanding invocation right before the beam hits
        if (castData.isChantStarted() && !castData.isNamePlayed() && elapsed >= NAME_SHOUT_TICK) {
            castData.markNamePlayed();
            VoiceProfile profile = PlayerAncientData.getVoiceProfile(serverPlayer);
            ResourceLocation nameId = (profile == VoiceProfile.FEMALE)
                    ? ModSounds.DISINTEGRATION_NAME_FEMALE.getId()
                    : ModSounds.DISINTEGRATION_NAME_MALE.getId();
            ModNetwork.sendToTrackingAndSelf(
                    serverPlayer,
                    PlayChantAudioPacket.playShout(serverPlayer.getId(), nameId, 1.0F)
            );
        }
    }

    /**
     * If the caster is inside (or touching) the Sanctuary circle, finds a guaranteed safe open-air spot
     * strictly 10 blocks beyond the circle's outer edge (never inside a solid block), teleports the caster
     * facing back toward the Sanctuary center, and refreshes the ritual lock anchor.
     */
    private static void pushCasterSafelyOutsideCircle(
            ServerLevel level,
            ServerPlayer player,
            Vec3 center,
            double radius) {
        double dx = player.getX() - center.x;
        double dz = player.getZ() - center.z;
        double horizDist = Math.hypot(dx, dz);
        if (horizDist > radius + 1.0D) {
            return; // Already safely outside the circle
        }

        double dirX;
        double dirZ;
        if (horizDist > 0.1D) {
            dirX = dx / horizDist;
            dirZ = dz / horizDist;
        } else {
            Vec3 lookBack = player.getLookAngle().multiply(-1.0D, 0.0D, -1.0D);
            double len = lookBack.length();
            if (len > 0.01D) {
                dirX = lookBack.x / len;
                dirZ = lookBack.z / len;
            } else {
                dirX = 0.0D;
                dirZ = 1.0D;
            }
        }

        double targetDist = radius + EXTRA_PUSH_BLOCKS;
        double baseAngle = Math.atan2(dirZ, dirX);
        Vec3 safePos = findSafeStandingSpot(level, center, targetDist, baseAngle, player.getY());

        // Turn caster to face the Sanctuary center cleanly
        double toCenterX = center.x - safePos.x;
        double toCenterZ = center.z - safePos.z;
        float faceYaw = (float) (Math.atan2(toCenterZ, toCenterX) * (180.0D / Math.PI)) - 90.0F;

        RitualLockManager.unlockPlayer(player);
        player.teleportTo(level, safePos.x, safePos.y, safePos.z, faceYaw, -12.0F);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        RitualLockManager.lockPlayer(player);

        level.playSound(null, BlockPos.containing(safePos), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.1F, 1.15F);
        level.sendParticles(ParticleTypes.END_ROD, safePos.x, safePos.y + 1.0D, safePos.z, 24, 0.45D, 0.6D, 0.45D, 0.05D);
    }

    private static Vec3 findSafeStandingSpot(ServerLevel level, Vec3 center, double targetDist, double baseAngle, double preferY) {
        int baseY = (int) Math.floor(preferY);
        double[] angleOffsets = {0.0D, 0.35D, -0.35D, 0.70D, -0.70D, 1.15D, -1.15D, Math.PI * 0.5D, -Math.PI * 0.5D, Math.PI};
        double[] distOffsets = {0.0D, 1.5D, 3.0D, 5.0D};

        // Pass 1: Look for solid ground with 2 clear air blocks above
        for (double dOff : distOffsets) {
            double r = targetDist + dOff;
            for (double aOff : angleOffsets) {
                double ang = baseAngle + aOff;
                int bx = (int) Math.floor(center.x + Math.cos(ang) * r);
                int bz = (int) Math.floor(center.z + Math.sin(ang) * r);
                for (int dy = 0; dy <= 14; dy++) {
                    int[] candidates = (dy == 0) ? new int[]{baseY} : new int[]{baseY + dy, baseY - dy};
                    for (int cy : candidates) {
                        if (cy < level.getMinBuildHeight() + 1 || cy > level.getMaxBuildHeight() - 3) {
                            continue;
                        }
                        BlockPos feet = new BlockPos(bx, cy, bz);
                        BlockPos head = feet.above();
                        BlockPos below = feet.below();
                        if (isClearForPlayer(level, feet) && isClearForPlayer(level, head)
                                && !level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                            return new Vec3(bx + 0.5D, cy, bz + 0.5D);
                        }
                    }
                }
            }
        }

        // Pass 2: Fallback to highest open non-solid air column strictly outside the circle
        int fx = (int) Math.floor(center.x + Math.cos(baseAngle) * targetDist);
        int fz = (int) Math.floor(center.z + Math.sin(baseAngle) * targetDist);
        for (int cy = Math.max(level.getMinBuildHeight() + 1, baseY); cy < level.getMaxBuildHeight() - 2; cy++) {
            BlockPos feet = new BlockPos(fx, cy, fz);
            if (isClearForPlayer(level, feet) && isClearForPlayer(level, feet.above())) {
                return new Vec3(fx + 0.5D, cy, fz + 0.5D);
            }
        }
        return new Vec3(fx + 0.5D, Math.min(level.getMaxBuildHeight() - 3, baseY + 6), fz + 0.5D);
    }

    private static boolean isClearForPlayer(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        if (level instanceof ServerLevel serverLevel
                && playerMagicData.getAdditionalCastData() instanceof DivineJudgementCastData castData) {
            Entity circleObj = castData.getCircleEntityUUID() != null ? serverLevel.getEntity(castData.getCircleEntityUUID()) : null;
            if (circleObj instanceof DivineJudgementCircleEntity circle) {
                circle.triggerExecution(serverLevel, entity);
            }
        }
        if (entity instanceof ServerPlayer serverPlayer) {
            ModNetwork.sendToPlayer(serverPlayer, PlayChantAudioPacket.impactBang(serverPlayer.getId()));
            if (this.usesCinematicCamera()) {
                ModNetwork.sendToPlayer(serverPlayer, SyncCinematicCameraPacket.impact());
            }
            if (!serverPlayer.getAbilities().instabuild) {
                RealClockCooldownManager.startCooldown(serverPlayer, this);
                OverdrawEvents.triggerFromManaCost(serverPlayer, this.getManaCost(spellLevel));
            }
        }
        super.onCast(level, spellLevel, entity, castSource, playerMagicData);
    }

    @Override
    public void onServerCastComplete(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData, boolean cancelled) {
        if (entity instanceof ServerPlayer serverPlayer) {
            RitualLockManager.unlockPlayer(serverPlayer);
            if (cancelled) {
                ModNetwork.sendToTrackingAndSelf(serverPlayer, PlayChantAudioPacket.stop(serverPlayer.getId()));
                if (this.usesCinematicCamera()) {
                    ModNetwork.sendToPlayer(serverPlayer, SyncCinematicCameraPacket.stop());
                }
            } else {
                ModNetwork.sendToTrackingAndSelf(serverPlayer, PlayChantAudioPacket.fadeAmbientOnly(serverPlayer.getId()));
            }
        }
        if (cancelled && level instanceof ServerLevel serverLevel
                && playerMagicData.getAdditionalCastData() instanceof DivineJudgementCastData castData) {
            Entity circleObj = castData.getCircleEntityUUID() != null ? serverLevel.getEntity(castData.getCircleEntityUUID()) : null;
            if (circleObj instanceof DivineJudgementCircleEntity circle) {
                circle.abortRitual(serverLevel);
            }
        }
        super.onServerCastComplete(level, spellLevel, entity, playerMagicData, cancelled);
    }
}
