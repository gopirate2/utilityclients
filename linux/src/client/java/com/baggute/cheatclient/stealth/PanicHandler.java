// language: Java, file: PanicHandler.java, target: Fabric 26.2
package com.baggute.cheatclient.stealth;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Turns the stealth layer off the instant the panic key is used.
 *
 * <p>The default panic key is Right Ctrl, the ClickGui's default bind. A tap
 * therefore keeps its old meaning - the GUI opens - and a <em>hold</em> of
 * {@value #HOLD_MS} ms or more flips the layer instead: the GUI that opened on
 * press is closed again when the hold fires, so the player never ends up staring
 * at a cheat menu on stream. Binding {@code panicKey} to a free key gets an
 * immediate, tap-triggered panic instead.
 *
 * <p>Edge-triggered by design. A held key must not flip the layer every tick, so
 * the press is remembered until its release.
 */
public final class PanicHandler {

    /** How long the default key must be held before it counts as a panic. */
    private static final long HOLD_MS = 500L;
    private static final long HOLD_NANOS = HOLD_MS * 1_000_000L;

    private static boolean armed;
    private static long pressedAt;
    private static boolean holdFired;

    private PanicHandler() {
    }

    /**
     * Called before every other key handler, including the GUI key and the screen
     * guard, because a panic that requires closing chat is not a panic.
     *
     * @return true when the key belonged to this handler and must not propagate
     */
    public static boolean handle(int key, int action) {
        StealthConfig config = StealthConfig.get();
        int panicKey = config.panicKey();
        int releaseKey = config.releaseKey();

        // Release is checked first and is unconditional: once the layer is gone the
        // panic key has nothing left to toggle, and a release must not be missed
        // because some earlier state machine decided the press was a GUI open.
        if (action == GLFW.GLFW_PRESS && key == releaseKey && key != panicKey) {
            fireRelease();
            return true;
        }

        if (action == GLFW.GLFW_PRESS) {
            if (key != panicKey) return false;
            // A free key panics on press, instantly. The GUI key cannot: it has
            // to reach KeyMapping or the ClickGui never opens, so it arms a hold
            // and decides on release.
            if (!isGuiKey(panicKey)) {
                fire();
                return true;
            }
            armed = true;
            holdFired = false;
            pressedAt = System.nanoTime();
            return false;
        }

        if (action == GLFW.GLFW_RELEASE) {
            if (!armed || key != panicKey) return false;
            armed = false;
            if (holdFired) return false;
            if (System.nanoTime() - pressedAt >= HOLD_NANOS) {
                fire();
                // Do not consume the release: KeyMapping and vanilla must see it or
                // the key would look held until the next release.
                return false;
            }
            return false;
        }

        return false;
    }

    /** Called from the tick loop: a hold fires without waiting for the release. */
    public static void tick() {
        if (!armed || holdFired) return;
        if (System.nanoTime() - pressedAt < HOLD_NANOS) return;
        int panicKey = StealthConfig.get().panicKey();
        if (!isGuiKey(panicKey)) return;
        // A lost-focus hold may never deliver GLFW_RELEASE: do not fire for a key
        // that is no longer physically down.
        if (!isKeyDown(panicKey)) { armed = false; return; }
        holdFired = true;
        fire();
    }

    private static boolean isKeyDown(int key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        long handle = com.baggute.cheatclient.render.CaptureGuard.glfwHandle(mc.getWindow());
        return handle != 0L && GLFW.glfwGetKey(handle, key) == GLFW.GLFW_PRESS;
    }

    private static boolean isGuiKey(int key) {
        // Matches UtilityClient's ClickGui bind and StealthConfig's default panic
        // key. A panic key rebound to anything else fires immediately on press.
        return key == GLFW.GLFW_KEY_RIGHT_CONTROL;
    }

    private static void fire() {
        ScreenBypass.togglePanic();
        if (ScreenBypass.panicHidden()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gui != null) {
                // The GUI opened on press; a panic frame must not show it. Un-panicking
                // leaves whatever menu the player has open alone.
                mc.gui.setScreen(null);
            }
        }
        if (com.baggute.cheatclient.UtilityClient.moduleManager != null) {
            com.baggute.cheatclient.module.misc.Notifications.push(
                    ScreenBypass.panicHidden() ? "stealth: hidden" : "stealth: visible", false);
        }
    }

    /**
     * Tears the layer down and restarts the client out of it.
     *
     * <p>The restart is deliberate. Once {@code uc_uninstall} has run, the swap
     * hook is gone and the overlay window is destroyed; a client that carried on
     * rendering modules would then be drawing a HUD straight into the captured
     * back buffer, which is the exact state the release key exists to escape.
     * Reloading would need the DLL mapped again, which Windows will not reliably
     * do in-process, so a clean restart is both simpler and safer than pretending
     * the module system still has somewhere safe to draw.
     */
    private static void fireRelease() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null) mc.gui.setScreen(null);

        // Native hook and overlay first: if the native uninstall fails the client must
        // stay alive (modules ticking, overlay owned) so the release key can retry.
        // unload() marks the client inert and closes the overlay, which would block
        // that retry. Same thread, so no tick runs between the two calls.
        ScreenBypass.releaseStealth();
        if (!ScreenBypass.released()) return;
        com.baggute.cheatclient.UtilityClient.unload();
    }
}
