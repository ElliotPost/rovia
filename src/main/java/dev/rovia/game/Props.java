package dev.rovia.game;

import com.mojang.math.Transformation;
import dev.rovia.mixin.BlockDisplayInvoker;
import dev.rovia.mixin.DisplayInvoker;
import dev.rovia.mixin.InteractionInvoker;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Block displays and click boxes used as game objects. They are rebuilt each time, never kept. */
public final class Props {
    private static final String TAG = "rovia_prop";
    private static final Set<UUID> LIVE = new HashSet<>();

    /** A scaled block centred on x and z, its base raised by "up". */
    static Display.BlockDisplay block(ServerLevel level, Vec3 pos, Block block, float up, float w, float h, float d) {
        Display.BlockDisplay display = EntityType.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        ((BlockDisplayInvoker) display).rovia$setBlockState(block.defaultBlockState());
        ((DisplayInvoker) display).rovia$setTransformation(new Transformation(
                new Vector3f(-w / 2, up, -d / 2), new Quaternionf(), new Vector3f(w, h, d), new Quaternionf()));
        ((DisplayInvoker) display).rovia$setMoveSmoothing(3);
        display.setPos(pos);
        return add(level, display);
    }

    static Interaction clickBox(ServerLevel level, Vec3 pos, float width, float height) {
        Interaction box = EntityType.INTERACTION.create(level, EntitySpawnReason.TRIGGERED);
        ((InteractionInvoker) box).rovia$setWidth(width);
        ((InteractionInvoker) box).rovia$setHeight(height);
        box.setPos(pos);
        return add(level, box);
    }

    /** Tracks an entity made elsewhere, so it is cleaned up like any prop. */
    static <T extends Entity> T adopt(ServerLevel level, T entity) {
        return add(level, entity);
    }

    private static <T extends Entity> T add(ServerLevel level, T entity) {
        entity.addTag(TAG);
        LIVE.add(entity.getUUID());
        level.addFreshEntity(entity);
        return entity;
    }

    /** A prop saved with its chunk and loaded again is a leftover. */
    public static boolean isStale(Entity entity) {
        return entity.getTags().contains(TAG) && !LIVE.contains(entity.getUUID());
    }

    /** Drops a prop for good: if its chunk was unloaded, the copy in there is removed when it loads. */
    static void discard(Entity entity) {
        LIVE.remove(entity.getUUID());
        entity.discard();
    }

    static void forgetAll() {
        LIVE.clear();
    }

    private Props() {}
}
