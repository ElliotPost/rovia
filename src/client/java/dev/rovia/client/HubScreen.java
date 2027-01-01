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
    private static final int SIDEBAR = 100;
    private static final int ACCENT = Ui.ACCENT;

    private record Button(int x, int y, int width, int height, String label, Runnable action) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    /** Set by "Classic menu" so the vanilla title screen stays for this session. */
    static boolean classic;
    /** The command to run once the world has loaded. */
    static String pending;

    private static final String[][] GAMES = {
        {"Battlegrounds", "arena", "Fight with 6 movesets"},
        {"Egg Heist", "sag", "Raise eggs, raid nests"},
        {"Mech Battles", "mech", "Build a mech, rip arms"},
        {"Lantern Halls", "halls", "Fifty doors in the dark"},
        {"Midnight Manor", "manor", "Who is the Stalker?"},
        {"Calamity Isle", "isle", "Outlive the disaster"},
        {"Driftworks", "boat", "Build a raft, find gold"},
        {"Ricochet", "ricochet", "Parry the homing ball"},
        {"Blackout Lab", "blackout", "Hack, hide, escape"},
        {"Ironbar Yard", "ironbar", "Break out, or guard"},
        {"Last Line", "lastline", "Ride the wasteland"},
        {"Emberwood", "emberwood", "Survive 99 nights"}};

    private final List<Button> nav = new ArrayList<>();
    private final List<Button> games = new ArrayList<>();
    /** How far each tile has lifted towards the cursor, from 0 to 1. */
    private final float[] lift = new float[GAMES.length];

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
        // Four across; tiles shrink to fit short windows.
        int rows = (GAMES.length + 3) / 4;
        int cardWidth = Math.min(140, (width - SIDEBAR - 58) / 4);
        int cardHeight = Math.min(cardWidth * 2 / 3 + 28, (height - 74 - 6 * rows) / rows);
        for (int i = 0; i < GAMES.length; i++) {
            String command = GAMES[i][1];
            games.add(new Button(SIDEBAR + 14 + i % 4 * (cardWidth + 10), 74 + i / 4 * (cardHeight + 6), cardWidth,
                    cardHeight, GAMES[i][0], () -> play(command)));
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
        graphics.fillGradient(0, 0, width, height, 0xFF1A1830, Ui.BACKGROUND);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, SIDEBAR, height, 0xF00E0F15);
        graphics.fill(SIDEBAR, 0, SIDEBAR + 1, height, Ui.LINE);
        Ui.card(graphics, 6, 6, 40, 42, 0xFFECECEC);
        LoadingArt.drawCube(graphics::fill, 8, 9, 1);
        graphics.drawString(font, "PROJECT", 50, 17, Ui.TEXT);
        graphics.drawString(font, "ROVIA", 50, 29, Ui.ACCENT_SOFT);
        for (Button button : nav) {
            boolean hover = button.contains(mouseX, mouseY);
            if (hover) {
                Ui.card(graphics, button.x, button.y, button.width, button.height, Ui.RAISED);
                graphics.fill(button.x, button.y + 3, button.x + 2, button.y + button.height - 3, ACCENT);
            }
            graphics.drawString(font, button.label, button.x + 8, button.y + 5, hover ? Ui.TEXT : Ui.MUTED);
        }
        // Welcome banner.
        int bannerWidth = width - SIDEBAR - 28;
        Ui.card(graphics, SIDEBAR + 14, 10, bannerWidth, 44, 0xFF3A2C86);
        for (int i = 0; i < 6; i++) {
            int x = SIDEBAR + 14 + bannerWidth - 18 - i * 16;
            graphics.fill(x, 16 + (i % 3) * 9, x + 8, 24 + (i % 3) * 9, 0x30FFFFFF);
        }
        graphics.drawString(font, "Welcome back, " + minecraft.getUser().getName(), SIDEBAR + 24, 20, Ui.TEXT);
        graphics.drawString(font, "Pick a game and jump in.", SIDEBAR + 24, 34, 0xFFC9BEFF);
        graphics.drawString(font, "Games", SIDEBAR + 14, 61, Ui.TEXT);
        for (int i = 0; i < games.size(); i++) {
            boolean hover = games.get(i).contains(mouseX, mouseY);
            lift[i] = Math.max(0, Math.min(1, lift[i] + (hover ? 0.2f : -0.2f) * Math.max(0.2f, partialTick)));
            drawCard(graphics, games.get(i), i, hover);
        }
    }

    private void drawCard(GuiGraphics graphics, Button card, int index, boolean hover) {
        int x = card.x;
        int y = card.y - Math.round(lift[index] * 4);
        int art = card.height - 28;
        if (lift[index] > 0) {
            Ui.card(graphics, x - 1, y - 1, card.width + 2, card.height + 2, ACCENT);
        }
        Ui.card(graphics, x, y, card.width, card.height, Ui.PANEL);
        // Thumbnails are drawn on a 30 by 20 pixel grid.
        int p = Math.max(1, Math.min((card.width - 4) / 30, (art - 2) / 20));
        float labelScale = Math.min(1f, (card.width - 10f) / font.width(card.label));
        int left = x + (card.width - 30 * p) / 2;
        int top = y + 2 + (art - 20 * p) / 2;
        if (index == 0) {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFFF08A4B, 0xFF5B3A78);
            // A broken skyline, a bolt and two fighters.
            box(graphics, left, top, p, 1, 6, 5, 10, 0xFF3B3350);
            box(graphics, left, top, p, 23, 3, 6, 13, 0xFF453A5C);
            box(graphics, left, top, p, 0, 15, 30, 4, 0xFF2A2636);
            box(graphics, left, top, p, 16, 1, 3, 5, 0xFFFFE14D);
            box(graphics, left, top, p, 14, 5, 3, 4, 0xFFFFE14D);
            fighter(graphics, left, top, p, 9, 0xFFE0533D);
            fighter(graphics, left, top, p, 20, 0xFF7C5CFF);
        } else if (index == 1) {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF6FD3F2, 0xFFD9A441);
            box(graphics, left, top, p, 6, 15, 18, 3, 0xFF8A5A24);
            box(graphics, left, top, p, 12, 3, 6, 2, 0xFF9CF0E0);
            box(graphics, left, top, p, 10, 5, 10, 3, 0xFF7CE0D0);
            box(graphics, left, top, p, 9, 8, 12, 5, 0xFF7CE0D0);
            box(graphics, left, top, p, 10, 13, 10, 2, 0xFF4FB8AB);
            box(graphics, left, top, p, 12, 7, 2, 3, 0xFFE8FFFB);
        } else if (index == 2) {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF2B4A5E, 0xFF101820);
            box(graphics, left, top, p, 12, 2, 6, 4, 0xFF9AA4B2);
            box(graphics, left, top, p, 13, 3, 4, 1, 0xFF6CF0FF);
            box(graphics, left, top, p, 10, 6, 10, 7, 0xFFC0392B);
            box(graphics, left, top, p, 14, 8, 2, 2, 0xFF6CF0FF);
            box(graphics, left, top, p, 6, 6, 4, 8, 0xFF9AA4B2);
            // The other arm has just been torn away.
            box(graphics, left, top, p, 23, 9, 4, 7, 0xFF9AA4B2);
            box(graphics, left, top, p, 20, 7, 2, 2, 0xFFFF8A33);
            box(graphics, left, top, p, 11, 13, 3, 6, 0xFF6D7580);
            box(graphics, left, top, p, 16, 13, 3, 6, 0xFF6D7580);
        } else if (index == 3) {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF0A0A12, 0xFF241A14);
            // A door standing ajar, seen by lantern light.
            box(graphics, left, top, p, 11, 2, 10, 16, 0xFF4A2E1C);
            box(graphics, left, top, p, 12, 3, 4, 14, 0xFF050507);
            box(graphics, left, top, p, 18, 10, 1, 2, 0xFFFFC857);
            box(graphics, left, top, p, 3, 9, 5, 7, 0x60FFC857);
            box(graphics, left, top, p, 4, 10, 3, 5, 0xFFFFC857);
            box(graphics, left, top, p, 4, 8, 3, 1, 0xFF8A8F99);
        } else if (index == 4) {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF1B1035, 0xFF3A1F4A);
            box(graphics, left, top, p, 21, 3, 4, 4, 0xFFE8E4FF);
            box(graphics, left, top, p, 5, 8, 20, 10, 0xFF0B0712);
            box(graphics, left, top, p, 7, 5, 5, 3, 0xFF0B0712);
            box(graphics, left, top, p, 8, 11, 2, 3, 0xFFFFC857);
            box(graphics, left, top, p, 14, 11, 2, 3, 0xFFFFC857);
            box(graphics, left, top, p, 20, 11, 2, 3, 0xFFD6493A);
        } else if (index == 5) {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF2A3550, 0xFFC76B3A);
            box(graphics, left, top, p, 0, 15, 30, 3, 0xFF2F6E9E);
            box(graphics, left, top, p, 7, 13, 16, 2, 0xFF5B8A3C);
            box(graphics, left, top, p, 18, 8, 2, 5, 0xFF8A8F99);
            box(graphics, left, top, p, 9, 2, 8, 2, 0xFFD9DCE3);
            box(graphics, left, top, p, 10, 4, 6, 2, 0xFFC3C7D0);
            box(graphics, left, top, p, 11, 6, 4, 2, 0xFFADB2BD);
            box(graphics, left, top, p, 12, 8, 2, 5, 0xFF969BA8);
        } else if (index == 7) {
            // A glowing ball streaking between two players.
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF2A0F3C, 0xFF0D0D18);
            box(graphics, left, top, p, 17, 6, 5, 5, 0xFFE05CF0);
            box(graphics, left, top, p, 18, 7, 3, 3, 0xFFFFFFFF);
            box(graphics, left, top, p, 11, 9, 6, 2, 0x90E05CF0);
            box(graphics, left, top, p, 6, 10, 5, 1, 0x60E05CF0);
            fighter(graphics, left, top, p, 3, 0xFF33C4D6);
            fighter(graphics, left, top, p, 25, 0xFFF2C94C);
            box(graphics, left, top, p, 0, 15, 30, 3, 0xFF2D2440);
        } else if (index == 8) {
            // A lit terminal in the dark, and something tall behind it.
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF0C1620, 0xFF1E2A30);
            box(graphics, left, top, p, 20, 3, 5, 14, 0xFF07080C);
            box(graphics, left, top, p, 21, 5, 1, 1, 0xFFFF4040);
            box(graphics, left, top, p, 23, 5, 1, 1, 0xFFFF4040);
            box(graphics, left, top, p, 5, 7, 11, 7, 0xFF8A93A0);
            box(graphics, left, top, p, 6, 8, 9, 5, 0xFF1D5C3A);
            box(graphics, left, top, p, 7, 9, 5, 1, 0xFF6CFFA0);
            box(graphics, left, top, p, 7, 11, 7, 1, 0xFF6CFFA0);
            box(graphics, left, top, p, 9, 14, 3, 3, 0xFF5A606C);
        } else if (index == 9) {
            // Someone in orange behind bars.
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF8FB8D8, 0xFF6A6E78);
            box(graphics, left, top, p, 0, 14, 30, 4, 0xFF50535C);
            fighter(graphics, left, top, p, 14, 0xFFF08A2C);
            box(graphics, left, top, p, 13, 15, 5, 3, 0xFFF08A2C);
            for (int bar = 2; bar < 30; bar += 5) {
                box(graphics, left, top, p, bar, 1, 1, 17, 0xFF2A2D34);
            }
            box(graphics, left, top, p, 0, 4, 30, 1, 0xFF2A2D34);
        } else if (index == 10) {
            // A locomotive under a low sun.
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFFF0A860, 0xFF7A3B4E);
            box(graphics, left, top, p, 22, 3, 4, 4, 0xFFFFE6A0);
            box(graphics, left, top, p, 0, 15, 30, 3, 0xFFB9894E);
            box(graphics, left, top, p, 5, 8, 13, 5, 0xFF17181D);
            box(graphics, left, top, p, 16, 5, 7, 8, 0xFF23252C);
            box(graphics, left, top, p, 18, 7, 3, 3, 0xFFFFC857);
            box(graphics, left, top, p, 7, 5, 2, 3, 0xFF17181D);
            box(graphics, left, top, p, 6, 2, 3, 2, 0x90E8E4E0);
            for (int wheel = 6; wheel < 23; wheel += 6) {
                box(graphics, left, top, p, wheel, 13, 3, 2, 0xFF6D7078);
            }
        } else if (index == 11) {
            // A campfire among dark pines, with eyes beyond it.
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF0B1224, 0xFF14231C);
            for (int pine : new int[] {1, 7, 20, 25}) {
                box(graphics, left, top, p, pine + 1, 3, 2, 3, 0xFF0A130E);
                box(graphics, left, top, p, pine, 6, 4, 9, 0xFF0A130E);
            }
            box(graphics, left, top, p, 22, 8, 1, 1, 0xFFFF4040);
            box(graphics, left, top, p, 24, 8, 1, 1, 0xFFFF4040);
            box(graphics, left, top, p, 0, 15, 30, 3, 0xFF2A2118);
            box(graphics, left, top, p, 12, 14, 7, 2, 0xFF6A4526);
            box(graphics, left, top, p, 13, 10, 5, 4, 0xFFF07A2C);
            box(graphics, left, top, p, 14, 8, 3, 5, 0xFFFFC857);
        } else {
            graphics.fillGradient(x + 2, y + 2, x + card.width - 2, y + art, 0xFF8FD6F0, 0xFF2F7FB0);
            box(graphics, left, top, p, 0, 15, 30, 3, 0xFF2F6E9E);
            box(graphics, left, top, p, 7, 13, 16, 2, 0xFFA9713F);
            box(graphics, left, top, p, 8, 15, 14, 1, 0xFF7A4E2A);
            box(graphics, left, top, p, 14, 3, 1, 10, 0xFF5A3A20);
            box(graphics, left, top, p, 15, 4, 7, 6, 0xFFF2EFE6);
            box(graphics, left, top, p, 24, 11, 3, 4, 0xFFFFC857);
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 5, y + art + 5);
        graphics.pose().scale(labelScale, labelScale);
        graphics.drawString(font, card.label, 0, 0, Ui.TEXT);
        graphics.pose().popMatrix();
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 5, y + art + 16);
        float small = Math.min(1f, (card.width - 10f) / font.width(GAMES[index][2]));
        graphics.pose().scale(small, small);
        graphics.drawString(font, GAMES[index][2], 0, 0, Ui.MUTED);
        graphics.pose().popMatrix();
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
