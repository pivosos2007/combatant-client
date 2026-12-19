/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.SettingOwner;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.model.SettingFailure;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.gui.clickgui.settings.TextSetting;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiSettingBindingMutationResultTest {

    private static OwnerScope newScope() {
        return new OwnerScope(UiSettingBindingMutationResultTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    @Test
    void modelRejectingWithoutThrowingNeverReturnsCommitted() {
        AtomicBoolean locked = new AtomicBoolean(false);
        BooleanValue value = new BooleanValue("toggle", false)
                .editableWhen(locked::get, Reason.of("value.restricted", "toggle"));

        try (OwnerScope scope = newScope()) {
            UiSettingBinding<Boolean> binding = UiSettingBinding.open(
                    scope, value, Boolean.class, () -> true, () -> true);
            long rev0 = value.revision();

            // Model rejects via PROHIBITED without throwing
            locked.set(true);
            UiSettingBinding.Edit edit = binding.begin(rev0);
            assertNotNull(edit);
            assertEquals(UiSettingBinding.Result.PREVIEWED, binding.preview(edit, true));
            UiSettingBinding.Result res = binding.commit(edit);
            assertNotEquals(UiSettingBinding.Result.COMMITTED, res);
            assertEquals(UiSettingBinding.Result.READ_ONLY, res);
            assertEquals(MutationResult.Outcome.PROHIBITED, binding.lastMutationResult().outcome());
            assertEquals(rev0, value.revision());
            assertFalse(value.get());
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void invalidAndFailedOutcomesPropagateThroughUiSettingBinding() {
        ConfigValue<String> failingModel = new ConfigValue<>("custom", "ok") {
            @Override
            protected String normalizeValue(String candidate) {
                if ("bad".equals(candidate)) throw new IllegalArgumentException("bad value");
                if ("boom".equals(candidate)) throw new IllegalStateException("unexpected boom");
                return candidate;
            }

            @Override public Object toJson() { return get(); }
            @Override public LoadResult fromJson(Object json) { return LoadResult.ignored(); }
        };

        try (OwnerScope scope = newScope()) {
            UiSettingBinding<String> binding = UiSettingBinding.open(
                    scope, failingModel, String.class, () -> true, () -> true);

            UiSettingBinding.Edit invalidEdit = binding.begin(failingModel.revision());
            assertEquals(UiSettingBinding.Result.PREVIEWED, binding.preview(invalidEdit, "bad"));
            assertEquals(UiSettingBinding.Result.INVALID, binding.commit(invalidEdit));
            assertEquals(MutationResult.Outcome.INVALID, binding.lastMutationResult().outcome());

            UiSettingBinding.Edit failEdit = binding.begin(failingModel.revision());
            assertEquals(UiSettingBinding.Result.PREVIEWED, binding.preview(failEdit, "boom"));
            assertEquals(UiSettingBinding.Result.FAILED, binding.commit(failEdit));
            assertEquals(MutationResult.Outcome.FAILED, binding.lastMutationResult().outcome());
            assertFalse(binding.lastMutationResult().stateChanged());
        } finally {
            ErrorHandler.unregister(failingModel);
        }
    }

    @Test
    void unhealthyModelMapsToUnavailableAndUnchangedSkipsRevision() {
        BooleanValue value = new BooleanValue("flag", false);
        AtomicInteger observerCalls = new AtomicInteger();
        try (OwnerScope scope = newScope()) {
            value.subscribe(rev -> observerCalls.incrementAndGet());
            UiSettingBinding<Boolean> binding = UiSettingBinding.open(
                    scope, value, Boolean.class, () -> true, () -> true);
            long rev0 = value.revision();

            // Unchanged commit does not advance revision or notify observers
            UiSettingBinding.Edit unchangedEdit = binding.begin(rev0);
            assertEquals(UiSettingBinding.Result.PREVIEWED, binding.preview(unchangedEdit, false));
            assertEquals(UiSettingBinding.Result.COMMITTED, binding.commit(unchangedEdit));
            assertEquals(MutationResult.Outcome.UNCHANGED, binding.lastMutationResult().outcome());
            assertEquals(rev0, value.revision());
            assertEquals(0, observerCalls.get());

            // Quarantine value -> PROHIBITED(value.unhealthy) maps to UNAVAILABLE
            SettingFailure.report(value, "write", new IllegalStateException("broken"));
            ErrorHandler.quarantine(value);
            UiSettingBinding.Edit unhealthyEdit = binding.begin(rev0);
            assertEquals(UiSettingBinding.Result.PREVIEWED, binding.preview(unhealthyEdit, true));
            assertEquals(UiSettingBinding.Result.UNAVAILABLE, binding.commit(unhealthyEdit));
            assertEquals(MutationResult.Outcome.PROHIBITED, binding.lastMutationResult().outcome());

            binding.close();
            assertNull(binding.lastMutationResult());
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void presenterNeverCallsSaveConfigOnRejectedOrUnchangedWrites() {
        AtomicInteger saveCount = new AtomicInteger();
        AtomicBoolean blocked = new AtomicBoolean(true);
        StringValue value = new StringValue("text", "initial")
                .editableWhen(blocked::get, Reason.of("value.restricted", "text"));

        SettingOwner owner = new SettingOwner() {
            @Override public String name() { return "test-owner"; }
            @Override public void saveConfig() { saveCount.incrementAndGet(); }
        };

        TextSetting setting = new TextSetting("text", value);
        setting.setParent(owner);

        // Rejected write -> no saveConfig
        setting.applyEditorText("changed");
        assertEquals("initial", value.get());
        assertEquals(0, saveCount.get());

        // Unblock and write unchanged value -> no saveConfig
        blocked.set(false);
        setting.applyEditorText("initial");
        assertEquals(0, saveCount.get());

        // Real change -> saveConfig called once
        setting.applyEditorText("updated");
        assertEquals("updated", value.get());
        assertEquals(1, saveCount.get());
    }
}
