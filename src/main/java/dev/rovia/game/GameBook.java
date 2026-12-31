package dev.rovia.game;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** The one book every player carries in the last hotbar slot. It opens the game list. */
public final class GameBook {
    public static final int SLOT = 8;
    private static final String TAG = "rovia_book";

    public static boolean is(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(TAG);
    }

    private static final String WEAPON = "rovia_weapon";

    /** The book and game weapons stay wherever the game puts them. */
    public static boolean locked(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && (data.copyTag().contains(TAG) || data.copyTag().contains(WEAPON));
    }

    /** Puts a game weapon in the first slot, moving whatever was there out of the way. */
    static void arm(ServerPlayer player, ItemStack weapon, String name) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(WEAPON, true);
        weapon.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        weapon.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        disarm(player);
        Inventory inventory = player.getInventory();
        ItemStack inTheWay = inventory.getItem(0);
        if (!inTheWay.isEmpty()) {
            int free = inventory.getFreeSlot();
            if (free >= 0) {
                inventory.setItem(free, inTheWay);
            } else {
                player.drop(inTheWay, false);
            }
        }
        inventory.setItem(0, weapon);
        stow(player);
    }

    /** Puts a game tool in a hotbar slot, keeping whatever the player had there. */
    static void put(ServerPlayer player, int slot, ItemStack tool, String name) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(WEAPON, true);
        tool.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        tool.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        Inventory inventory = player.getInventory();
        ItemStack inTheWay = inventory.getItem(slot);
        if (!inTheWay.isEmpty() && !isWeapon(inTheWay)) {
            int free = -1;
            for (int i = 9; i < 36; i++) {
                if (inventory.getItem(i).isEmpty()) {
                    free = i;
                    break;
                }
            }
            if (free >= 0) {
                inventory.setItem(free, inTheWay);
            } else {
                player.drop(inTheWay, false);
            }
        }
        inventory.setItem(slot, tool);
    }

    static void disarm(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            CustomData data = inventory.getItem(i).get(DataComponents.CUSTOM_DATA);
            if (data != null && data.copyTag().contains(WEAPON)) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    public static boolean isWeapon(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(WEAPON);
    }

    private static ItemStack create() {
        ItemStack book = new ItemStack(Items.KNOWLEDGE_BOOK);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG, true);
        book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        book.set(DataComponents.CUSTOM_NAME, Component.literal("Rovia Games (right click)"));
        book.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
        return book;
    }

    /** Puts the book away, so clicks in a game reach the world. */
    static void stow(ServerPlayer player) {
        player.getInventory().setSelectedSlot(0);
        player.connection.send(new ClientboundSetHeldSlotPacket(0));
    }

    /** Makes sure there is exactly one book and that it is where it belongs. */
    static void keep(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        Inventory inventory = player.getInventory();
        int books = is(player.containerMenu.getCarried()) ? 1 : 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            books += is(inventory.getItem(i)) ? 1 : 0;
        }
        if (books == 1 && is(inventory.getItem(SLOT))) {
            return;
        }
        if (is(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (is(inventory.getItem(i))) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        ItemStack inTheWay = inventory.getItem(SLOT);
        if (!inTheWay.isEmpty()) {
            int free = inventory.getFreeSlot();
            if (free >= 0) {
                inventory.setItem(free, inTheWay);
            } else {
                player.drop(inTheWay, false);
            }
        }
        inventory.setItem(SLOT, create());
    }

    private GameBook() {}
}
