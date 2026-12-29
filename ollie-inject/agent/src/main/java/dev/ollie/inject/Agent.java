package dev.ollie.inject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Entry point inside the target JVM. {@code VirtualMachine.loadAgent} calls
 * {@link #agentmain(String, Instrumentation)} on a thread of the target's choosing,
 * before the game finishes starting up on a normal launch.
 */
public final class Agent {

    private static final String DEFAULT_TARGET = "net.minecraft.";
    private static final String HOOK_CLASS_RESOURCE = "/dev/ollie/inject/Hooks.class";
    private static final String HOOK_ENTRY = "dev/ollie/inject/Hooks.class";

    private Agent() {
    }

    /** Not a launcher: running the agent jar by hand only explains itself. */
    public static void main(String[] args) {
        System.out.println("agent.jar is loaded into another JVM; run attacher.jar instead.");
        System.out.println("usage: java -jar attacher.jar [pid]");
    }

    public static void agentmain(String options, Instrumentation instrumentation) {
        String target = parseTarget(options);
        Log.info("attached: target prefix '" + target + "'");

        try {
            installHooksOnBootstrap(instrumentation);
        } catch (Throwable failure) {
            // Without the hook class every patched method fails to link, so stop
            // here instead of handing the game a class it cannot resolve.
            Log.warn("hook bootstrap failed, refusing to instrument", failure);
            return;
        }

        String internalPrefix = target.replace('.', '/');
        FabricTransformer transformer = new FabricTransformer(internalPrefix, target);
        instrumentation.addTransformer(transformer, true);

        retransformLoaded(instrumentation, target);
        Log.info("done: " + transformer.patchedCount() + " class(es) rewritten, "
                + transformer.failedCount() + " failed");
    }

    /**
     * Makes {@link Hooks} visible to every loader, including bootstrap.
     *
     * <p>Note what is <em>not</em> done here: the agent jar itself is not appended.
     * It carries a shaded ASM, and anything on the bootstrap search path is resolved
     * before Knot's own copies — Mixin would then load ASM 9.6 ahead of the version
     * Fabric ships and break. Only the single hook class goes on bootstrap; ASM stays
     * on the system classloader where this agent lives.
     */
    private static void installHooksOnBootstrap(Instrumentation instrumentation) throws Exception {
        Path temp = Files.createTempFile("ollie-hooks-", ".jar");
        temp.toFile().deleteOnExit();

        try (InputStream in = Agent.class.getResourceAsStream(HOOK_CLASS_RESOURCE)) {
            if (in == null) throw new IllegalStateException(HOOK_CLASS_RESOURCE + " missing from agent.jar");
            try (OutputStream out = Files.newOutputStream(temp);
                 ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry(HOOK_ENTRY));
                in.transferTo(zip);
                zip.closeEntry();
            }
        }

        // Deliberately not closed: the JVM reads classes out of this file lazily,
        // for as long as the process lives.
        instrumentation.appendToBootstrapClassLoaderSearch(new JarFile(temp.toFile()));
        Log.info("hook class on the bootstrap loader: " + temp.toFile().getAbsolutePath());
    }

    /** One class at a time: a single bad retransform must not take the batch down. */
    private static void retransformLoaded(Instrumentation instrumentation, String displayPrefix) {
        List<Class<?>> candidates = new ArrayList<>();
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (!type.getName().startsWith(displayPrefix)) continue;
            if (!instrumentation.isModifiableClass(type)) continue;
            candidates.add(type);
        }

        Log.info("retransforming " + candidates.size() + " loaded class(es) under " + displayPrefix);

        int ok = 0;
        int skipped = 0;
        for (Class<?> type : candidates) {
            try {
                instrumentation.retransformClasses(type);
                ok++;
            } catch (Throwable failure) {
                skipped++;
                Log.warn("  skipped " + type.getName(), failure);
            }
        }
        Log.info("retransform accepted " + ok + ", refused " + skipped);
    }

    /**
     * Options arrive as {@code key=value,key=value}. Only {@code target} is read;
     * anything else is ignored so the attacher can grow options without this
     * breaking on an older jar.
     */
    private static String parseTarget(String options) {
        if (options == null || options.isBlank()) return DEFAULT_TARGET;
        for (String pair : options.split(",")) {
            int equals = pair.indexOf('=');
            if (equals <= 0) continue;
            String key = pair.substring(0, equals).trim();
            if (!key.equals("target")) continue;
            String value = pair.substring(equals + 1).trim();
            if (!value.isEmpty()) return value;
        }
        return DEFAULT_TARGET;
    }

    /** Kept for symmetry with tools that read it; the path itself is not needed. */
    static File selfJar() {
        try {
            return new File(Agent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception failure) {
            return null;
        }
    }
}
