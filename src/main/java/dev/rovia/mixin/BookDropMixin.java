package dev.rovia.mixin;

import dev.rovia.game.GameBook;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Q and dying leave the book alone. */
@Mixin(Inventory.class)
public abstract class BookDropMixin {
    @Inject(method = "removeFromSelected", at = @At("HEAD"), cancellable = true)
    private void rovia$noThrow(boolean wholeStack, CallbackInfoReturnable<ItemStack> ci) {
        if (GameBook.locked(((Inventory) (Object) this).getSelectedItem())) {
            ci.setReturnValue(ItemStack.EMPTY);
        }
    }

    @Inject(method = "dropAll", at = @At("HEAD"))
    private void rovia$noDeathDrop(CallbackInfo ci) {
        Inventory inventory = (Inventory) (Object) this;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (GameBook.locked(inventory.getItem(i))) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
    }
}
