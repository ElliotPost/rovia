package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: how to draw one mech. A loadout of -1 means it is no longer a mech. */
public record MechPayload(int entityId, int loadout, int damage) implements CustomPacketPayload {
    public static final Type<MechPayload> TYPE = new Type<>(Rovia.id("mech"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MechPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MechPayload::entityId,
            ByteBufCodecs.VAR_INT, MechPayload::loadout,
            ByteBufCodecs.VAR_INT, MechPayload::damage,
            MechPayload::new);

    /** Three bits per slot. */
    public static int pack(int[] loadout) {
        int packed = 0;
        for (int slot = 0; slot < loadout.length; slot++) {
            packed |= loadout[slot] << (slot * 3);
        }
        return packed;
    }

    public int part(int slot) {
        return loadout >> (slot * 3) & 7;
    }

    @Override
    public Type<MechPayload> type() {
        return TYPE;
    }
}
