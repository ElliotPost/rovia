package dev.rovia.client;

import dev.rovia.game.Fighter;
import dev.rovia.game.Move;
import dev.rovia.net.StatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** The four-slot bar that replaces the hotbar while fighting. */
final class FighterHotbar {
    private static final int WIDTH = 78;
    private static final int HEIGHT = 22;

    static void render(GuiGraphics graphics, StatePayload state, int selected) {
        Font font = Minecraft.getInstance().font;
        Fighter fighter = Fighter.values()[state.fighter()];
        int left = graphics.guiWidth() / 2 - WIDTH * 2;
        int top = graphics.guiHeight() - HEIGHT - 2;

        for (int i = 0; i < 4; i++) {
            Move move = fighter.moves.get(i);
            int x = left + i * WIDTH;
            graphics.fill(x, top, x + WIDTH - 2, top + HEIGHT, i == selected ? 0xFFFFFFFF : 0xFF555555);
            graphics.fill(x + 1, top + 1, x + WIDTH - 3, top + HEIGHT - 1, 0xE0101010);
            graphics.drawString(font, String.valueOf(i + 1), x + 3, top + 2, 0xFF888888);
            graphics.drawCenteredString(font, move.name(), x + WIDTH / 2 - 1, top + 11, 0xFFFFFFFF);
            int cooldown = state.cooldown(i);
            if (cooldown > 0) {
                int filled = (WIDTH - 4) * cooldown / move.cooldownTicks();
                graphics.fill(x + 1, top + 1, x + 1 + filled, top + HEIGHT - 1, 0xA0B03030);
                graphics.drawString(font, (cooldown + 19) / 20 + "s", x + WIDTH - 20, top + 2, 0xFFFFDD55);
            }
        }

        graphics.drawString(font, "9: games", left + WIDTH * 4 + 4, top + 7, 0xFFB0B3BF);

        // The ultimate meter sits above the health bar.
        int meterTop = top - 34;
        boolean full = state.meter() >= 100;
        graphics.fill(left + WIDTH, meterTop, left + WIDTH * 3, meterTop + 4, 0xC0101010);
        graphics.fill(left + WIDTH, meterTop, left + WIDTH + WIDTH * 2 * state.meter() / 100, meterTop + 4,
                full ? 0xFFFFC020 : 0xFF3090E0);
        String label = state.carrying() ? "Left click to throw"
                : full ? "G: " + fighter.ultimate.name() : fighter.title + " " + state.meter() + "%";
        graphics.drawCenteredString(font, label, graphics.guiWidth() / 2, meterTop - 10, 0xFFFFFFFF);
    }

    private FighterHotbar() {}
}
