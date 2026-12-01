package com.ancientarcana.network.packet;

import com.ancientarcana.data.PlayerAncientData;
import com.ancientarcana.data.VoiceProfile;
import com.ancientarcana.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetVoiceProfilePacket {
    private final VoiceProfile profile;

    public SetVoiceProfilePacket(VoiceProfile profile) {
        this.profile = profile;
    }

    public static void encode(SetVoiceProfilePacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.profile);
    }

    public static SetVoiceProfilePacket decode(FriendlyByteBuf buf) {
        return new SetVoiceProfilePacket(buf.readEnum(VoiceProfile.class));
    }

    public static void handle(SetVoiceProfilePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) {
            ctx.get().setPacketHandled(true);
            return;
        }
        ctx.get().enqueueWork(() -> {
            PlayerAncientData.setVoiceProfile(player, msg.profile);
            ModNetwork.sendToPlayer(player, new SyncVoiceProfilePacket(msg.profile));
            player.displayClientMessage(
                    Component.translatable("message.ancient_arcana.voice_updated",
                            Component.translatable("gui.ancient_arcana.voice." + msg.profile.getId()))
                            .withStyle(ChatFormatting.GOLD),
                    true
            );
        });
        ctx.get().setPacketHandled(true);
    }
}
