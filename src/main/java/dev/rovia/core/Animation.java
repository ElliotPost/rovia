package dev.rovia.core;

/**
 * Keyframed player poses. Each frame is: tick, right arm pitch, right arm roll,
 * left arm pitch, left arm roll, head pitch, leg spread (degrees; negative arm pitch is forward/up).
 */
public enum Animation {
    BAN_HAMMER(36, 22, "BANNED", new float[][] {
            {0, 0, 0, 0, 0, 0, 0},
            {10, -175, 10, -175, -10, -25, 10},
            {18, -185, 10, -185, -10, -30, 10},
            {22, -45, 0, -45, 0, 30, 18},
            {30, -45, 0, -45, 0, 30, 18},
            {36, 0, 0, 0, 0, 0, 0}}),
    FREEZE(24, 8, "FROZEN", new float[][] {
            {0, 0, 0, 0, 0, 0, 0},
            {6, -90, 0, 20, -15, 0, 8},
            {18, -90, 0, 20, -15, 0, 8},
            {24, 0, 0, 0, 0, 0, 0}}),
    FLING(22, 11, "FLUNG", new float[][] {
            {0, 0, 0, 0, 0, 0, 0},
            {6, 40, 15, -30, -10, 15, 14},
            {11, -170, 5, 30, -20, -35, 4},
            {17, -170, 5, 30, -20, -35, 4},
            {22, 0, 0, 0, 0, 0, 0}}),
    DELETE(30, 14, "DELETED", new float[][] {
            {0, 0, 0, 0, 0, 0, 0},
            {8, -90, 45, -90, -45, 10, 10},
            {14, -90, -5, -90, 5, 0, 10},
            {24, -90, -5, -90, 5, 0, 10},
            {30, 0, 0, 0, 0, 0, 0}}),
    SHUTDOWN(120, 86, "SERVER SHUTDOWN", new float[][] {
            {0, 0, 0, 0, 0, 0, 0},
            {20, -20, 70, -20, -70, 30, 8},
            {45, -20, 100, -20, -100, -35, 8},
            {60, -180, 20, -180, -20, -45, 4},
            {78, -180, 20, -180, -20, -45, 4},
            {86, -90, 0, -90, 0, 0, 16},
            {104, -90, 0, -90, 0, 0, 16},
            {120, 0, 0, 0, 0, 0, 0}});

    public final int ticks;
    /** When the move lands. */
    public final int impact;
    public final String caption;
    private final float[][] frames;

    Animation(int ticks, int impact, String caption, float[][] frames) {
        this.ticks = ticks;
        this.impact = impact;
        this.caption = caption;
        this.frames = frames;
    }

    /** The six pose values at this time, eased between the surrounding frames. */
    public float[] pose(float tick) {
        int next = 1;
        while (next < frames.length - 1 && frames[next][0] < tick) {
            next++;
        }
        float[] a = frames[next - 1];
        float[] b = frames[next];
        float t = Math.max(0f, Math.min(1f, (tick - a[0]) / (b[0] - a[0])));
        t = t * t * (3 - 2 * t);
        float[] pose = new float[6];
        for (int i = 0; i < pose.length; i++) {
            pose[i] = a[i + 1] + (b[i + 1] - a[i + 1]) * t;
        }
        return pose;
    }
}
