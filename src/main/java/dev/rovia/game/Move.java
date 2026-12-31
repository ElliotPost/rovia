package dev.rovia.game;

/** One ability: how far it reaches, how hard it hits and how long it recharges. */
public record Move(String name, Shape shape, int cooldownTicks, float damage, double range,
                   double knockback, double lift, double dash) {
    public enum Shape {
        /** Hits targets in front of the fighter. */
        CONE,
        /** Hits everything around the fighter. */
        BURST
    }
}
