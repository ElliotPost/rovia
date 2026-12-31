package dev.rovia.game;

import java.util.List;

/** The original fighters. A negative knockback pulls targets in. */
public enum Fighter {
    BREAKER("Breaker",
            List.of(new Move("Piston Punch", Move.Shape.CONE, 160, 6f, 4, 2.0, 0.3, 0.8),
                    new Move("Quake Stomp", Move.Shape.BURST, 240, 5f, 5, 0.6, 0.8, 0),
                    new Move("Rising Hook", Move.Shape.CONE, 200, 5f, 3.5, 0.2, 1.1, 0.4),
                    new Move("Bull Rush", Move.Shape.CONE, 220, 4f, 5, 1.4, 0.3, 1.8)),
            new Move("Faultline", Move.Shape.BURST, 0, 14f, 9, 2.2, 1.0, 0)),
    ARC("Arc",
            List.of(new Move("Jolt Dash", Move.Shape.CONE, 100, 4f, 4, 0.8, 0.2, 2.2),
                    new Move("Chain Spark", Move.Shape.CONE, 180, 4f, 9, 0.4, 0.2, 0),
                    new Move("Sky Kick", Move.Shape.CONE, 200, 5f, 3.5, 0.3, 1.2, 0.6),
                    new Move("Static Field", Move.Shape.BURST, 260, 4f, 5, 1.2, 0.5, 0)),
            new Move("Thunderfall", Move.Shape.BURST, 0, 12f, 11, 1.2, 1.3, 0)),
    TEMPEST("Tempest",
            List.of(new Move("Skybolt", Move.Shape.STRIKE, 140, 6f, 28, 0.4, 0.5, 0),
                    new Move("Gale Push", Move.Shape.CONE, 160, 3f, 7, 2.2, 0.4, 0),
                    new Move("Cloud Step", Move.Shape.CONE, 120, 3f, 4, 0.5, 0.3, 2.0),
                    new Move("Thunder Ring", Move.Shape.BURST, 280, 6f, 6, 1.4, 0.7, 0)),
            new Move("Stormcall", Move.Shape.STORM, 0, 14f, 24, 0.6, 0.9, 0)),
    SERVO("Servo",
            List.of(new Move("Jet Punch", Move.Shape.CONE, 160, 6f, 4.5, 1.8, 0.3, 2.0),
                    new Move("Plasma Beam", Move.Shape.BEAM, 180, 6f, 18, 0.8, 0.2, 0),
                    new Move("Rocket Stomp", Move.Shape.BURST, 220, 5f, 5, 1.0, 0.9, 0),
                    new Move("Flame Vent", Move.Shape.CONE, 200, 5f, 7, 0.6, 0.2, 0)),
            new Move("Core Overload", Move.Shape.BEAM, 0, 16f, 30, 2.4, 0.6, 0)),
    VEX("Vex",
            List.of(new Move("Mind Shove", Move.Shape.CONE, 140, 4f, 9, 2.4, 0.4, 0),
                    new Move("Lift", Move.Shape.CONE, 200, 4f, 8, 0.0, 1.4, 0),
                    new Move("Gravity Well", Move.Shape.BURST, 240, 4f, 9, -1.2, 0.3, 0),
                    new Move("Shard Lance", Move.Shape.BEAM, 180, 5f, 20, 0.6, 0.2, 0)),
            new Move("Collapse", Move.Shape.BURST, 0, 14f, 14, -1.6, 1.0, 0)),
    KESTREL("Kestrel",
            List.of(new Move("Draw Cut", Move.Shape.CONE, 120, 5f, 4.5, 0.6, 0.2, 2.4),
                    new Move("Crescent", Move.Shape.BEAM, 160, 5f, 14, 0.8, 0.2, 0),
                    new Move("Whirlwind", Move.Shape.BURST, 220, 5f, 4.5, 1.6, 0.4, 0),
                    new Move("Rising Edge", Move.Shape.CONE, 200, 5f, 4, 0.2, 1.2, 0.5)),
            new Move("Thousand Cuts", Move.Shape.BURST, 0, 15f, 8, 0.4, 0.8, 0)),
    /** Operators only, except in single player. */
    PANEL("Panel",
            List.of(new Move("Ban Hammer", Move.Shape.BURST, 120, 40f, 6, 1.5, 1.0, 0),
                    new Move("Freeze", Move.Shape.CONE, 100, 2f, 12, 0, 0, 0),
                    new Move("Fling", Move.Shape.CONE, 60, 4f, 8, 0.6, 2.6, 0),
                    new Move("Delete", Move.Shape.BEAM, 100, 1000f, 40, 0, 0, 0)),
            new Move("Shutdown", Move.Shape.BURST, 0, 1000f, 20, 1.0, 1.2, 0));

    public final String title;
    public final List<Move> moves;
    public final Move ultimate;

    Fighter(String title, List<Move> moves, Move ultimate) {
        this.title = title;
        this.moves = moves;
        this.ultimate = ultimate;
    }
}
