package dev.rovia;

import dev.rovia.game.Battlegrounds;
import dev.rovia.game.Panel;
import dev.rovia.game.TrashCans;
import dev.rovia.net.ActionPayload;
import dev.rovia.net.AnimationPayload;
import dev.rovia.net.StatePayload;
import dev.rovia.net.JoinPayload;
import dev.rovia.net.EternalPayload;
import dev.rovia.game.Eternal;
import dev.rovia.game.LanternHalls;
import dev.rovia.game.GameBook;
import dev.rovia.net.MechPayload;
import dev.rovia.net.HangarPayload;
import dev.rovia.game.MechBattles;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import dev.rovia.game.SaveData;
import dev.rovia.game.Games;
import dev.rovia.game.EggHeist;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;

public final class Rovia implements ModInitializer {
    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("rovia", path);
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(ActionPayload.TYPE, ActionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(StatePayload.TYPE, StatePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(AnimationPayload.TYPE, AnimationPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(EternalPayload.TYPE, EternalPayload.CODEC);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !Panel.isInCutscene(entity) && !Eternal.in(entity) && !EggHeist.isPlaying(entity)
                        && !MechBattles.isMech(entity) && !LanternHalls.isPlaying(entity)
                        && !dev.rovia.game.Mystery.isPlaying(entity) && !dev.rovia.game.Mystery.isGuest(entity)
                        && !dev.rovia.game.Disasters.isPlaying(entity) && !dev.rovia.game.Lobby.isPlaying(entity)
                        && !dev.rovia.game.Driftworks.isPlaying(entity)
                        && !Games.isMiniPlayer(entity) && !Games.isMiniBot(entity));
        PayloadTypeRegistry.playS2C().register(MechPayload.TYPE, MechPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HangarPayload.TYPE, HangarPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(JoinPayload.TYPE, JoinPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(JoinPayload.TYPE,
                (payload, context) -> Games.join(context.player(), payload.game(), payload.fighter()));
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE,
                (payload, context) -> {
                    if (payload.action() >= ActionPayload.MECH_LEFT) {
                        MechBattles.act(context.player(), payload.action());
                    } else {
                        Battlegrounds.act(context.player(), payload.action());
                    }
                });

        // Punches and clicks belong to whichever game the player is in; anything else is vanilla.
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (player instanceof ServerPlayer attacker) {
                if (MechBattles.isPilot(attacker)) {
                    return InteractionResult.SUCCESS;
                }
                if (Battlegrounds.isFighter(attacker) && entity instanceof LivingEntity target) {
                    Battlegrounds.punch(attacker, target);
                    return InteractionResult.SUCCESS;
                }
                if (Games.isMiniPlayer(attacker)) {
                    Games.miniClick(attacker, entity, true);
                    return InteractionResult.SUCCESS;
                }
                if (dev.rovia.game.Driftworks.click(attacker, entity)) {
                    return InteractionResult.SUCCESS;
                }
                if (dev.rovia.game.Mystery.punch(attacker, entity)) {
                    return InteractionResult.SUCCESS;
                }
                if (LanternHalls.click(attacker, entity) || TrashCans.grab(attacker, entity) || EggHeist.click(attacker, entity, attacker.isShiftKeyDown())
                        || EggHeist.punch(attacker, entity)) {
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) ->
                player instanceof ServerPlayer clicker && hand == InteractionHand.MAIN_HAND
                        && (Games.miniClick(clicker, entity, false) || TrashCans.grab(clicker, entity) || LanternHalls.click(clicker, entity)
                                || dev.rovia.game.Driftworks.click(clicker, entity)
                                || EggHeist.click(clicker, entity, clicker.isShiftKeyDown()))
                        ? InteractionResult.SUCCESS : InteractionResult.PASS);

        // Players in a game can't dig up the map or build with whatever they carry.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            // On the client success sends the click on; the raft builder handles it on the server.
            if (dev.rovia.game.Driftworks.isPlaying(player)) {
                if (player instanceof ServerPlayer builder) {
                    dev.rovia.game.Driftworks.remove(builder, pos);
                }
                return InteractionResult.SUCCESS;
            }
            // Success again, so the punch reaches the server, which may be a tree to chop.
            if (Games.isMiniPlayer(player)) {
                if (player instanceof ServerPlayer chopper) {
                    Games.miniHit(chopper, pos);
                }
                return InteractionResult.SUCCESS;
            }
            return Games.isPlaying(player) ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        // The book is left to the client, which opens the game list.
        UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
            if (dev.rovia.game.Driftworks.isPlaying(player)
                    && GameBook.isWeapon(player.getItemInHand(hand))) {
                if (player instanceof ServerPlayer builder) {
                    dev.rovia.game.Driftworks.place(builder, hitResult.getBlockPos(), hitResult.getDirection());
                }
                return InteractionResult.SUCCESS;
            }
            // Book and weapons act through item use, so a block in the way doesn't matter.
            if (GameBook.locked(player.getItemInHand(hand))) {
                return InteractionResult.PASS;
            }
            // Success on the client sends the click to the server, which decides about the door.
            if (level.isClientSide() && Games.isPlaying(player)
                    && level.getBlockState(hitResult.getBlockPos()).is(Blocks.DARK_OAK_DOOR)) {
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer opener && LanternHalls.useDoor(opener, hitResult.getBlockPos())) {
                return InteractionResult.SUCCESS;
            }
            return Games.isPlaying(player) ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (GameBook.isWeapon(player.getItemInHand(hand))) {
                // Success on the client sends the click to the server, which fires the weapon.
                if (player instanceof ServerPlayer shooter) {
                    dev.rovia.game.Mystery.useWeapon(shooter);
                    Games.miniUse(shooter);
                }
                return InteractionResult.SUCCESS;
            }
            return Games.isPlaying(player) && !GameBook.is(player.getItemInHand(hand))
                    ? InteractionResult.FAIL : InteractionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(Games::tick);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> Games.onEntityLoad(entity));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> Games.respawn(newPlayer));
        ServerLifecycleEvents.SERVER_STARTED.register(SaveData::load);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> Games.resume(handler.player)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> Games.stop(handler.player)));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Games.shutdown());

        // Games are joined from the book; leaving is the one command.
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
                dispatcher.register(Commands.literal("rovia")
                        .then(Commands.literal("leave").executes(context -> {
                            Games.leave(context.getSource().getPlayerOrException());
                            return 1;
                        }))));
    }
}
