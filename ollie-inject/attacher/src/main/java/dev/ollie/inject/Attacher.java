package dev.ollie.inject;

import com.sun.tools.attach.AgentInitializationException;
import com.sun.tools.attach.AgentLoadException;
import com.sun.tools.attach.AttachNotSupportedException;
import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The outside half: find the running game, hand it {@code agent.jar}, detach.
 *
 * <p>This process never touches Minecraft's classes. Everything that matters
 * happens in the target once {@code loadAgent} returns a handle to it.
 */
public final class Attacher {

    private static final String DEFAULT_TARGET = "net.minecraft.";
    private static final String AGENT_JAR_NAME = "agent.jar";

    private Attacher() {
    }

    public static void main(String[] args) {
        try {
            run(args);
        } catch (AttachFailed failure) {
            System.err.println("[ollie-attach] " + failure.getMessage());
            if (failure.getCause() != null && failure.getCause().getMessage() != null) {
                System.err.println("[ollie-attach] cause: " + failure.getCause().getMessage());
            }
            System.exit(1);
        }
    }

    private static void run(String[] args) {
        String target = System.getProperty("inject.target", DEFAULT_TARGET);
        File agentJar = resolveAgentJar(args);

        VirtualMachineDescriptor descriptor = pickTarget(args);
        String display = descriptor.displayName();
        System.out.println("[ollie-attach] target pid " + descriptor.id() + " (" + display + ")");
        System.out.println("[ollie-attach] agent jar " + agentJar.getAbsolutePath());
        System.out.println("[ollie-attach] prefix " + target);

        // loadAgent needs a path the target process can open. A relative path is
        // resolved against the attacher's working directory, not the game's.
        String agentPath = agentJar.getAbsolutePath();
        String options = "target=" + target;

        VirtualMachine vm = null;
        try {
            vm = VirtualMachine.attach(descriptor);
            vm.loadAgent(agentPath, options);
            System.out.println("[ollie-attach] agent loaded");
        } catch (AttachNotSupportedException failure) {
            throw new AttachFailed("cannot attach to pid " + descriptor.id()
                    + " — the JVM refused the attach" , failure);
        } catch (IOException failure) {
            throw new AttachFailed("attach failed (permissions or JVM gone): "
                    + failure.getMessage(), failure);
        } catch (AgentLoadException failure) {
            throw new AttachFailed("agent.jar could not be loaded: " + failure.getMessage()
                    + " — check the path is readable by the target process", failure);
        } catch (AgentInitializationException failure) {
            throw new AttachFailed("agentmain threw inside the target (return code "
                    + failure.returnValue() + ")", failure);
        } finally {
            if (vm != null) {
                try {
                    vm.detach();
                    System.out.println("[ollie-attach] detached");
                } catch (IOException ignored) {
                    // The attach handle dies with this process anyway.
                }
            }
        }
    }

    // ---- process selection ----

    private static VirtualMachineDescriptor pickTarget(String[] args) {
        List<VirtualMachineDescriptor> running = VirtualMachine.list();

        if (args.length > 0 && !args[0].isBlank()) {
            String wanted = args[0].trim();
            for (VirtualMachineDescriptor descriptor : running) {
                if (descriptor.id().equals(wanted)) return descriptor;
            }
            throw new AttachFailed("no JVM with pid " + wanted + " (see: jps -l)", null);
        }

        List<VirtualMachineDescriptor> matches = new ArrayList<>();
        for (VirtualMachineDescriptor descriptor : running) {
            String name = descriptor.displayName().toLowerCase(Locale.ROOT);
            if (name.contains("minecraft") || name.contains("fabric")) matches.add(descriptor);
        }

        if (matches.isEmpty()) {
            throw new AttachFailed("no running Minecraft/Fabric JVM. Running JVMs: "
                    + describe(running), null);
        }
        if (matches.size() > 1) {
            throw new AttachFailed("more than one candidate, pass a pid:\n"
                    + describe(matches), null);
        }
        return matches.get(0);
    }

    private static String describe(List<VirtualMachineDescriptor> running) {
        if (running.isEmpty()) return "(none visible to this user)";
        StringBuilder text = new StringBuilder();
        for (VirtualMachineDescriptor descriptor : running) {
            text.append("\n  ").append(descriptor.id()).append(' ').append(descriptor.displayName());
        }
        return text.toString();
    }

    // ---- agent jar lookup ----

    /**
     * Order: {@code -Dagent.jar=...}, then {@code args[1]}, then {@code agent.jar}
     * sitting next to this jar.
     */
    private static File resolveAgentJar(String[] args) {
        String fromProperty = System.getProperty("agent.jar");
        if (fromProperty != null && !fromProperty.isBlank()) {
            return require(new File(fromProperty));
        }
        if (args.length > 1 && !args[1].isBlank()) {
            return require(new File(args[1]));
        }

        File self = selfJar();
        if (self == null || self.getParentFile() == null) {
            throw new AttachFailed("cannot locate attacher.jar; pass the agent path as args[1]", null);
        }
        return require(new File(self.getParentFile(), AGENT_JAR_NAME));
    }

    private static File require(File jar) {
        if (!jar.isFile()) {
            throw new AttachFailed("agent jar not found: " + jar.getAbsolutePath()
                    + "\n  build it with: ./gradlew buildAll", null);
        }
        return jar;
    }

    private static File selfJar() {
        try {
            return new File(Attacher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception failure) {
            return null;
        }
    }

    /** One failure type, so every message reaches the user the same way. */
    private static final class AttachFailed extends RuntimeException {
        AttachFailed(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
