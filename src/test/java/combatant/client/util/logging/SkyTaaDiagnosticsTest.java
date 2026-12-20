/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.logging;

import combatant.client.render.sky.SkyRenderPolicy;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SkyTaaDiagnosticsTest {
    @Test
    void stateGateEmitsOnlyOnStateChangesAndCanBeReset() {
        SkyTaaDiagnostics.StateGate gate = new SkyTaaDiagnostics.StateGate();
        assertTrue(gate.accept("fog=WATER|choice=CUSTOM"));
        assertFalse(gate.accept("fog=WATER|choice=CUSTOM"));
        assertFalse(gate.accept("fog=WATER|choice=CUSTOM"));
        assertTrue(gate.accept("fog=WATER|choice=VANILLA"));
        assertTrue(gate.accept("fog=ATMOSPHERIC|choice=CUSTOM"));
        gate.reset();
        assertTrue(gate.accept("fog=ATMOSPHERIC|choice=CUSTOM"));
        assertFalse(gate.accept("fog=ATMOSPHERIC|choice=CUSTOM"));
    }

    @Test
    void skyAndTaaStateKeysTrackOnlyDiscreteTransitions() {
        String pass = SkyTaaDiagnostics.skyPassState(FogType.WATER, DimensionType.Skybox.OVERWORLD,
                false, true, true, SkyRenderPolicy.SkyPassChoice.CUSTOM, true, true);
        assertEquals(pass, SkyTaaDiagnostics.skyPassState(FogType.WATER, DimensionType.Skybox.OVERWORLD,
                false, true, true, SkyRenderPolicy.SkyPassChoice.CUSTOM, true, true));
        assertNotEquals(pass, SkyTaaDiagnostics.skyPassState(FogType.WATER, DimensionType.Skybox.OVERWORLD,
                false, true, true, SkyRenderPolicy.SkyPassChoice.CUSTOM, false, true));
        assertNotEquals(pass, SkyTaaDiagnostics.skyPassState(FogType.ATMOSPHERIC, DimensionType.Skybox.OVERWORLD,
                false, true, true, SkyRenderPolicy.SkyPassChoice.CUSTOM, true, true));

        String render = SkyTaaDiagnostics.skyRenderState(FogType.WATER, true, true, 3, true, true);
        assertEquals(render, SkyTaaDiagnostics.skyRenderState(FogType.WATER, true, true, 3, true, true));
        assertNotEquals(render, SkyTaaDiagnostics.skyRenderState(FogType.WATER, false, true, 3, true, true));

        String taa = SkyTaaDiagnostics.taaResolveState(false, "RGBA16_FLOAT", true, true, true,
                true, true, false, 2.0f, 0.0f, true);
        assertEquals(taa, SkyTaaDiagnostics.taaResolveState(false, "RGBA16_FLOAT", true, true, true,
                true, true, false, 2.0f, 0.0f, true));
        assertNotEquals(taa, SkyTaaDiagnostics.taaResolveState(false, "RGBA16_FLOAT", false, true, true,
                true, true, false, 2.0f, 0.0f, true));
        assertNotEquals(taa, SkyTaaDiagnostics.taaResolveState(false, "RGBA8_UNORM", true, true, true,
                true, true, false, 2.0f, 0.0f, true));
    }

    @Test
    void diagnosticsAreDisabledWithDefaultDebugModeAndSilentWithoutStateChanges() {
        DebugMode previous = DebugLog.mode();
        try {
            DebugLog.setMode(DebugMode.OFF);
            assertFalse(SkyTaaDiagnostics.isEnabled());
            assertDoesNotThrow(() -> SkyTaaDiagnostics.skyPass(FogType.WATER,
                    DimensionType.Skybox.OVERWORLD, false, true, true,
                    SkyRenderPolicy.SkyPassChoice.CUSTOM, true, true));
            assertDoesNotThrow(() -> SkyTaaDiagnostics.taaResolve(false, "RGBA16_FLOAT",
                    false, true, false, true, true, true, 2.0f, 0.0f, true));
            DebugLog.setMode(DebugMode.RENDER_THREAD);
            assertTrue(SkyTaaDiagnostics.isEnabled());
            // Same state repeated across frames: the state gate admits only the first call.
            SkyTaaDiagnostics.skyPass(FogType.LAVA, DimensionType.Skybox.OVERWORLD, false,
                    true, false, SkyRenderPolicy.SkyPassChoice.VANILLA, false, false);
            SkyTaaDiagnostics.skyPass(FogType.LAVA, DimensionType.Skybox.OVERWORLD, false,
                    true, false, SkyRenderPolicy.SkyPassChoice.VANILLA, false, false);
            SkyTaaDiagnostics.taaResolve(true, "RGBA8_UNORM", false, true, false,
                    true, false, false, -2.0f, 0.0f, true);
            SkyTaaDiagnostics.taaResolve(true, "RGBA8_UNORM", false, true, false,
                    true, false, false, -2.0f, 0.0f, true);
        } finally {
            DebugLog.setMode(previous);
        }
    }
}
