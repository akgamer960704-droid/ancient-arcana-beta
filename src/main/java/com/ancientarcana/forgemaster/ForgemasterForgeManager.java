package com.ancientarcana.forgemaster;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.network.ModNetwork;
import com.ancientarcana.network.packet.SyncForgeStatePacket;
import com.ancientarcana.registry.ModSpells;
import com.ancientarcana.spell.AncientForgemasterSpell;
import com.ancientarcana.spell.FusedAncientSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.MagicHelper;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import io.redspace.ironsspellbooks.setup.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * Safe 1-minute (1,200-tick) background forge ritual manager stored directly in persistent player data.
 * Players can close the UI, move, fight, or relog safely without losing their scrolls.
 */
@Mod.EventBusSubscriber(modid = AncientArcana.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ForgemasterForgeManager {
    public static final int FORGE_DURATION_TICKS = 1200; // 1 real-time minute

    private static final String TAG_FORGE = "AncientArcanaActiveForge";
    private static final String KEY_ACTIVE = "Active";
    private static final String KEY_FUSED_ID = "FusedId";
    private static final String KEY_CUSTOM_NAME = "CustomName";
    private static final String KEY_REMAINING = "TicksRemaining";

    private static final DustParticleOptions GOLD_SPARK = new DustParticleOptions(new Vector3f(0.92F, 0.76F, 0.24F), 1.0F);
    private static final DustParticleOptions INDIGO_SPARK = new DustParticleOptions(new Vector3f(0.32F, 0.26F, 0.76F), 1.1F);

    private static CompoundTag getForgeRoot(Player player) {
        CompoundTag persisted = player.getPersistentData();
        CompoundTag forgePersisted = persisted.getCompound(Player.PERSISTED_NBT_TAG);
        if (!persisted.contains(Player.PERSISTED_NBT_TAG)) {
            persisted.put(Player.PERSISTED_NBT_TAG, forgePersisted);
        }
        if (!forgePersisted.contains(TAG_FORGE)) {
            forgePersisted.put(TAG_FORGE, new CompoundTag());
        }
        return forgePersisted.getCompound(TAG_FORGE);
    }

    public static boolean hasActiveForge(Player player) {
        return getForgeRoot(player).getBoolean(KEY_ACTIVE);
    }

    public static void tryBeginForge(ServerPlayer player, String customName) {
        if (!(player.containerMenu instanceof ForgemasterMenu menu)) {
            return;
        }
        if (hasActiveForge(player)) {
            player.displayClientMessage(
                    Component.translatable("message.ancient_arcana.forge_already_active").withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }

        AbstractSpell first = menu.getFirstSpell();
        AbstractSpell second = menu.getSecondSpell();
        if (first == null || second == null || first.equals(second)) {
            player.displayClientMessage(
                    Component.translatable("message.ancient_arcana.forge_invalid_scrolls").withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }

        MagicData magicData = MagicData.getPlayerMagicData(player);
        AbstractSpell forgemasterSpell = ModSpells.ANCIENT_FORGEMASTER.get();
        if (magicData.getPlayerCooldowns().isOnCooldown(forgemasterSpell)) {
            player.displayClientMessage(
                    Component.translatable("message.ancient_arcana.forge_on_cooldown").withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }
        if (!player.getAbilities().instabuild && magicData.getMana() < AncientForgemasterSpell.FORGE_MANA_COST) {
            player.displayClientMessage(
                    Component.translatable("message.ancient_arcana.forge_no_mana", AncientForgemasterSpell.FORGE_MANA_COST)
                            .withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }

        // Deduct 5,000 mana & apply 10-minute cooldown
        if (!player.getAbilities().instabuild) {
            magicData.setMana(Math.max(0.0F, magicData.getMana() - AncientForgemasterSpell.FORGE_MANA_COST));
            PacketDistributor.sendToPlayer(player, new SyncManaPacket(magicData));
        }
        MagicHelper.MAGIC_MANAGER.addCooldown(player, forgemasterSpell, menu.getCastSource());

        // Consume both input scrolls & close forge screen safely
        menu.consumeInputs();
        player.closeContainer();

        String cleanName = (customName == null) ? "" : customName.trim();
        if (cleanName.length() > 36) {
            cleanName = cleanName.substring(0, 36);
        }

        ResourceLocation fusedId = FusedSpellManager.buildFusedId(first, second, cleanName);
        FusedAncientSpell fusedSpell = FusedSpellManager.getOrCreateFusedSpell(fusedId);
        String label = !cleanName.isEmpty()
                ? cleanName
                : (fusedSpell != null ? fusedSpell.getDisplayName(player).getString() : "Fused Spell");

        CompoundTag tag = getForgeRoot(player);
        tag.putBoolean(KEY_ACTIVE, true);
        tag.putString(KEY_FUSED_ID, fusedId.toString());
        tag.putString(KEY_CUSTOM_NAME, cleanName);
        tag.putInt(KEY_REMAINING, FORGE_DURATION_TICKS);

        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.85F, 0.9F);
        ModNetwork.sendToPlayer(player, new SyncForgeStatePacket(true, FORGE_DURATION_TICKS, FORGE_DURATION_TICKS, label));
        player.displayClientMessage(
                Component.translatable("message.ancient_arcana.forge_started", label).withStyle(ChatFormatting.GOLD),
                true
        );
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag tag = getForgeRoot(player);
        if (!tag.getBoolean(KEY_ACTIVE)) {
            return;
        }

        int remaining = tag.getInt(KEY_REMAINING) - 1;
        tag.putInt(KEY_REMAINING, remaining);

        // Orbiting gold & royal indigo sparks around the player during the 1-minute forge
        if (remaining % 4 == 0 && player.level() instanceof ServerLevel serverLevel) {
            double angle = (player.tickCount * 0.22D);
            double radius = 0.85D;
            double ox = player.getX() + Math.cos(angle) * radius;
            double oz = player.getZ() + Math.sin(angle) * radius;
            double oy = player.getY() + 1.05D + Math.sin(angle * 1.5D) * 0.25D;
            serverLevel.sendParticles(GOLD_SPARK, ox, oy, oz, 1, 0.02D, 0.02D, 0.02D, 0.01D);
            serverLevel.sendParticles(
                    INDIGO_SPARK,
                    player.getX() - Math.cos(angle) * radius,
                    oy,
                    player.getZ() - Math.sin(angle) * radius,
                    1, 0.02D, 0.02D, 0.02D, 0.01D
            );
        }

        // Periodic sync every 2 seconds to keep HUD countdown exact
        if (remaining > 0 && remaining % 40 == 0) {
            String label = resolveLabel(player, tag);
            ModNetwork.sendToPlayer(player, new SyncForgeStatePacket(true, remaining, FORGE_DURATION_TICKS, label));
        }

        if (remaining <= 0) {
            completeForge(player, tag);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag tag = getForgeRoot(player);
        if (tag.getBoolean(KEY_ACTIVE)) {
            int remaining = Math.max(1, tag.getInt(KEY_REMAINING));
            ModNetwork.sendToPlayer(player, new SyncForgeStatePacket(true, remaining, FORGE_DURATION_TICKS, resolveLabel(player, tag)));
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag oldTag = getForgeRoot(event.getOriginal());
        if (oldTag.getBoolean(KEY_ACTIVE)) {
            CompoundTag newTag = getForgeRoot(event.getEntity());
            newTag.merge(oldTag.copy());
        }
    }

    private static void completeForge(ServerPlayer player, CompoundTag tag) {
        String idStr = tag.getString(KEY_FUSED_ID);
        String customName = tag.getString(KEY_CUSTOM_NAME);
        tag.putBoolean(KEY_ACTIVE, false);
        tag.remove(KEY_FUSED_ID);
        tag.remove(KEY_CUSTOM_NAME);
        tag.remove(KEY_REMAINING);

        ModNetwork.sendToPlayer(player, new SyncForgeStatePacket(false, 0, FORGE_DURATION_TICKS, ""));

        ResourceLocation fusedId = ResourceLocation.tryParse(idStr);
        if (fusedId != null && !customName.isBlank()) {
            FusedSpellManager.registerCustomName(fusedId, customName);
        }
        FusedAncientSpell fusedSpell = fusedId != null ? FusedSpellManager.getOrCreateFusedSpell(fusedId) : null;
        if (fusedSpell == null) {
            return;
        }

        ItemStack scrollStack = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.createScrollContainer(fusedSpell, 1, scrollStack);
        if (!customName.isBlank()) {
            scrollStack.setHoverName(Component.literal(customName).withStyle(ChatFormatting.GOLD));
        }

        if (!player.getInventory().add(scrollStack)) {
            player.drop(scrollStack, false);
        }

        ServerLevel serverLevel = player.serverLevel();
        serverLevel.playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7F, 1.25F);
        serverLevel.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 0.9F);
        serverLevel.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.2D, player.getZ(), 24, 0.45D, 0.45D, 0.45D, 0.08D);

        player.displayClientMessage(
                Component.translatable("message.ancient_arcana.forge_complete", fusedSpell.getDisplayName(player))
                        .withStyle(ChatFormatting.GOLD),
                true
        );
    }

    private static String resolveLabel(ServerPlayer player, CompoundTag tag) {
        String custom = tag.getString(KEY_CUSTOM_NAME);
        if (!custom.isBlank()) {
            return custom;
        }
        ResourceLocation rl = ResourceLocation.tryParse(tag.getString(KEY_FUSED_ID));
        FusedAncientSpell spell = rl != null ? FusedSpellManager.getOrCreateFusedSpell(rl) : null;
        return spell != null ? spell.getDisplayName(player).getString() : "Fused Spell";
    }
}
