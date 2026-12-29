/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.architecture;

import combatant.client.features.gui.application.ChangeHudUseCase;
import combatant.client.features.gui.application.HudCatalogUseCase;
import combatant.client.features.gui.application.port.HudEditPort;
import combatant.client.features.gui.application.port.HudQueryPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.hud.HudEdit;
import combatant.client.features.gui.domain.hud.HudElementDescriptor;
import combatant.client.features.gui.domain.hud.HudElementKind;
import combatant.client.features.gui.domain.hud.HudElementSnapshot;
import combatant.client.features.gui.domain.hud.HudHorizontalAnchor;
import combatant.client.features.gui.domain.hud.HudLayout;
import combatant.client.features.gui.domain.hud.HudParentSide;
import combatant.client.features.gui.domain.hud.HudVerticalAnchor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HudApplicationUseCasesTest {

    private static final class FakeHud implements HudQueryPort, HudEditPort {
        final List<HudElementSnapshot> elements = new ArrayList<>();
        final List<HudEdit> edits = new ArrayList<>();
        final List<String> persisted = new ArrayList<>();
        EditReceipt next = EditReceipt.applied();
        RuntimeException applyFailure;
        RuntimeException persistFailure;

        @Override public long revision() { return 3; }
        @Override public List<HudElementSnapshot> elements() { return List.copyOf(elements); }
        @Override public Optional<HudElementSnapshot> element(String id) {
            return elements.stream().filter(e -> e.id().equals(id)).findFirst();
        }
        @Override public EditReceipt apply(HudEdit edit) {
            edits.add(edit);
            if (applyFailure != null) throw applyFailure;
            return next;
        }
        @Override public void persist(String elementId) {
            if (persistFailure != null) throw persistFailure;
            persisted.add(elementId);
        }
    }

    private static HudElementSnapshot snapshot(String id, HudElementKind kind, boolean enabled,
                                               boolean available, HudLayout layout) {
        return new HudElementSnapshot(new HudElementDescriptor(id, kind, null, false), enabled, available,
                available ? null : GuiProblem.of("hud.element.unavailable", id), layout);
    }

    @Test
    void hudLayoutAndSnapshotsValidateSelf() {
        HudLayout layout = new HudLayout(12.5f, -4f, HudHorizontalAnchor.CENTER, HudVerticalAnchor.BOTTOM,
                "parent", HudParentSide.TOP, 3f, 4f, true);
        assertEquals(HudParentSide.TOP, layout.parentSide());
        assertEquals(HudLayout.free(1, 2), new HudLayout(1, 2, null, null, " ", null, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new HudLayout(Float.NaN, 0,
                HudHorizontalAnchor.FREE, HudVerticalAnchor.FREE, null, HudParentSide.NONE, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new HudLayout(0, 0,
                HudHorizontalAnchor.FREE, HudVerticalAnchor.FREE, null, HudParentSide.LEFT, 0, 0, false));
        HudElementDescriptor descriptor = new HudElementDescriptor("fps", HudElementKind.DRAGGABLE, null, true);
        assertEquals("hud.draggable.fps", descriptor.titleKey());
        assertEquals("hud.static.fps", new HudElementDescriptor("fps", HudElementKind.STATIC, null, false).titleKey());
        assertThrows(IllegalArgumentException.class, () -> new HudElementDescriptor(" ", HudElementKind.STATIC, null, false));
        assertThrows(IllegalArgumentException.class, () -> new HudElementSnapshot(descriptor, true, false, null, layout));
        assertThrows(IllegalArgumentException.class, () -> new HudEdit.SetLayout("fps", null));
    }

    @Test
    void hudCatalogReturnsCopiesAndLooksUpElements() {
        FakeHud model = new FakeHud();
        model.elements.add(snapshot("fps", HudElementKind.DRAGGABLE, true, true, HudLayout.free(1, 2)));
        HudCatalogUseCase catalog = new HudCatalogUseCase(model);
        assertEquals(3, catalog.revision());
        assertEquals(1, catalog.elements().size());
        assertEquals("fps", catalog.element(" fps ").orElseThrow().id());
        assertTrue(catalog.element("").isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> catalog.elements().clear());
    }

    @Test
    void changeHudAppliesLayoutEditsPersistsAndReportsFailures() {
        FakeHud model = new FakeHud();
        HudLayout initial = HudLayout.free(1, 2);
        HudLayout moved = new HudLayout(20, 30, HudHorizontalAnchor.RIGHT, HudVerticalAnchor.TOP,
                null, HudParentSide.NONE, 0, 0, false);
        model.elements.add(snapshot("fps", HudElementKind.DRAGGABLE, false, true, initial));
        model.elements.add(snapshot("hotbar", HudElementKind.STATIC, true, true, HudLayout.free(0, 0)));
        model.elements.add(snapshot("blocked", HudElementKind.DRAGGABLE, false, false, initial));
        ChangeHudUseCase useCase = new ChangeHudUseCase(model, model);

        HudEdit.SetLayout move = new HudEdit.SetLayout("fps", moved);
        assertTrue(useCase.change(move).isApplied());
        assertEquals(List.of(move), model.edits);
        assertEquals(List.of("fps"), model.persisted);

        model.edits.clear();
        model.persisted.clear();
        assertEquals(EditOutcome.UNCHANGED,
                useCase.change(new HudEdit.SetLayout("fps", initial)).outcome());
        assertTrue(model.edits.isEmpty());

        EditReceipt notDraggable = useCase.change(new HudEdit.SetLayout("hotbar", HudLayout.free(1, 1)));
        assertEquals(EditOutcome.INVALID, notDraggable.outcome());
        assertEquals("gui.hud.not_draggable", notDraggable.problem().code());
        EditReceipt selfParent = useCase.change(new HudEdit.SetLayout("fps", new HudLayout(0, 0,
                HudHorizontalAnchor.FREE, HudVerticalAnchor.FREE, "fps", HudParentSide.TOP, 0, 0, false)));
        assertEquals("gui.hud.layout_parent_self", selfParent.problem().code());
        EditReceipt missingParent = useCase.change(new HudEdit.SetLayout("fps", new HudLayout(0, 0,
                HudHorizontalAnchor.FREE, HudVerticalAnchor.FREE, "missing", HudParentSide.TOP, 0, 0, false)));
        assertEquals("gui.hud.layout_parent_missing", missingParent.problem().code());
        EditReceipt staticParent = useCase.change(new HudEdit.SetLayout("fps", new HudLayout(0, 0,
                HudHorizontalAnchor.FREE, HudVerticalAnchor.FREE, "hotbar", HudParentSide.TOP, 0, 0, false)));
        assertEquals("gui.hud.layout_parent_static", staticParent.problem().code());
        assertEquals(EditOutcome.INVALID, useCase.change(new HudEdit.SetLayout("missing", moved)).outcome());
        assertEquals("gui.hud.invalid_request", useCase.change(null).problem().code());
        EditReceipt blocked = useCase.change(new HudEdit.SetLayout("blocked", moved));
        assertEquals(EditOutcome.PROHIBITED, blocked.outcome());
        assertFalse(blocked.stateChanged());

        model.applyFailure = new IllegalStateException("boom");
        assertEquals("gui.hud.edit_exception", useCase.change(move).problem().code());
        model.applyFailure = null;

        model.edits.clear();
        model.persisted.clear();
        model.next = EditReceipt.unchanged();
        assertEquals(EditOutcome.UNCHANGED, useCase.change(move).outcome());
        assertTrue(model.persisted.isEmpty());

        model.next = EditReceipt.applied();
        model.persistFailure = new IllegalStateException("disk");
        EditReceipt persistFailed = useCase.change(move);
        assertEquals("gui.hud.persist_failed", persistFailed.problem().code());
        assertTrue(persistFailed.stateChanged());
    }
}
