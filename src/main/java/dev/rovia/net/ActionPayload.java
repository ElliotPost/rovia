package dev.rovia.net;

import dev.rovia.Rovia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: a key the player pressed. */
public record ActionPayload(int action) implements CustomPacketPayload {
    /** Actions 0 to 3 are the four moves. */
    public static final int ULTIMATE = 4;
    public static final int DASH = 5;
    public static final int BLOCK_ON = 6;
    public static final int BLOCK_OFF = 7;
    public static final int THROW = 8;
    public static final int MECH_LEFT = 9;
    public static final int MECH_RIGHT = 10;
    public static final int MECH_RIP = 11;
    public static final int MECH_BOOST = 12;
    public static final int MECH_HANGAR = 13;
    /** Choosing a part is this, plus ten times the slot, plus the part number. */
    public static final int MECH_EQUIP = 100;

    public static final Type<ActionPayload> TYPE = new Type<>(Rovia.id("action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ActionPayload::action, ActionPayload::new);

    @Override
    public Type<ActionPayload> type() {
        return TYPE;
    }
}
