package dev.dragonphone;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class Net {
    /** Phone to server: what the player wants to do. */
    public record ToServer(String action, String target, String text) implements CustomPacketPayload {
        public static final Type<ToServer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("dragonphone", "to_server"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToServer> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ToServer::action,
                ByteBufCodecs.STRING_UTF8, ToServer::target,
                ByteBufCodecs.STRING_UTF8, ToServer::text,
                ToServer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to phone: something happened. */
    public record ToClient(String event, String other, String text) implements CustomPacketPayload {
        public static final Type<ToClient> TYPE = new Type<>(Identifier.fromNamespaceAndPath("dragonphone", "to_client"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToClient> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ToClient::event,
                ByteBufCodecs.STRING_UTF8, ToClient::other,
                ByteBufCodecs.STRING_UTF8, ToClient::text,
                ToClient::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
