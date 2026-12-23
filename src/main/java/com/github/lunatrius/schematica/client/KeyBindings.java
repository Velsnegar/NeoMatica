package com.github.lunatrius.schematica.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public final class KeyBindings {
    private static final String CATEGORY = "schematica.key.category";

    public static final KeyMapping LOAD = key("load", GLFW.GLFW_KEY_KP_DIVIDE);
    public static final KeyMapping SAVE = key("save", GLFW.GLFW_KEY_KP_MULTIPLY);
    public static final KeyMapping CONTROL = key("control", GLFW.GLFW_KEY_KP_SUBTRACT);
    public static final KeyMapping LAYER_INC = unbound("layerInc");
    public static final KeyMapping LAYER_DEC = unbound("layerDec");
    public static final KeyMapping LAYER_TOGGLE = unbound("layerToggle");
    public static final KeyMapping RENDER_TOGGLE = unbound("renderToggle");
    public static final KeyMapping PRINTER_TOGGLE = unbound("printerToggle");
    public static final KeyMapping MATERIALS = key("materials", GLFW.GLFW_KEY_KP_3);
    public static final KeyMapping SWAP = unbound("swap");
    public static final KeyMapping CHESTS = unbound("chests");
    public static final KeyMapping MOVE_HERE = unbound("moveHere");
    public static final KeyMapping PICK_BLOCK = new KeyMapping("schematica.key.pickBlock", KeyConflictContext.IN_GAME,
            KeyModifier.SHIFT, InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, CATEGORY);

    private static final List<KeyMapping> ALL = List.of(LOAD, SAVE, CONTROL, LAYER_INC, LAYER_DEC, LAYER_TOGGLE,
            RENDER_TOGGLE, PRINTER_TOGGLE, MATERIALS, SWAP, CHESTS, MOVE_HERE, PICK_BLOCK);

    private KeyBindings() {}

    static void register(final RegisterKeyMappingsEvent event) {
        ALL.forEach(event::register);
    }

    private static KeyMapping unbound(final String name) {
        return key(name, InputConstants.UNKNOWN.getValue());
    }

    private static KeyMapping key(final String name, final int keyCode) {
        return new KeyMapping("schematica.key." + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, keyCode, CATEGORY);
    }
}
