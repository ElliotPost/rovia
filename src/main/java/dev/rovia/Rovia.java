package dev.rovia;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.rovia.game.Battlegrounds;
import dev.rovia.game.Fighter;
import dev.rovia.game.Panel;
import dev.rovia.game.TrashCans;
import dev.rovia.net.ActionPayload;
import dev.rovia.net.AnimationPayload;
import dev.rovia.net.StatePayload;
import java.util.Locale;
import dev.rovia.net.MechPayload;
import dev.rovia.net.HangarPayload;
import dev.rovia.game.MechBattles;
import net.minecraft.world.InteractionHand;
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
import net.minecraft.commands.CommandSourceStack;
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
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !Panel.isInCutscene(entity) && !EggHeist.isPlaying(entity) && !MechBattles.isMech(entity));
        PayloadTypeRegistry.playS2C().register(MechPayload.TYPE, MechPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HangarPayload.TYPE, HangarPayload.CODEC);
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
                if (TrashCans.grab(attacker, entity) || EggHeist.click(attacker, entity, attacker.isShiftKeyDown())
                        || EggHeist.punch(attacker, entity)) {
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) ->
                player instanceof ServerPlayer clicker && hand == InteractionHand.MAIN_HAND
                        && (TrashCans.grab(clicker, entity)
                                || EggHeist.click(clicker, entity, clicker.isShiftKeyDown()))
                        ? InteractionResult.SUCCESS : InteractionResult.PASS);

        // Players in a game can't dig up the map or build with whatever they carry.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                Games.isPlaying(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hitResult) ->
                Games.isPlaying(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, level, hand) ->
                Games.isPlaying(player) ? InteractionResult.FAIL : InteractionResult.PASS);

        ServerTickEvents.END_SERVER_TICK.register(Games::tick);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> Games.onEntityLoad(entity));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> Games.respawn(newPlayer));
        ServerLifecycleEvents.SERVER_STARTED.register(SaveData::load);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> Games.resume(handler.player)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> Games.stop(handler.player)));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Games.shutdown());

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> arena = Commands.literal("arena").executes(context -> {
                Games.joinArena(context.getSource().getPlayerOrException(), null);
                return 1;
            });
            for (Fighter fighter : Fighter.values()) {
                arena.then(Commands.literal(fighter.name().toLowerCase(Locale.ROOT))
                        .requires(source -> fighter != Fighter.PANEL || source.getPlayer() == null
                                || Panel.mayUse(source.getPlayer()))
                        .executes(context -> {
                            Games.joinArena(context.getSource().getPlayerOrException(), fighter);
                            return 1;
                        }));
            }
            dispatcher.register(Commands.literal("rovia")
                    .then(arena)
                    .then(Commands.literal(Games.HEIST).executes(context -> {
                        Games.joinHeist(context.getSource().getPlayerOrException());
                        return 1;
                    }))
                    .then(Commands.literal(Games.MECH).executes(context -> {
                        Games.joinMech(context.getSource().getPlayerOrException());
                        return 1;
                    }))
                    .then(Commands.literal("leave").executes(context -> {
                        Games.leave(context.getSource().getPlayerOrException());
                        return 1;
                    })));
        });
    }
}
