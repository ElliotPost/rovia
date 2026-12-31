package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: this entity has started an animation. */
public record AnimationPayload(int entityId, int animation) implements CustomPacketPayload {
    public static final Type<AnimationPayload> TYPE = new Type<>(Rovia.id("animation"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AnimationPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AnimationPayload::entityId,
            ByteBufCodecs.VAR_INT, AnimationPayload::animation,
            AnimationPayload::new);

    @Override
    public Type<AnimationPayload> type() {
        return TYPE;
    }
}
