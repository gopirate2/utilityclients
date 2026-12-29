package dev.ollie.inject;

/**
 * What every patched method calls.
 *
 * <p>Deliberately trivial and JDK-only: this class is loaded by the bootstrap
 * loader, so it may not reference ASM or anything else the game provides. Every
 * patched method links against exactly this signature, so do not change it without
 * rebuilding both jars.
 */
public final class Hooks {

    private Hooks() {
    }

    public static void onEnter(String where) {
        System.out.println("[ollie-hook] " + where);
    }
}
