package dev.rovia.game;

/** Per-player combat state. Time is the server tick count. Free of Minecraft types. */
public final class FighterState {
    public static final int FULL_METER = 100;
    private static final int COMBO_LENGTH = 4;
    private static final int COMBO_WINDOW = 25;
    private static final int PUNCH_DELAY = 7;
    private static final int FINISHER_DELAY = 24;
    private static final int DASH_COOLDOWN = 40;

    public final Fighter fighter;
    public boolean blocking;
    /** No cooldowns and a full meter. */
    public boolean unlimited;
    private final long[] moveReadyAt = new long[4];
    private long nextPunchAt;
    private long comboEndsAt;
    private long dashReadyAt;
    private int combo;
    private int meter;

    public FighterState(Fighter fighter) {
        this.fighter = fighter;
    }

    /** Returns the combo step (1 to 4) of this punch, or 0 if the punch is not allowed yet. */
    public int punch(long now) {
        if (blocking || now < nextPunchAt) {
            return 0;
        }
        combo = now > comboEndsAt ? 1 : combo % COMBO_LENGTH + 1;
        nextPunchAt = now + (combo == COMBO_LENGTH ? FINISHER_DELAY : PUNCH_DELAY);
        comboEndsAt = nextPunchAt + COMBO_WINDOW;
        return combo;
    }

    public Move useMove(int slot, long now) {
        if (blocking || slot < 0 || slot >= moveReadyAt.length || (now < moveReadyAt[slot] && !unlimited)) {
            return null;
        }
        Move move = fighter.moves.get(slot);
        moveReadyAt[slot] = unlimited ? now : now + move.cooldownTicks();
        return move;
    }

    public Move useUltimate() {
        if (blocking || meter() < FULL_METER) {
            return null;
        }
        meter = 0;
        return fighter.ultimate;
    }

    public boolean useDash(long now) {
        if (blocking || (now < dashReadyAt && !unlimited)) {
            return false;
        }
        dashReadyAt = now + DASH_COOLDOWN;
        return true;
    }

    /** Dealing and taking damage both charge the ultimate. */
    public void charge(float damage) {
        meter = Math.min(FULL_METER, meter + Math.round(damage * 2));
    }

    /** Panel's ultimate is always ready. */
    public int meter() {
        return fighter == Fighter.PANEL || unlimited ? FULL_METER : meter;
    }

    public int ticksLeft(int slot, long now) {
        return (int) Math.max(0, moveReadyAt[slot] - now);
    }
}
