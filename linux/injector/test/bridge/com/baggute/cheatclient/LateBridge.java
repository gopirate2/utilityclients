package com.baggute.cheatclient;

/** Test stand-in for the real LateBridge. */
public final class LateBridge {

    private LateBridge() {
    }

    public static void onHudRender(Object graphics) {
        System.out.println("[bridge] onHudRender called with "
                + (graphics == null ? "null" : graphics.getClass().getName()));
    }
}
