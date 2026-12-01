package com.ancientarcana.event;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.registry.ModEffects;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AncientArcana.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class DisintegrationEvents {

    /** Block trapped players from casting any magic spells while sealed inside Disintegration. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onSpellPreCast(SpellPreCastEvent event) {
        if (event.getEntity() != null && event.getEntity().hasEffect(ModEffects.SACRED_DAZE.get())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.ancient_arcana.magic_sealed").withStyle(ChatFormatting.GOLD),
                        true
                );
            }
        }
    }

    /** Keep trapped targets frozen in place (allowing ranged weapon aim/shots, blocking magic). */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity living = event.getEntity();
        if (living.level().isClientSide || !living.hasEffect(ModEffects.SACRED_DAZE.get())) {
            return;
        }

        // Halt horizontal/vertical drift; circle entity enforces exact anchor position
        living.setDeltaMovement(0.0D, Math.min(0.0D, living.getDeltaMovement().y), 0.0D);

        if (living instanceof Mob mob) {
            mob.getNavigation().stop();
        }

        if (living instanceof ServerPlayer serverPlayer) {
            MagicData magicData = MagicData.getPlayerMagicData(serverPlayer);
            if (magicData != null && magicData.isCasting()) {
                Utils.serverSideCancelCast(serverPlayer, true);
            }
        }
    }

    /** Add projectile spread/inaccuracy when an AI mob fires ranged attacks from inside Sacred Daze. */
    @SubscribeEvent
    public static void onProjectileSpawn(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) {
            return;
        }
        if (!(event.getEntity() instanceof Projectile projectile)) {
            return;
        }
        Entity owner = projectile.getOwner();
        if (owner instanceof Mob mob && mob.hasEffect(ModEffects.SACRED_DAZE.get())) {
            Vec3 vel = projectile.getDeltaMovement();
            double speed = vel.length();
            if (speed > 0.05D) {
                RandomSource rng = mob.getRandom();
                double spread = 0.24D * speed;
                Vec3 perturbed = new Vec3(
                        vel.x + (rng.nextGaussian() * spread),
                        vel.y + (rng.nextGaussian() * spread * 0.65D),
                        vel.z + (rng.nextGaussian() * spread)
                );
                projectile.setDeltaMovement(perturbed.normalize().scale(speed));
            }
        }
    }
}
