package com.ancientarcana.network.packet;

import com.ancientarcana.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class OpenAncientGrimoirePacket {
    private final InteractionHand hand;

    public OpenAncientGrimoirePacket(InteractionHand hand) {
        this.hand = hand;
    }

    public static void encode(OpenAncientGrimoirePacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.hand);
    }

    public static OpenAncientGrimoirePacket decode(FriendlyByteBuf buf) {
        return new OpenAncientGrimoirePacket(buf.readEnum(InteractionHand.class));
    }

    public static void handle(OpenAncientGrimoirePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.openGrimoire(msg.hand))
        );
        ctx.get().setPacketHandled(true);
    }
}
