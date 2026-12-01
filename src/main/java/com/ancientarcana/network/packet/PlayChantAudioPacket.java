package com.ancientarcana.network.packet;

import com.ancientarcana.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class PlayChantAudioPacket {
    private final int entityId;
    private final ResourceLocation soundId;
    private final float volume;
    private final boolean stopOnly;

    public PlayChantAudioPacket(int entityId, ResourceLocation soundId, float volume, boolean stopOnly) {
        this.entityId = entityId;
        this.soundId = soundId;
        this.volume = volume;
        this.stopOnly = stopOnly;
    }

    public static PlayChantAudioPacket play(int entityId, ResourceLocation soundId, float volume) {
        return new PlayChantAudioPacket(entityId, soundId, volume, false);
    }

    public static PlayChantAudioPacket stop(int entityId) {
        return new PlayChantAudioPacket(entityId, new ResourceLocation("ancient_arcana", "none"), 0.0F, true);
    }

    public static void encode(PlayChantAudioPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.entityId);
        buf.writeResourceLocation(msg.soundId);
        buf.writeFloat(msg.volume);
        buf.writeBoolean(msg.stopOnly);
    }

    public static PlayChantAudioPacket decode(FriendlyByteBuf buf) {
        return new PlayChantAudioPacket(buf.readInt(), buf.readResourceLocation(), buf.readFloat(), buf.readBoolean());
    }

    public static void handle(PlayChantAudioPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        ClientPacketHandler.handleChantAudio(msg.entityId, msg.soundId, msg.volume, msg.stopOnly))
        );
        ctx.get().setPacketHandled(true);
    }
}
