/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.Std430Type;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FrameGraphExecutionScheduleTest {
    private static final FrameGraphResourceKey T1 = FrameGraphResourceKey.transientBuffer("t1");
    private static final FrameGraphResourceKey T2 = FrameGraphResourceKey.transientBuffer("t2");

    @Test
    void precomputesRawWawWarGroupsAndReadWriteSets() {
        FrameGraphPassContract write = contract(RenderPhase.NONE, "write", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.write(T1)));
        FrameGraphPassContract read = contract(RenderPhase.NONE, "read", FrameGraphExecutionDomain.COMPUTE,
                List.of(FrameGraphResourceUse.read(T1)));
        FrameGraphPassContract rewrite = contract(RenderPhase.NONE, "rewrite", FrameGraphExecutionDomain.COMPUTE,
                List.of(FrameGraphResourceUse.readWrite(T1)));
        FrameGraphPassContract observe = contract(RenderPhase.NONE, "observe", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.read(T1)));
        CompiledFrameGraph compiled = FrameGraphContractCompiler.compile(
                List.of(write, read, rewrite, observe), declarations(T1));
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(compiled);

        assertEquals(4, schedule.passCount());
        assertTrue(schedule.pass(0).transientReads().isEmpty());
        assertEquals(List.of(T1), schedule.pass(0).writes());
        assertTrue(schedule.pass(0).barrierGroups().isEmpty());

        assertEquals("read", schedule.pass(1).label());
        assertEquals(List.of(T1), schedule.pass(1).transientReads());
        assertTrue(schedule.pass(1).writes().isEmpty());
        FrameGraphExecutionSchedule.BarrierGroup raw = single(schedule.pass(1));
        assertKey(raw, RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.WRITE,
                RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ);
        assertEquals(List.of(T1), raw.resources());

        assertEquals(List.of(T1), schedule.pass(2).transientReads());
        assertEquals(List.of(T1), schedule.pass(2).writes());
        assertEquals(2, schedule.pass(2).barrierGroups().size());
        FrameGraphExecutionSchedule.BarrierGroup rawAndWaw = schedule.pass(2).barrierGroups().get(0);
        assertKey(rawAndWaw, RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.WRITE,
                RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ_WRITE);
        assertEquals(List.of(T1, T1), rawAndWaw.resources());
        FrameGraphExecutionSchedule.BarrierGroup writeAfterRead = schedule.pass(2).barrierGroups().get(1);
        assertKey(writeAfterRead, RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ,
                RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ_WRITE);
        assertEquals(List.of(T1), writeAfterRead.resources());

        FrameGraphExecutionSchedule.BarrierGroup last = single(schedule.pass(3));
        assertKey(last, RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ_WRITE,
                RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.READ);
        assertEquals(List.of(T1), last.resources());
    }

    @Test
    void readWriteConsumerGroupsRawAndWawUnderOneBarrierKey() {
        FrameGraphPassContract write = contract(RenderPhase.NONE, "write", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.write(T1)));
        FrameGraphPassContract rewrite = contract(RenderPhase.NONE, "rewrite", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.readWrite(T1)));
        CompiledFrameGraph compiled = FrameGraphContractCompiler.compile(List.of(write, rewrite), declarations(T1));
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(compiled);
        assertEquals(List.of(T1), schedule.pass(1).transientReads());
        assertEquals(List.of(T1), schedule.pass(1).writes());
        FrameGraphExecutionSchedule.BarrierGroup group = single(schedule.pass(1));
        assertKey(group, RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.WRITE,
                RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.READ_WRITE);
        assertEquals(List.of(T1, T1), group.resources());
    }

    @Test
    void aliasReuseRetiresPreviousLogicalKeyAndOrdersPreviousLastUseToNewFirstUse() {
        FrameGraphResourceKey t3 = FrameGraphResourceKey.transientBuffer("t3");
        FrameGraphPassContract writeT1 = contract(RenderPhase.NONE, "write-t1", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.write(T1)));
        FrameGraphPassContract lastT1 = contract(RenderPhase.NONE, "last-t1", FrameGraphExecutionDomain.COMPUTE,
                List.of(FrameGraphResourceUse.read(T1)));
        FrameGraphPassContract firstT2 = contract(RenderPhase.NONE, "first-t2", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.write(T2)));
        FrameGraphPassContract readT2 = contract(RenderPhase.NONE, "read-t2", FrameGraphExecutionDomain.GRAPHICS,
                List.of(FrameGraphResourceUse.read(T2)));
        FrameGraphPassContract laterT3 = contract(RenderPhase.NONE, "later-t3", FrameGraphExecutionDomain.TRANSFER,
                List.of(FrameGraphResourceUse.write(t3)));
        Map<FrameGraphResourceKey, FrameGraphResourceDeclaration> declarations = new LinkedHashMap<>();
        declarations.put(T1, declaration(T1, 64));
        declarations.put(T2, declaration(T2, 64));
        declarations.put(t3, declaration(t3, 256));
        CompiledFrameGraph compiled = FrameGraphContractCompiler.compile(
                List.of(writeT1, lastT1, firstT2, readT2, laterT3), declarations);
        assertEquals(2, compiled.physicalPlan().physicalAllocations().size());
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(compiled);

        assertTrue(schedule.pass(0).retiredAliases().isEmpty());
        assertTrue(schedule.pass(1).retiredAliases().isEmpty());
        assertEquals(List.of(T1), schedule.pass(2).retiredAliases());
        assertEquals(List.of(T2), schedule.pass(2).writes());
        FrameGraphExecutionSchedule.BarrierGroup alias = single(schedule.pass(2));
        assertKey(alias, RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ,
                RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.WRITE);
        assertEquals(List.of(T2), alias.resources());

        assertEquals(List.of(T2), schedule.pass(3).transientReads());
        FrameGraphExecutionSchedule.BarrierGroup dependency = single(schedule.pass(3));
        assertKey(dependency, RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.WRITE,
                RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.READ);
        assertEquals(List.of(T2), dependency.resources());

        assertTrue(schedule.pass(4).retiredAliases().isEmpty());
        assertTrue(schedule.pass(4).barrierGroups().isEmpty());
    }

    @Test
    void externalReadsAndWritesDoNotEnterTransientValidationOrProductionTracking() {
        FrameGraphResourceKey external = FrameGraphResourceKey.external("color");
        FrameGraphPassContract pass = contract(RenderPhase.NONE, "external-write", FrameGraphExecutionDomain.TRANSFER,
                List.of(FrameGraphResourceUse.readWrite(external)));
        CompiledFrameGraph compiled = FrameGraphContractCompiler.compile(List.of(pass));
        FrameGraphExecutionSchedule.PassSchedule schedule = FrameGraphExecutionSchedule.compile(compiled).pass(0);
        assertTrue(schedule.transientReads().isEmpty());
        assertTrue(schedule.writes().isEmpty());
        assertTrue(schedule.barrierGroups().isEmpty());
    }

    private static FrameGraphExecutionSchedule.BarrierGroup single(FrameGraphExecutionSchedule.PassSchedule pass) {
        assertEquals(1, pass.barrierGroups().size());
        return pass.barrierGroups().get(0);
    }

    private static void assertKey(FrameGraphExecutionSchedule.BarrierGroup group,
                                  RhiResourceBarrier.Stage sourceStage,
                                  RhiResourceBarrier.Access sourceAccess,
                                  RhiResourceBarrier.Stage destinationStage,
                                  RhiResourceBarrier.Access destinationAccess) {
        assertEquals(sourceStage, group.sourceStage());
        assertEquals(sourceAccess, group.sourceAccess());
        assertEquals(destinationStage, group.destinationStage());
        assertEquals(destinationAccess, group.destinationAccess());
    }

    private static FrameGraphPassContract contract(RenderPhase phase,
                                                   String label,
                                                   FrameGraphExecutionDomain domain,
                                                   List<FrameGraphResourceUse> resources) {
        return new FrameGraphPassContract(phase, label, domain, resources, true);
    }

    private static final Std430StructLayout LAYOUT = Std430StructLayout.builder()
            .member("value", Std430Type.UINT).build();

    private static FrameGraphBufferDescriptor descriptor(int capacity) {
        return new FrameGraphBufferDescriptor(new StorageBufferDescriptor(
                "test", LAYOUT, capacity, StorageAccess.READ_WRITE, false, false));
    }

    private static FrameGraphResourceDeclaration declaration(FrameGraphResourceKey key, int width) {
        return new FrameGraphResourceDeclaration(key, descriptor(width));
    }

    private static Map<FrameGraphResourceKey, FrameGraphResourceDeclaration> declarations(FrameGraphResourceKey key) {
        return Map.of(key, declaration(key, 64));
    }
}
