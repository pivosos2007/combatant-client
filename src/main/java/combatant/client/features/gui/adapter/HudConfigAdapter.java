/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.features.gui.application.port.HudEditPort;
import combatant.client.features.gui.application.port.HudQueryPort;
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
import combatant.client.features.gui.hud.BaseHudElement;
import combatant.client.features.gui.hud.HudAnchorX;
import combatant.client.features.gui.hud.HudAnchorY;
import combatant.client.features.gui.hud.WidgetAnchorSide;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.draggable.DraggableLayoutValue;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.runtime.error.ErrorHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Adapter exposing existing HUD registries/elements through pure HUD ports. */
public final class HudConfigAdapter implements HudQueryPort, HudEditPort {

    private static BaseHudElement find(String id) {
        if (id == null || id.isBlank()) return null;
        BaseHudElement draggable = DraggableHudElementRegistry.getById(id);
        return draggable != null ? draggable : StaticHudElementRegistry.getById(id);
    }

    @Override
    public long revision() {
        long revision = 17L;
        for (HudElementSnapshot element : elements()) {
            revision = revision * 31L + element.id().hashCode();
            revision = revision * 31L + (element.enabled() ? 1 : 0);
            revision = revision * 31L + element.layout().hashCode();
        }
        return revision;
    }

    @Override
    public List<HudElementSnapshot> elements() {
        List<HudElementSnapshot> out = new ArrayList<>();
        for (DraggableHudElement element : DraggableHudElementRegistry.getWidgets()) {
            if (element != null) out.add(snapshot(element, HudElementKind.DRAGGABLE));
        }
        for (var element : StaticHudElementRegistry.getAll()) {
            if (element != null) out.add(snapshot(element, HudElementKind.STATIC));
        }
        return List.copyOf(out);
    }

    @Override
    public Optional<HudElementSnapshot> element(String id) {
        BaseHudElement element = find(id);
        if (element instanceof DraggableHudElement draggable) {
            return Optional.of(snapshot(draggable, HudElementKind.DRAGGABLE));
        }
        if (element != null) return Optional.of(snapshot(element, HudElementKind.STATIC));
        return Optional.empty();
    }

    private static HudElementSnapshot snapshot(BaseHudElement element, HudElementKind kind) {
        String id = element.getId();
        HudElementDescriptor descriptor = new HudElementDescriptor(id, kind, null,
                element.supportsPreview());
        boolean available;
        try {
            available = ErrorHandler.canRun(element);
        } catch (RuntimeException failure) {
            available = false;
        }
        GuiProblem unavailable = available ? null : GuiProblem.of("hud.element.unavailable", id);
        return new HudElementSnapshot(descriptor, element.isEnabled(), available, unavailable, layoutOf(element));
    }

    private static HudLayout layoutOf(BaseHudElement element) {
        if (element instanceof DraggableHudElement draggable) {
            DraggableLayoutValue.State state = draggable.snapshotLayout();
            return new HudLayout(
                    state.x(), state.y(),
                    horizontal(state.anchorX()), vertical(state.anchorY()),
                    state.parentId(), parentSide(state.parentSide()),
                    state.parentOffsetX(), state.parentOffsetY(), state.logical());
        }
        return HudLayout.free(element.getX(), element.getY());
    }

    private static HudHorizontalAnchor horizontal(HudAnchorX value) {
        if (value == null) return HudHorizontalAnchor.FREE;
        return switch (value) {
            case FREE -> HudHorizontalAnchor.FREE;
            case LEFT -> HudHorizontalAnchor.LEFT;
            case CENTER -> HudHorizontalAnchor.CENTER;
            case RIGHT -> HudHorizontalAnchor.RIGHT;
        };
    }

    private static HudVerticalAnchor vertical(HudAnchorY value) {
        if (value == null) return HudVerticalAnchor.FREE;
        return switch (value) {
            case FREE -> HudVerticalAnchor.FREE;
            case TOP -> HudVerticalAnchor.TOP;
            case CENTER -> HudVerticalAnchor.CENTER;
            case BOTTOM -> HudVerticalAnchor.BOTTOM;
        };
    }

    private static HudParentSide parentSide(WidgetAnchorSide value) {
        if (value == null) return HudParentSide.NONE;
        return switch (value) {
            case NONE -> HudParentSide.NONE;
            case TOP -> HudParentSide.TOP;
            case BOTTOM -> HudParentSide.BOTTOM;
            case LEFT -> HudParentSide.LEFT;
            case RIGHT -> HudParentSide.RIGHT;
        };
    }

    private static HudAnchorX legacyHorizontal(HudHorizontalAnchor value) {
        return switch (value) {
            case FREE -> HudAnchorX.FREE;
            case LEFT -> HudAnchorX.LEFT;
            case CENTER -> HudAnchorX.CENTER;
            case RIGHT -> HudAnchorX.RIGHT;
        };
    }

    private static HudAnchorY legacyVertical(HudVerticalAnchor value) {
        return switch (value) {
            case FREE -> HudAnchorY.FREE;
            case TOP -> HudAnchorY.TOP;
            case CENTER -> HudAnchorY.CENTER;
            case BOTTOM -> HudAnchorY.BOTTOM;
        };
    }

    private static WidgetAnchorSide legacyParentSide(HudParentSide value) {
        return switch (value) {
            case NONE -> WidgetAnchorSide.NONE;
            case TOP -> WidgetAnchorSide.TOP;
            case BOTTOM -> WidgetAnchorSide.BOTTOM;
            case LEFT -> WidgetAnchorSide.LEFT;
            case RIGHT -> WidgetAnchorSide.RIGHT;
        };
    }

    @Override
    public EditReceipt apply(HudEdit edit) {
        if (edit == null) return EditReceipt.invalid(GuiProblem.of("gui.hud.invalid_request"));
        BaseHudElement element = find(edit.elementId());
        if (element == null) return EditReceipt.invalid(GuiProblem.of("gui.hud.missing", edit.elementId()));
        try {
            if (edit instanceof HudEdit.SetLayout set) {
                if (!(element instanceof DraggableHudElement draggable)) {
                    return EditReceipt.invalid(GuiProblem.of("gui.hud.not_draggable", element.getId()));
                }
                HudLayout layout = set.layout();
                DraggableLayoutValue.State state = new DraggableLayoutValue.State(
                        layout.x(), layout.y(),
                        legacyHorizontal(layout.horizontal()), legacyVertical(layout.vertical()),
                        layout.parentId(), legacyParentSide(layout.parentSide()),
                        layout.parentOffsetX(), layout.parentOffsetY(), layout.logical());
                MutationResult result = draggable.layoutValue().set(state);
                if (result.isApplied()) draggable.applyLayoutState(state);
                return receiptOf(result);
            }
            return EditReceipt.invalid(GuiProblem.of("gui.hud.unknown_edit", edit.elementId()));
        } catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.hud.edit_exception", element.getId()), null);
        }
    }

    @Override
    public void persist(String elementId) {
        Objects.requireNonNull(elementId, "elementId");
        BaseHudElement element = find(elementId);
        if (element != null) element.saveConfig();
    }

    private static EditReceipt receiptOf(MutationResult result) {
        if (result == null) return EditReceipt.failed(GuiProblem.of("gui.hud.null_result"), null);
        GuiProblem problem = result.reason() == null ? null : problem(result.reason());
        return switch (result.outcome()) {
            case APPLIED -> EditReceipt.applied();
            case UNCHANGED -> EditReceipt.unchanged();
            case PROHIBITED -> EditReceipt.prohibited(problem == null ? GuiProblem.of("gui.hud.prohibited") : problem);
            case INVALID -> EditReceipt.invalid(problem == null ? GuiProblem.of("gui.hud.invalid") : problem);
            case FAILED -> result.stateChanged()
                    ? EditReceipt.failedAfterChange(problem == null ? GuiProblem.of("gui.hud.failed") : problem,
                    result.incidentId())
                    : EditReceipt.failed(problem == null ? GuiProblem.of("gui.hud.failed") : problem,
                    result.incidentId());
        };
    }

    private static GuiProblem problem(Reason reason) {
        return reason == null ? null : GuiProblem.of(reason.code(), reason.args().toArray());
    }
}
