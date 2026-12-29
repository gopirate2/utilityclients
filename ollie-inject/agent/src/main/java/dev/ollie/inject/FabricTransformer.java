package dev.ollie.inject;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Passes every class whose internal name starts with the target prefix to
 * {@link Patch}, and touches nothing else.
 *
 * <p>Returning {@code null} means "leave this class alone". Any throwable is
 * swallowed and also returns {@code null}: a transformer that throws during
 * retransformation fails the whole batch, so one unparseable class would otherwise
 * cost every other class in the same call.
 */
public final class FabricTransformer implements ClassFileTransformer {

    private final String prefix;
    private final String displayPrefix;

    /** Real counts. A retransform that returns null still "succeeds", so the
     *  JVM cannot tell us whether a class was actually rewritten. */
    private final AtomicLong patched = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();

    public FabricTransformer(String prefixInternal, String displayPrefix) {
        this.prefix = prefixInternal;
        this.displayPrefix = displayPrefix;
    }

    @Override
    public byte[] transform(Module module, ClassLoader loader, String className,
                            Class<?> classBeingRedefined, ProtectionDomain protectionDomain,
                            byte[] classfileBuffer) {
        if (className == null || !className.startsWith(prefix)) return null;

        // The whole point of the first run: prove which loader is handing us the
        // class. Under Fabric that is KnotClassLoader, never the app loader.
        String loaderName = loader == null ? "bootstrap" : loader.getClass().getName();
        Log.info("hit " + className + " via " + loaderName);

        try {
            byte[] rewritten = Patch.apply(classfileBuffer, className, loader);
            if (rewritten == classfileBuffer) {
                Log.info("no methods to patch in " + className);
            } else {
                patched.incrementAndGet();
            }
            return rewritten;
        } catch (Throwable failure) {
            failed.incrementAndGet();
            Log.warn("patch failed for " + className, failure);
            // The usual cause on a JDK newer than the jar's ASM: class files past
            // the reader's supported major version. Say so instead of leaving a
            // bare IllegalArgumentException in the log.
            if (String.valueOf(failure.getMessage()).contains("major version")) {
                Log.info("  this ASM cannot read that class file version; bump "
                        + "org.ow2.asm to a release that supports it");
            }
            return null;
        }
    }

    public String prefix() {
        return displayPrefix;
    }

    public long patchedCount() {
        return patched.get();
    }

    public long failedCount() {
        return failed.get();
    }
}
