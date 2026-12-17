/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiButton;
import combatant.client.render.engine.renderer.ui.runtime.core.UiCollectionKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComboBox;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSelect;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSelectionControl.Option;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSelectionContractTest {
    private static final String VIRTUAL = "選😀:window";
    private static final long EXACT = 9007199254740993L;
    private static final BigInteger ONE = BigInteger.ONE;

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100, props);
    }

    private static UiScriptModule module(boolean combo, String virtualId) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/selection-java-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {select,comboBox} from '../api/select.js';
                const Field = %s.define('Field', {
                  %s
                  presentTrigger:p=>({children:String(p.selected)}),
                  presentOption:p=>({style:{height:20},children:ui.text({text:p.item.label})}),
                  %s
                });
                export function render(ctx) {
                  if (%s && ('selectedText' in ctx.props || 'query' in ctx.props || 'onFocus' in ctx.props))
                    throw new Error('Unexpected combo facet');
                  return Field(ctx.props);
                }
                """.formatted(combo ? "comboBox" : "select",
                virtualId != null ? "virtualId:'" + virtualId + "'," : "",
                combo ? "presentQuery:p=>({children:p.query})," : "", !combo));
        for (String file : new String[]{"select.js", "choice.js", "collection.js", "layout.js", "layout-size.js",
                "control.js", "interaction.js", "text-field.js", "menu.js", "action-group.js",
                "collection-actions.js", "portal.js", "virtual-navigation.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptSelectionContractTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static Option<Object> option(Object id, boolean virtual, boolean disabled) {
        return new Option<>(id, new UiButton.Actions("@mounted." + (virtual ? 2 : 3) + ".pick:" + UiCollectionKeys.encoded(id)),
                disabled, Map.of("label", UiCollectionKeys.encoded(id)));
    }

    private static List<Option<Object>> items(boolean virtual) {
        return List.of(option(1L, virtual, false), option(ONE, virtual, false), option("1", virtual, true),
                option(EXACT, virtual, false));
    }

    private static UiComboBox.State<Object> combo(boolean open, List<Option<Object>> items, Object selected, boolean blocked) {
        return new UiComboBox.State<>("combo", selected, open, "@mounted.1.toggle", items,
                "offscreen label", "1e-", "@mounted.1.focus", false, blocked, true);
    }

    private static UiNodeSpec optionNode(UiNodeSpec list, int index, boolean virtual) {
        var direct = list.children().get(index);
        return virtual ? direct.children().getFirst() : direct;
    }

    @Test void exactTransportKeyCodecRemainsSharedWithNativeIndex() {
        assertEquals(UiScriptPacket.MAX_SAFE_INTEGER, UiCollectionKeys.MAX_SAFE_INTEGER);
        assertEquals(UiScriptPacket.MAX_BIGINT_BITS, UiCollectionKeys.MAX_BIGINT_BITS);
        var keys = new UiVirtualCollectionKeys(VIRTUAL);
        for (Object value : List.of(1, 1L, 1.0, -0.0, ONE, "1", EXACT, Long.MIN_VALUE, Long.MAX_VALUE,
                BigInteger.valueOf(EXACT), "界😀", "\u0085")) {
            assertEquals(UiCollectionKeys.virtualPrefix(VIRTUAL) + UiCollectionKeys.encoded(value), keys.key(value));
        }
        assertEquals("n:1", UiCollectionKeys.encoded(1L));
        assertEquals("b:1", UiCollectionKeys.encoded(ONE));
        assertEquals("s:1", UiCollectionKeys.encoded("1"));
        assertEquals("b:" + EXACT, UiCollectionKeys.encoded(EXACT));
        assertEquals("n:0", UiCollectionKeys.encoded(-0.0));
        for (Object invalid : List.of("", "\uFEFF\u00A0", 1.5, Double.NaN, Double.POSITIVE_INFINITY,
                9007199254740992.0, BigInteger.ONE.shiftLeft(4096), Boolean.TRUE)) {
            assertThrows(IllegalArgumentException.class, () -> UiCollectionKeys.encoded(invalid));
            assertThrows(IllegalArgumentException.class, () -> keys.key(invalid));
        }
    }

    @Test void typedComboPreservesMixedKeysMountedActionsAndClosedOwner() throws Exception {
        for (boolean virtual : new boolean[]{false, true}) {
            String virtualId = virtual ? VIRTUAL : null;
            var module = module(true, virtualId);
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                UiComboBox<Object, UiComboBox.State<Object>> field = UiScriptValueControls.comboBox(virtualId,
                        UiScriptComponent.bind(instance, module), state -> context(UiProps.of("optionsStyle", Map.of("width", 100, "height", 40))));
                var rows = items(virtual);
                var first = field.render(combo(true, rows, ONE, false));
                assertTrue(first.isDetachedSnapshot());
                var list = first.children().get(1);
                for (int i = 0; i < rows.size(); i++) {
                    var button = optionNode(list, i, virtual);
                    assertEquals(i == 1, ((Map<?, ?>) button.props().get("stateValues")).get("selected"));
                    assertEquals(rows.get(i).actions().click(), button.events().get("click"));
                    assertEquals(rows.get(i).disabled(), button.props().get("disabled"));
                }
                var runtime = new UiRuntime();
                try {
                    runtime.setTree(first);
                    var root = runtime.root();
                    var header = root.children().getFirst();
                    var query = header.children().getFirst();
                    var trigger = header.children().get(1);
                    var nativeList = root.children().get(1);
                    var direct = nativeList.children().get(1);
                    var option = virtual ? direct.children().getFirst() : direct;
                    var identity = root.componentIdentities().getFirst();
                    var calls = new ArrayList<String>();
                    var scope = runtime.actions().scoped(identity.owner());
                    for (String name : List.of("focus", "toggle", "pick")) {
                        scope.registerMounted(identity, name, UiPointerEvent.class, ref -> true,
                                (ctx, pointer) -> calls.add(name + ":" + ctx.ref().argument()));
                    }
                    var pointer = new UiPointerEvent(0, 0, 0);
                    assertTrue(runtime.actions().dispatch("@mounted.1.focus", new UiActionContext(query, null, pointer)));
                    assertTrue(runtime.actions().dispatch("@mounted.1.toggle", new UiActionContext(trigger, null, pointer)));
                    var action = rows.get(1).actions().click();
                    var capture = runtime.actions().capture(action, option);
                    assertNotNull(capture);
                    assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                    assertEquals(List.of("focus:", "toggle:", "pick:b:1"), calls);
                    runtime.setTree(field.render(combo(true, rows.subList(1, 4), EXACT, false)));
                    assertSame(direct, nativeList.children().getFirst());
                    assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                    runtime.setTree(field.render(combo(true, rows, null, true)));
                    assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                    runtime.setTree(field.render(combo(false, null, EXACT, false)));
                    assertSame(root, runtime.root());
                    assertSame(trigger, root.children().getFirst().children().get(1));
                    assertEquals(1, root.children().size());
                    assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                } finally { runtime.releaseDocument(); }
            }
        }
    }

    @Test void selectBridgeRejectsReservedPropsWrongIndexAndDuplicateKeys() throws Exception {
        var rows = items(true);
        var state = new UiSelect.State<>("select", EXACT, true, "@mounted.1.toggle", rows, false, false, false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var module = module(false, VIRTUAL);
            var presentation = UiScriptComponent.bind(instance, module);
            UiSelect<Object, UiSelect.State<Object>> good = UiScriptValueControls.select(VIRTUAL, presentation,
                    input -> context(UiProps.EMPTY));
            var root = good.render(state);
            assertEquals(UiNodeType.SCROLL, root.children().get(1).type());
            assertEquals(true, ((Map<?, ?>) optionNode(root.children().get(1), 3, true).props().get("stateValues")).get("selected"));
            UiSelect<Object, UiSelect.State<Object>> wrong = UiScriptValueControls.select("another", presentation,
                    input -> context(UiProps.EMPTY));
            assertThrows(UiRuntimeException.class, () -> wrong.render(state));
            var bootstrap = new UiSelect.State<Object>("select", EXACT, true, "toggle", List.of(), false, false, false);
            assertThrows(UiRuntimeException.class, () -> wrong.render(bootstrap));
            UiSelect<Object, UiSelect.State<Object>> conflict = UiScriptValueControls.select(VIRTUAL, presentation,
                    input -> context(UiProps.of("selected", "other")));
            assertThrows(IllegalArgumentException.class, () -> conflict.render(state));
            var duplicate = new UiSelect.State<Object>("select", null, true, "toggle",
                    List.of(option(1L, true, false), option(1.0, true, false)), false, false, false);
            assertThrows(UiRuntimeException.class, () -> good.render(duplicate));
            assertThrows(IllegalArgumentException.class, () -> new Option<>("id", new UiButton.Actions("action"), false,
                    Map.of("onClick", "replacement")));
        }
    }

    @Test void selectDeclarationDoesNotReadComboFacetEvenWithRichSnapshot() throws Exception {
        for (boolean virtual : new boolean[]{false, true}) {
            String id = virtual ? VIRTUAL : null;
            var rows = items(virtual);
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                var presentation = UiScriptComponent.bind(instance, module(false, id));
                UiSelect<Object, UiComboBox.Snapshot<Object>> field = UiScriptValueControls.select(id,
                        presentation, input -> context(UiProps.EMPTY));
                var state = combo(true, rows, ONE, false);
                var root = field.render(state);
                assertEquals(UiNodeType.BUTTON, root.children().getFirst().type());
                assertEquals(state.onToggle(), root.children().getFirst().events().get("click"));
                assertEquals(rows.size(), root.children().get(1).children().size());
                assertEquals(true, ((Map<?, ?>) optionNode(root.children().get(1), 1, virtual)
                        .props().get("stateValues")).get("selected"));

                var closed = new UiComboBox.Snapshot<Object>() {
                    @Override public String key() { return state.key(); }
                    @Override public Object selected() { return state.selected(); }
                    @Override public boolean open() { return false; }
                    @Override public String onToggle() { return state.onToggle(); }
                    @Override public List<Option<Object>> items() { throw new AssertionError("Closed options read"); }
                    @Override public String selectedText() { throw new AssertionError("Combo label read"); }
                    @Override public String query() { throw new AssertionError("Combo query read"); }
                    @Override public String onFocus() { throw new AssertionError("Combo action read"); }
                    @Override public boolean disabled() { return false; }
                    @Override public boolean readOnly() { return false; }
                    @Override public boolean reducedMotion() { return true; }
                };
                var projected = field.render(closed);
                assertEquals(root.key(), projected.key());
                assertEquals(root.children().getFirst().key(), projected.children().getFirst().key());
                assertEquals(1, projected.children().size());
                for (String reserved : List.of("selectedText", "query", "onFocus")) {
                    UiSelect<Object, UiComboBox.Snapshot<Object>> injected = UiScriptValueControls.select(id,
                            presentation, input -> context(UiProps.of(reserved, "injected")));
                    assertThrows(IllegalArgumentException.class, () -> injected.render(state));
                }
            }
        }
    }

    @Test void closedCustomSnapshotNeverReadsItems() throws Exception {
        var state = new UiSelect.Snapshot<String>() {
            @Override public String key() { return "closed"; }
            @Override public String selected() { return "offscreen"; }
            @Override public boolean open() { return false; }
            @Override public String onToggle() { return "toggle"; }
            @Override public List<Option<String>> items() { throw new AssertionError("Closed options read"); }
            @Override public boolean disabled() { return false; }
            @Override public boolean readOnly() { return false; }
            @Override public boolean reducedMotion() { return false; }
        };
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            UiSelect<String, UiSelect.Snapshot<String>> field = UiScriptValueControls.select(null,
                    UiScriptComponent.bind(instance, module(false, null)), input -> context(UiProps.EMPTY));
            assertEquals(1, field.render(state).children().size());
        }
    }
}
