/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiDisplay;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexDirection;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** In-flow controlled selection with either an eager option list or a native window. */
@FunctionalInterface
public interface UiSelect<K, S extends UiSelect.Snapshot<K>> extends UiSelectionControl<K, S> {
    interface Snapshot<K> extends UiSelectionControl.Snapshot<K> { }

    /** Fixed declaration ID for the native window index; null selects the eager list. */
    default String virtualId() { return null; }

    record State<K>(String key, K selected, boolean open, String onToggle, List<Option<K>> items,
                    boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot<K> {
        public State {
            SelectionContract.requireHeader(key, selected, onToggle);
            items = open ? List.copyOf(items) : List.of();
        }
    }

    @Override default UiNodeSpec render(S snapshot) {
        return SelectionContract.render(this, snapshot, null);
    }
}

/** Native authoring invariants only. Input, viewport, lifecycle and publication stay in the runtime. */
final class SelectionContract {
    private SelectionContract() { }

    static void requireHeader(String key, Object selected, String toggle) {
        UiCollectionKeys.requireNonblank(key, "Select key");
        if (selected != null) UiCollectionKeys.encoded(selected);
        new UiButton.Actions(toggle);
    }

    /** Validate the declared family, not the runtime subtype of its snapshot. */
    static <K, S extends UiSelect.Snapshot<K>> UiNodeSpec render(UiSelect<K, S> component, S snapshot,
                                                               UiComboBox.Snapshot<?> combo) {
        Objects.requireNonNull(snapshot, "select snapshot");
        requireHeader(snapshot.key(), snapshot.selected(), snapshot.onToggle());
        if (combo != null) {
            Objects.requireNonNull(combo.selectedText(), "selected text");
            Objects.requireNonNull(combo.query(), "query draft");
            new UiButton.Actions(combo.onFocus());
        }
        String id = component.virtualId();
        if (id != null) UiCollectionKeys.requireNonblank(id, "Virtual collection ID");
        return validate(Objects.requireNonNull(component.present(snapshot), "control root"), snapshot, id, combo);
    }

    private static UiNodeSpec validate(UiNodeSpec root, UiSelect.Snapshot<?> snapshot, String virtualId,
                                       UiComboBox.Snapshot<?> combo) {
        ContainerContract.validatePassiveShell(root, snapshot.key(), UiNodeType.COLUMN);
        ContainerContract.validateChildren(root.children());
        if (root.children().size() != (snapshot.open() ? 2 : 1)) {
            throw new UiRuntimeException("Select list must exist exactly while open");
        }
        boolean blocked = snapshot.disabled() || snapshot.readOnly();
        boolean reduced = snapshot.reducedMotion();
        UiNodeSpec trigger = root.children().getFirst();
        if (combo != null) {
            ContainerContract.validatePassiveShell(trigger, "header", UiNodeType.ROW);
            ContainerContract.validateChildren(trigger.children());
            if (trigger.children().size() != 2) throw new UiRuntimeException("Combo box requires query and trigger siblings");
            var focus = new UiButton.State("query", new UiButton.Actions(combo.onFocus()), blocked, reduced);
            TextControlContract.validateButton(trigger.children().getFirst(), focus);
            trigger = trigger.children().get(1);
        }
        var toggle = new UiToggle.State(new UiButton.State("trigger", new UiButton.Actions(snapshot.onToggle()),
                blocked, reduced), snapshot.open());
        ButtonContract.validate(trigger, toggle.activation(), UiButton.stateValues(toggle));
        if (!snapshot.open()) return root;

        UiNodeSpec list = root.children().get(1);
        if (virtualId == null) {
            ContainerContract.validatePassiveShell(list, "options", UiNodeType.COLUMN);
        } else {
            validateViewport(list, virtualId);
        }
        ContainerContract.validateChildren(list.children());
        List<? extends UiSelectionControl.Option<?>> items = Objects.requireNonNull(snapshot.items(), "select items");
        if (list.children().size() != items.size()) throw new UiRuntimeException("Select must render each supplied option exactly once");
        String selected = snapshot.selected() == null ? null : UiCollectionKeys.encoded(snapshot.selected());
        String prefix = virtualId == null ? null : UiCollectionKeys.virtualPrefix(virtualId);
        var seen = new HashSet<String>();
        int i = 0;
        for (var item : items) {
            String key = UiCollectionKeys.encoded(Objects.requireNonNull(item, "select option").id());
            if (!seen.add(key)) throw new UiRuntimeException("Duplicate select option key: " + key);
            UiNodeSpec button = list.children().get(i++);
            String buttonKey = key;
            if (prefix != null) {
                String rowKey = prefix + key;
                ContainerContract.validatePassiveShell(button, rowKey, UiNodeType.COLUMN);
                if (!rowKey.equals(button.key()) || button.children().size() != 1) {
                    throw new UiRuntimeException("Virtual option requires its exact direct-row key and one button");
                }
                button = button.children().getFirst();
                buttonKey = "";
            }
            var option = new UiToggle.State(new UiButton.State(buttonKey, item.actions(), blocked || item.disabled(), reduced),
                    key.equals(selected));
            ButtonContract.validate(button, option.activation(), UiButton.stateValues(option));
        }
        return root;
    }

    private static void validateViewport(UiNodeSpec owner, String virtualId) {
        String expectedKey = UiComponentRoots.prefix(UiCollectionKeys.virtualPrefix(virtualId) + "owner") + "7:options:";
        UiProps props = owner.props();
        Object disabled = props.get("disabled");
        Object values = props.get("stateValues");
        var inline = owner.inlineStyle().values();
        var style = owner.style();
        Object display = inline.get("display"), direction = inline.get("flexdirection");
        Object overflow = inline.get("overflow"), clip = inline.get("clip"), gap = inline.get("gap");
        if (owner.type() != UiNodeType.SCROLL || !expectedKey.equals(UiComponentIdentity.siblingKey(owner.key()))
                || !Boolean.TRUE.equals(props.get("interactive")) || !"auto".equals(props.get("pointerEvents"))
                || !owner.events().isEmpty() || (disabled != null && !Boolean.FALSE.equals(disabled))
                || (values != null && (!(values instanceof Map<?, ?> state)
                    || state.containsKey("disabled") && !Boolean.FALSE.equals(state.get("disabled"))))
                || (display == null ? style.display() != UiDisplay.FLEX : !"flex".equals(display))
                || (direction == null ? style.flexDirection() != UiFlexDirection.COLUMN : !"column".equals(direction))
                || (overflow == null ? style.overflow() != UiOverflow.SCROLL_Y : !"scroll-y".equals(overflow))
                || (clip == null ? !style.clip() : !Boolean.TRUE.equals(clip))
                || (gap == null ? style.gap() != 0.0f : !(gap instanceof Number n) || n.doubleValue() != 0.0)) {
            throw new UiRuntimeException("Virtual select must preserve its vertical native viewport");
        }
    }
}
