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
        Blocks.GREEN_CONCRETE, Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GRAY_CONCRETE,
        Blocks.YELLOW_CONCRETE, Blocks.PURPLE_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.BLACK_CONCRETE
    };
    private static final Block TRIM = Blocks.POLISHED_DEEPSLATE;
    private static final Block ACCENT = Blocks.ORANGE_CONCRETE;
    private static final Block GLASS = Blocks.LIGHT_BLUE_STAINED_GLASS;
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

    /** The sensor pod that rides on the canopy roof and turns with the pilot's aim. */
    private static void head(Draw draw, MechPayload mech, Block paint) {
        draw.box(TRIM, -2, -8, -1, 4, 3, 3);
        if (damage(mech, HEAD) == 3) {
            draw.glow().box(Blocks.REDSTONE_BLOCK, -1.5f, -10, -0.5f, 1, 2, 1);
            draw.glow().box(Blocks.GOLD_BLOCK, 0.5f, -9.5f, 0.5f, 1, 1.5f, 1);
            return;
        }
        Block plate = plating(mech, HEAD, paint);
        draw.box(plate, -4, -12, -3, 8, 4, 6);
        draw.glow().box(Blocks.SEA_LANTERN, -2.5f, -11, -3.5f, 5, 1.5f, 1);
        switch (mech.part(HEAD)) {
            case 1 -> draw.box(ACCENT, -5, -12.8f, -3.5f, 10, 1.2f, 7);
            case 2 -> {
                draw.box(plate, -0.7f, -16, -1, 1.4f, 4, 4);
                draw.glow().box(Blocks.REDSTONE_BLOCK, -0.6f, -17, 0, 1.2f, 1.2f, 1.2f);
            }
            default -> draw.box(STEEL, 3, -16, 1, 0.8f, 5, 0.8f);
        }
        scars(draw, mech, HEAD, -3, -10, -3.6f);
    }

    /** A cockpit you can see into: plate behind and around, glass in front, the pilot between. */
    private static void torso(Draw draw, MechPayload mech, Block paint) {
        Block plate = plating(mech, CORE, paint);
        float bulk = mech.part(CORE) == 2 ? 1.5f : mech.part(CORE) == 1 ? -0.5f : 0;
        float half = 7 + bulk;
        draw.box(plate, -half, -5, 1, half * 2, 14, 5);
        draw.box(plate, -half, -6.5f, -6, half * 2, 2, 12);
        draw.box(plate, -half, 7.5f, -6.5f, half * 2, 3, 12.5f);
        draw.box(plate, -half, -4.5f, -6, 2.2f, 12, 7);
        draw.box(plate, half - 2.2f, -4.5f, -6, 2.2f, 12, 7);
        // The pilot at the controls.
        draw.box(Blocks.SMOOTH_SANDSTONE, -2, -2, -2.5f, 4, 4, 3.5f);
        draw.glow().box(Blocks.COAL_BLOCK, -1.4f, -1, -2.8f, 0.8f, 0.8f, 0.4f);
        draw.glow().box(Blocks.COAL_BLOCK, 0.6f, -1, -2.8f, 0.8f, 0.8f, 0.4f);
        draw.box(ACCENT, -2.8f, 2, -2, 5.6f, 4, 3);
        draw.box(TRIM, -3.5f, 4.5f, -5, 7, 1.2f, 2);
        draw.box(GLASS, -half + 2.2f, -4.5f, -6.2f, half * 2 - 4.4f, 12, 0.5f);
        // Canopy rim, headlights and a hazard band under them.
        draw.box(TRIM, -half + 1.6f, -5, -6.8f, half * 2 - 3.2f, 1, 1);
        draw.box(TRIM, -half + 1.6f, 7, -6.8f, half * 2 - 3.2f, 1, 1);
        draw.glow().box(Blocks.SEA_LANTERN, -half + 1, 8.3f, -7, 3, 1.4f, 1);
        draw.glow().box(Blocks.SEA_LANTERN, half - 4, 8.3f, -7, 3, 1.4f, 1);
        draw.box(ACCENT, -2, 8.3f, -7, 4, 1.4f, 1);
        draw.box(STEEL, -4, 10.5f, -3, 8, 2.5f, 6);
        switch (mech.part(SYSTEM)) {
            case 1 -> {
                draw.box(STEEL, -half - 0.5f, -6, 6, half * 2 + 1, 15, 1.5f);
                draw.box(ACCENT, -half, 2, -7, half * 2, 1.4f, 0.6f);
            }
            case 2 -> {
                draw.box(TRIM, -4, -3, 6, 8, 9, 3);
                draw.glow().box(Blocks.EMERALD_BLOCK, -2.5f, -1, 8.6f, 5, 5, 1);
            }
            default -> {
                for (float x : new float[] {-6.5f, 1.5f}) {
                    draw.box(TRIM, x, -6, 6, 5, 13, 5);
                    draw.box(ACCENT, x - 0.3f, -3, 5.8f, 5.6f, 1.2f, 5.6f);
                    draw.box(ACCENT, x - 0.3f, 3, 5.8f, 5.6f, 1.2f, 5.6f);
                    draw.glow().box(Blocks.SHROOMLIGHT, x + 1.2f, 7, 7.2f, 2.6f, 1.2f, 2.6f);
                }
            }
        }
        if (damage(mech, CORE) >= 2) {
            draw.glow().box(Blocks.MAGMA_BLOCK, -half + 2.5f, -3, -6.5f, 2, 5, 0.4f);
        }
        scars(draw, mech, CORE, -half + 0.2f, 2, -6.6f);
    }

    /** side is -1 for the right arm (model -x) and 1 for the left. */
    private static void arm(Draw draw, MechPayload mech, Block paint, int slot, int side) {
        // Mirrors a box described for the left arm onto either side.
        java.util.function.BiConsumer<Block, float[]> box = (block, b) ->
                draw.box(block, side > 0 ? b[0] : -b[0] - b[3], b[1], b[2], b[3], b[4], b[5]);
        box.accept(TRIM, new float[] {1.5f, -2.5f, -2.5f, 3, 5, 5});
        if (damage(mech, slot) == 3) {
            draw.glow().box(Blocks.MAGMA_BLOCK, side > 0 ? 4.5f : -5.5f, -1.5f, -1.5f, 1, 3, 3);
            draw.glow().box(Blocks.REDSTONE_BLOCK, side > 0 ? 4 : -5, 2, 0, 1, 4, 0.6f);
            return;
        }
        Block plate = plating(mech, slot, paint);
        // Each yank leaves the arm hanging a little further from its socket.
        int loose = mech.damage() >> (10 + (slot == LEFT_ARM ? 0 : 2)) & 3;
        draw.pose().pushPose();
        draw.pose().translate(side * loose * 1.4f / 16, loose * 0.8f / 16, 0);
        if (loose > 0) {
            draw.glow().box(Blocks.REDSTONE_BLOCK, side > 0 ? 3.5f : -4.5f - loose, 0, -0.5f, 1 + loose, 0.8f, 0.8f);
        }
        box.accept(plate, new float[] {3.5f, -6, -4, 7, 7, 8});
        box.accept(ACCENT, new float[] {3.3f, -4, -4.3f, 7.4f, 1.2f, 8.6f});
        box.accept(STEEL, new float[] {5.5f, 1, -1.5f, 3, 5, 3});
        box.accept(plate, new float[] {4, 4.5f, -3.5f, 6, 8, 7});
        switch (mech.part(slot)) {
            case 1 -> {
                box.accept(TRIM, new float[] {5, 12, -2.5f, 4, 3, 5});
                draw.glow().box(Blocks.DIAMOND_BLOCK, side > 0 ? 6.5f : -7.5f, 13, -5, 1, 12, 3);
            }
            case 2 -> {
                box.accept(TRIM, new float[] {4.5f, 12, -2.5f, 5, 9, 5});
                draw.glow().box(Blocks.SEA_LANTERN, side > 0 ? 5.8f : -8.2f, 20.6f, -1.2f, 2.4f, 1, 2.4f);
            }
            case 3 -> {
                box.accept(TRIM, new float[] {4.5f, 12, -3, 5, 3, 6});
                for (float z : new float[] {-3, -0.6f, 1.8f}) {
                    box.accept(STEEL, new float[] {6, 14, z, 1.4f, 6, 1.4f});
                    box.accept(Blocks.GOLD_BLOCK, new float[] {5, 19, z, 2.2f, 1.4f, 1.4f});
                }
            }
            default -> {
                // A heavy fist: palm, three fingers and a thumb.
                box.accept(TRIM, new float[] {3.6f, 12, -3.5f, 6.8f, 4, 7});
                for (float z : new float[] {-3.5f, -1, 1.5f}) {
                    box.accept(TRIM, new float[] {7.5f, 15.5f, z, 2.9f, 3.5f, 2});
                    box.accept(STEEL, new float[] {5, 18, z, 3, 1.5f, 2});
                }
                box.accept(TRIM, new float[] {3.6f, 15.5f, -1.5f, 2, 3, 3});
            }
        }
        scars(draw, mech, slot, side > 0 ? 4 : -9, -3, -4.4f);
        draw.pose().popPose();
    }

    /** Thick walker legs: a thigh leaning back, a shin coming forward and a broad pad. */
    private static void leg(Draw draw, MechPayload mech, Block paint) {
        Block plate = plating(mech, LEGS, paint);
        float wide = mech.part(LEGS) == 2 ? 1 : mech.part(LEGS) == 1 ? -0.6f : 0;
        draw.box(TRIM, -2, -1, -2, 4, 3, 4);
        draw.box(plate, -2.8f - wide / 2, 0.5f, -1, 5.6f + wide, 4.5f, 5);
        draw.box(TRIM, -2.2f, 4.5f, 0.5f, 4.4f, 2.5f, 4);
        draw.box(plate, -2.6f - wide / 2, 5.5f, -2.5f, 5.2f + wide, 4.5f, 4.5f);
        draw.box(ACCENT, -2.8f - wide / 2, 6.5f, -3, 5.6f + wide, 1.2f, 1);
        draw.box(STEEL, -0.7f, 3, 4.2f, 1.4f, 7, 1);
        draw.box(TRIM, -3.4f - wide / 2, 10, -5, 6.8f + wide, 2, 8.5f);
        draw.box(STEEL, -3, 10.6f, -6, 2, 1.4f, 1.5f);
        draw.box(STEEL, 1, 10.6f, -6, 2, 1.4f, 1.5f);
        scars(draw, mech, LEGS, -2, 2, -1.4f);
    }

    /**
     * The pilot's own arm as seen from the cockpit, drawn in view space: x right, y up and
     * negative z away. "punch" runs from 0 to 1 and back to 0 over a swing.
     */
    static void viewArm(PoseStack pose, SubmitNodeCollector out, int light, MechPayload mech, int slot,
                        float punch) {
        int side = slot == LEFT_ARM ? -1 : 1;
        Draw draw = new Draw(pose, out, light);
        if (damage(mech, slot) == 3) {
            draw.glow().box(Blocks.MAGMA_BLOCK, side * 15 - 1, -13, -20, 2, 2, 2);
            return;
        }
        Block plate = plating(mech, slot, PAINTS[mech.part(PAINT)]);
        int loose = mech.damage() >> (10 + (slot == LEFT_ARM ? 0 : 2)) & 3;
        pose.pushPose();
        pose.translate(side * (0.74f + loose * 0.07f - punch * 0.3f), -0.52f - loose * 0.04f + punch * 0.15f,
                -1.15f - punch * 0.65f);
        draw.box(plate, -3, -3, 0, 6, 6, 11);
        draw.box(ACCENT, -3.2f, -3.2f, 3, 6.4f, 6.4f, 1.4f);
        draw.box(STEEL, -1.5f, -1.5f, -2, 3, 3, 2.5f);
        switch (mech.part(slot)) {
            case 1 -> {
                draw.box(TRIM, -2.5f, -2.5f, -4, 5, 5, 2.5f);
                draw.glow().box(Blocks.DIAMOND_BLOCK, -0.5f, -1.5f, -16, 1, 3, 12);
            }
            case 2 -> {
                draw.box(TRIM, -2.5f, -2.5f, -10, 5, 5, 8);
                draw.glow().box(Blocks.SEA_LANTERN, -1.2f, -1.2f, -10.4f, 2.4f, 2.4f, 0.6f);
            }
            case 3 -> {
                draw.box(TRIM, -3, -2, -5, 6, 4, 3);
                for (float x : new float[] {-3, -0.7f, 1.6f}) {
                    draw.box(STEEL, x, -0.7f, -11, 1.4f, 1.4f, 6);
                    draw.box(Blocks.GOLD_BLOCK, x, -2.2f, -11, 1.4f, 2, 1.4f);
                }
            }
            default -> {
                draw.box(TRIM, -3.4f, -3.4f, -6, 6.8f, 6.8f, 4);
                for (float x : new float[] {-3.4f, -1, 1.4f}) {
                    draw.box(TRIM, x, 0.4f, -8.5f, 2, 3, 2.5f);
                    draw.box(STEEL, x, -1.6f, -8.5f, 2, 2, 2.5f);
                }
            }
        }
        scars(draw, mech, slot, -2, 3.2f, 6);
        pose.popPose();
    }
}
