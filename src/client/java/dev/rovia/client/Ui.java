package dev.rovia.client;

import net.minecraft.client.gui.GuiGraphics;

/** Shared colours and shapes of the Rovia menu style. */
public final class Ui {
    public static final int BACKGROUND = 0xFF12131A;
    public static final int PANEL = 0xFF1B1D27;
    public static final int RAISED = 0xFF2A2D3C;
    public static final int LINE = 0xFF3E4257;
    public static final int ACCENT = 0xFF7C5CFF;
    public static final int ACCENT_SOFT = 0xFF9E85FF;
    public static final int TEXT = 0xFFECEDF5;
    public static final int MUTED = 0xFF9497A5;
    public static final int GOLD = 0xFFFFC857;

    /** A rectangle with stepped, rounded-looking corners. */
    public static void card(GuiGraphics graphics, int x, int y, int width, int height, int colour) {
        graphics.fill(x + 3, y, x + width - 3, y + height, colour);
        graphics.fill(x + 1, y + 1, x + 3, y + height - 1, colour);
        graphics.fill(x + width - 3, y + 1, x + width - 1, y + height - 1, colour);
        graphics.fill(x, y + 3, x + 1, y + height - 3, colour);
        graphics.fill(x + width - 1, y + 3, x + width, y + height - 3, colour);
    }

    private Ui() {}
}
