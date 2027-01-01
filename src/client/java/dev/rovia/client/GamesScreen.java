package dev.rovia.client;

import dev.rovia.game.Fighter;
import dev.rovia.net.JoinPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** What the game book opens: the games, and the fighters once Battlegrounds is picked. */
public final class GamesScreen extends Screen {
    /** As last heard from the server. */
    static boolean eternal;
    private boolean choosingFighter;

    public GamesScreen() {
        super(Component.literal("Rovia Games"));
    }

    @Override
    protected void init() {
        if (choosingFighter) {
            Fighter[] fighters = Fighter.values();
            for (int i = 0; i < fighters.length; i++) {
                int index = i;
                String name = fighters[i] == Fighter.PANEL ? "Panel (operators)" : fighters[i].title;
                add(name, width / 2 - 122 + (i % 2) * 124, 62 + (i / 2) * 24, 120,
                        () -> join("arena", index));
            }
            add("Back", width / 2 - 60, height - 34, 120, () -> {
                choosingFighter = false;
                rebuildWidgets();
            });
            return;
        }
        String[][] games = {{"Battlegrounds", "arena"}, {"Egg Heist", "sag"}, {"Mech Battles", "mech"},
            {"Lantern Halls", "halls"}, {"Midnight Manor", "manor"}, {"Calamity Isle", "isle"},
            {"Driftworks", "boat"}, {"Ricochet", "ricochet"}, {"Blackout Lab", "blackout"},
            {"Ironbar Yard", "ironbar"},
            {"Last Line", "lastline"},
            {"Emberwood", "emberwood"},
            {"Lobby", "lobby"}};
        for (int i = 0; i < games.length; i++) {
            String id = games[i][1];
            add(games[i][0], width / 2 - 154 + (i % 3) * 104, 58 + (i / 3) * 24, 100, () -> {
                if (id.equals("arena")) {
                    choosingFighter = true;
                    rebuildWidgets();
                } else {
                    join(id, -1);
                }
            });
        }
        add(eternalLabel(), width / 2 - 154, height - 34, 152,
                () -> ClientPlayNetworking.send(new JoinPayload("eternal", -1)));
        add("Close", width / 2 + 2, height - 34, 152, this::onClose);
    }

    private void add(String label, int x, int y, int buttonWidth, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(x, y, buttonWidth, 20).build());
    }

    private void join(String game, int fighter) {
        onClose();
        ClientPlayNetworking.send(new JoinPayload(game, fighter));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xC012131A);
        Ui.card(graphics, width / 2 - 166, 26, 332, height - 42, Ui.PANEL);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, choosingFighter ? "Choose your fighter" : "Choose a game",
                width / 2, 38, Ui.ACCENT_SOFT);
        graphics.drawCenteredString(font, "/rovia leave quits a game", width / 2, height - 48, Ui.MUTED);
    }

    private static String eternalLabel() {
        return eternal ? "Eternal Mode: ON" : "Eternal Mode: off";
    }

    /** The server's answer to the button. */
    static void eternalChanged(boolean on, Screen open) {
        eternal = on;
        if (open instanceof GamesScreen games) {
            games.rebuildWidgets();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
