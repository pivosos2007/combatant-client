/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.concurrent.atomic.AtomicLong;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.ClassNode;

final class TraceTransformer implements ClassFileTransformer {
    private static final String GL_BACKEND = "combatant/client/render/engine/rhi/backend/gl/CombatantGlBackend";
    private static final String VK_BACKEND = "combatant/client/render/engine/rhi/backend/vulkan/CombatantVulkanBackend";
    private static final String GL_ADVANCED = "combatant/client/render/engine/rhi/backend/gl/GlAdvancedShaderBackend";
    private static final String VK_ADVANCED = "combatant/client/render/engine/rhi/backend/vulkan/VulkanAdvancedShaderBackend";
    private static final String GL_DEVICE = "com/mojang/renderpearl/backend/opengl/GlDevice";
    private static final String VK_DEVICE = "com/mojang/renderpearl/backend/vulkan/VulkanDevice";
    private static final String FRONTEND_ENCODER = "com/mojang/renderpearl/frontend/FrontendCommandEncoder";
    private static final String FRONTEND_PASS = "com/mojang/renderpearl/frontend/FrontendRenderPass";
    private static final String SUBMISSION = "com/mojang/renderpearl/backend/vulkan/VulkanQueue$Submission";
    private static final String TASK_SCOPE = "combatant/client/runtime/task/TaskScope";
    private static final String TASK_TYPE = TASK_SCOPE + "$Task";
    private static final String[] ALLOWED = {"combatant/client", "net/minecraft", "com/mojang/renderpearl",
            "com/mojang/blaze3d", "net/caffeinemc/mods/sodium", "net/irisshaders/iris", "com/caoccao/javet"};
    private static final String V8_RUNTIME = "com/caoccao/javet/interop/V8Runtime";
    private static final String UI_SCRIPT = "combatant/client/render/engine/renderer/ui/runtime/script/";
    private static final String HMI_SCRIPT = "combatant/client/features/hmi_recode/script/";
    private static final String RIG_SCRIPT = "combatant/client/features/playeranimator/script/";
    private static final Method JS_ENTER = new Method("jsEnter", "(JLjava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;");
    private static final Method SCRIPT_TASK_WRAP = new Method("wrapScriptTask", "(JLjava/lang/Runnable;)Ljava/lang/Runnable;");
    private static final Method SCRIPT_TASK_SUBMITTED = new Method("scriptTaskSubmitted", "(JLjava/lang/Object;Z)V");
    private static final Method JS_EXIT = new Method("jsExit", "(Ljava/lang/Object;Z)V");
    private static final Type BRIDGE = Type.getType(TraceBridge.class);
    private static final Method ENTER = new Method("enter", "(JLjava/lang/String;Z)Ljava/lang/Object;");
    private static final Method EXIT = new Method("exit", "(Ljava/lang/Object;Z)V");
    private static final Method FRAME_BEGIN = new Method("frameBegin", "(JJ)V");
    private static final Method FRAME = new Method("frame", "(J)V");
    private static final Method GPU_CLOSED = new Method("gpuBackendClosed", "(JLjava/lang/Object;)V");
    private static final Method DRAW_CONTEXT = new Method("drawContext", "(JLjava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;");
    private static final Method DRAW_CONTEXT_EXIT = new Method("drawContextExit", "(Ljava/lang/Object;)V");
    private static final Method GPU_PASS = new Method("gpuPass", "(Ljava/lang/Object;Ljava/lang/Object;J)V");
    private static final Method GPU_BUFFER = new Method("gpuCommandBuffer", "(Ljava/lang/Object;J)V");
    private static final Method GPU_ENQUEUED = new Method("gpuEnqueued", "(JLjava/lang/Object;Ljava/lang/Object;I)V");
    private static final Method GPU_SEMAPHORE = new Method("gpuSemaphore", "(JLjava/lang/Object;IJJJZ)V");
    private static final Method TASK_AWAIT_BEGIN = new Method("taskAwaitBegin", "(JLjava/lang/Object;)Ljava/lang/Object;");
    private static final Method TASK_AWAIT_END = new Method("taskAwaitEnd", "(Ljava/lang/Object;Z)V");
    private static final Method TASK_RESERVED = new Method("taskReserved", "(Ljava/lang/Object;J)V");
    private static final Method TASK_DISPATCHED = new Method("taskDispatched", "(JLjava/lang/Object;)Ljava/lang/Object;");
    private static final Method TASK_FINISHED = new Method("taskFinished", "(Ljava/lang/Object;Z)V");
    private static final Method TASK_CANCELLED = new Method("taskCancelled", "(Ljava/lang/Object;J)V");
    volatile Plan plan;
    private volatile Class<?> requestedClass;
    private volatile Outcome requestedOutcome;
    record Outcome(int methods, int roots, int gpu, int frameHooks) {}
    void beginRetransform(Class<?> type) { requestedOutcome = null; requestedClass = type; }
    Outcome endRetransform() { requestedClass = null; Outcome result = requestedOutcome; requestedOutcome = null; return result; }
    final AtomicLong classes = new AtomicLong(), methods = new AtomicLong(), roots = new AtomicLong(),
            gpuMethods = new AtomicLong(), frameHooks = new AtomicLong(), failures = new AtomicLong();
    private volatile String lastFailure = "none";
    private volatile String regionStatus = "none";

    record Plan(long generation, TraceBridge.Selection selection, boolean gpu, boolean drawOnly, boolean js) {
        Plan {
            String prefix = selection.prefix().replace('.', '/');
            boolean allowed = false;
            for (String base : ALLOWED) if (matches(base, prefix)) { allowed = true; break; }
            if (!allowed) throw new IllegalArgumentException("Trace prefix outside eligible client packages");
            if (selection.rootClass() != null && !matches(prefix, selection.rootClass().replace('.', '/')))
                throw new IllegalArgumentException("Root class must be within trace prefix");
        }
        private static boolean matches(String prefix, String name) {
            return prefix.endsWith("/") ? name.startsWith(prefix)
                    : name.equals(prefix) || name.startsWith(prefix + "$") || name.startsWith(prefix + "/");
        }
        boolean selected(String name) {
            if (name == null || name.contains("/profiling/") || name.contains("/ProfilerCommand")) return false;
            return !drawOnly && (matches(selection.prefix().replace('.', '/'), name)
                    || (js && (name.startsWith(UI_SCRIPT) || name.startsWith(HMI_SCRIPT) || name.startsWith(RIG_SCRIPT)
                    || name.startsWith("com/caoccao/javet/interop/converters/"))));
        }
        boolean selectClass(String name) {
            return GL_BACKEND.equals(name) || VK_BACKEND.equals(name) || TASK_SCOPE.equals(name) || TASK_TYPE.equals(name)
                    || (gpu && GpuCallSites.eligible(name)) || (js && V8_RUNTIME.equals(name)) || selected(name);
        }
        boolean root(String owner, String name, String descriptor) {
            return selection.rootClass() != null && owner.equals(selection.rootClass().replace('.', '/'))
                    && name.equals(selection.rootMethod())
                    && (selection.descriptor() == null || descriptor.equals(selection.descriptor()));
        }
    }

    private static boolean jsBoundary(String owner, String name, String descriptor) {
        if (!V8_RUNTIME.equals(owner)) return false;
        String value = "Lcom/caoccao/javet/values/V8Value;";
        String array = "[" + value;
        String ref = "Lcom/caoccao/javet/values/reference/";
        String object = ref + "IV8ValueObject;";
        String args = switch (name) {
            case "execute" -> "Ljava/lang/String;[BLcom/caoccao/javet/interop/V8ScriptOrigin;Z";
            case "functionCall" -> object + value + "Z" + array;
            case "functionCallAsConstructor" -> object + array;
            case "objectInvoke" -> object + "Ljava/lang/String;Z" + array;
            case "moduleEvaluate" -> ref + "IV8Module;Z";
            case "scriptRun" -> ref + "IV8Script;Z";
            default -> null;
        };
        return args != null && descriptor.equals("(" + args + ")" + value);
    }

    void clearCounts() { classes.set(0); methods.set(0); roots.set(0); gpuMethods.set(0); frameHooks.set(0); failures.set(0); lastFailure = "none"; regionStatus = "none"; }
    String summary() { return "emittedClasses=" + classes + ", methods=" + methods + ", roots=" + roots
            + ", gpuBoundaries=" + gpuMethods + ", frameHooks=" + frameHooks + ", transformFailures=" + failures + ", lastFailure=" + lastFailure + ", region=" + regionStatus; }

    @Override public byte[] transform(Module module, ClassLoader loader, String owner, Class<?> redefining,
                                      ProtectionDomain domain, byte[] bytes) {
        Plan current = plan;
        if (current == null || loader == null || !current.selectClass(owner)) return null;
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                @Override protected ClassLoader getClassLoader() { return loader; }
            };
            int[] counts = new int[4];
            boolean[] changed = {false};
            ClassNode tree = new ClassNode(Opcodes.ASM9);
            reader.accept(tree, ClassReader.EXPAND_FRAMES);
            boolean regionInstalled = false;
            if (current.selection().region() != null && owner.equals(current.selection().rootClass().replace('.', '/'))) {
                var target = tree.methods.stream().filter(m -> current.root(owner, m.name, m.desc)).findFirst();
                if (target.isEmpty()) regionStatus = "exact method not found";
                else {
                    String label = owner.replace('/', '.') + "#" + target.get().name + target.get().desc
                            + " [loader=" + Integer.toHexString(System.identityHashCode(loader))
                            + ", source=" + (tree.sourceFile == null ? "?" : tree.sourceFile) + "]";
                    var result = RegionInstrumenter.instrument(target.get(), current.selection().region(), current.generation(), label);
                    regionInstalled = result.regions() > 0;
                    regionStatus = regionInstalled ? "regions=" + result.regions() : result.rejection();
                }
                if (!regionInstalled) return null;
                changed[0] = true;
            }
            if (current.gpu() && GpuCallSites.eligible(owner)) {
                var sites = GpuCallSites.instrument(tree, current.generation());
                counts[2] = sites.work();
                changed[0] |= sites.work() != 0 || sites.bindings() != 0;
            }
            boolean infrastructure = GL_BACKEND.equals(owner) || VK_BACKEND.equals(owner)
                    || TASK_SCOPE.equals(owner) || TASK_TYPE.equals(owner) || GL_DEVICE.equals(owner) || VK_DEVICE.equals(owner)
                    || FRONTEND_PASS.equals(owner) || FRONTEND_ENCODER.equals(owner) || SUBMISSION.equals(owner)
                    || owner.equals("com/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder")
                    || GL_ADVANCED.equals(owner) || VK_ADVANCED.equals(owner) || (current.js() && V8_RUNTIME.equals(owner));
            if (!changed[0] && !current.selected(owner) && !infrastructure
                    && (!current.gpu() || tree.methods.stream().noneMatch(m -> GpuCallSites.cpuBoundary(owner, m.name, m.desc)))) return null;
            tree.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                    MethodVisitor delegate = super.visitMethod(access, name, desc, signature, exceptions);
                    if (delegate == null || (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                            || name.equals("<init>") || name.equals("<clinit>")) return delegate;
                    boolean jsBoundary = current.js() && jsBoundary(owner, name, desc);
                    boolean scriptTask = current.js() && owner.equals(UI_SCRIPT + "UiScriptWorkerPool")
                            && name.equals("submit") && desc.equals("(ILjava/lang/Runnable;)Z");
                    boolean trace = jsBoundary || current.selected(owner) || (current.gpu() && GpuCallSites.cpuBoundary(owner, name, desc));
                    boolean backend = GL_BACKEND.equals(owner) || VK_BACKEND.equals(owner);
                    boolean frameBegin = backend && name.equals("beginFrame") && desc.equals("(J)V");
                    boolean frame = backend && name.equals("framePresented") && desc.equals("()V");
                    boolean frontendDraw = FRONTEND_PASS.equals(owner) && GpuCallSites.drawMethod(name);
                    boolean advancedCommand = (GL_ADVANCED.equals(owner) || VK_ADVANCED.equals(owner))
                            && (desc.equals("(Lcombatant/client/render/engine/rhi/shader/ComputeDispatchCommand;)V")
                            || desc.equals("(Lcombatant/client/render/engine/rhi/shader/PatchDrawCommand;)V")
                            || desc.equals("(Lcombatant/client/render/engine/rhi/shader/VolumeCopyCommand;)V")
                            || desc.equals("(Lcombatant/client/render/engine/rhi/shader/VolumeClearCommand;)V"));
                    boolean passCreated = current.gpu() && FRONTEND_ENCODER.equals(owner) && name.equals("createRenderPass")
                            && desc.equals("(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;");
                    boolean passClosed = current.gpu() && FRONTEND_PASS.equals(owner) && name.equals("close") && desc.equals("()V");
                    boolean drawContext = current.gpu() && (frontendDraw || advancedCommand || passCreated || passClosed);
                    boolean gpuClose = current.gpu() && (GL_DEVICE.equals(owner) || VK_DEVICE.equals(owner)) && name.equals("close") && desc.equals("()V");
                    boolean gpuBuffer = current.gpu() && owner.equals("com/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder")
                            && name.equals("allocateAndBeginTransientCommandBuffer") && desc.equals("()Lorg/lwjgl/vulkan/VkCommandBuffer;");
                    boolean enqueue = current.gpu() && SUBMISSION.equals(owner) && name.equals("executeCommands")
                            && desc.equals("(Lorg/lwjgl/vulkan/VkCommandBuffer;)V");
                    boolean semaphore = current.gpu() && SUBMISSION.equals(owner)
                            && (name.equals("waitSemaphore") || name.equals("signalSemaphore")) && desc.equals("(JJJ)V");
                    boolean await = TASK_TYPE.equals(owner) && name.equals("await") && desc.equals("(Ljava/time/Duration;)V");
                    boolean reserve = TASK_SCOPE.equals(owner) && name.equals("reserve") && desc.equals("()L" + TASK_TYPE + ";");
                    boolean dispatch = TASK_SCOPE.equals(owner) && name.equals("execute")
                            && desc.equals("(L" + TASK_TYPE + ";Ljava/util/function/Consumer;)V");
                    boolean cancel = TASK_TYPE.equals(owner) && name.equals("cancelLocked") && desc.equals("(Z)V");
                    if (!trace && !frameBegin && !frame && !drawContext && !passCreated && !passClosed && !gpuClose && !gpuBuffer && !enqueue && !semaphore && !await && !reserve && !dispatch && !cancel) return delegate;
                    boolean root = trace && current.root(owner, name, desc);
                    if (trace) counts[0]++;
                    if (root) counts[1]++;
                    if (frame) counts[3]++;
                    changed[0] = true;
                    String label = owner.replace('/', '.') + "#" + name + desc + " [loader="
                            + Integer.toHexString(System.identityHashCode(loader)) + "]";
                    return new AdviceAdapter(Opcodes.ASM9, delegate, access, name, desc) {
                        private final Label start = new Label(), end = new Label(), handler = new Label();
                        private int token, drawToken, taskToken, awaitToken, jsToken;
                        @Override protected void onMethodEnter() {
                            if (frameBegin) { push(current.generation()); loadArg(0); invokeStatic(BRIDGE, FRAME_BEGIN); }
                            if (gpuClose) { push(current.generation()); loadThis(); invokeStatic(BRIDGE, GPU_CLOSED); }
                            if (cancel) { loadThis(); push(current.generation()); invokeStatic(BRIDGE, TASK_CANCELLED); }
                            if (dispatch) {
                                push(current.generation()); loadArg(0); invokeStatic(BRIDGE, TASK_DISPATCHED);
                                taskToken = newLocal(Type.getType(Object.class)); storeLocal(taskToken);
                            }
                            if (await) {
                                push(current.generation()); loadThis(); invokeStatic(BRIDGE, TASK_AWAIT_BEGIN);
                                awaitToken = newLocal(Type.getType(Object.class)); storeLocal(awaitToken);
                            }
                            if (trace) {
                                push(current.generation()); push(label); push(root);
                                invokeStatic(BRIDGE, ENTER);
                                token = newLocal(Type.getType(Object.class));
                                storeLocal(token);
                            }
                            if (scriptTask) {
                                push(current.generation()); loadArg(1); invokeStatic(BRIDGE, SCRIPT_TASK_WRAP); storeArg(1);
                            }
                            if (jsBoundary) {
                                push(current.generation()); push(label); loadThis(); invokeStatic(BRIDGE, JS_ENTER);
                                jsToken = newLocal(Type.getType(Object.class)); storeLocal(jsToken);
                            }
                            if (passCreated) {
                                loadArg(0); loadArg(0); push(current.generation()); invokeStatic(BRIDGE, GPU_PASS);
                            }
                            if (drawContext) {
                                push(current.generation());
                                if (frontendDraw || passClosed) {
                                    loadThis(); loadThis();
                                    getField(Type.getObjectType(FRONTEND_PASS), "boundPipeline",
                                            Type.getObjectType("com/mojang/renderpearl/frontend/FrontendRenderPipeline"));
                                } else if (passCreated) { loadArg(0); visitInsn(ACONST_NULL); }
                                else { visitInsn(ACONST_NULL); loadArg(0); }
                                invokeStatic(BRIDGE, DRAW_CONTEXT);
                                drawToken = newLocal(Type.getType(Object.class)); storeLocal(drawToken);
                            }
                            if (trace || drawContext || dispatch || await) mark(start);
                        }
                        private void close(boolean exceptional) {
                            if (scriptTask && exceptional) {
                                push(current.generation()); loadArg(1); push(false); invokeStatic(BRIDGE, SCRIPT_TASK_SUBMITTED);
                            }
                            if (jsBoundary) { loadLocal(jsToken); push(exceptional); invokeStatic(BRIDGE, JS_EXIT); }
                            if (drawContext) { loadLocal(drawToken); invokeStatic(BRIDGE, DRAW_CONTEXT_EXIT); }
                            if (trace) { loadLocal(token); push(exceptional); invokeStatic(BRIDGE, EXIT); }
                            if (dispatch) { loadLocal(taskToken); push(exceptional); invokeStatic(BRIDGE, TASK_FINISHED); }
                            if (await) { loadLocal(awaitToken); push(exceptional); invokeStatic(BRIDGE, TASK_AWAIT_END); }
                        }
                        private void loadSubmissionStage() {
                            loadThis();
                            Type list = Type.getObjectType("it/unimi/dsi/fastutil/objects/ReferenceArrayList");
                            getField(Type.getObjectType(SUBMISSION), "stages", list);
                            invokeVirtual(list, new Method("size", "()I"));
                            push(1); math(SUB, Type.INT_TYPE);
                        }
                        @Override protected void onMethodExit(int opcode) {
                            if (opcode == ATHROW) return;
                            if (scriptTask && opcode == IRETURN) {
                                dup(); int accepted = newLocal(Type.BOOLEAN_TYPE); storeLocal(accepted);
                                push(current.generation()); loadArg(1); loadLocal(accepted); invokeStatic(BRIDGE, SCRIPT_TASK_SUBMITTED);
                            }
                            if (reserve && opcode == ARETURN) { dup(); push(current.generation()); invokeStatic(BRIDGE, TASK_RESERVED); }
                            close(false);
                            if (passCreated && opcode == ARETURN) {
                                dup(); loadArg(0); push(current.generation()); invokeStatic(BRIDGE, GPU_PASS);
                            }
                            if (passClosed) {
                                loadThis(); visitInsn(ACONST_NULL); push(current.generation()); invokeStatic(BRIDGE, GPU_PASS);
                            }
                            if (gpuBuffer && opcode == ARETURN) { dup(); push(current.generation()); invokeStatic(BRIDGE, GPU_BUFFER); }
                            if (enqueue) {
                                push(current.generation()); loadThis(); loadArg(0); loadSubmissionStage(); invokeStatic(BRIDGE, GPU_ENQUEUED);
                            }
                            if (semaphore) {
                                push(current.generation()); loadThis(); loadSubmissionStage();
                                loadArg(0); loadArg(1); loadArg(2); push(name.equals("signalSemaphore"));
                                invokeStatic(BRIDGE, GPU_SEMAPHORE);
                            }
                            if (frame) { push(current.generation()); invokeStatic(BRIDGE, FRAME); }
                        }
                        @Override public void visitMaxs(int maxStack, int maxLocals) {
                            if (trace || drawContext || dispatch || await) {
                                mark(end);
                                visitTryCatchBlock(start, end, handler, null);
                                mark(handler);
                                int error = newLocal(Type.getType(Throwable.class));
                                storeLocal(error);
                                close(true);
                                if (passCreated) {
                                    loadArg(0); visitInsn(ACONST_NULL); push(current.generation()); invokeStatic(BRIDGE, GPU_PASS);
                                }
                                loadLocal(error); throwException();
                            }
                            super.visitMaxs(maxStack, maxLocals);
                        }
                    };
                }
            });
            if (!changed[0]) return null;
            byte[] result = writer.toByteArray();
            if (plan != current) return null;
            classes.incrementAndGet(); methods.addAndGet(counts[0]); roots.addAndGet(counts[1]); gpuMethods.addAndGet(counts[2]); frameHooks.addAndGet(counts[3]);
            if (redefining != null && redefining == requestedClass) requestedOutcome = new Outcome(counts[0], counts[1], counts[2], counts[3]);
            return result;
        } catch (RuntimeException | LinkageError failure) {
            failures.incrementAndGet(); lastFailure = owner + ": " + failure.getClass().getSimpleName();
            return null;
        }
    }
}
