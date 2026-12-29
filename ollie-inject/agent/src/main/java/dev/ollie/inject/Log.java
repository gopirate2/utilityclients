package dev.ollie.inject;

/**
 * Agent-side logging.
 *
 * <p>Goes to stdout with a fixed prefix so it lands in the game's own log next to
 * everything else. Nothing here throws: a failed write must never abort an attach.
 */
public final class Log {

    private static final String PREFIX = "[ollie-agent] ";

    private Log() {
    }

    public static void info(String message) {
        try {
            System.out.println(PREFIX + message);
            System.out.flush();
        } catch (Throwable ignored) {
            // A closed stdout is not a reason to fail an injection.
        }
    }

    public static void warn(String message, Throwable failure) {
        info(message + ": " + failure.getClass().getSimpleName()
                + (failure.getMessage() == null ? "" : ": " + failure.getMessage()));
    }
}
