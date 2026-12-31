package dev.rovia.core;

/** Minimal drawing surface, so the pixel art can be rendered with or without Minecraft. */
public interface Canvas {
    void fill(int x1, int y1, int x2, int y2, int argb);
}
