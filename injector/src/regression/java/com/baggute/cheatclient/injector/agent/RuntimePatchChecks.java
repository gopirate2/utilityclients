package com.baggute.cheatclient.injector.agent;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;

/** Verifies injected branch frames in the JVM and hook sites in the actual game jars. */
public final class RuntimePatchChecks implements Opcodes {
    private RuntimePatchChecks() {}
    private static final String HOOKS = "com/baggute/cheatclient/GameplayHooks";
    public static void run() throws Exception {
        Loader loader = new Loader();
        Class<?> hooks = loader.define(HOOKS, hooks());
        String entity = "net/minecraft/world/entity/Entity";
        byte[] original = fixture(entity, "turn", "(DD)V");
        byte[] patched = RuntimePatcher.rewrite(entity, original);
        require(patched != null, "entity turn patched");
        require(RuntimePatcher.rewrite(entity, patched) == null, "runtime patch idempotence");
        Class<?> type = loader.define(entity, patched);
        Object instance = type.getConstructor().newInstance();
        var method = type.getMethod("turn", double.class, double.class);
        method.invoke(instance, 1d, 2d);
        require(type.getField("calls").getInt(instance) == 1, "unblocked body runs");
        hooks.getField("blocked").setBoolean(null, true);
        method.invoke(instance, 1d, 2d);
        require(type.getField("calls").getInt(instance) == 1, "blocked body skipped with valid frames");
        hooks.getField("blocked").setBoolean(null, false);

        String mouse = "net/minecraft/client/MouseHandler";
        Class<?> mouseType = loader.define(mouse, RuntimePatcher.rewrite(mouse, fixture(mouse, "onScroll", "(JDD)V")));
        mouseType.getMethod("onScroll", long.class, double.class, double.class).invoke(mouseType.getConstructor().newInstance(), 1L, 2d, 3d);
        String render = "net/minecraft/client/renderer/GameRenderer";
        Class<?> renderType = loader.define(render, RuntimePatcher.rewrite(render, fixture(render, "renderItemInHand", "()V")));
        renderType.getMethod("renderItemInHand").invoke(renderType.getConstructor().newInstance());

        String input = "net/minecraft/client/player/KeyboardInput";
        Class<?> inputType = loader.define(input, RuntimePatcher.rewrite(input, fixture(input, "tick", "()V")));
        inputType.getMethod("tick").invoke(inputType.getConstructor().newInstance());
        require(hooks.getField("calls").getInt(null) == 1, "input tail callback executes");
        String living = "net/minecraft/world/entity/LivingEntity";
        Class<?> livingType = loader.define(living, RuntimePatcher.rewrite(living, fixture(living, "maxUpStep", "()F")));
        require((Float) livingType.getMethod("maxUpStep").invoke(livingType.getConstructor().newInstance()) == 1.6f,
                "step hook preserves return stack");

        // A woven startup class must stay untouched, even if it has no runtime bridge calls.
        ClassNode woven = new ClassNode(); new ClassReader(original).accept(woven, 0);
        MethodNode marker = new MethodNode(ACC_PRIVATE, "handler$abc$utilityclient$turn", "()V", null, null);
        marker.instructions.add(new InsnNode(RETURN)); marker.maxLocals = 1; woven.methods.add(marker);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); woven.accept(writer);
        require(RuntimePatcher.rewrite(entity, writer.toByteArray()) == null, "startup hooks never duplicated");
        clickFrames();
        useFrames();
        perCallbackHooks();
        itemUseFrames();
        checkGameSites();
        System.out.println("PASS: runtime JVM branch/return verification, idempotence, startup deduplication and actual game hook sites");
    }

    private static void checkGameSites() throws Exception {
        Map<String, List<String>> targets = Map.ofEntries(
                Map.entry("net/minecraft/client/Minecraft",List.of("startAttack","continueAttack","startUseItem","tick")),
                Map.entry("net/minecraft/world/entity/player/Player",List.of("entityInteractionRange")),
                Map.entry("net/minecraft/world/entity/Entity", List.of("lerpMotion", "turn")),
                Map.entry("net/minecraft/world/entity/LivingEntity", List.of("knockback", "maxUpStep")),
                Map.entry("net/minecraft/client/multiplayer/ClientPacketListener", List.of("handleExplosion", "handleLogin", "handleRespawn", "handleLevelChunkWithLight", "handleMoveEntity", "handleEntityPositionSync", "handleTeleportEntity", "handleRemoveEntities")),
                Map.entry("net/minecraft/client/player/KeyboardInput", List.of("tick")),
                Map.entry("net/minecraft/client/Camera", List.of("update","calculateFov")),
                Map.entry("net/minecraft/client/renderer/LightmapRenderStateExtractor", List.of("extract")),
                Map.entry("net/minecraft/client/renderer/GameRenderer", List.of("renderItemInHand")),
                Map.entry("net/minecraft/client/MouseHandler", List.of("onScroll","turnPlayer")),
                Map.entry("net/minecraft/client/multiplayer/MultiPlayerGameMode", List.of("attack", "useItem","releaseUsingItem")),
                Map.entry("net/minecraft/client/gui/screens/inventory/AbstractContainerScreen", List.of("mouseClicked", "mouseDragged", "mouseReleased")));
        Map<String, byte[]> classes = new HashMap<>();
        Path cache = Path.of("..", ".gradle", "loom-cache", "minecraftMaven", "net", "minecraft");
        if (!Files.isDirectory(cache)) cache = Path.of(".gradle", "loom-cache", "minecraftMaven", "net", "minecraft");
        try (var files = Files.walk(cache)) {
            for (Path jar : files.filter(p -> p.toString().endsWith(".jar")).toList()) {
                try (JarFile archive = new JarFile(jar.toFile())) {
                    for (String target : targets.keySet()) {
                        var entry = archive.getJarEntry(target + ".class");
                        if (entry != null && !classes.containsKey(target))
                            try (var stream = archive.getInputStream(entry)) { classes.put(target, stream.readAllBytes()); }
                    }
                }
            }
        }
        for (var entry : targets.entrySet()) {
            byte[] bytes = classes.get(entry.getKey());
            require(bytes != null, "game class found: " + entry.getKey());
            byte[] patch = RuntimePatcher.rewrite(entry.getKey(), bytes);
            require(patch != null, "game class rewritten: " + entry.getKey());
            ClassNode node = new ClassNode(); new ClassReader(patch).accept(node, 0);
            for (String name : entry.getValue()) {
                boolean hasHook = node.methods.stream().filter(m -> m.name.equals(name)).anyMatch(m -> {
                    for (AbstractInsnNode insn : m.instructions)
                        if (insn instanceof MethodInsnNode call && call.owner.startsWith("com/baggute/cheatclient/")) return true;
                    return false;
                });
                require(hasHook, "actual hook site: " + entry.getKey() + "." + name);
            }
            require(RuntimePatcher.rewrite(entry.getKey(), patch) == null, "game patch idempotence: " + entry.getKey());
        }
    }
    private static byte[] fixture(String name, String method, String desc) {
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        out.visit(V17, ACC_PUBLIC, name, null, "java/lang/Object", null);
        out.visitField(ACC_PUBLIC, "calls", "I", null, null).visitEnd();
        constructor(out);
        MethodVisitor body = out.visitMethod(ACC_PUBLIC, method, desc, null, null); body.visitCode();
        if (desc.endsWith("F")) { body.visitLdcInsn(0.6f); body.visitInsn(FRETURN); }
        else {
            body.visitVarInsn(ALOAD, 0); body.visitInsn(DUP); body.visitFieldInsn(GETFIELD, name, "calls", "I");
            body.visitInsn(ICONST_1); body.visitInsn(IADD); body.visitFieldInsn(PUTFIELD, name, "calls", "I"); if(desc.endsWith("Z")){body.visitInsn(ICONST_1);body.visitInsn(IRETURN);}else body.visitInsn(RETURN);
        }
        body.visitMaxs(0, 0); body.visitEnd(); out.visitEnd(); return out.toByteArray();
    }

    private static void clickFrames() throws Exception {
        for(boolean continuous:new boolean[]{false,true}){
            Loader loader=new Loader();Class<?> hooks=loader.define(HOOKS,hooks());
            String name="net/minecraft/client/Minecraft",method=continuous?"continueAttack":"startAttack",desc=continuous?"(Z)V":"()Z";
            Class<?> type=loader.define(name,RuntimePatcher.rewrite(name,fixture(name,method,desc)));
            Object instance=type.getConstructor().newInstance();var call=continuous?type.getMethod(method,boolean.class):type.getMethod(method);
            Object result=continuous?call.invoke(instance,true):call.invoke(instance);
            require(type.getField("calls").getInt(instance)==1&&(continuous||Boolean.TRUE.equals(result)),"unblocked attack body runs");
            hooks.getField("blocked").setBoolean(null,true);result=continuous?call.invoke(instance,true):call.invoke(instance);
            require(type.getField("calls").getInt(instance)==1&&(continuous||Boolean.FALSE.equals(result)),"blocked attack returns with valid branch frame");
        }
    }

    private static void itemUseFrames() throws Exception {
        Loader loader = new Loader();
        String player = "net/minecraft/world/entity/player/Player", hand = "net/minecraft/world/InteractionHand";
        String result = "net/minecraft/world/InteractionResult", mode = "net/minecraft/client/multiplayer/MultiPlayerGameMode";
        for (String name : List.of(player, hand, result)) {
            ClassWriter type = new ClassWriter(ClassWriter.COMPUTE_MAXS); type.visit(V17, ACC_PUBLIC, name, null, "java/lang/Object", null);
            constructor(type); type.visitEnd(); loader.define(name, type.toByteArray());
        }
        String bridgeName = "com/baggute/cheatclient/LateBridge";
        ClassWriter bridge = new ClassWriter(ClassWriter.COMPUTE_MAXS); bridge.visit(V17, ACC_PUBLIC, bridgeName, null, "java/lang/Object", null);
        bridge.visitField(ACC_PUBLIC | ACC_STATIC, "snapshot", "Ljava/lang/Object;", null, null).visitEnd(); constructor(bridge);
        MethodVisitor capture = bridge.visitMethod(ACC_PUBLIC | ACC_STATIC, "captureItemUse", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", null, null);
        capture.visitCode(); capture.visitVarInsn(ALOAD, 0); capture.visitInsn(ARETURN); capture.visitMaxs(0, 0); capture.visitEnd();
        MethodVisitor complete = bridge.visitMethod(ACC_PUBLIC | ACC_STATIC, "completeItemUse", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", null, null);
        complete.visitCode(); complete.visitVarInsn(ALOAD, 1); complete.visitFieldInsn(PUTSTATIC, bridgeName, "snapshot", "Ljava/lang/Object;");
        complete.visitVarInsn(ALOAD, 0); complete.visitInsn(ARETURN); complete.visitMaxs(0, 0); complete.visitEnd(); bridge.visitEnd();
        Class<?> bridgeType = loader.define(bridgeName, bridge.toByteArray());
        Class<?> hooksType = loader.define(HOOKS, hooks());
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS); out.visit(V17, ACC_PUBLIC, mode, null, "java/lang/Object", null);
        out.visitField(ACC_PUBLIC, "result", "L" + result + ";", null, null).visitEnd(); constructor(out);
        MethodVisitor use = out.visitMethod(ACC_PUBLIC, "useItem", "(L" + player + ";L" + hand + ";)L" + result + ";", null, null);
        use.visitCode(); Label ordinary = new Label(); use.visitVarInsn(ALOAD, 2); use.visitJumpInsn(IFNONNULL, ordinary);
        use.visitVarInsn(ALOAD, 0); use.visitFieldInsn(GETFIELD, mode, "result", "L" + result + ";"); use.visitInsn(ARETURN);
        use.visitLabel(ordinary); use.visitInsn(LCONST_1); use.visitVarInsn(LSTORE, 3);
        use.visitVarInsn(ALOAD, 0); use.visitFieldInsn(GETFIELD, mode, "result", "L" + result + ";"); use.visitVarInsn(ASTORE, 5);
        Label returned = new Label(); use.visitVarInsn(LLOAD, 3); use.visitInsn(LCONST_0); use.visitInsn(LCMP); use.visitJumpInsn(IFGT, returned);
        use.visitInsn(ACONST_NULL); use.visitInsn(ARETURN); use.visitLabel(returned); use.visitVarInsn(ALOAD, 5); use.visitInsn(ARETURN);
        use.visitMaxs(0, 0); use.visitEnd();
        MethodVisitor release=out.visitMethod(ACC_PUBLIC,"releaseUsingItem","(L"+player+";)V",null,null);release.visitCode();
        Label releaseBody=new Label();release.visitVarInsn(ALOAD,1);release.visitJumpInsn(IFNONNULL,releaseBody);release.visitInsn(RETURN);
        release.visitLabel(releaseBody);release.visitInsn(LCONST_1);release.visitVarInsn(LSTORE,2);release.visitInsn(RETURN);
        release.visitMaxs(0,0);release.visitEnd();out.visitEnd();
        byte[] patched = RuntimePatcher.rewrite(mode, out.toByteArray());
        require(patched != null && RuntimePatcher.rewrite(mode, patched) == null, "item-use patch is installed once");
        Class<?> type = loader.define(mode, patched); Object instance = type.getConstructor().newInstance();
        Class<?> playerType = Class.forName(player.replace('/', '.'), true, loader), handType = Class.forName(hand.replace('/', '.'), true, loader);
        Object user = playerType.getConstructor().newInstance(), usedHand = handType.getConstructor().newInstance();
        Object expected = Class.forName(result.replace('/', '.'), true, loader).getConstructor().newInstance(); type.getField("result").set(instance, expected);
        var method = type.getMethod("useItem", playerType, handType);
        require(method.invoke(instance, user, null) == expected && bridgeType.getField("snapshot").get(null) == user,
                "early return keeps the capture local and original result");
        require(method.invoke(instance, user, usedHand) == expected && bridgeType.getField("snapshot").get(null) == user,
                "branched return with long and object locals verifies in the JVM");
        var releaseMethod=type.getMethod("releaseUsingItem",playerType);releaseMethod.invoke(instance,user);
        require(hooksType.getField("token").get(null)==user&&hooksType.getField("releaseEnds").getInt(null)==1,"bow release token survives wide locals and restores on ordinary return");
        releaseMethod.invoke(instance,new Object[]{null});require(hooksType.getField("releaseEnds").getInt(null)==2,"bow release restores on early return");
    }
    private static void useFrames() throws Exception {
        Loader loader = new Loader(); Class<?> hooks = loader.define(HOOKS, hooks());
        String name = "net/minecraft/client/Minecraft";
        Class<?> type = loader.define(name, RuntimePatcher.rewrite(name, fixture(name, "startUseItem", "()V")));
        Object instance = type.getConstructor().newInstance();
        type.getMethod("startUseItem").invoke(instance);
        require(type.getField("calls").getInt(instance) == 1, "unblocked use body runs");
        hooks.getField("blocked").setBoolean(null, true);
        type.getMethod("startUseItem").invoke(instance);
        require(type.getField("calls").getInt(instance) == 1, "blocked use returns with a valid branch frame");
    }
    private static void perCallbackHooks() throws Exception {
        // A method already carrying an older callback (blockAttack) must still
        // receive a callback added later (afterAttack); the old whole-method skip
        // silently dropped the newer one on re-injection.
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        String name = "net/minecraft/client/multiplayer/MultiPlayerGameMode";
        out.visit(V17, ACC_PUBLIC, name, null, "java/lang/Object", null); constructor(out);
        MethodVisitor attack = out.visitMethod(ACC_PUBLIC, "attack",
                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V", null, null);
        attack.visitCode(); attack.visitVarInsn(ALOAD, 1); attack.visitVarInsn(ALOAD, 2);
        attack.visitMethodInsn(INVOKESTATIC, HOOKS, "blockAttack", "(Ljava/lang/Object;Ljava/lang/Object;)Z", false);
        attack.visitInsn(POP); attack.visitInsn(RETURN); attack.visitMaxs(0, 0); attack.visitEnd(); out.visitEnd();
        byte[] patched = RuntimePatcher.rewrite(name, out.toByteArray());
        require(patched != null, "an existing older hook does not suppress a newer callback");
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        MethodNode method = node.methods.stream().filter(m -> m.name.equals("attack")).findFirst().orElseThrow();
        long after = java.util.stream.StreamSupport.stream(method.instructions.spliterator(), false)
                .filter(i -> i instanceof MethodInsnNode c && c.owner.equals(HOOKS) && c.name.equals("afterAttack")).count();
        require(after == 1, "missing afterAttack callback added beside the existing blockAttack");
        require(RuntimePatcher.rewrite(name, patched) == null, "per-callback patch is idempotent");

        // Guard-shaped existing blockAttack (IFEQ body; RETURN; body:) must not get
        // afterAttack on its early return; only the real body return gets it.
        ClassWriter guardedOut = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        guardedOut.visit(V17, ACC_PUBLIC, name, null, "java/lang/Object", null); constructor(guardedOut);
        MethodVisitor guardedAttack = guardedOut.visitMethod(ACC_PUBLIC, "attack",
                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V", null, null);
        guardedAttack.visitCode(); guardedAttack.visitVarInsn(ALOAD, 1); guardedAttack.visitVarInsn(ALOAD, 2);
        guardedAttack.visitMethodInsn(INVOKESTATIC, HOOKS, "blockAttack", "(Ljava/lang/Object;Ljava/lang/Object;)Z", false);
        Label guardBody = new Label(); guardedAttack.visitJumpInsn(IFEQ, guardBody);
        guardedAttack.visitInsn(RETURN); guardedAttack.visitLabel(guardBody); guardedAttack.visitInsn(RETURN);
        guardedAttack.visitMaxs(0, 0); guardedAttack.visitEnd(); guardedOut.visitEnd();
        byte[] guarded = RuntimePatcher.rewrite(name, guardedOut.toByteArray());
        require(guarded != null, "guarded attack receives afterAttack");
        ClassNode guardedNode = new ClassNode(); new ClassReader(guarded).accept(guardedNode, 0);
        MethodNode guardedMethod = guardedNode.methods.stream().filter(m -> m.name.equals("attack")).findFirst().orElseThrow();
        long guardedAfter = java.util.stream.StreamSupport.stream(guardedMethod.instructions.spliterator(), false)
                .filter(i -> i instanceof MethodInsnNode c && c.owner.equals(HOOKS) && c.name.equals("afterAttack")).count();
        require(guardedAfter == 1, "afterAttack only on the real return, not the blockAttack guard return");
    }
    private static byte[] hooks() {
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        out.visit(V17, ACC_PUBLIC, HOOKS, null, "java/lang/Object", null);
        out.visitField(ACC_PUBLIC | ACC_STATIC, "blocked", "Z", null, null).visitEnd();
        out.visitField(ACC_PUBLIC | ACC_STATIC, "calls", "I", null, null).visitEnd(); constructor(out);
        for (var entry : Map.of("turn", "(Ljava/lang/Object;DD)Z", "scroll", "(D)Z", "hideHand", "()Z", "blockClick", "(Ljava/lang/Object;)Z", "blockUse", "(Ljava/lang/Object;)Z", "blockAttack", "(Ljava/lang/Object;Ljava/lang/Object;)Z", "afterAttack", "(Ljava/lang/Object;Ljava/lang/Object;)V").entrySet()) {
            var body = out.visitMethod(ACC_PUBLIC | ACC_STATIC, entry.getKey(), entry.getValue(), null, null); body.visitCode();
            if (entry.getValue().endsWith(")V")) body.visitInsn(RETURN);
            else { body.visitFieldInsn(GETSTATIC, HOOKS, "blocked", "Z"); body.visitInsn(IRETURN); }
            body.visitMaxs(0, 0); body.visitEnd();
        }
        var freeze = out.visitMethod(ACC_PUBLIC | ACC_STATIC, "freezeInput", "(Ljava/lang/Object;)V", null, null); freeze.visitCode();
        freeze.visitFieldInsn(GETSTATIC, HOOKS, "calls", "I"); freeze.visitInsn(ICONST_1); freeze.visitInsn(IADD);
        freeze.visitFieldInsn(PUTSTATIC, HOOKS, "calls", "I"); freeze.visitInsn(RETURN); freeze.visitMaxs(0, 0); freeze.visitEnd();
        var step = out.visitMethod(ACC_PUBLIC | ACC_STATIC, "stepHeight", "(FLjava/lang/Object;)F", null, null); step.visitCode();
        step.visitVarInsn(FLOAD, 0); step.visitInsn(FCONST_1); step.visitInsn(FADD); step.visitInsn(FRETURN); step.visitMaxs(0, 0); step.visitEnd();
        out.visitField(ACC_PUBLIC|ACC_STATIC,"token","Ljava/lang/Object;",null,null).visitEnd();
        out.visitField(ACC_PUBLIC|ACC_STATIC,"releaseEnds","I",null,null).visitEnd();
        var begin=out.visitMethod(ACC_PUBLIC|ACC_STATIC,"beginBowRelease","(Ljava/lang/Object;)Ljava/lang/Object;",null,null);begin.visitCode();begin.visitVarInsn(ALOAD,0);begin.visitInsn(ARETURN);begin.visitMaxs(0,0);begin.visitEnd();
        var end=out.visitMethod(ACC_PUBLIC|ACC_STATIC,"endBowRelease","(Ljava/lang/Object;Ljava/lang/Object;)V",null,null);end.visitCode();
        end.visitVarInsn(ALOAD,1);end.visitFieldInsn(PUTSTATIC,HOOKS,"token","Ljava/lang/Object;");end.visitFieldInsn(GETSTATIC,HOOKS,"releaseEnds","I");end.visitInsn(ICONST_1);end.visitInsn(IADD);end.visitFieldInsn(PUTSTATIC,HOOKS,"releaseEnds","I");end.visitInsn(RETURN);end.visitMaxs(0,0);end.visitEnd();
        out.visitEnd(); return out.toByteArray();
    }
    private static void constructor(ClassWriter out) {
        var init = out.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null); init.visitCode(); init.visitVarInsn(ALOAD, 0);
        init.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false); init.visitInsn(RETURN); init.visitMaxs(0, 0); init.visitEnd();
    }
    private static final class Loader extends ClassLoader {
        Class<?> define(String name, byte[] bytes) { return defineClass(name.replace('/', '.'), bytes, 0, bytes.length); }
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
