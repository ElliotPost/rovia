package dev.rovia.mixin;

import dev.rovia.game.GameBook;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game book can't be picked up, moved or swapped in any inventory screen. */
@Mixin(AbstractContainerMenu.class)
public abstract class BookClickMixin {
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void rovia$keepBook(int slot, int button, ClickType type, Player player, CallbackInfo ci) {
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        boolean onBook = slot >= 0 && slot < menu.slots.size() && GameBook.locked(menu.slots.get(slot).getItem());
        // A number key (or the offhand key) over a slot swaps with that hotbar slot.
        boolean swapsBook = type == ClickType.SWAP && button >= 0 && button < player.getInventory().getContainerSize()
                && GameBook.locked(player.getInventory().getItem(button));
        if (onBook || swapsBook || GameBook.locked(menu.getCarried())) {
            ci.cancel();
        }
    }
}
