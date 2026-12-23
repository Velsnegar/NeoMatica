package com.github.lunatrius.schematica.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.text.NumberFormat;

/** The colours and shapes shared by all screens of the mod. */
public final class Ui {
    static final int PANEL = 0xF21B212C;
    static final int HEADER = 0xFF262E3D;
    static final int INSET = 0xFF131822;
    static final int EDGE = 0xFF0A0D13;
    static final int LINE = 0xFF3A4559;
    static final int BUTTON = 0xFF35415A;
    static final int BUTTON_HOVER = 0xFF46567A;
    static final int BUTTON_OFF = 0xFF262D3A;
    public static final int ACCENT = 0xFF4FA3FF;
    static final int GO = 0xFF2C8A50;
    static final int STOP = 0xFFA83A3A;

    static final int TEXT = 0xFFFFFF;
    static final int DIM = 0x9AA7BD;
    static final int FAINT = 0x5F6B80;
    static final int GREEN = 0x6EE59A;
    static final int YELLOW = 0xFFD75E;
    static final int RED = 0xFF7B7B;
    static final int BLUE = 0x7FBDFF;

    private Ui() {}

    /** A box with a border around it. */
    public static void box(final GuiGraphics graphics, final int x, final int y, final int width, final int height, final int fill, final int border) {
        graphics.fill(x, y, x + width, y + height, border);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
    }

    /** Text cut off with dots if it is too long. */
    static void text(final GuiGraphics graphics, final Font font, final Component text, final int x, final int y, final int width, final int color) {
        final String full = text.getString();
        final String shown = font.width(full) <= width ? full : font.plainSubstrByWidth(full, Math.max(0, width - font.width("..."))) + "...";
        graphics.drawString(font, shown, x, y, color);
    }

    static String number(final long value) {
        return NumberFormat.getIntegerInstance().format(value);
    }

    /** Draws a small picture made of characters: '#' in the colour given, anything else is left out. */
    static void glyph(final GuiGraphics graphics, final String[] rows, final int x, final int y, final int color) {
        for (int row = 0; row < rows.length; row++) {
            int start = -1;
            for (int column = 0; column <= rows[row].length(); column++) {
                final boolean filled = column < rows[row].length() && rows[row].charAt(column) == '#';
                if (filled && start < 0) {
                    start = column;
                } else if (!filled && start >= 0) {
                    graphics.fill(x + start, y + row, x + column, y + row + 1, color);
                    start = -1;
                }
            }
        }
    }

    static final String[] CHECK = {
            "........#",
            ".......##",
            "#.....##.",
            "##...##..",
            ".##.##...",
            "..###....",
            "...#....." };
    static final String[] CROSS = {
            "##...##",
            "###.###",
            ".#####.",
            "..###..",
            ".#####.",
            "###.###",
            "##...##" };
    static final String[] ARROW = {
            "....#...",
            "....##..",
            "#######.",
            "########",
            "#######.",
            "....##..",
            "....#..." };
    static final String[] EYE = {
            "..#####..",
            ".##...##.",
            "##..#..##",
            "#..###..#",
            "##..#..##",
            ".##...##.",
            "..#####.." };
    static final String[] BAN = {
            "..#####..",
            ".##..###.",
            "##..##.##",
            "#..##...#",
            "##.#...##",
            ".###..##.",
            "..#####.." };
}
