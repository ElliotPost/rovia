package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: a game picked from the book or the hub. Fighter is -1 for "the last one". */
public record JoinPayload(String game, int fighter) implements CustomPacketPayload {
    public static final Type<JoinPayload> TYPE = new Type<>(Rovia.id("join"));
    public static final StreamCodec<RegistryFriendlyByteBuf, JoinPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, JoinPayload::game,
            ByteBufCodecs.VAR_INT, JoinPayload::fighter,
            JoinPayload::new);

    @Override
    public Type<JoinPayload> type() {
        return TYPE;
    }
}
