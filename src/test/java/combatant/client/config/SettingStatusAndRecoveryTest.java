/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.BooleanValue;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingFactory;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SettingStatusAndRecoveryTest {

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
    }

    @Test
    void visibilityEditabilityAndApplicabilityAreIndependentAndComposable() {
        BooleanValue value = new BooleanValue("demo_flag", false);
        AtomicBoolean visible = new AtomicBoolean(false);
        AtomicBoolean worldLoaded = new AtomicBoolean(false);
        AtomicBoolean lockedByMode = new AtomicBoolean(false);

        SettingDef def = SettingDef.bool("demo_flag", value)
                .visibleWhen(visible::get)
                .inapplicableWhen(() -> !worldLoaded.get(), SettingReason.key("reason.world_required"))
                .editProhibitedWhen(lockedByMode::get, SettingReason.key("reason.locked_by_mode"));

        // Hidden and inapplicable, yet still editable!
        SettingStatus initial = def.evaluateStatus("demo_module");
        assertFalse(initial.visible());
        assertTrue(initial.editable());
        assertFalse(initial.applicable());
        assertEquals("reason.world_required", initial.primaryInapplicabilityReason().key());
        assertTrue(def.checkEdit("demo_module", MutationPolicy.INTERACTIVE).isAccepted());

        // Locking edit prohibits interactive mutation with the declared reason,
        // while persistence load still permits restoring saved user intent.
        lockedByMode.set(true);
        MutationResult interactive = def.checkEdit("demo_module", MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.PROHIBITED, interactive.status());
        assertEquals("reason.locked_by_mode", interactive.reason().key());
        assertTrue(def.checkEdit("demo_module", MutationPolicy.PERSISTENCE_LOAD).isAccepted());

        // Composing a second edit prohibition retains deterministic ordering without overwriting the first.
        def.editProhibitedWhen(() -> true, SettingReason.key("reason.secondary_lock"));
        SettingStatus composed = def.evaluateStatus("demo_module");
        assertEquals(2, composed.editRefusals().size());
        assertEquals("reason.locked_by_mode", composed.editRefusals().get(0).key());
        assertEquals("reason.secondary_lock", composed.editRefusals().get(1).key());
    }

    @Test
    void predicateExceptionFailsClosedAndSurvivesWidgetRecreation() {
        BooleanValue value = new BooleanValue("unstable_flag", true);
        AtomicBoolean shouldThrow = new AtomicBoolean(true);

        SettingDef def = SettingDef.bool("unstable_flag", value)
                .editProhibitedWhen(() -> {
                    if (shouldThrow.get()) throw new IllegalStateException("broken predicate");
                    return false;
                }, SettingReason.key("reason.never"));

        Setting firstWidget = SettingFactory.fromDef(def);
        assertFalse(firstWidget.isAvailable());
        FailureRegistry.Failure incident = ErrorHandler.failure(value);
        assertNotNull(incident);
        assertEquals(FailureRegistry.State.QUARANTINED, incident.state());

        // Recreating the GUI widget must not clear or duplicate the model incident.
        Setting recreatedWidget = SettingFactory.fromDef(def);
        assertSame(value, recreatedWidget.failureKey());
        assertFalse(recreatedWidget.isAvailable());
        assertEquals(incident.id(), ErrorHandler.failure(value).id());

        // Interactive edits are rejected with FAILED and the incident ID.
        MutationResult editResult = def.checkEdit("demo_module", MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.FAILED, editResult.status());
        assertEquals(incident.id(), editResult.incidentId());

        // Retry while still broken must fail and keep the setting quarantined.
        assertFalse(FailureIsolation.retrySetting(recreatedWidget));
        assertTrue(ErrorHandler.blocked(value));

        // Once the predicate stops throwing, retry validates and clears the incident.
        shouldThrow.set(false);
        assertTrue(FailureIsolation.retrySetting(recreatedWidget));
        assertFalse(ErrorHandler.blocked(value));
        assertTrue(recreatedWidget.isAvailable());
    }

    @Test
    void blankReasonProviderCannotTurnProhibitionIntoPermission() {
        BooleanValue value = new BooleanValue("blank_reason_flag", false);
        SettingDef def = SettingDef.bool("blank_reason_flag", value)
                .unavailableWhen(() -> true, () -> "   ");

        SettingStatus status = def.evaluateStatus("demo_module");
        assertFalse(status.editable());
        assertNotNull(status.primaryEditRefusal());
        assertEquals("setting.reason.missing_reason", status.primaryEditRefusal().key());
    }

    @Test
    void cyclicRestrictionDependencyFailsClosed() {
        BooleanValue value = new BooleanValue("cyclic_flag", false);
        AtomicReference<SettingDef> ref = new AtomicReference<>();
        SettingDef def = SettingDef.bool("cyclic_flag", value)
                .visibleWhen(() -> ref.get().evaluateStatus("demo_module").visible());
        ref.set(def);

        SettingStatus status = def.evaluateStatus("demo_module");
        assertTrue(status.isBlockedByFailure());
        assertFalse(status.editable());
        assertNotNull(ErrorHandler.failure(value));
    }
}
