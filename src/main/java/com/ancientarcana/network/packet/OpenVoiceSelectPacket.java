package com.ancientarcana.network.packet;

import com.ancientarcana.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class OpenVoiceSelectPacket {
    public OpenVoiceSelectPacket() {
    }

    public static void encode(OpenVoiceSelectPacket msg, FriendlyByteBuf buf) {
    }

    public static OpenVoiceSelectPacket decode(FriendlyByteBuf buf) {
        return new OpenVoiceSelectPacket();
    }

    public static void handle(OpenVoiceSelectPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientPacketHandler::openVoiceSelect)
        );
        ctx.get().setPacketHandled(true);
    }
}
