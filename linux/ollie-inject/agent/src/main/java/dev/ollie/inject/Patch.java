package dev.ollie.inject;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * The bytecode edit: at the head of every method, push {@code class#method} and
 * call {@code Hooks.onEnter(String)}.
 *
 * <p>Constructors and static initialisers are skipped. Instrumenting {@code <init>}
 * is legal but pointless here, and it is the fastest way to break superclass calls;
 * {@code <clinit>} runs before the bootstrap hook class is guaranteed visible.
 */
public final class Patch {

    private static final String HOOKS = "dev/ollie/inject/Hooks";
    private static final String HOOK_DESCRIPTOR = "(Ljava/lang/String;)V";

    private Patch() {
    }

    /**
     * @param bytes     original class bytes
     * @param className internal name ({@code net/minecraft/client/Minecraft})
     * @param loader    the class's own loader, used to resolve frames
     * @return rewritten bytes, or the input unchanged when there is nothing to patch
     */
    public static byte[] apply(byte[] bytes, String className, ClassLoader loader) {
        ClassReader reader = new ClassReader(bytes);
        ClassNode node = new ClassNode(Opcodes.ASM9);
        reader.accept(node, ClassReader.EXPAND_FRAMES);

        String dotted = className.replace('/', '.');
        int patched = 0;

        for (MethodNode method : node.methods) {
            if (method.name.equals("<init>") || method.name.equals("<clinit>")) continue;
            // abstract and native methods have no body to prepend to.
            if (method.instructions == null || method.instructions.size() == 0) continue;
            if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;

            InsnList prologue = new InsnList();
            prologue.add(new LdcInsnNode(dotted + "#" + method.name));
            prologue.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC, HOOKS, "onEnter", HOOK_DESCRIPTOR, false));
            method.instructions.insert(prologue);
            patched++;
        }

        if (patched == 0) return bytes;

        // COMPUTE_FRAMES also recomputes maxStack/maxLocals, which is required:
        // the inserted call changes both, and stale values fail verification.
        ClassWriter writer = new LoaderAwareWriter(reader, ClassWriter.COMPUTE_FRAMES, loader);
        node.accept(writer);
        return writer.toByteArray();
    }

    /**
     * Frame computation needs a common supertype for every merge point, and the
     * default implementation calls {@code Class.forName} on the agent's own loader
     * — which cannot see Minecraft's names. This resolves through the class's real
     * loader instead, and falls back to {@code Object} rather than failing the whole
     * transform when a type is genuinely unresolvable.
     */
    private static final class LoaderAwareWriter extends ClassWriter {

        private final ClassLoader loader;

        LoaderAwareWriter(ClassReader reader, int flags, ClassLoader loader) {
            super(reader, flags);
            this.loader = loader == null ? ClassLoader.getSystemClassLoader() : loader;
        }

        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            try {
                Class<?> left = Class.forName(type1.replace('/', '.'), false, loader);
                Class<?> right = Class.forName(type2.replace('/', '.'), false, loader);

                if (left.isAssignableFrom(right)) return type1;
                if (right.isAssignableFrom(left)) return type2;
                if (left.isInterface() || right.isInterface()) return "java/lang/Object";

                Class<?> walk = left;
                do {
                    walk = walk.getSuperclass();
                } while (walk != null && !walk.isAssignableFrom(right));

                return walk == null ? "java/lang/Object" : walk.getName().replace('.', '/');
            } catch (Throwable failure) {
                return "java/lang/Object";
            }
        }
    }
}
