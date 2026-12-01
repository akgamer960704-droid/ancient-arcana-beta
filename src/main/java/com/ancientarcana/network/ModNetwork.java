package com.ancientarcana.network;

import com.ancientarcana.AncientArcana;
import com.ancientarcana.network.packet.LearnAncientSpellPacket;
import com.ancientarcana.network.packet.OpenAncientGrimoirePacket;
import com.ancientarcana.network.packet.OpenVoiceSelectPacket;
import com.ancientarcana.network.packet.PlayChantAudioPacket;
import com.ancientarcana.network.packet.SetVoiceProfilePacket;
import com.ancientarcana.network.packet.SyncForgeStatePacket;
import com.ancientarcana.network.packet.SyncRitualLockPacket;
import com.ancientarcana.network.packet.SyncVoiceProfilePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public class ModNetwork {
    private static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            AncientArcana.id("main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int packetId = 0;

    private static int nextId() {
        return packetId++;
    }

    public static void register() {
        CHANNEL.messageBuilder(OpenAncientGrimoirePacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenAncientGrimoirePacket::encode)
                .decoder(OpenAncientGrimoirePacket::decode)
                .consumerMainThread(OpenAncientGrimoirePacket::handle)
                .add();

        CHANNEL.messageBuilder(LearnAncientSpellPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(LearnAncientSpellPacket::encode)
                .decoder(LearnAncientSpellPacket::decode)
                .consumerMainThread(LearnAncientSpellPacket::handle)
                .add();

        CHANNEL.messageBuilder(SyncRitualLockPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncRitualLockPacket::encode)
                .decoder(SyncRitualLockPacket::decode)
                .consumerMainThread(SyncRitualLockPacket::handle)
                .add();

        CHANNEL.messageBuilder(OpenVoiceSelectPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenVoiceSelectPacket::encode)
                .decoder(OpenVoiceSelectPacket::decode)
                .consumerMainThread(OpenVoiceSelectPacket::handle)
                .add();

        CHANNEL.messageBuilder(SetVoiceProfilePacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetVoiceProfilePacket::encode)
                .decoder(SetVoiceProfilePacket::decode)
                .consumerMainThread(SetVoiceProfilePacket::handle)
                .add();

        CHANNEL.messageBuilder(SyncVoiceProfilePacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncVoiceProfilePacket::encode)
                .decoder(SyncVoiceProfilePacket::decode)
                .consumerMainThread(SyncVoiceProfilePacket::handle)
                .add();

        CHANNEL.messageBuilder(PlayChantAudioPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PlayChantAudioPacket::encode)
                .decoder(PlayChantAudioPacket::decode)
                .consumerMainThread(PlayChantAudioPacket::handle)
                .add();

        CHANNEL.messageBuilder(SyncForgeStatePacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncForgeStatePacket::encode)
                .decoder(SyncForgeStatePacket::decode)
                .consumerMainThread(SyncForgeStatePacket::handle)
                .add();
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToTrackingAndSelf(Entity entity, Object packet) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), packet);
    }
}
