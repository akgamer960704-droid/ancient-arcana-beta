package com.ancientarcana.item;

import com.ancientarcana.network.ModNetwork;
import com.ancientarcana.network.packet.OpenAncientGrimoirePacket;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class AncientGrimoireItem extends Item {
    public static final int REQUIRED_MANA = 1000;

    public AncientGrimoireItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            double maxMana = serverPlayer.getAttributeValue(AttributeRegistry.MAX_MANA.get());
            if (maxMana < REQUIRED_MANA) {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.ancient_arcana.grimoire_max_mana_required", REQUIRED_MANA)
                                .withStyle(ChatFormatting.RED),
                        true
                );
                return InteractionResultHolder.fail(stack);
            }

            MagicData magicData = MagicData.getPlayerMagicData(serverPlayer);
            if (magicData.getMana() < REQUIRED_MANA) {
                serverPlayer.displayClientMessage(
                        Component.translatable("message.ancient_arcana.grimoire_mana_required", REQUIRED_MANA)
                                .withStyle(ChatFormatting.RED),
                        true
                );
                return InteractionResultHolder.fail(stack);
            }

            ModNetwork.sendToPlayer(serverPlayer, new OpenAncientGrimoirePacket(hand));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.ancient_arcana.ancient_grimoire.line1")
                .withStyle(Style.EMPTY.withColor(0x9FA8DA)));
        tooltip.add(Component.translatable("tooltip.ancient_arcana.ancient_grimoire.mana_req", REQUIRED_MANA)
                .withStyle(Style.EMPTY.withColor(0xD4AF37)));
    }
}
