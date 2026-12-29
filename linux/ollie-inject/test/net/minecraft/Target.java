package net.minecraft;

/**
 * Test target. Lives in the {@code net.minecraft} package on purpose: the agent
 * filters by that prefix, so this proves the transform path without a game.
 */
public final class Target {

    private Target() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("target pid " + ProcessHandle.current().pid());
        for (int i = 0; i < 30; i++) {
            spin(i);
            Thread.sleep(200);
        }
    }

    static void spin(int i) {
        if (i % 5 == 0) System.out.println("tick " + i);
    }
}
