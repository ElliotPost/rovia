package dev.rovia.client;

import static dev.rovia.core.MechParts.*;

import dev.rovia.core.MechParts;
import dev.rovia.net.ActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Fit parts to your mech: pick a slot on the left, then a part on the right. */
final class HangarScreen extends Screen {
    private static int slot = HEAD;
    private int shownLoadout;
    private long shownOwned;

    HangarScreen() {
        super(Component.literal("Hangar"));
    }

    private int left() {
        return width / 2 - 155;
    }

    @Override
    protected void init() {
        shownLoadout = MechClient.hangar.loadout();
        shownOwned = MechClient.hangar.owned();
        for (int i = 0; i < SLOTS; i++) {
            int chosen = i;
            Button button = addRenderableWidget(Button.builder(Component.literal(SLOT_NAMES[i]), b -> {
                slot = chosen;
                rebuildWidgets();
            }).bounds(left(), 34 + i * 22, 90, 20).build());
            button.active = i != slot;
        }
        int rows = count(slot);
        int rowHeight = slot == PAINT ? 21 : 34;
        for (int i = 0; i < rows; i++) {
            int index = i;
            MechParts.Part part = part(slot, i);
            boolean owned = part.cost() == 0 || (shownOwned & ownedBit(slot, i)) != 0;
            boolean fitted = (shownLoadout >> (slot * 3) & 7) == i;
            String label = fitted ? "Fitted" : owned ? "Fit" : "Buy " + part.cost();
            // Paints are many and simple, so they go in two columns.
            int x = slot == PAINT ? left() + 172 + (i % 2) * 70 : left() + 250;
            int y = slot == PAINT ? 34 + (i / 2) * 34 + 12 : 34 + i * rowHeight + 5;
            Button button = addRenderableWidget(Button.builder(Component.literal(label),
                    b -> MechClient.send(ActionPayload.MECH_EQUIP + slot * 10 + index))
                    .bounds(x, y, 58, 20).build());
            button.active = !fitted && (owned || MechClient.hangar.scrap() >= part.cost());
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 - 50, height - 26, 100, 20).build());
    }

    @Override
    public void tick() {
        if (shownLoadout != MechClient.hangar.loadout() || shownOwned != MechClient.hangar.owned()) {
            rebuildWidgets();
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xC012131A);
        Ui.card(graphics, left() - 8, 6, 326, height - 36, Ui.PANEL);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, "HANGAR", left(), 16, Ui.ACCENT_SOFT);
        String scrap = "Scrap " + MechClient.hangar.scrap();
        graphics.drawString(font, scrap, left() + 310 - font.width(scrap), 16, Ui.GOLD);
        for (int i = 0; i < count(slot); i++) {
            MechParts.Part part = part(slot, i);
            if (slot == PAINT) {
                graphics.drawString(font, part.name(), left() + 172 + (i % 2) * 70, 34 + (i / 2) * 34 + 2, Ui.TEXT);
                continue;
            }
            int y = 34 + i * 34;
            Ui.card(graphics, left() + 98, y, 148, 31, Ui.RAISED);
            graphics.drawString(font, part.name(), left() + 103, y + 4, Ui.TEXT);
            graphics.drawString(font, stats(part), left() + 103, y + 17, Ui.MUTED);
        }
        if (slot != PAINT) {
            MechParts.Part fitted = part(slot, shownLoadout >> (slot * 3) & 7);
            graphics.drawCenteredString(font, fitted.name() + ": " + fitted.note(), width / 2, height - 42, Ui.MUTED);
        }
    }

    private static String stats(MechParts.Part part) {
        if (slot == LEFT_ARM || slot == RIGHT_ARM) {
            return "Dmg " + (int) part.damage() + "  Armor " + part.hp() + (part.range() > 10 ? "  Ranged" : "");
        }
        if (slot == SYSTEM) {
            return part.note().length() > 26 ? part.note().substring(0, 24) + ".." : part.note();
        }
        String speed = part.speed() == 0 ? "" : "  Spd " + (part.speed() > 0 ? "+" : "") + Math.round(part.speed() * 100) + "%";
        return "Armor " + part.hp() + speed;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
