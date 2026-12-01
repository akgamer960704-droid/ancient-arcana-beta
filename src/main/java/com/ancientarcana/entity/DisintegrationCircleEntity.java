package com.ancientarcana.entity;

import com.ancientarcana.registry.ModDamageTypes;
import com.ancientarcana.registry.ModEffects;
import com.ancientarcana.registry.ModEntities;
import com.ancientarcana.registry.ModSounds;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * 5x5 (2.5-block radius) Disintegration Sacred Prism ritual entity.
 * Holds a single trapped target motionless for the full 32-second chant,
 * renders the ground seal, rising prism rings, sky seal, and final blinding pillar,
 * and executes a true boss-bypassing kill with full native loot table drops and zero block griefing.
 */
public class DisintegrationCircleEntity extends Entity {
    public static final float CIRCLE_RADIUS = 2.5F; // 5x5 total diameter
    public static final int DEFAULT_CAST_TICKS = 640; // 32.0 seconds
    public static final int POST_IMPACT_VISUAL_TICKS = 36; // 1.8s pillar fade after execution

    private static final EntityDataAccessor<Integer> DATA_TARGET_ID =
            SynchedEntityData.defineId(DisintegrationCircleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_AGE_TICKS =
            SynchedEntityData.defineId(DisintegrationCircleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_DURATION_TICKS =
            SynchedEntityData.defineId(DisintegrationCircleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_EXECUTED =
            SynchedEntityData.defineId(DisintegrationCircleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_IMPACT_AGE =
            SynchedEntityData.defineId(DisintegrationCircleEntity.class, EntityDataSerializers.INT);

    private static final DustParticleOptions GOLD_MOTE = new DustParticleOptions(new Vector3f(1.0F, 0.90F, 0.48F), 1.35F);
    private static final DustParticleOptions WHITE_MOTE = new DustParticleOptions(new Vector3f(0.98F, 0.99F, 1.0F), 1.5F);
    private static final DustParticleOptions CYAN_MOTE = new DustParticleOptions(new Vector3f(0.62F, 0.93F, 1.0F), 1.15F);

    private UUID casterUUID;
    private UUID targetUUID;
    private Vec3 trappedAnchorPos;

    public DisintegrationCircleEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public DisintegrationCircleEntity(Level level, LivingEntity caster, LivingEntity target, int castDurationTicks) {
        this(ModEntities.DISINTEGRATION_CIRCLE.get(), level);
        this.casterUUID = caster.getUUID();
        this.targetUUID = target.getUUID();
        this.trappedAnchorPos = target.position();
        this.setPos(target.getX(), target.getY(), target.getZ());
        this.entityData.set(DATA_TARGET_ID, target.getId());
        this.entityData.set(DATA_DURATION_TICKS, Math.max(20, castDurationTicks));
        this.entityData.set(DATA_AGE_TICKS, 0);
        this.entityData.set(DATA_EXECUTED, false);
        this.entityData.set(DATA_IMPACT_AGE, 0);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TARGET_ID, -1);
        this.entityData.define(DATA_AGE_TICKS, 0);
        this.entityData.define(DATA_DURATION_TICKS, DEFAULT_CAST_TICKS);
        this.entityData.define(DATA_EXECUTED, false);
        this.entityData.define(DATA_IMPACT_AGE, 0);
    }

    public int getTargetId() {
        return this.entityData.get(DATA_TARGET_ID);
    }

    public int getRitualAge() {
        return this.entityData.get(DATA_AGE_TICKS);
    }

    public int getDurationTicks() {
        return this.entityData.get(DATA_DURATION_TICKS);
    }

    public boolean isExecuted() {
        return this.entityData.get(DATA_EXECUTED);
    }

    public int getImpactAge() {
        return this.entityData.get(DATA_IMPACT_AGE);
    }

    public float getProgress() {
        return Math.min(1.0F, getRitualAge() / (float) Math.max(1, getDurationTicks()));
    }

    @Override
    public void tick() {
        super.tick();

        if (this.level().isClientSide) {
            spawnClientAmbientParticles();
            return;
        }

        ServerLevel serverLevel = (ServerLevel) this.level();

        if (isExecuted()) {
            int impactAge = getImpactAge() + 1;
            this.entityData.set(DATA_IMPACT_AGE, impactAge);
            if (impactAge >= POST_IMPACT_VISUAL_TICKS) {
                this.discard();
            }
            return;
        }

        // Verify caster is still alive & present; if caster died or disconnected, abort safely
        LivingEntity caster = getCaster(serverLevel);
        if (caster == null || !caster.isAlive() || caster.isRemoved()) {
            releaseTarget(serverLevel);
            this.discard();
            return;
        }

        LivingEntity target = getTarget(serverLevel);
        if (target == null || !target.isAlive() || target.isRemoved()) {
            this.discard();
            return;
        }

        // Hold target frozen in place inside the 5x5 circle while still allowing them to aim & fire ranged weapons
        if (this.trappedAnchorPos == null) {
            this.trappedAnchorPos = target.position();
        }
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;
        target.fallDistance = 0.0F;
        if (target.distanceToSqr(this.trappedAnchorPos) > 0.0025D) {
            if (target instanceof ServerPlayer targetPlayer) {
                targetPlayer.teleportTo(
                        serverLevel,
                        this.trappedAnchorPos.x,
                        this.trappedAnchorPos.y,
                        this.trappedAnchorPos.z,
                        targetPlayer.getYRot(),
                        targetPlayer.getXRot()
                );
            } else {
                target.setPos(this.trappedAnchorPos.x, this.trappedAnchorPos.y, this.trappedAnchorPos.z);
            }
        }
        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
        }

        // Refresh Sacred Daze (blindness-like white-gold fog + magic seal + mob ranged spread)
        target.addEffect(new MobEffectInstance(ModEffects.SACRED_DAZE.get(), 25, 0, false, false, true));

        // Interrupt any active spell on the trapped target
        if (target instanceof ServerPlayer targetPlayer) {
            MagicData md = MagicData.getPlayerMagicData(targetPlayer);
            if (md != null && md.isCasting()) {
                Utils.serverSideCancelCast(targetPlayer, true);
            }
        }

        int age = getRitualAge() + 1;
        this.entityData.set(DATA_AGE_TICKS, age);

        // Escalating subtle hum & harmonic chimes during the buildup
        if (age == 100 || age == 320 || age == 560) {
            serverLevel.playSound(null, this.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.9F, 1.15F + (age / 1200.0F));
        }

        // Safety cap so entity never leaks if spell cast finished without calling triggerExecution
        if (age > getDurationTicks() + 40) {
            releaseTarget(serverLevel);
            this.discard();
        }
    }

    /**
     * Unleashes the blinding annihilation pillar and erases the trapped target,
     * bypassing boss damage caps and 10,000+ heart pools while preserving the entire native loot table.
     */
    public void triggerExecution(ServerLevel serverLevel, LivingEntity caster) {
        if (isExecuted()) {
            return;
        }
        this.entityData.set(DATA_EXECUTED, true);
        this.entityData.set(DATA_IMPACT_AGE, 0);

        LivingEntity target = getTarget(serverLevel);

        serverLevel.playSound(null, this.blockPosition(), ModSounds.DISINTEGRATION_IMPACT.get(), SoundSource.PLAYERS, 1.8F, 1.0F);
        serverLevel.playSound(null, this.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.5F, 0.7F);

        if (target != null && target.isAlive()) {
            target.removeEffect(ModEffects.SACRED_DAZE.get());

            DamageSource disintegrationSource = new DamageSource(
                    serverLevel.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ModDamageTypes.DISINTEGRATION),
                    this,
                    caster
            );

            if (caster instanceof ServerPlayer serverPlayer) {
                target.setLastHurtByPlayer(serverPlayer);
            }
            target.setLastHurtByMob(caster);
            target.invulnerableTime = 0;

            // Step 1: Standard player-attributed bypass-all damage hit
            target.hurt(disintegrationSource, 1_000_000.0F);

            // Step 2: If boss damage caps or immunity phases kept it alive, force clean player-attributed death so full loot table drops
            if (target.isAlive()) {
                target.invulnerableTime = 0;
                if (caster instanceof ServerPlayer serverPlayer) {
                    target.setLastHurtByPlayer(serverPlayer);
                }
                target.setHealth(0.0F);
                target.die(disintegrationSource);
            }

            // Rising golden spiritron dust burst (zero block griefing)
            double tx = target.getX();
            double ty = target.getY() + target.getBbHeight() * 0.5D;
            double tz = target.getZ();
            serverLevel.sendParticles(WHITE_MOTE, tx, ty, tz, 60, 1.2D, 2.2D, 1.2D, 0.08D);
            serverLevel.sendParticles(GOLD_MOTE, tx, ty, tz, 75, 1.5D, 2.4D, 1.5D, 0.1D);
            serverLevel.sendParticles(CYAN_MOTE, tx, ty, tz, 45, 1.6D, 1.8D, 1.6D, 0.07D);
            serverLevel.sendParticles(ParticleTypes.END_ROD, tx, ty, tz, 55, 1.3D, 2.6D, 1.3D, 0.14D);
            serverLevel.sendParticles(ParticleTypes.FLASH, tx, ty + 0.5D, tz, 3, 0.2D, 0.4D, 0.2D, 0.0D);
        }
    }

    public void abortRitual(ServerLevel serverLevel) {
        releaseTarget(serverLevel);
        this.discard();
    }

    private void releaseTarget(ServerLevel serverLevel) {
        LivingEntity target = getTarget(serverLevel);
        if (target != null) {
            target.removeEffect(ModEffects.SACRED_DAZE.get());
        }
    }

    private LivingEntity getCaster(ServerLevel level) {
        if (this.casterUUID == null) {
            return null;
        }
        Entity e = level.getEntity(this.casterUUID);
        return e instanceof LivingEntity living ? living : null;
    }

    private LivingEntity getTarget(ServerLevel level) {
        if (this.targetUUID == null) {
            return null;
        }
        Entity e = level.getEntity(this.targetUUID);
        return e instanceof LivingEntity living ? living : null;
    }

    private void spawnClientAmbientParticles() {
        float progress = getProgress();
        boolean executed = isExecuted();
        double cx = this.getX();
        double cy = this.getY();
        double cz = this.getZ();

        if (executed) {
            int impactAge = getImpactAge();
            if (impactAge < 22) {
                for (int i = 0; i < 6; i++) {
                    double angle = this.random.nextDouble() * Math.PI * 2.0D;
                    double r = this.random.nextDouble() * CIRCLE_RADIUS;
                    double h = this.random.nextDouble() * 14.0D;
                    this.level().addParticle(
                            i % 2 == 0 ? GOLD_MOTE : WHITE_MOTE,
                            cx + Math.cos(angle) * r,
                            cy + h,
                            cz + Math.sin(angle) * r,
                            0.0D, 0.15D, 0.0D
                    );
                }
            }
            return;
        }

        // Spiraling spiritron particles rising along the 5x5 Sacred Prism perimeter
        int count = progress > 0.5F ? 4 : 2;
        for (int i = 0; i < count; i++) {
            double angle = (this.tickCount * 0.14D) + (i * Math.PI * 2.0D / count) + this.random.nextDouble() * 0.3D;
            double px = cx + Math.cos(angle) * CIRCLE_RADIUS;
            double pz = cz + Math.sin(angle) * CIRCLE_RADIUS;
            double py = cy + 0.1D + this.random.nextDouble() * (1.2D + progress * 6.0D);
            this.level().addParticle(
                    i % 3 == 0 ? CYAN_MOTE : GOLD_MOTE,
                    px, py, pz,
                    -Math.cos(angle) * 0.02D, 0.09D + progress * 0.08D, -Math.sin(angle) * 0.02D
            );
        }

        if (progress > 0.55F && this.tickCount % 2 == 0) {
            double angle = this.random.nextDouble() * Math.PI * 2.0D;
            double r = this.random.nextDouble() * CIRCLE_RADIUS;
            this.level().addParticle(
                    ParticleTypes.END_ROD,
                    cx + Math.cos(angle) * r,
                    cy + 16.0D,
                    cz + Math.sin(angle) * r,
                    0.0D, -0.35D, 0.0D
            );
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Caster")) {
            this.casterUUID = tag.getUUID("Caster");
        }
        if (tag.hasUUID("Target")) {
            this.targetUUID = tag.getUUID("Target");
        }
        if (tag.contains("AnchorX")) {
            this.trappedAnchorPos = new Vec3(tag.getDouble("AnchorX"), tag.getDouble("AnchorY"), tag.getDouble("AnchorZ"));
        }
        this.entityData.set(DATA_AGE_TICKS, tag.getInt("AgeTicks"));
        this.entityData.set(DATA_DURATION_TICKS, Math.max(20, tag.getInt("DurationTicks")));
        this.entityData.set(DATA_EXECUTED, tag.getBoolean("Executed"));
        this.entityData.set(DATA_IMPACT_AGE, tag.getInt("ImpactAge"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.casterUUID != null) {
            tag.putUUID("Caster", this.casterUUID);
        }
        if (this.targetUUID != null) {
            tag.putUUID("Target", this.targetUUID);
        }
        if (this.trappedAnchorPos != null) {
            tag.putDouble("AnchorX", this.trappedAnchorPos.x);
            tag.putDouble("AnchorY", this.trappedAnchorPos.y);
            tag.putDouble("AnchorZ", this.trappedAnchorPos.z);
        }
        tag.putInt("AgeTicks", getRitualAge());
        tag.putInt("DurationTicks", getDurationTicks());
        tag.putBoolean("Executed", isExecuted());
        tag.putInt("ImpactAge", getImpactAge());
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0D * 128.0D;
    }
}
