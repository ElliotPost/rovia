package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: what the hotbar shows. A fighter of -1 means not playing. */
public record StatePayload(int fighter, int cooldown1, int cooldown2, int cooldown3, int cooldown4,
                           int meter, boolean carrying) implements CustomPacketPayload {
    public static final StatePayload NONE = new StatePayload(-1, 0, 0, 0, 0, 0, false);
    public static final Type<StatePayload> TYPE = new Type<>(Rovia.id("state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.of(
            (buf, s) -> {
                buf.writeVarInt(s.fighter);
                buf.writeVarInt(s.cooldown1);
                buf.writeVarInt(s.cooldown2);
                buf.writeVarInt(s.cooldown3);
                buf.writeVarInt(s.cooldown4);
                buf.writeVarInt(s.meter);
                buf.writeBoolean(s.carrying);
            },
            buf -> new StatePayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));

    public int cooldown(int slot) {
        return switch (slot) {
            case 0 -> cooldown1;
            case 1 -> cooldown2;
            case 2 -> cooldown3;
            default -> cooldown4;
        };
    }

    @Override
    public Type<StatePayload> type() {
        return TYPE;
    }
}
