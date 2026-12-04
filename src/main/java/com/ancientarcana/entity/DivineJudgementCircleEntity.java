package com.ancientarcana.entity;

import com.ancientarcana.event.DisintegrationEvents;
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
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.UUID;

/**
 * Chunk-wide (minimum 16x16 blocks, dynamically auto-scaled for giant bosses) Divine Judgement GeckoLib entity.
 * Strict 3-animation lifecycle:
 *   0. PHASE_EXPAND (3.0s)  -> 'expand_lock' (sanctuary unfolds & locks to chunk/boss scale)
 *   1. PHASE_RITUAL (60.0s) -> 'ritual' (12 unique Minecraft rune circles ignite sequentially during the 1m chant)
 *   2. PHASE_IMPACT (5.4s)  -> 'impact' (0..2.4s gold beam -> 2.4..3.5s 8 chains break & fall -> 3.55..5.4s top circles fall)
 */
public class DivineJudgementCircleEntity extends Entity implements GeoEntity {
    public static final int PHASE_EXPAND = 0;
    public static final int PHASE_RITUAL = 1;
    public static final int PHASE_IMPACT = 2;

    public static final float BASE_RADIUS = 8.0F;         // 16x16 = 1 full Minecraft chunk
    public static final int POST_IMPACT_TICKS = 112;      // 5.6s so full 5.4s 3-phase impact animation finishes cleanly

    private static final RawAnimation ANIM_EXPAND = RawAnimation.begin().thenPlayAndHold("expand_lock");
    private static final RawAnimation ANIM_RITUAL = RawAnimation.begin().thenPlayAndHold("ritual");
    private static final RawAnimation ANIM_IMPACT = RawAnimation.begin().thenPlay("impact");

    private static final EntityDataAccessor<Integer> DATA_PHASE =
            SynchedEntityData.defineId(DivineJudgementCircleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_PHASE_TICKS =
            SynchedEntityData.defineId(DivineJudgementCircleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SCALE =
            SynchedEntityData.defineId(DivineJudgementCircleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(DivineJudgementCircleEntity.class, EntityDataSerializers.FLOAT);

    private static final DustParticleOptions GOLD_MOTE = new DustParticleOptions(new Vector3f(1.0F, 0.84F, 0.30F), 1.8F);
    private static final DustParticleOptions WHITE_GOLD_MOTE = new DustParticleOptions(new Vector3f(1.0F, 0.98F, 0.88F), 2.0F);
    private static final DustParticleOptions AMBER_MOTE = new DustParticleOptions(new Vector3f(0.92F, 0.56F, 0.14F), 1.6F);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private UUID casterUUID;

    public DivineJudgementCircleEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public DivineJudgementCircleEntity(Level level, LivingEntity caster, Vec3 centerPos, float scale, double radius) {
        this(ModEntities.DIVINE_JUDGEMENT_CIRCLE.get(), level);
        this.casterUUID = caster.getUUID();
        this.setPos(centerPos.x, centerPos.y, centerPos.z);
        this.entityData.set(DATA_PHASE, PHASE_EXPAND);
        this.entityData.set(DATA_PHASE_TICKS, 0);
        this.entityData.set(DATA_SCALE, Math.max(1.0F, scale));
        this.entityData.set(DATA_RADIUS, (float) Math.max(BASE_RADIUS, radius));
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_PHASE, PHASE_EXPAND);
        this.entityData.define(DATA_PHASE_TICKS, 0);
        this.entityData.define(DATA_SCALE, 1.0F);
        this.entityData.define(DATA_RADIUS, BASE_RADIUS);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "divine_judgement_controller", 0, this::animationPredicate));
    }

    private PlayState animationPredicate(AnimationState<DivineJudgementCircleEntity> state) {
        int phase = getPhase();
        if (phase == PHASE_IMPACT) {
            state.getController().setAnimation(ANIM_IMPACT);
        } else if (phase == PHASE_RITUAL) {
            state.getController().setAnimation(ANIM_RITUAL);
        } else {
            state.getController().setAnimation(ANIM_EXPAND);
        }
        return PlayState.CONTINUE;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    public int getPhase() {
        return this.entityData.get(DATA_PHASE);
    }

    public void setPhase(int phase) {
        this.entityData.set(DATA_PHASE, phase);
        this.entityData.set(DATA_PHASE_TICKS, 0);
    }

    public int getPhaseTicks() {
        return this.entityData.get(DATA_PHASE_TICKS);
    }

    public float getCircleScale() {
        return this.entityData.get(DATA_SCALE);
    }

    public float getCircleRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }

        ServerLevel serverLevel = (ServerLevel) this.level();
        int phase = getPhase();
        int ticks = getPhaseTicks() + 1;
        this.entityData.set(DATA_PHASE_TICKS, ticks);

        if (phase == PHASE_IMPACT) {
            // Secondary golden chain-shatter audio cue right as chains snap (2.45s = 49 ticks)
            if (ticks == 49) {
                serverLevel.playSound(null, this.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 3.0F, 0.72F);
                serverLevel.playSound(null, this.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.8F, 0.65F);
            }
            if (ticks >= POST_IMPACT_TICKS) {
                this.discard();
            }
            return;
        }

        LivingEntity caster = getCaster(serverLevel);
        if (caster == null || !caster.isAlive() || caster.isRemoved()) {
            this.discard();
            return;
        }

        // During the 1-minute ritual, seal & hold all non-caster enemies trapped inside the Sanctuary!
        if (phase == PHASE_RITUAL) {
            float radius = getCircleRadius();
            double radiusSq = (radius + 0.75D) * (radius + 0.75D);
            double height = Math.max(32.0D, 26.0D * getCircleScale());
            AABB box = new AABB(
                    getX() - radius - 2.0D, getY() - 6.0D, getZ() - radius - 2.0D,
                    getX() + radius + 2.0D, getY() + height, getZ() + radius + 2.0D
            );
            List<LivingEntity> inside = serverLevel.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != null && e.isAlive() && !e.getUUID().equals(this.casterUUID));

            for (LivingEntity foe : inside) {
                double dx = foe.getX() - getX();
                double dz = foe.getZ() - getZ();
                if (dx * dx + dz * dz > radiusSq) {
                    continue;
                }
                // Keep enemies pinned inside the Sanctuary perimeter
                foe.addEffect(new MobEffectInstance(ModEffects.SACRED_DAZE.get(), 25, 0, false, false, true));
                foe.setDeltaMovement(Vec3.ZERO);
                foe.hurtMarked = true;
                foe.fallDistance = 0.0F;
                if (foe instanceof Mob mob) {
                    mob.getNavigation().stop();
                }
                if (foe instanceof ServerPlayer sp) {
                    MagicData md = MagicData.getPlayerMagicData(sp);
                    if (md != null && md.isCasting()) {
                        Utils.serverSideCancelCast(sp, true);
                    }
                }
            }

            // Periodic golden celestial resonance chimes & ambient golden motes
            if (ticks % 200 == 0) {
                serverLevel.playSound(null, this.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 1.05F + (ticks / 2400.0F));
            }
            if (ticks % 4 == 0) {
                double ang = this.random.nextDouble() * Math.PI * 2.0D;
                double dist = this.random.nextDouble() * radius;
                double px = getX() + Math.cos(ang) * dist;
                double py = getY() + 1.0D + this.random.nextDouble() * (18.0D * getCircleScale());
                double pz = getZ() + Math.sin(ang) * dist;
                serverLevel.sendParticles(GOLD_MOTE, px, py, pz, 2, 0.4D, 0.6D, 0.4D, 0.02D);
            }

            if (ticks > 1300) {
                this.discard();
            }
        } else if (ticks > 140) {
            this.discard();
        }
    }

    /**
     * Unleashes Divine Judgement:
     * Kills ALL non-caster enemies & bosses inside the scaled Sanctuary, dropping ALL possible loot with 0 XP.
     */
    public void triggerExecution(ServerLevel serverLevel, LivingEntity caster) {
        if (getPhase() == PHASE_IMPACT) {
            return;
        }
        setPhase(PHASE_IMPACT);

        serverLevel.playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 4.5F, 0.50F);
        serverLevel.playSound(null, this.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 4.2F, 0.78F);
        serverLevel.playSound(null, this.blockPosition(), ModSounds.DISINTEGRATION_IMPACT.get(), SoundSource.PLAYERS, 3.2F, 0.85F);

        float radius = getCircleRadius();
        double radiusSq = (radius + 2.0D) * (radius + 2.0D);
        double height = Math.max(36.0D, 28.0D * getCircleScale());
        AABB area = new AABB(
                getX() - radius - 3.0D, getY() - 8.0D, getZ() - radius - 3.0D,
                getX() + radius + 3.0D, getY() + height, getZ() + radius + 3.0D
        );

        DamageSource divineSource = new DamageSource(
                serverLevel.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ModDamageTypes.DISINTEGRATION),
                this,
                caster
        );

        List<LivingEntity> targets = serverLevel.getEntitiesOfClass(LivingEntity.class, area,
                e -> e != null && e.isAlive() && (caster == null || !e.getUUID().equals(caster.getUUID())));

        for (LivingEntity target : targets) {
            double dx = target.getX() - getX();
            double dz = target.getZ() - getZ();
            if (dx * dx + dz * dz > radiusSq) {
                continue;
            }
            target.removeEffect(ModEffects.SACRED_DAZE.get());
            // Mark for Divine Judgement: FULL natural loot drops + strictly 0 XP!
            DisintegrationEvents.markDivineJudgement(target.getUUID(), serverLevel.getGameTime());
            target.skipDropExperience();

            if (caster instanceof ServerPlayer sp) {
                target.setLastHurtByPlayer(sp);
            }
            if (caster != null) {
                target.setLastHurtByMob(caster);
            }
            target.invulnerableTime = 0;

            if (target instanceof EnderDragon dragon) {
                dragon.hurt(dragon.head, divineSource, 1_000_000.0F);
                if (dragon.isAlive()) {
                    dragon.setHealth(0.0F);
                    dragon.die(divineSource);
                }
            } else {
                target.hurt(divineSource, 1_000_000.0F);
                if (target.isAlive()) {
                    target.invulnerableTime = 0;
                    target.setHealth(0.0F);
                    target.die(divineSource);
                }
            }

            serverLevel.sendParticles(WHITE_GOLD_MOTE, target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                    36, 1.4D, 2.2D, 1.4D, 0.08D);
        }

        // Blinding celestial golden burst across the entire Sanctuary footprint (zero block griefing)
        double spread = radius * 0.55D;
        serverLevel.sendParticles(WHITE_GOLD_MOTE, getX(), getY() + 4.0D, getZ(), 90, spread, 5.0D, spread, 0.10D);
        serverLevel.sendParticles(GOLD_MOTE, getX(), getY() + 6.0D, getZ(), 110, spread, 7.0D, spread, 0.12D);
        serverLevel.sendParticles(AMBER_MOTE, getX(), getY() + 2.0D, getZ(), 85, spread, 3.0D, spread, 0.08D);
        serverLevel.sendParticles(ParticleTypes.FLASH, getX(), getY() + 3.0D, getZ(), 6, 2.0D, 2.0D, 2.0D, 0.0D);
    }

    public void abortRitual(ServerLevel serverLevel) {
        this.discard();
    }

    private LivingEntity getCaster(ServerLevel level) {
        if (this.casterUUID == null) {
            return null;
        }
        Entity e = level.getEntity(this.casterUUID);
        return e instanceof LivingEntity living ? living : null;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Caster")) {
            this.casterUUID = tag.getUUID("Caster");
        }
        this.entityData.set(DATA_PHASE, tag.getInt("Phase"));
        this.entityData.set(DATA_PHASE_TICKS, tag.getInt("PhaseTicks"));
        this.entityData.set(DATA_SCALE, Math.max(1.0F, tag.getFloat("CircleScale")));
        this.entityData.set(DATA_RADIUS, Math.max(BASE_RADIUS, tag.getFloat("CircleRadius")));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.casterUUID != null) {
            tag.putUUID("Caster", this.casterUUID);
        }
        tag.putInt("Phase", getPhase());
        tag.putInt("PhaseTicks", getPhaseTicks());
        tag.putFloat("CircleScale", getCircleScale());
        tag.putFloat("CircleRadius", getCircleRadius());
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0D * 256.0D;
    }
}
