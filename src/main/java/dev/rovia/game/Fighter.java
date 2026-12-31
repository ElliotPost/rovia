package dev.rovia.game;

import java.util.List;

/** The two original fighters in V1. */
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
            new Move("Thunderfall", Move.Shape.BURST, 0, 12f, 11, 1.2, 1.3, 0));

    public final String title;
    public final List<Move> moves;
    public final Move ultimate;

    Fighter(String title, List<Move> moves, Move ultimate) {
        this.title = title;
        this.moves = moves;
        this.ultimate = ultimate;
    }
}
