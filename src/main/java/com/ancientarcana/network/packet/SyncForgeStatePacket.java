package com.ancientarcana.network.packet;

import com.ancientarcana.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SyncForgeStatePacket {
    private final boolean active;
    private final int ticksRemaining;
    private final int totalTicks;
    private final String label;

    public SyncForgeStatePacket(boolean active, int ticksRemaining, int totalTicks, String label) {
        this.active = active;
        this.ticksRemaining = ticksRemaining;
        this.totalTicks = totalTicks;
        this.label = label == null ? "" : label;
    }

    public static void encode(SyncForgeStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.active);
        buf.writeInt(msg.ticksRemaining);
        buf.writeInt(msg.totalTicks);
        buf.writeUtf(msg.label);
    }

    public static SyncForgeStatePacket decode(FriendlyByteBuf buf) {
        return new SyncForgeStatePacket(buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readUtf());
    }

    public static void handle(SyncForgeStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        ClientPacketHandler.handleSyncForgeState(msg.active, msg.ticksRemaining, msg.totalTicks, msg.label))
        );
        ctx.get().setPacketHandled(true);
    }
}
