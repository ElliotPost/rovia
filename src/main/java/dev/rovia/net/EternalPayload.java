package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: whether Eternal Mode is switched on, for the button in the game book. */
public record EternalPayload(boolean on) implements CustomPacketPayload {
    public static final Type<EternalPayload> TYPE = new Type<>(Rovia.id("eternal"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EternalPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, EternalPayload::on,
            EternalPayload::new);

    @Override
    public Type<EternalPayload> type() {
        return TYPE;
    }
}
