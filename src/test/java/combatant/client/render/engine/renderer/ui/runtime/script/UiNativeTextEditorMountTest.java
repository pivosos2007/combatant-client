/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.NumberValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.StringValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.input.InputKeys;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiNativeTextEditorMountTest {
    private static final String ACTION = "@mounted.edit";
    private static UiNodeSpec control() {
        return new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                UiStyle.DEFAULT, "", Map.of("click", ACTION), Map.of(), List.of());
    }

    @Test void nativeRouteConsumesInputWithoutWorkerOrDirectScriptCommands() {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try {
            runtime.setTree(control());
            var node = runtime.root();
            node.setBounds(new UiBounds(0, 0, 100, 100));
            var component = node.componentIdentities().getFirst();
            var model = new StringValue("name", "one");
            var binding = UiSettingBinding.open(component.owner(), model, String.class, () -> true, () -> true);
            var handle = new UiScriptModuleHandle(UiScriptModuleId.of("combatant:test/native_text.js"));
            var route = UiScriptSettingInput.mount(cached, "native", handle, runtime, component,
                    "edit", binding, UiScriptSettingInput.InputMode.NATIVE_TEXT, reply -> fail("Unexpected worker reply"));
            var policy = route.nativeTextEditor();
            assertNotNull(policy);
            assertSame(binding, policy.binding());
            assertSame(runtime.actions(), policy.registry());
            assertSame(policy, route.nativeTextEditor());
            assertTrue(route.textEnabled());
            assertTrue(route.keyboardEnabled());
            assertFalse(route.dragEnabled());
            var capture = runtime.actions().capture(ACTION, node);
            assertSame(route, runtime.actions().controlLifecycle(capture, node));
            runtime.input().focus(node);
            assertTrue(runtime.actions().dispatchCaptured(capture,
                    new UiActionContext(node, null, new UiKeyboardEvent(InputKeys.A, 'a', 0))));
            assertTrue(runtime.actions().dispatchCaptured(capture,
                    new UiActionContext(node, null, new UiControlEvent.Text("x"))));
            assertTrue(runtime.actions().dispatchCaptured(capture,
                    new UiActionContext(node, null, new UiPointerEvent(10, 10, 0))));
            long id = binding.readCommands().bindingId();
            assertNull(binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new UiSettingEditCommand.Apply(id, 1, 0, new UiSettingEditCommand.Text("bad"))));
            assertNull(route.lastAdmission());
            assertEquals(0, route.queuedCount());
            assertFalse(route.pump());
            assertEquals(0L, binding.readCommands().acceptedThrough());
            assertEquals("one", model.get());
            runtime.releaseDocument();
            assertNull(route.nativeTextEditor());
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void nativeTextAcceptsExactNumericScalarBinding() {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try {
            runtime.setTree(control());
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var model = new NumberValue<>("size", 2L, 0L, Long.MAX_VALUE);
            var binding = UiSettingBinding.open(component.owner(), model, Long.class, () -> true, () -> true);
            var handle = new UiScriptModuleHandle(UiScriptModuleId.of("combatant:test/native_number.js"));
            var route = UiScriptSettingInput.mount(cached, "native", handle, runtime, component,
                    "edit", binding, UiScriptSettingInput.InputMode.NATIVE_TEXT, ignored -> fail("Unexpected worker reply"));
            assertSame(binding, route.nativeTextEditor().binding());
            assertEquals(Long.class, binding.textDraftScalarType());
            assertEquals(0L, binding.readCommands().acceptedThrough());
            assertEquals(0L, model.revision());
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void nativeTextRejectsNonEditableScalarBeforeRegistration() {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try {
            runtime.setTree(control());
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var model = new BooleanValue("flag", true);
            var binding = UiSettingBinding.open(component.owner(), model, Boolean.class, () -> true, () -> true);
            var handle = new UiScriptModuleHandle(UiScriptModuleId.of("combatant:test/native_text.js"));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSettingInput.mount(cached, "native", handle,
                    runtime, component, "edit", binding, UiScriptSettingInput.InputMode.NATIVE_TEXT, ignored -> {}));
            assertNull(runtime.actions().capture(ACTION, node));
            assertEquals(0L, model.revision());
        } finally { runtime.releaseDocument(); cached.reset(); }
    }
}
