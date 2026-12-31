package dev.rovia.core;

import java.util.Map;

/** The Project: Rovia loading screen: a hollow black voxel cube, the title and a spinner. */
public final class LoadingArt {
    private static final int BACKGROUND = 0xECECEC;
    private static final int INK = 0x0C0C0C;
    private static final int TOP = 0x4A4A4A;
    private static final int LEFT = 0x0C0C0C;
    private static final int RIGHT = 0x262626;

    /** Voxels per cube edge. */
    private static final int N = 9;
    private static final int CUBE_WIDTH = 4 * N;
    private static final int CUBE_HEIGHT = 4 * N;
    private static final String TITLE = "PROJECT: ROVIA";

    /** Bold 7x9 glyphs, only the letters the title needs. */
    private static final Map<Character, String[]> FONT = Map.of(
            'P', new String[] {"######.", "##..###", "##...##", "##..###", "######.", "##.....", "##.....", "##.....", "##....."},
            'R', new String[] {"######.", "##..###", "##...##", "##..###", "######.", "####...", "##.##..", "##..##.", "##...##"},
            'O', new String[] {".#####.", "###.###", "##...##", "##...##", "##...##", "##...##", "##...##", "###.###", ".#####."},
            'J', new String[] {"..#####", "....##.", "....##.", "....##.", "....##.", "....##.", "##..##.", "######.", ".####.."},
            'E', new String[] {"#######", "##.....", "##.....", "##.....", "#####..", "##.....", "##.....", "##.....", "#######"},
            'C', new String[] {".######", "###....", "##.....", "##.....", "##.....", "##.....", "##.....", "###....", ".######"},
            'T', new String[] {"######.", "..##...", "..##...", "..##...", "..##...", "..##...", "..##...", "..##...", "..##..."},
            'V', new String[] {"##...##", "##...##", "##...##", "##...##", "##...##", "###.###", ".##.##.", ".#####.", "...#..."},
            'I', new String[] {"######.", "..##...", "..##...", "..##...", "..##...", "..##...", "..##...", "..##...", "######."},
            'A', new String[] {"..###..", ".##.##.", "##...##", "##...##", "#######", "##...##", "##...##", "##...##", "##...##"});

    /** Two extra glyphs: Map.of takes at most ten pairs. */
    private static String[] glyph(char c) {
        if (c == ':') {
            return new String[] {"..", "..", "##", "##", "..", "##", "##", "..", ".."};
        }
        if (c == ' ') {
            return new String[] {"....", "....", "....", "....", "....", "....", "....", "....", "...."};
        }
        return FONT.get(c);
    }

    private static int textWidth() {
        int width = 0;
        for (char c : TITLE.toCharArray()) {
            width += glyph(c)[0].length() + 1;
        }
        return width - 1;
    }

    public static void draw(Canvas canvas, int width, int height, long millis, float alpha) {
        int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        if (a == 0) {
            return;
        }
        canvas.fill(0, 0, width, height, argb(a, BACKGROUND));

        int gap = 8;
        int total = CUBE_WIDTH + gap + textWidth();
        int scale = Math.max(1, Math.min((int) (width * 0.8f) / total, height / 90));
        int left = (width - total * scale) / 2;
        int top = height / 2 - CUBE_HEIGHT * scale / 2;

        drawCube(canvas, left, top, scale, a);
        drawTitle(canvas, left + (CUBE_WIDTH + gap) * scale, top + (CUBE_HEIGHT - 9) * scale / 2, scale, a);
        drawSpinner(canvas, width / 2, top + (CUBE_HEIGHT + 18) * scale, scale, millis, a);
    }

    /** The cube on its own, 36 pixels square at scale 1. */
    public static void drawCube(Canvas canvas, int left, int top, int scale) {
        drawCube(canvas, left, top, scale, 255);
    }

    private static void drawCube(Canvas canvas, int left, int top, int scale, int a) {
        // Painter's order: larger x + y + z is closer to the viewer.
        for (int depth = 0; depth <= 3 * (N - 1); depth++) {
            for (int x = 0; x < N; x++) {
                for (int y = 0; y < N; y++) {
                    int z = depth - x - y;
                    if (z < 0 || z >= N || !isFrame(x, y, z)) {
                        continue;
                    }
                    int px = (x - z + N - 1) * 2;
                    int py = (x + z) + (N - 1 - y) * 2;
                    rect(canvas, left, top, scale, px + 1, py, 2, 1, argb(a, TOP));
                    rect(canvas, left, top, scale, px, py + 1, 4, 1, argb(a, TOP));
                    rect(canvas, left, top, scale, px, py + 2, 2, 2, argb(a, LEFT));
                    rect(canvas, left, top, scale, px + 2, py + 2, 2, 2, argb(a, RIGHT));
                }
            }
        }
    }

    /** A voxel is part of the hollow frame when it lies on at least two faces. */
    private static boolean isFrame(int x, int y, int z) {
        int faces = 0;
        for (int v : new int[] {x, y, z}) {
            if (v == 0 || v == N - 1) {
                faces++;
            }
        }
        return faces >= 2;
    }

    private static void drawTitle(Canvas canvas, int left, int top, int scale, int a) {
        int cursor = 0;
        for (char c : TITLE.toCharArray()) {
            String[] rows = glyph(c);
            for (int y = 0; y < rows.length; y++) {
                for (int x = 0; x < rows[y].length(); x++) {
                    if (rows[y].charAt(x) == '#') {
                        rect(canvas, left, top, scale, cursor + x, y, 1, 1, argb(a, INK));
                    }
                }
            }
            cursor += rows[0].length() + 1;
        }
    }

    private static void drawSpinner(Canvas canvas, int cx, int cy, int scale, long millis, int a) {
        int dots = 12;
        int head = (int) (millis / 80 % dots);
        for (int i = 0; i < dots; i++) {
            double angle = Math.PI * 2 * i / dots;
            int age = Math.floorMod(head - i, dots);
            int x = cx + (int) Math.round(Math.cos(angle) * 8) * scale;
            int y = cy + (int) Math.round(Math.sin(angle) * 8) * scale;
            canvas.fill(x - scale, y - scale, x + scale, y + scale, argb(a * (dots - age) / dots, INK));
        }
    }

    private static void rect(Canvas canvas, int left, int top, int scale, int x, int y, int w, int h, int argb) {
        canvas.fill(left + x * scale, top + y * scale, left + (x + w) * scale, top + (y + h) * scale, argb);
    }

    private static int argb(int alpha, int rgb) {
        return alpha << 24 | rgb;
    }

    private LoadingArt() {}
}
