package dev.rovia;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.rovia.game.Battlegrounds;
import dev.rovia.game.Fighter;
import dev.rovia.net.ActionPayload;
import java.util.Locale;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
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
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE,
                (payload, context) -> Battlegrounds.act(context.player(), payload.action()));

        // Fighters' punches are replaced by the combo; the client passes so the server hears them.
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (player instanceof ServerPlayer attacker && Battlegrounds.isFighter(attacker)
                    && entity instanceof LivingEntity target) {
                Battlegrounds.punch(attacker, target);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(Battlegrounds::tick);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (Battlegrounds.isFighter(newPlayer)) {
                Battlegrounds.sendToArena(newPlayer);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Battlegrounds.clear());

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> join = Commands.literal("join");
            for (Fighter fighter : Fighter.values()) {
                join.then(Commands.literal(fighter.name().toLowerCase(Locale.ROOT)).executes(context -> {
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
                                        player.blockPosition().above(40));
                                return 1;
                            })));
        });
    }
}
