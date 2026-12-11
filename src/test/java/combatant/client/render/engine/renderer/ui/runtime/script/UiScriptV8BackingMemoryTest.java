/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptV8BackingMemoryTest {
    private static ByteBuffer control() {
        return ByteBuffer.allocateDirect(UiScriptV8BackingMemory.CONTROL_BYTES).order(ByteOrder.LITTLE_ENDIAN);
    }

    @Test
    void replacementInputAndControlRemainChargedUntilConfirmedIsolateClose() {
        var admission = new UiScriptMemoryAdmission(65536);
        var memory = new UiScriptV8BackingMemory(admission);
        memory.reserveHost(4096);
        memory.hostAllocated(4096, true, true);
        memory.inputCapacity(4096);
        memory.reserveHost(8192);
        memory.hostAllocated(8192, true, true);
        memory.inputCapacity(8192);
        memory.reserveHost(UiScriptV8BackingMemory.CONTROL_BYTES);
        memory.hostAllocated(UiScriptV8BackingMemory.CONTROL_BYTES, false, true);
        assertEquals(12336, memory.snapshot().chargedBytes());
        assertEquals(12288, memory.snapshot().inputAllocatedBytes());
        assertEquals(8192, memory.snapshot().inputCapacityBytes());
        assertEquals(12336, admission.snapshot().reservedBytes());
        memory.isolateClosed();
        memory.isolateClosed();
        assertEquals(0, admission.snapshot().chargedBytes());
        assertEquals(12288, memory.snapshot().inputAllocatedBytes());
        assertEquals(0, memory.snapshot().inputCapacityBytes());
    }

    @Test
    void partialEncoderFailureChargesOnlyClaimsAndReportsDenialAfterSettlement() {
        var admission = new UiScriptMemoryAdmission(8192);
        var memory = new UiScriptV8BackingMemory(admission);
        var buffer = control();
        memory.begin(buffer);
        assertEquals(8192, buffer.getInt(0));
        buffer.putInt(4, 4096).putInt(8, 1024).putInt(12, 1024).putInt(16, 1024);
        buffer.putInt(24, 6144); // The last allocation was attempted but not confirmed.
        buffer.putInt(20, 2048).putInt(28, 4096).putInt(32, 1024).putInt(36, 1024).putInt(44, 1);
        assertThrows(UiScriptMemoryAdmission.Denied.class, () -> memory.finish(buffer));
        assertEquals(0, admission.snapshot().pendingBytes());
        assertEquals(7168, admission.snapshot().reservedBytes());
        assertEquals(1, admission.snapshot().denials());
        assertEquals(6144, memory.snapshot().encoderConfirmedBytes());
        assertEquals(4096, memory.snapshot().resultClaimBytes());
        assertEquals(1024, memory.snapshot().subtreeClaimBytes());
        memory.verifyResultCapacity(4096);
        memory.finish(buffer); // A second settlement must be inert.
        assertEquals(7168, admission.snapshot().reservedBytes());
        memory.isolateClosed();
        assertEquals(0, admission.snapshot().chargedBytes());
    }

    @Test
    void simultaneousGrantsDoNotOversubscribeAndZeroGrantCanReuseStorage() {
        var admission = new UiScriptMemoryAdmission(65536);
        var first = new UiScriptV8BackingMemory(admission);
        var second = new UiScriptV8BackingMemory(admission);
        var a = control(); var b = control();
        first.begin(a);
        second.begin(b);
        assertEquals(65536, a.getInt(0));
        assertEquals(0, b.getInt(0));
        assertEquals(65536, admission.snapshot().chargedBytes());
        b.putInt(44, 1);
        second.finish(b);
        a.putInt(4, 4096).putInt(24, 4096).putInt(28, 4096).putInt(44, 1);
        first.finish(a);
        second.begin(b);
        assertEquals(61440, b.getInt(0));
        b.putInt(4, 4096).putInt(24, 4096).putInt(28, 4096).putInt(44, 1);
        second.finish(b);
        assertEquals(8192, admission.snapshot().reservedBytes());
        assertEquals(0, admission.snapshot().pendingBytes());
        first.isolateClosed();
        assertEquals(4096, admission.snapshot().reservedBytes());
        second.isolateClosed();
        assertEquals(0, admission.snapshot().chargedBytes());
    }

    @Test
    void invalidReportAndFailedHostCreationKeepConservativeCharge() {
        var admission = new UiScriptMemoryAdmission(16384);
        var memory = new UiScriptV8BackingMemory(admission);
        memory.reserveHost(4096);
        memory.hostAllocated(4096, true, false);
        assertTrue(memory.poisoned());
        assertEquals(4096, memory.snapshot().uncertainHostBytes());
        assertThrows(IllegalStateException.class, () -> memory.begin(control()));
        memory.isolateClosed();
        var next = new UiScriptV8BackingMemory(admission);
        var buffer = control(); next.begin(buffer);
        buffer.putInt(4, -1);
        assertThrows(IllegalStateException.class, () -> next.finish(buffer));
        assertTrue(next.poisoned());
        assertEquals(16384, next.snapshot().uncertainGrantBytes());
        assertEquals(16384, admission.snapshot().chargedBytes());
        next.isolateClosed();
        assertEquals(0, admission.snapshot().chargedBytes());
    }

    @Test
    void invocationWithoutEncoderDoesNotLosePreviousCapacityAndCloseCancelsGrant() {
        var admission = new UiScriptMemoryAdmission(16384);
        var memory = new UiScriptV8BackingMemory(admission);
        var buffer = control(); memory.begin(buffer);
        buffer.putInt(4, 4096).putInt(24, 4096).putInt(28, 4096).putInt(44, 1);
        memory.finish(buffer);
        memory.begin(buffer);
        memory.finish(buffer); // e.g. author render throws before the encoder is entered.
        assertEquals(4096, memory.snapshot().resultCapacityBytes());
        memory.verifyResultCapacity(4096);
        memory.begin(buffer);
        memory.isolateClosed();
        assertEquals(0, admission.snapshot().chargedBytes());
    }
}
