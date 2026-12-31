package dev.rovia.client;

import dev.rovia.core.LoadingArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.core.registries.Registries;
import java.util.ArrayList;
import java.util.List;

/** The main menu: a game hub with a sidebar and a tile for each game. */
public final class HubScreen extends Screen {
    private static final String WORLD = "Project Rovia";
    private static final int SIDEBAR = 110;
    private static final int ACCENT = 0xFF7C5CFF;

    private record Button(int x, int y, int width, int height, String label, Runnable action) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    /** Set by "Classic menu" so the vanilla title screen stays for this session. */
    static boolean classic;
    /** The command to run once the world has loaded. */
    static String pending;

    private final List<Button> nav = new ArrayList<>();
    private final List<Button> games = new ArrayList<>();

    public HubScreen() {
        super(Component.literal("Project: Rovia"));
    }

    @Override
    protected void init() {
        pending = null;
        nav.clear();
        games.clear();
        String[] labels = {"Worlds", "Multiplayer", "Options", "Classic menu", "Quit"};
        Runnable[] actions = {
            () -> minecraft.setScreen(new SelectWorldScreen(this)),
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this)),
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)),
            () -> {
                classic = true;
                minecraft.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
            },
            () -> minecraft.stop()
        };
        for (int i = 0; i < labels.length; i++) {
            nav.add(new Button(8, 54 + i * 22, SIDEBAR - 16, 18, labels[i], actions[i]));
        }
        int cardWidth = Math.min(150, (width - SIDEBAR - 36) / 2);
        String[] titles = {"Battlegrounds", "Egg Heist"};
        String[] commands = {"rovia arena", "rovia sag"};
        for (int i = 0; i < titles.length; i++) {
            String command = commands[i];
            games.add(new Button(SIDEBAR + 12 + i * (cardWidth + 12), 52, cardWidth, cardWidth * 2 / 3 + 44,
                    titles[i], () -> play(command)));
        }
    }

    /** Opens the Rovia world, creating it the first time, then joins the game. */
    private void play(String command) {
        pending = command;
        Minecraft client = minecraft;
        if (client.getLevelSource().levelExists(WORLD)) {
            client.createWorldOpenFlows().openWorld(WORLD, () -> client.setScreen(this));
            return;
        }
        LevelSettings settings = new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
        client.createWorldOpenFlows().createFreshLevel(WORLD, settings, WorldOptions.defaultWithRandomSeed(),
                registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), this);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        for (List<Button> buttons : List.of(nav, games)) {
            for (Button button : buttons) {
                if (event.button() == 0 && button.contains(event.x(), event.y())) {
                    button.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xFF16171D);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, SIDEBAR, height, 0xFF0E0F13);
        graphics.fill(4, 4, 44, 46, 0xFFECECEC);
        LoadingArt.drawCube(graphics::fill, 6, 7, 1);
        graphics.drawString(font, "PROJECT", 50, 14, 0xFFFFFFFF);
        graphics.drawString(font, "ROVIA", 50, 26, ACCENT);
        for (Button button : nav) {
            boolean hover = button.contains(mouseX, mouseY);
            graphics.fill(button.x, button.y, button.x + button.width, button.y + button.height,
                    hover ? 0xFF2A2C37 : 0xFF0E0F13);
            graphics.drawString(font, button.label, button.x + 8, button.y + 5, hover ? 0xFFFFFFFF : 0xFFB0B3BF);
        }
        graphics.drawString(font, "Hi, " + minecraft.getUser().getName(), SIDEBAR + 12, 16, 0xFF9497A5);
        graphics.drawString(font, "Games", SIDEBAR + 12, 32, 0xFFFFFFFF);
        for (int i = 0; i < games.size(); i++) {
            drawCard(graphics, games.get(i), i, games.get(i).contains(mouseX, mouseY));
        }
    }

    private void drawCard(GuiGraphics graphics, Button card, int index, boolean hover) {
        int x = card.x;
        int y = card.y - (hover ? 2 : 0);
        int art = card.width * 2 / 3;
        graphics.fill(x, y, x + card.width, y + card.height, hover ? 0xFF2A2C37 : 0xFF20222B);
        // Thumbnails are drawn on a 30 by 20 pixel grid.
        int p = Math.max(1, card.width / 30);
        int left = x + (card.width - 30 * p) / 2;
        int top = y + (art - 20 * p) / 2;
        if (index == 0) {
            graphics.fill(x, y, x + card.width, y + art, 0xFF3A6FB0);
            box(graphics, left, top, p, 0, 15, 30, 5, 0xFF4E8C3A);
            box(graphics, left, top, p, 2, 9, 8, 6, 0xFF6D6F75);
            box(graphics, left, top, p, 4, 6, 4, 3, 0xFFEDEFF2);
            // A lightning bolt over two fighters.
            box(graphics, left, top, p, 16, 1, 3, 5, 0xFFFFE14D);
            box(graphics, left, top, p, 14, 5, 3, 4, 0xFFFFE14D);
            fighter(graphics, left, top, p, 10, 0xFFE0533D);
            fighter(graphics, left, top, p, 20, 0xFF7C5CFF);
        } else {
            graphics.fill(x, y, x + card.width, y + art, 0xFFD9A441);
            box(graphics, left, top, p, 6, 15, 18, 3, 0xFF9C6B2F);
            box(graphics, left, top, p, 12, 3, 6, 2, 0xFF7CE0D0);
            box(graphics, left, top, p, 10, 5, 10, 3, 0xFF7CE0D0);
            box(graphics, left, top, p, 9, 8, 12, 5, 0xFF7CE0D0);
            box(graphics, left, top, p, 10, 13, 10, 2, 0xFF4FB8AB);
            box(graphics, left, top, p, 12, 7, 2, 3, 0xFFE8FFFB);
        }
        graphics.drawString(font, card.label, x + 6, y + art + 6, 0xFFFFFFFF);
        graphics.fill(x + 6, y + art + 20, x + card.width - 6, y + art + 38, hover ? 0xFF9378FF : ACCENT);
        graphics.drawCenteredString(font, "Play", x + card.width / 2, y + art + 25, 0xFFFFFFFF);
    }

    private static void fighter(GuiGraphics graphics, int left, int top, int p, int x, int colour) {
        box(graphics, left, top, p, x, 9, 3, 3, 0xFFF0C8A0);
        box(graphics, left, top, p, x - 1, 12, 5, 3, colour);
    }

    private static void box(GuiGraphics graphics, int left, int top, int p, int x, int y, int w, int h, int colour) {
        graphics.fill(left + x * p, top + y * p, left + (x + w) * p, top + (y + h) * p, colour);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
