package dev.rovia.client;

import static dev.rovia.core.MechParts.*;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rovia.net.MechPayload;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Draws a mech from blocks on the limbs of the (invisible) player model, so it walks and swings
 * with the player. Coordinates are model pixels from each limb's joint; negative y is up and
 * negative z is forward.
 */
final class MechLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Block[] PAINTS = {
        Blocks.GRAY_CONCRETE, Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GREEN_CONCRETE,
        Blocks.YELLOW_CONCRETE, Blocks.PURPLE_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.BLACK_CONCRETE
    };
    private static final Block TRIM = Blocks.POLISHED_DEEPSLATE;
    private static final Block STEEL = Blocks.IRON_BLOCK;

    private record Draw(PoseStack pose, SubmitNodeCollector out, int light) {
        void box(Block block, float x, float y, float z, float w, float h, float d) {
            pose.pushPose();
            pose.translate(x / 16f, y / 16f, z / 16f);
            pose.scale(w / 16f, h / 16f, d / 16f);
            out.submitBlock(pose, block.defaultBlockState(), light, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }

        /** Lights and lenses ignore the dark. */
        Draw glow() {
            return new Draw(pose, out, 0xF000F0);
        }
    }

    MechLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot,
                       float xRot) {
        MechPayload mech = MechClient.mech(state.id);
        if (mech == null) {
            return;
        }
        PlayerModel model = getParentModel();
        Draw draw = new Draw(pose, out, light);
        Block paint = PAINTS[mech.part(PAINT)];

        limb(pose, model.head, () -> head(draw, mech, paint));
        limb(pose, model.body, () -> torso(draw, mech, paint));
        limb(pose, model.rightArm, () -> arm(draw, mech, paint, RIGHT_ARM, -1));
        limb(pose, model.leftArm, () -> arm(draw, mech, paint, LEFT_ARM, 1));
        limb(pose, model.rightLeg, () -> leg(draw, mech, paint));
        limb(pose, model.leftLeg, () -> leg(draw, mech, paint));
    }

    private static void limb(PoseStack pose, ModelPart part, Runnable drawing) {
        pose.pushPose();
        part.translateAndRotate(pose);
        drawing.run();
        pose.popPose();
    }

    /** How hurt a part is: 0 whole to 3 gone. */
    private static int damage(MechPayload mech, int part) {
        return mech.damage() >> (part * 2) & 3;
    }

    /** Scorched plating replaces paint as a part takes damage. */
    private static Block plating(MechPayload mech, int part, Block paint) {
        return switch (damage(mech, part)) {
            case 0, 1 -> paint;
            case 2 -> Blocks.BLACKSTONE;
            default -> Blocks.COAL_BLOCK;
        };
    }

    private static void scars(Draw draw, MechPayload mech, int part, float x, float y, float z) {
        if (damage(mech, part) >= 1) {
            draw.glow().box(Blocks.MAGMA_BLOCK, x, y, z, 2, 1.5f, 0.6f);
        }
        if (damage(mech, part) >= 2) {
            draw.glow().box(Blocks.MAGMA_BLOCK, x + 3, y + 3, z, 1.5f, 3, 0.6f);
        }
    }

    private static void head(Draw draw, MechPayload mech, Block paint) {
        draw.box(TRIM, -2, -2, -2, 4, 2, 4);
        if (damage(mech, HEAD) == 3) {
            // Only sparking wires are left on the neck.
            draw.glow().box(Blocks.REDSTONE_BLOCK, -1.5f, -3.5f, -1, 1, 2, 1);
            draw.glow().box(Blocks.GOLD_BLOCK, 0.5f, -3, 0, 1, 1.5f, 1);
            return;
        }
        Block plate = plating(mech, HEAD, paint);
        draw.box(plate, -4.5f, -9, -4, 9, 7.5f, 9);
        draw.box(TRIM, -5, -5, -4.5f, 10, 3, 3);
        draw.glow().box(Blocks.SEA_LANTERN, -3.5f, -7, -4.7f, 7, 1.6f, 1);
        switch (mech.part(HEAD)) {
            case 1 -> draw.box(TRIM, -5.5f, -10, -4.5f, 11, 2.5f, 10);
            case 2 -> {
                draw.box(plate, -0.8f, -14, -3, 1.6f, 5, 6);
                draw.glow().box(Blocks.REDSTONE_BLOCK, -0.6f, -15, -2.6f, 1.2f, 1.2f, 1.2f);
            }
            default -> {
                draw.box(STEEL, 4.5f, -11, 0, 0.8f, 6, 0.8f);
                draw.box(STEEL, -5.3f, -7, -1, 1, 3, 3);
            }
        }
        scars(draw, mech, HEAD, -3, -5.5f, -4.8f);
    }

    private static void torso(Draw draw, MechPayload mech, Block paint) {
        Block plate = plating(mech, CORE, paint);
        float bulk = mech.part(CORE) == 2 ? 1.8f : mech.part(CORE) == 1 ? -0.8f : 0;
        draw.box(plate, -6 - bulk, -0.5f, -4 - bulk / 2, 12 + bulk * 2, 7.5f, 8 + bulk);
        draw.box(TRIM, -3.5f, 7, -2.5f, 7, 3, 5);
        draw.box(STEEL, -5 - bulk / 2, 9.5f, -3, 10 + bulk, 3, 6);
        draw.glow().box(damage(mech, CORE) >= 2 ? Blocks.MAGMA_BLOCK : Blocks.SEA_LANTERN,
                -2, 1.5f, -4.8f - bulk / 2, 4, 4, 1);
        draw.box(TRIM, -5.5f - bulk, 0.5f, -4.6f - bulk / 2, 2.5f, 5, 1);
        draw.box(TRIM, 3 + bulk, 0.5f, -4.6f - bulk / 2, 2.5f, 5, 1);
        float back = 4 + bulk / 2;
        switch (mech.part(SYSTEM)) {
            case 1 -> {
                draw.box(STEEL, -5, 0, back, 10, 9, 2);
                draw.box(STEEL, -6.5f, 6.5f, -4.8f, 13, 2, 1);
            }
            case 2 -> {
                draw.box(TRIM, -4, 1, back, 8, 7, 3);
                draw.glow().box(Blocks.EMERALD_BLOCK, -2.5f, 2.5f, back + 2.5f, 5, 3, 1);
            }
            default -> {
                for (float x : new float[] {-5, 2}) {
                    draw.box(TRIM, x, -1, back, 3, 8, 3);
                    draw.glow().box(Blocks.SHROOMLIGHT, x + 0.5f, 7, back + 0.5f, 2, 1.5f, 2);
                }
            }
        }
        scars(draw, mech, CORE, -5, 3, -4.9f - bulk / 2);
    }

    /** side is -1 for the right arm (model -x) and 1 for the left. */
    private static void arm(Draw draw, MechPayload mech, Block paint, int slot, int side) {
        // Mirrors a box described for the left arm onto either side.
        java.util.function.BiConsumer<Block, float[]> box = (block, b) ->
                draw.box(block, side > 0 ? b[0] : -b[0] - b[3], b[1], b[2], b[3], b[4], b[5]);
        if (damage(mech, slot) == 3) {
            box.accept(TRIM, new float[] {0, -2, -2, 3, 4, 4});
            draw.glow().box(Blocks.MAGMA_BLOCK, side > 0 ? 3 : -4, -1, -1, 1, 2, 2);
            draw.glow().box(Blocks.REDSTONE_BLOCK, side > 0 ? 2 : -3, 2, 0, 1, 2.5f, 0.6f);
            return;
        }
        Block plate = plating(mech, slot, paint);
        box.accept(plate, new float[] {-0.5f, -4.5f, -4, 7, 5.5f, 8});
        box.accept(TRIM, new float[] {1, 1, -2, 3, 4, 4});
        switch (mech.part(slot)) {
            case 1 -> {
                box.accept(plate, new float[] {0, 4.5f, -2.5f, 5, 5, 5});
                draw.glow().box(Blocks.DIAMOND_BLOCK, side > 0 ? 2 : -3, 8, -3.5f, 1, 13, 3);
            }
            case 2 -> {
                box.accept(plate, new float[] {-0.5f, 4.5f, -3.5f, 6.5f, 6, 7});
                box.accept(TRIM, new float[] {1, 10, -2, 4, 8, 4});
                draw.glow().box(Blocks.SEA_LANTERN, side > 0 ? 2 : -4, 17.6f, -1, 2, 1, 2);
            }
            case 3 -> {
                box.accept(plate, new float[] {0, 4.5f, -2.5f, 5, 6, 5});
                for (float z : new float[] {-3, -0.5f, 2}) {
                    box.accept(STEEL, new float[] {1.5f, 10, z, 1.2f, 5, 1.2f});
                    box.accept(Blocks.GOLD_BLOCK, new float[] {0.5f, 14, z, 2, 1.2f, 1.2f});
                }
            }
            default -> {
                box.accept(plate, new float[] {0, 4.5f, -2.5f, 5, 5, 5});
                box.accept(STEEL, new float[] {-0.8f, 9, -3.5f, 6.6f, 5.5f, 7});
                box.accept(TRIM, new float[] {0, 14, -3, 1.4f, 1, 6});
            }
        }
        scars(draw, mech, slot, side > 0 ? 0.5f : -5.5f, -3, -4.2f);
    }

    private static void leg(Draw draw, MechPayload mech, Block paint) {
        Block plate = plating(mech, LEGS, paint);
        draw.box(TRIM, -1.8f, 0, -1.8f, 3.6f, 6, 3.6f);
        switch (mech.part(LEGS)) {
            case 1 -> {
                draw.box(plate, -2, 1, -2.5f, 4, 4, 5);
                draw.box(plate, -1.8f, 6, -2, 3.6f, 5, 4);
                draw.box(STEEL, -0.8f, 2, 2.4f, 1.6f, 8, 1);
                draw.box(TRIM, -2, 10.5f, -4, 4, 1.5f, 6);
            }
            case 2 -> {
                draw.box(plate, -3, 1, -3, 6, 5, 6);
                draw.box(TRIM, -3, 7, -4.5f, 6, 5, 9);
                draw.box(STEEL, -3.2f, 8.5f, -3.5f, 6.4f, 2, 7);
            }
            default -> {
                draw.box(plate, -2.6f, 1, -2.6f, 5.2f, 4.5f, 5.2f);
                draw.box(plate, -2.4f, 6, -2.8f, 4.8f, 4.5f, 5.4f);
                draw.box(STEEL, -2.8f, 10, -4, 5.6f, 2, 7);
            }
        }
        scars(draw, mech, LEGS, -2, 2, -3);
    }
}
