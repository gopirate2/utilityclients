package com.baggute.cheatclient.util;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.testing.ModuleStats;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Keep callback failures visible without flooding the game log every frame. */
public final class ClientErrors {
    private static final int MAX_REPORTED = 256;
    private static final Map<String, Boolean> REPORTED = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_REPORTED + 1, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > MAX_REPORTED;
                }
            });

    private ClientErrors() {}

    public static void report(String callback, Throwable failure) {
        int separator = callback.indexOf('/');
        try { ModuleStats.error(separator < 0 ? callback : callback.substring(0, separator), failure); }
        catch (Throwable ignored) {}
        boolean first;
        try {
            first = REPORTED.put(callback + ":" + failure.getClass().getName(), Boolean.TRUE) == null;
        } catch (Throwable ignored) {
            return;
        }
        if (!first) return;
        try { UtilityClient.LOGGER.error("[UtilityClient] {} failed", callback, failure); }
        catch (Throwable ignored) {}
        try { com.baggute.cheatclient.stealth.LogManager.log("ERROR", callback + " failed", failure); }
        catch (Throwable ignored) {}
    }
}
