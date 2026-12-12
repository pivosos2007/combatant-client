/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.ColorValue;
import combatant.client.config.values.GradientValue;
import combatant.client.config.values.GradientValue.Constraints;
import combatant.client.config.values.GradientValue.Spec;
import combatant.client.config.values.GradientValue.Stop;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiGradientTransactionTest {
    private static OwnerScope owner() {
        return new OwnerScope(UiGradientTransactionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static Spec initial() { return Spec.twoStop(true, -1, 0xff112233, 90f); }

    private static Spec proposal() {
        return new Spec(false, 120f, List.of(new Stop("start", 0f, new ColorValue.Semantic(0x80123456, false)),
                new Stop("middle", .5f, new ColorValue.Semantic(-1, true)),
                new Stop("end", 1f, new ColorValue.Semantic(0xffabcdef, false))));
    }

    @Test void previewAndCommitShareOneModelPublication() throws Exception {
        var model = new GradientValue("g", initial(), new Constraints(8, true, true));
        var original = model.get();
        var next = proposal();
        var seen = new ArrayList<Spec>();
        try (var owner = owner(); var subscription = model.subscribe(ignored -> seen.add(model.get()))) {
            var binding = UiSettingBinding.openGradient(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Gradient(next))).result());
            assertSame(original, model.get());
            assertSame(next, binding.read().display());
            assertTrue(seen.isEmpty());
            assertEquals(COMMITTED, binding.execute(new Commit(id, 3, 1)).result());
            assertSame(next, model.get());
            assertEquals(List.of(next), seen);
            assertEquals(1L, model.revision());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 4, 1, new Gradient(next))).result());
            assertEquals(1L, model.revision());
        }
    }

    @Test void invalidProposalClearsDraftAndCancelNeverWrites() {
        var model = new GradientValue("g", initial(), new Constraints(2, false, false));
        try (var owner = owner()) {
            var binding = UiSettingBinding.openGradient(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            var valid = new Gradient(Spec.twoStop(false, -1, -1, 45f));
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, valid)).result());
            assertEquals(INVALID, binding.execute(new Preview(id, 3, 1, new Gradient(proposal()))).result());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals(BEGUN, binding.execute(new Begin(id, 5, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 6, 5, valid)).result());
            assertEquals(CANCELLED, binding.execute(new Cancel(id, 7, 5)).result());
            assertEquals(initial(), model.get());
            assertEquals(0L, model.revision());
        }
    }

    @Test void policyRevocationAndExternalMutationInvalidateEdits() {
        var model = new GradientValue("g", initial(), new Constraints(8, true, true));
        var allowed = new AtomicBoolean(true);
        try (var owner = owner()) {
            var binding = UiSettingBinding.openGradient(owner, model, () -> true, () -> true, (before, after) -> allowed.get());
            long id = binding.readCommands().bindingId();
            var command = new Gradient(proposal());
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, command)).result());
            allowed.set(false);
            assertEquals(READ_ONLY, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(0L, model.revision());
            allowed.set(true);
            assertEquals(BEGUN, binding.execute(new Begin(id, 4, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 5, 4, command)).result());
            var external = Spec.twoStop(false, -1, -1, 0f);
            model.set(external);
            assertEquals(STALE, binding.execute(new Commit(id, 6, 4)).result());
            assertSame(external, model.get());
            assertEquals(1L, model.revision());
        }
    }

    @Test void projectionIsDetachedStableAndRedactedByBindingLifetime() {
        var model = new GradientValue("g", proposal(), new Constraints(8, true, true));
        try (var owner = owner()) {
            var binding = UiSettingBinding.openGradient(owner, model, () -> true, () -> true, (before, after) -> true);
            var view = (Map<?, ?>) binding.readScriptCommands(false).value().committed();
            assertSame(view, binding.readScriptCommands(false).value().committed());
            assertEquals(8, view.get("maxStops"));
            assertEquals(true, view.get("supportsRainbow"));
            var stops = (List<?>) view.get("stops");
            assertEquals(Map.of("id", "middle", "position", .5f, "argb", -1, "rainbow", true), stops.get(1));
            assertThrows(UnsupportedOperationException.class, stops::clear);
            model.setSensitive(true);
            assertNull(binding.readScriptCommands(false));
            model.setSensitive(false);
            var refreshed = binding.readScriptCommands(false).value().committed();
            assertEquals(view, refreshed);
            assertNotSame(view, refreshed);
            binding.close();
            assertNull(binding.readScriptCommands(false));
        }
    }
}
