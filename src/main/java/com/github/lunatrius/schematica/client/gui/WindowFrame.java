package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.Schematica;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Where the window is and how large, the same for all tabs. The player can drag it, and pull at its edges. */
final class WindowFrame {
    /** What the smallest tab still needs. */
    private static final int MIN_WIDTH = 270;
    private static final int MIN_HEIGHT = 230;
    /** How far from an edge it can be grabbed. */
    private static final int REACH = 3;
    private static final int CORNER = 10;
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("schematica-window.json");

    private record Bounds(int x, int y, int width, int height) {}

    /** What is being dragged: the whole window, or one or two of its edges. */
    record Grip(boolean move, boolean left, boolean right, boolean top, boolean bottom) {
        int cursor() {
            if (this.move) {
                return GLFW.GLFW_RESIZE_ALL_CURSOR;
            }
            if (this.left && this.top || this.right && this.bottom) {
                return GLFW.GLFW_RESIZE_NWSE_CURSOR;
            }
            if (this.right && this.top || this.left && this.bottom) {
                return GLFW.GLFW_RESIZE_NESW_CURSOR;
            }
            return this.left || this.right ? GLFW.GLFW_RESIZE_EW_CURSOR : GLFW.GLFW_RESIZE_NS_CURSOR;
        }
    }

    /** Null until the player moves it, and then the default place is used. */
    @Nullable
    private static Bounds chosen = read();
    private static final Map<Integer, Long> CURSORS = new HashMap<>();
    private static int shownCursor;

    private final int screenWidth;
    private final int screenHeight;
    final int x;
    final int y;
    final int width;
    final int height;

    WindowFrame(final int screenWidth, final int screenHeight) {
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        if (chosen == null) {
            this.width = Math.min(screenWidth - 8, 318);
            this.height = Math.min(screenHeight - 8, 300);
            this.x = screenWidth < 520 ? 4 : 12;
            this.y = (screenHeight - this.height) / 2;
        } else {
            // The game window or its scale may be smaller now.
            this.width = Math.min(Math.max(chosen.width, MIN_WIDTH), screenWidth);
            this.height = Math.min(Math.max(chosen.height, MIN_HEIGHT), screenHeight);
            this.x = Mth.clamp(chosen.x, 0, screenWidth - this.width);
            this.y = Mth.clamp(chosen.y, 0, screenHeight - this.height);
        }
    }

    /** @param barTop,barBottom the part of the window that moves it */
    @Nullable
    Grip gripAt(final double mouseX, final double mouseY, final int barTop, final int barBottom) {
        final int right = this.x + this.width;
        final int bottom = this.y + this.height;
        if (mouseX < this.x - REACH || mouseX >= right + REACH || mouseY < this.y - REACH || mouseY >= bottom + REACH) {
            return null;
        }
        final boolean onLeft = mouseX < this.x + REACH;
        final boolean onRight = mouseX >= right - REACH;
        final boolean onTop = mouseY < this.y + REACH;
        final boolean onBottom = mouseY >= bottom - REACH;
        if (onLeft || onRight || onTop || onBottom) {
            // Near a corner both edges move.
            return new Grip(false, onLeft || !onRight && mouseX < this.x + CORNER, onRight || !onLeft && mouseX >= right - CORNER,
                    onTop || !onBottom && mouseY < this.y + CORNER, onBottom || !onTop && mouseY >= bottom - CORNER);
        }
        return mouseY >= barTop && mouseY < barBottom ? new Grip(true, false, false, false, false) : null;
    }

    /** Changes the window as it was when the drag began. */
    void drag(final Grip grip, final int dx, final int dy) {
        if (grip.move) {
            chosen = new Bounds(Mth.clamp(this.x + dx, 0, this.screenWidth - this.width), Mth.clamp(this.y + dy, 0, this.screenHeight - this.height),
                    this.width, this.height);
            return;
        }
        final int minWidth = Math.min(MIN_WIDTH, this.screenWidth);
        final int minHeight = Math.min(MIN_HEIGHT, this.screenHeight);
        int left = this.x;
        int top = this.y;
        int right = this.x + this.width;
        int bottom = this.y + this.height;
        if (grip.left) {
            left = Mth.clamp(left + dx, 0, Math.max(0, right - minWidth));
        } else if (grip.right) {
            right = Mth.clamp(right + dx, Math.min(this.screenWidth, left + minWidth), this.screenWidth);
        }
        if (grip.top) {
            top = Mth.clamp(top + dy, 0, Math.max(0, bottom - minHeight));
        } else if (grip.bottom) {
            bottom = Mth.clamp(bottom + dy, Math.min(this.screenHeight, top + minHeight), this.screenHeight);
        }
        chosen = new Bounds(left, top, right - left, bottom - top);
    }

    static void reset() {
        chosen = null;
        save();
    }

    static void save() {
        try {
            if (chosen == null) {
                Files.deleteIfExists(FILE);
            } else {
                Files.writeString(FILE, new Gson().toJson(chosen));
            }
        } catch (final IOException e) {
            Schematica.LOGGER.error("Cannot save the place of the window", e);
        }
    }

    @Nullable
    private static Bounds read() {
        try {
            return Files.exists(FILE) ? new Gson().fromJson(Files.readString(FILE), Bounds.class) : null;
        } catch (final IOException | JsonParseException e) {
            Schematica.LOGGER.error("Cannot read the place of the window", e);
            return null;
        }
    }

    /** Shows what can be dragged under the mouse. */
    static void showCursor(@Nullable final Grip grip) {
        final int shape = grip == null ? 0 : grip.cursor();
        if (shape != shownCursor) {
            shownCursor = shape;
            GLFW.glfwSetCursor(Minecraft.getInstance().getWindow().getWindow(),
                    shape == 0 ? 0 : CURSORS.computeIfAbsent(shape, GLFW::glfwCreateStandardCursor));
        }
    }
}
