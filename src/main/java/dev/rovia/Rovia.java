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
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !Panel.isInCutscene(entity));
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE,
                (payload, context) -> Battlegrounds.act(context.player(), payload.action()));

        // Fighters' punches are replaced by the combo; the client passes so the server hears them.
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (player instanceof ServerPlayer attacker && Battlegrounds.isFighter(attacker)
                    && entity instanceof LivingEntity target) {
                Battlegrounds.punch(attacker, target);
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer grabber && TrashCans.grab(grabber, entity)) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) ->
                player instanceof ServerPlayer grabber && TrashCans.grab(grabber, entity)
                        ? InteractionResult.SUCCESS : InteractionResult.PASS);

        // Fighters can't dig up the arena or build with whatever they carry.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                Battlegrounds.isFighter(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hitResult) ->
                Battlegrounds.isFighter(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, level, hand) ->
                Battlegrounds.isFighter(player) ? InteractionResult.FAIL : InteractionResult.PASS);

        ServerTickEvents.END_SERVER_TICK.register(Battlegrounds::tick);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (Battlegrounds.isFighter(newPlayer)) {
                Battlegrounds.sendToArena(newPlayer);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            TrashCans.clear();
            Panel.clear();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Battlegrounds.clear());

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> join = Commands.literal("join");
            for (Fighter fighter : Fighter.values()) {
                join.then(Commands.literal(fighter.name().toLowerCase(Locale.ROOT))
                        .requires(source -> fighter != Fighter.PANEL || source.getPlayer() == null
                                || Panel.mayUse(source.getPlayer()))
                        .executes(context -> {
                    Battlegrounds.join(context.getSource().getPlayerOrException(), fighter);
                    return 1;
                }));
            }
            dispatcher.register(Commands.literal("rovia")
                    .then(join)
                    .then(Commands.literal("leave").executes(context -> {
                        Battlegrounds.leave(context.getSource().getPlayerOrException());
                        return 1;
                    }))
                    .then(Commands.literal("arena")
                            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                            .executes(context -> {
                                ServerPlayer player = context.getSource().getPlayerOrException();
                                Battlegrounds.buildArena(context.getSource().getLevel(),
                                        player.blockPosition().atY(Math.min(player.getBlockY() + 40,
                                                context.getSource().getLevel().getMaxY() - 40)));
                                return 1;
                            })));
        });
    }
}
