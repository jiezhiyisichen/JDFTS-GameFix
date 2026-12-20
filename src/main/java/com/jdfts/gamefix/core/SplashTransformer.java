package com.jdfts.gamefix.core;

import net.minecraft.launchwrapper.IClassTransformer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Rewrites Forge's splash rendering thread so the drawing loop can be replaced
 * by <code>com.jdfts.gamefix.splash.SplashController</code>.
 *
 * <p>Verified against forge-1.12.2-14.23.5.2847: the splash screen is drawn by the
 * anonymous <code>net.minecraftforge.fml.client.SplashProgress$2</code> runnable,
 * whose <code>run()V</code> holds the whole frame loop. We keep the original body
 * under the name <code>jdfts$originalRun</code> so a failure at runtime can fall
 * back to vanilla-forge behaviour instead of leaving a black window.</p>
 *
 * <p>Second patch, on <code>SplashProgress</code> itself: <code>finish()</code>
 * unconditionally calls <code>delete()</code> on the three splash textures that
 * the original loop would have created. Because the takeover skips that loop
 * those fields stay null, so the calls are redirected to a null-safe helper.</p>
 */
public class SplashTransformer implements IClassTransformer {

    private static final Logger LOG = LogManager.getLogger("JDFTS-gamefix");

    private static final String TARGET = "net.minecraftforge.fml.client.SplashProgress$2";
    private static final String TARGET_SPLASH = "net.minecraftforge.fml.client.SplashProgress";
    private static final String SPLASH_INTERNAL = "net/minecraftforge/fml/client/SplashProgress";
    private static final String TEXTURE_INTERNAL = "net/minecraftforge/fml/client/SplashProgress$Texture";
    private static final String HOOK = "com/jdfts/gamefix/splash/SplashController";
    private static final String ORIGINAL_NAME = "jdfts$originalRun";

    private static final String[] SPLASH_TEXTURES = { "fontTexture", "logoTexture", "forgeTexture" };

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass == null) {
            return null;
        }
        if (TARGET.equals(name) || TARGET.equals(transformedName)) {
            return patchRunner(basicClass);
        }
        if (TARGET_SPLASH.equals(name) || TARGET_SPLASH.equals(transformedName)) {
            return patchSplash(basicClass);
        }
        return basicClass;
    }

    private byte[] patchRunner(byte[] basicClass) {
        try {
            ClassReader reader = new ClassReader(basicClass);
            ClassNode node = new ClassNode(Opcodes.ASM5);
            reader.accept(node, 0);

            MethodNode run = findMethod(node, "run", "()V");
            if (run == null) {
                LOG.warn("[JDFTS] {} has no run()V, splash takeover skipped", TARGET);
                return basicClass;
            }
            if (findMethod(node, ORIGINAL_NAME, "()V") != null) {
                return basicClass;
            }

            // Keep the stock loop under a callable name for the fallback path.
            MethodNode original = new MethodNode(Opcodes.ASM5, Opcodes.ACC_PUBLIC, ORIGINAL_NAME, "()V", null, null);
            run.accept(original);
            original.name = ORIGINAL_NAME;
            node.methods.add(original);

            // Replace run() with a single delegation to our controller.
            run.instructions.clear();
            run.tryCatchBlocks.clear();
            run.localVariables = null;
            run.visibleLocalVariableAnnotations = null;
            run.invisibleLocalVariableAnnotations = null;

            InsnList code = run.instructions;
            code.add(new VarInsnNode(Opcodes.ALOAD, 0));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "takeOver", "(Ljava/lang/Runnable;)V", false));
            code.add(new InsnNode(Opcodes.RETURN));

            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            byte[] patched = writer.toByteArray();
            LOG.info("[JDFTS] splash rendering thread patched ({} bytes -> {} bytes)", basicClass.length, patched.length);
            return patched;
        } catch (Throwable t) {
            LOG.error("[JDFTS] failed to patch " + TARGET + ", keeping Forge splash", t);
            return basicClass;
        }
    }

    /**
     * Makes SplashProgress.finish() tolerate the splash textures being null:
     * GETSTATIC {fontTexture,logoTexture,forgeTexture}; INVOKEVIRTUAL delete()V
     * becomes GETSTATIC x; INVOKESTATIC SplashController.safeDeleteTexture(Object)V.
     */
    private byte[] patchSplash(byte[] basicClass) {
        try {
            ClassReader reader = new ClassReader(basicClass);
            ClassNode node = new ClassNode(Opcodes.ASM5);
            reader.accept(node, 0);

            int guarded = 0;
            for (MethodNode m : node.methods) {
                if (!"finish".equals(m.name)) {
                    continue;
                }
                for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (!(insn instanceof FieldInsnNode)) {
                        continue;
                    }
                    FieldInsnNode field = (FieldInsnNode) insn;
                    if (field.getOpcode() != Opcodes.GETSTATIC || !SPLASH_INTERNAL.equals(field.owner)) {
                        continue;
                    }
                    if (!isSplashTexture(field.name)) {
                        continue;
                    }
                    AbstractInsnNode next = insn.getNext();
                    if (next instanceof MethodInsnNode) {
                        MethodInsnNode call = (MethodInsnNode) next;
                        if (call.getOpcode() == Opcodes.INVOKEVIRTUAL
                                && TEXTURE_INTERNAL.equals(call.owner)
                                && "delete".equals(call.name)
                                && "()V".equals(call.desc)) {
                            m.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                                    HOOK, "safeDeleteTexture", "(Ljava/lang/Object;)V", false));
                            guarded++;
                        }
                    }
                }
            }
            if (guarded == 0) {
                LOG.warn("[JDFTS] no splash texture cleanup calls found in SplashProgress.finish(); left unchanged");
                return basicClass;
            }

            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            byte[] patched = writer.toByteArray();
            LOG.info("[JDFTS] SplashProgress.finish patched ({} texture cleanup call(s))", guarded);
            return patched;
        } catch (Throwable t) {
            LOG.error("[JDFTS] failed to patch " + TARGET_SPLASH, t);
            return basicClass;
        }
    }

    private static boolean isSplashTexture(String fieldName) {
        for (int i = 0; i < SPLASH_TEXTURES.length; i++) {
            if (SPLASH_TEXTURES[i].equals(fieldName)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String methodName, String desc) {
        for (MethodNode m : node.methods) {
            if (methodName.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }
}
