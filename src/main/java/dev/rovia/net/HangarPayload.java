package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: what the player owns and wears, to show in the hangar screen. */
public record HangarPayload(int loadout, long owned, long scrap, boolean open) implements CustomPacketPayload {
    public static final Type<HangarPayload> TYPE = new Type<>(Rovia.id("hangar"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HangarPayload> CODEC = StreamCodec.of(
            (buf, h) -> {
                buf.writeVarInt(h.loadout);
                buf.writeLong(h.owned);
                buf.writeVarLong(h.scrap);
                buf.writeBoolean(h.open);
            },
            buf -> new HangarPayload(buf.readVarInt(), buf.readLong(), buf.readVarLong(), buf.readBoolean()));

    @Override
    public Type<HangarPayload> type() {
        return TYPE;
    }
}
