/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

class RegionInstrumenterTest {
    private static final String OWNER = "combatant/client/profilertest/RegionFixture";
    private static final String TYPE = OWNER.replace('/', '.');
    private static final long GENERATION = 1;

    @Test void selectedLinesRepeatWithLoopAndCloseOnCaughtException() throws Exception {
        var capture = run(new TraceBridge.RegionSelection(TraceBridge.RegionMode.LINES, 12, 12), TraceBridge.ThreadFilter.any());
        var regions = capture.stream().filter(e -> e.span().label().contains("[LINES ")).toList();
        assertEquals(5, regions.size());
        assertEquals(1, regions.stream().filter(End::exceptional).count());
        assertTrue(regions.stream().allMatch(e -> e.span().label().contains("line=12")));
        assertTrue(regions.stream().allMatch(e -> e.span().parent() != 0));
    }

    @Test void callSiteAndInstructionRegionsPreserveOriginalReturnAndExceptionHandler() throws Exception {
        var calls = run(new TraceBridge.RegionSelection(TraceBridge.RegionMode.CALLS, 0, 0), TraceBridge.ThreadFilter.any());
        assertEquals(5, calls.stream().filter(e -> e.span().label().contains("[CALLS ")).count());
        assertEquals(1, calls.stream().filter(e -> e.exceptional() && e.span().label().contains("[CALLS ")).count());
        var insns = run(new TraceBridge.RegionSelection(TraceBridge.RegionMode.INSTRUCTIONS, 0, 1), TraceBridge.ThreadFilter.any());
        assertEquals(2, insns.stream().filter(e -> e.span().label().contains("[INSTRUCTIONS ")).count());
        var blocks = run(new TraceBridge.RegionSelection(TraceBridge.RegionMode.BLOCKS, 0, 0), TraceBridge.ThreadFilter.any());
        assertTrue(blocks.stream().anyMatch(e -> e.span().label().contains("[BLOCKS ") && e.exceptional()));
    }

    @Test void invalidRegionAndExcludedThread() throws Exception {
        var invalid = new TraceBridge.RegionSelection(TraceBridge.RegionMode.LINES, 99, 99);
        assertNull(transform(new Loader(), selection(invalid, TraceBridge.ThreadFilter.any())));
        assertThrows(IllegalArgumentException.class, () -> new TraceBridge.RegionSelection(TraceBridge.RegionMode.INSTRUCTIONS, 3, 2));
        assertTrue(run(new TraceBridge.RegionSelection(TraceBridge.RegionMode.CALLS, 0, 0),
                TraceBridge.ThreadFilter.parse("name:combatant-impossible-test-thread-name")).isEmpty());
        assertTrue(TraceBridge.ThreadFilter.parse("id:" + Thread.currentThread().threadId()).matches(Thread.currentThread()));
    }

    private static TraceBridge.Selection selection(TraceBridge.RegionSelection region, TraceBridge.ThreadFilter threads) {
        return new TraceBridge.Selection(TYPE, TYPE, "compute", "(I)I", 8, 10000, region, threads);
    }

    private static byte[] transform(Loader loader, TraceBridge.Selection selection) {
        TraceTransformer transformer = new TraceTransformer();
        transformer.plan = new TraceTransformer.Plan(GENERATION, selection, false, false, false);
        return transformer.transform(null, loader, OWNER, null, null, fixture());
    }

    private record End(TraceBridge.Span span, boolean exceptional) {}

    private static List<End> run(TraceBridge.RegionSelection region, TraceBridge.ThreadFilter threads) throws Exception {
        var selection = selection(region, threads);
        var loader = new Loader();
        byte[] instrumented = transform(loader, selection);
        assertNotNull(instrumented);
        var type = loader.define(instrumented);
        var method = type.getMethod("compute", int.class);
        List<End> result = new ArrayList<>();
        TraceBridge.activate(GENERATION, selection, new TraceBridge.CaptureOptions(Path.of("unused.jfr"), 60, 0, false, false, 0),
                new TraceBridge.Sink() {
                    @Override public TraceBridge.Zone begin(TraceBridge.Span span) {
                        return (exceptional, end) -> result.add(new End(span, exceptional));
                    }
                    @Override public void frame(TraceBridge.Frame frame) {}
                });
        try {
            assertEquals(1, method.invoke(null, 2));
            assertEquals(-1, method.invoke(null, 4));
            assertTrue(TraceBridge.quiescent());
            return List.copyOf(result);
        } finally { TraceBridge.deactivate(); }
    }

    private static final class Loader extends ClassLoader {
        Loader() { super(RegionInstrumenterTest.class.getClassLoader()); }
        Class<?> define(byte[] bytes) { return defineClass(TYPE, bytes, 0, bytes.length); }
    }

    private static byte[] fixture() {
        var w = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        w.visit(V21, ACC_PUBLIC | ACC_FINAL, OWNER, null, "java/lang/Object", null);
        w.visitSource("RegionFixture.java", null);
        var m = w.visitMethod(ACC_PUBLIC | ACC_STATIC, "compute", "(I)I", null, null);
        var start = new Label(); var check = new Label(); var body = new Label(); var increment = new Label();
        var done = new Label(); var end = new Label(); var handler = new Label();
        m.visitCode(); m.visitTryCatchBlock(start, end, handler, "java/lang/IllegalArgumentException");
        m.visitLabel(start); m.visitLineNumber(10, start);
        m.visitInsn(ICONST_0); m.visitVarInsn(ISTORE, 1); m.visitInsn(ICONST_0); m.visitVarInsn(ISTORE, 2);
        m.visitLabel(check); m.visitLineNumber(11, check);
        m.visitVarInsn(ILOAD, 2); m.visitVarInsn(ILOAD, 0); m.visitJumpInsn(IF_ICMPGE, done);
        m.visitLabel(body); m.visitLineNumber(12, body);
        m.visitVarInsn(ILOAD, 1); m.visitVarInsn(ILOAD, 2); m.visitMethodInsn(INVOKESTATIC, OWNER, "helper", "(I)I", false);
        m.visitInsn(IADD); m.visitVarInsn(ISTORE, 1);
        m.visitLabel(increment); m.visitLineNumber(13, increment); m.visitIincInsn(2, 1); m.visitJumpInsn(GOTO, check);
        m.visitLabel(done); m.visitLineNumber(14, done); m.visitVarInsn(ILOAD, 1); m.visitInsn(IRETURN);
        m.visitLabel(end); m.visitLabel(handler); m.visitLineNumber(15, handler); m.visitInsn(POP); m.visitInsn(ICONST_M1); m.visitInsn(IRETURN);
        m.visitMaxs(0, 0); m.visitEnd();
        var h = w.visitMethod(ACC_PRIVATE | ACC_STATIC, "helper", "(I)I", null, null);
        var ok = new Label(); h.visitCode(); h.visitVarInsn(ILOAD, 0); h.visitInsn(ICONST_2); h.visitJumpInsn(IF_ICMPNE, ok);
        h.visitTypeInsn(NEW, "java/lang/IllegalArgumentException"); h.visitInsn(DUP);
        h.visitMethodInsn(INVOKESPECIAL, "java/lang/IllegalArgumentException", "<init>", "()V", false); h.visitInsn(ATHROW);
        h.visitLabel(ok); h.visitVarInsn(ILOAD, 0); h.visitInsn(IRETURN); h.visitMaxs(0, 0); h.visitEnd();
        w.visitEnd(); return w.toByteArray();
    }
}
