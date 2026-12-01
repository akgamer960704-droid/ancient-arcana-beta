package com.ancientarcana.network.packet;

import com.ancientarcana.item.AncientGrimoireItem;
import com.ancientarcana.registry.ModItems;
import com.ancientarcana.registry.ModSounds;
import com.ancientarcana.util.AncientSpellHelper;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import io.redspace.ironsspellbooks.setup.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import org.joml.Vector3f;

import java.util.function.Supplier;

public class LearnAncientSpellPacket {
    private final String spellId;
    private final InteractionHand hand;

    public LearnAncientSpellPacket(String spellId, InteractionHand hand) {
        this.spellId = spellId;
        this.hand = hand;
    }

    public static void encode(LearnAncientSpellPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.spellId);
        buf.writeEnum(msg.hand);
    }

    public static LearnAncientSpellPacket decode(FriendlyByteBuf buf) {
        return new LearnAncientSpellPacket(buf.readUtf(), buf.readEnum(InteractionHand.class));
    }

    public static void handle(LearnAncientSpellPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) {
            ctx.get().setPacketHandled(true);
            return;
        }
        ctx.get().enqueueWork(() -> {
            ItemStack held = player.getItemInHand(msg.hand);
            if (!held.is(ModItems.ANCIENT_GRIMOIRE.get())) {
                return;
            }

            AbstractSpell spell = SpellRegistry.getSpell(msg.spellId);
            if (spell == null || spell == SpellRegistry.none() || !AncientSpellHelper.isAncientSpell(spell) || AncientSpellHelper.isFusedSpell(spell)) {
                return;
            }

            if (AncientSpellHelper.isSpellLearned(player, spell)) {
                return;
            }

            // Final-page ultimate lock check
            if (AncientSpellHelper.isForgemasterSpell(spell) && !AncientSpellHelper.hasLearnedAllPrerequisiteAncientSpells(player)) {
                player.displayClientMessage(
                        Component.translatable("message.ancient_arcana.forgemaster_locked").withStyle(ChatFormatting.RED),
                        true
                );
                return;
            }

            double maxMana = player.getAttributeValue(AttributeRegistry.MAX_MANA.get());
            MagicData magicData = MagicData.getPlayerMagicData(player);
            if (maxMana < AncientGrimoireItem.REQUIRED_MANA || magicData.getMana() < AncientGrimoireItem.REQUIRED_MANA) {
                player.displayClientMessage(
                        Component.translatable("message.ancient_arcana.grimoire_mana_required", AncientGrimoireItem.REQUIRED_MANA)
                                .withStyle(ChatFormatting.RED),
                        true
                );
                return;
            }

            // Deduct 1,000 mana and sync immediately
            magicData.setMana(Math.max(0.0F, magicData.getMana() - AncientGrimoireItem.REQUIRED_MANA));
            PacketDistributor.sendToPlayer(player, new SyncManaPacket(magicData));

            // Consume the Ancient Grimoire (even in creative if survival, standard shrink in survival)
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }

            // Permanently unlock the spell
            magicData.getSyncedData().learnSpell(spell, true);

            // Disintegration ritual SFX & world particles
            ServerLevel level = player.serverLevel();
            level.playSound(null, player.blockPosition(), ModSounds.GRIMOIRE_DISINTEGRATE.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            DustParticleOptions indigo = new DustParticleOptions(new Vector3f(0.28F, 0.24F, 0.72F), 1.3F);
            DustParticleOptions gold = new DustParticleOptions(new Vector3f(0.85F, 0.70F, 0.22F), 1.1F);
            DustParticleOptions cyan = new DustParticleOptions(new Vector3f(0.45F, 0.92F, 1.0F), 1.0F);

            double x = player.getX();
            double y = player.getY() + 1.35D;
            double z = player.getZ();
            level.sendParticles(indigo, x, y, z, 28, 0.5D, 0.45D, 0.5D, 0.04D);
            level.sendParticles(gold, x, y, z, 22, 0.45D, 0.45D, 0.45D, 0.05D);
            level.sendParticles(cyan, x, y, z, 18, 0.4D, 0.4D, 0.4D, 0.06D);
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 16, 0.35D, 0.35D, 0.35D, 0.06D);

            player.displayClientMessage(
                    Component.translatable("message.ancient_arcana.spell_learned", spell.getDisplayName(player))
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
        });
        ctx.get().setPacketHandled(true);
    }
}
