package dev.rovia.core;

import static dev.rovia.core.MechParts.*;

/** One mech's damage. Parts are indexed by their slot: head, core, both arms and legs. */
public final class MechState {
    public enum Result { HIT, BROKEN, ARM_LOST, DESTROYED }

    public record Damage(int part, Result result) {}

    private final int[] loadout;
    private final float[] hp = new float[5];
    /** Yanks each arm has taken: left, right. The third tears it off. */
    private final int[] yanks = new int[2];
    public static final int YANKS_TO_BREAK = 3;

    public MechState(int[] loadout) {
        this.loadout = loadout.clone();
        repair();
    }

    public void repair() {
        for (int part = 0; part < hp.length; part++) {
            hp[part] = max(part);
        }
        yanks[0] = 0;
        yanks[1] = 0;
    }

    public int[] loadout() {
        return loadout.clone();
    }

    public Part equipped(int slot) {
        return part(slot, loadout[slot]);
    }

    private float max(int part) {
        return equipped(part).hp();
    }

    public float fraction(int part) {
        return Math.max(0, hp[part] / max(part));
    }

    public boolean has(int part) {
        return hp[part] > 0;
    }

    public double speedBonus() {
        double bonus = equipped(CORE).speed() + equipped(LEGS).speed();
        // Wrecked legs leave the mech limping.
        return has(LEGS) ? bonus : -0.6;
    }

    /**
     * Which part a hit lands on. Height runs from 0 at the feet to 1 at the top; side is
     * positive towards the mech's own right, in body widths.
     */
    public int partAt(double height, double side) {
        int part = height > 0.76 ? HEAD : height < 0.38 ? LEGS : side > 0.3 ? RIGHT_ARM : side < -0.3 ? LEFT_ARM : CORE;
        return has(part) ? part : CORE;
    }

    public Damage damage(int part, float amount) {
        if (loadout[SYSTEM] == 1) {
            amount *= 0.8f;
        }
        // With no head, the core is exposed.
        if (part == CORE && !has(HEAD)) {
            amount *= 1.5f;
        }
        boolean wasWhole = has(part);
        hp[part] = Math.max(0, hp[part] - amount);
        if (!has(CORE)) {
            return new Damage(part, Result.DESTROYED);
        }
        if (wasWhole && !has(part)) {
            return new Damage(part, part == LEFT_ARM || part == RIGHT_ARM ? Result.ARM_LOST : Result.BROKEN);
        }
        return new Damage(part, Result.HIT);
    }

    public int yanks(int arm) {
        return yanks[arm == LEFT_ARM ? 0 : 1];
    }

    /**
     * Grabs an arm and pulls: the one already loosest. The third yank on an arm tears it off.
     * Returns null when there are no arms left to grab.
     */
    public Damage rip() {
        int arm = !has(LEFT_ARM) ? RIGHT_ARM : !has(RIGHT_ARM) ? LEFT_ARM
                : yanks(LEFT_ARM) >= yanks(RIGHT_ARM) ? LEFT_ARM : RIGHT_ARM;
        if (!has(arm)) {
            return null;
        }
        if (++yanks[arm == LEFT_ARM ? 0 : 1] >= YANKS_TO_BREAK) {
            hp[arm] = 0;
            return new Damage(arm, Result.ARM_LOST);
        }
        return new Damage(arm, Result.HIT);
    }

    /** Repair Swarm patches surviving parts; a lost arm stays lost until rebuilt. */
    public void regenerate() {
        if (loadout[SYSTEM] == 2) {
            for (int part = 0; part < hp.length; part++) {
                if (has(part)) {
                    hp[part] = Math.min(max(part), hp[part] + 1.5f);
                }
            }
        }
    }

    /** Two bits per part for the client: 0 whole, 1 damaged, 2 badly damaged, 3 gone. */
    public int damageBits() {
        int bits = 0;
        for (int part = 0; part < hp.length; part++) {
            float f = fraction(part);
            int level = f <= 0 ? 3 : f < 0.35f ? 2 : f < 0.7f ? 1 : 0;
            bits |= level << (part * 2);
        }
        // Above those, two bits each for how often the left and right arm have been yanked.
        bits |= Math.min(3, yanks[0]) << 10 | Math.min(3, yanks[1]) << 12;
        return bits;
    }
}
