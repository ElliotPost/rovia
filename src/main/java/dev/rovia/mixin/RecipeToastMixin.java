package dev.rovia.mixin;

import dev.rovia.game.Games;
import java.util.Collection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Picking up a game's blocks shouldn't pop up recipes in the middle of a round. */
@Mixin(ServerRecipeBook.class)
public abstract class RecipeToastMixin {
    @Inject(method = "addRecipes", at = @At("HEAD"), cancellable = true)
    private void rovia$quietInGames(Collection<RecipeHolder<?>> recipes, ServerPlayer player,
                                    CallbackInfoReturnable<Integer> cir) {
        if (Games.isPlaying(player)) {
            cir.setReturnValue(0);
        }
    }
}
