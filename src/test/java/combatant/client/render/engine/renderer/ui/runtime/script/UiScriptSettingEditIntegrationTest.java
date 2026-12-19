/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;
import combatant.client.config.values.OptionGroupTestSupport;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptSettingEditIntegrationTest {
    private static UiScriptModule module(String source) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/setting_edit.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
    }

    private static UiScriptModule module() throws Exception {
        return module("""
                let edits = 0;
                export function render(ctx) { return {type:'text', text:String(edits)}; }
                export function settingEdit(ctx) {
                  edits++;
                  const p = ctx.props;
                  switch (p.op) {
                    case 'none': return null;
                    case 'promise': return Promise.resolve(null);
                    case 'throw': throw new Error('test failure');
                    case 'sparse': return ['begin', , 1, 0];
                    case 'badid': return ['begin', 9007199254740992, 1, 0];
                    case 'surrogate': return ['preview', p.binding, p.sequence, p.operand, 'text', String.fromCharCode(0xd800, 0, 0xdfff)];
                    case 'oversize': return ['preview', p.binding, p.sequence, p.operand, 'text', 'x'.repeat(65537)];
                    case 'maxtext': return ['preview', p.binding, p.sequence, p.operand, 'text', 'x'.repeat(65536)];
                    case 'preview': case 'apply': return [p.op, p.binding, p.sequence, p.operand, p.kind, p.value];
                    default: return [p.op, p.binding, p.sequence, p.operand];
                  }
                }
                """);
    }

    private static UiScriptRenderContext context(Map<String, ?> props) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(props)));
    }

    private static UiScriptRenderContext event(String operation, long binding, long sequence, long operand) {
        return context(Map.of("op", operation, "binding", binding, "sequence", sequence, "operand", operand));
    }

    private static UiScriptRenderContext preview(long binding, long sequence, long operand, String kind, Object value) {
        return context(Map.of("op", "preview", "binding", binding, "sequence", sequence, "operand", operand,
                "kind", kind, "value", value));
    }

    private static long acknowledge(UiScriptEngine.Instance instance, UiScriptModule module) {
        var result = instance.renderForOwner(module, context(Map.of()), true);
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertTrue(instance.completeOwnerRender(result, true));
        return instance.acknowledgedOwnerRevision();
    }

    @Test void ownerAckGatesCallbacksAndSeparateInstancesDoNotShareModuleState() throws Exception {
        var module = module();
        var none = context(Map.of("op", "none"));
        try (var engine = new JavetUiEngine(); var a = engine.openInstance(); var b = engine.openInstance()) {
            assertThrows(IllegalStateException.class, () -> a.settingEditForOwner(module, none, 1));
            var pending = a.renderForOwner(module, context(Map.of()), true);
            assertTrue(pending.success(), () -> String.valueOf(pending.error()));
            assertThrows(IllegalStateException.class, () -> a.settingEditForOwner(module, none, pending.publication().revision()));
            assertTrue(a.completeOwnerRender(pending, true));
            long rev = a.acknowledgedOwnerRevision(), otherRev = acknowledge(b, module);
            assertNull(a.settingEditForOwner(module, none, rev));
            assertNull(a.settingEditForOwner(module, none, rev));
            assertNull(b.settingEditForOwner(module, none, otherRev));
            var after = a.renderForOwner(module, context(Map.of()), true);
            assertTrue(after.success(), () -> String.valueOf(after.error()));
            assertEquals("2", after.root().props().string("text", ""));
            assertThrows(IllegalStateException.class, () -> a.settingEditForOwner(module, none, rev));
            assertFalse(a.completeOwnerRender(after, false));
            assertNull(a.settingEditForOwner(module, none, rev));
            long next = acknowledge(a, module);
            assertThrows(IllegalStateException.class, () -> a.settingEditForOwner(module, none, rev));
            assertNull(a.settingEditForOwner(module, none, next));
            var other = b.renderForOwner(module, context(Map.of()), true);
            assertTrue(other.success(), () -> String.valueOf(other.error()));
            assertEquals("1", other.root().props().string("text", ""));
            assertTrue(b.completeOwnerRender(other, true));
        }
    }

    @Test void readinessDoesNotPromoteCandidateOrRetirePredecessorCallback() throws Exception {
        var original = module();
        var replacement = module("""
                export function render(ctx) { return {type:'text', text:'replacement'}; }
                export function settingEdit(ctx) {
                  const p = ctx.props;
                  return ['cancel', p.binding, p.sequence, p.operand];
                }
                """);
        var visual = context(Map.of());
        var edit = event("begin", 42, 1, 0);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var first = instance.renderForOwner(original, visual, true);
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            assertTrue(instance.prepareOwnerRender(first));
            assertTrue(instance.ownsPublication(first.publication()));
            assertFalse(instance.ownsAcknowledgedPublication(first.publication()));
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(
                    original, edit, first.publication().revision()));
            assertTrue(instance.completeOwnerRender(first, true));
            var predecessor = first.publication();
            var equalButForeign = new UiScriptRenderResult.Publication(predecessor.generation(), predecessor.instance(),
                    predecessor.baseRevision(), predecessor.revision());
            assertEquals(predecessor, equalButForeign);
            assertFalse(instance.ownsAcknowledgedPublication(equalButForeign));
            assertTrue(instance.ownsAcknowledgedPublication(predecessor));

            // The candidate links a different module graph. Readiness must not close the old graph.
            var candidate = instance.renderForOwner(replacement, visual, true);
            assertTrue(candidate.success(), () -> String.valueOf(candidate.error()));
            assertThrows(IllegalStateException.class, () -> instance.prepareOwnerRender(first));
            assertThrows(IllegalStateException.class, () -> instance.prepareOwnerRender(
                    candidate.withPublication(candidate.publication())));
            assertTrue(instance.prepareOwnerRender(candidate));
            assertTrue(instance.prepareOwnerRender(candidate));
            assertTrue(instance.ownsPublication(candidate.publication()));
            assertFalse(instance.ownsAcknowledgedPublication(candidate.publication()));
            assertTrue(instance.ownsAcknowledgedPublication(predecessor));
            assertEquals(predecessor.revision(), instance.acknowledgedOwnerRevision());
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(
                    original, edit, predecessor.revision()));
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(
                    replacement, edit, candidate.publication().revision()));
            assertFalse(instance.completeOwnerRender(candidate, false));
            assertFalse(instance.prepareOwnerRender(candidate));
            assertFalse(instance.ownsPublication(candidate.publication()));
            assertTrue(instance.ownsAcknowledgedPublication(predecessor));
            assertEquals(new UiSettingEditCommand.Begin(42, 1, 0),
                    instance.settingEditForOwner(original, edit, predecessor.revision()));
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(
                    replacement, edit, candidate.publication().revision()));

            // Rejecting a same-graph result resets codecs but must keep callback authority.
            var sameGraph = instance.renderForOwner(original, visual, true);
            assertTrue(sameGraph.success(), () -> String.valueOf(sameGraph.error()));
            assertTrue(instance.prepareOwnerRender(sameGraph));
            assertFalse(instance.completeOwnerRender(sameGraph, false));
            assertTrue(instance.ownsAcknowledgedPublication(predecessor));
            assertEquals(new UiSettingEditCommand.Begin(42, 1, 0),
                    instance.settingEditForOwner(original, edit, predecessor.revision()));

            var accepted = instance.renderForOwner(replacement, visual, true);
            assertTrue(accepted.success(), () -> String.valueOf(accepted.error()));
            assertTrue(instance.prepareOwnerRender(accepted));
            assertTrue(instance.completeOwnerRender(accepted, true));
            assertFalse(instance.ownsPublication(predecessor));
            assertTrue(instance.ownsAcknowledgedPublication(accepted.publication()));
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(
                    original, edit, predecessor.revision()));
            assertEquals(new UiSettingEditCommand.Cancel(42, 1, 7), instance.settingEditForOwner(
                    replacement, event("cancel", 42, 1, 7), accepted.publication().revision()));
        }
    }

    @Test void unchangedCatalogRefreshKeepsAcknowledgedSettingEditAndLinkedState() throws Exception {
        var module = module();
        var none = context(Map.of("op", "none"));
        var unrelated = UiScriptModuleId.of("combatant:test/unrelated_setting_edit.js");
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var first = instance.renderForOwner(module, context(Map.of()), true);
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            var fresh = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                    module.id(), module.source(), unrelated, "export const value = 2;")), module.id());
            assertTrue(module.refreshIfUnchanged(fresh));
            assertNotEquals(first.publication().generation(), module.sources().generation());
            // A catalog-only reload between decode and ACK must not reset the linked namespace.
            assertTrue(instance.completeOwnerRender(first, true));
            long revision = first.publication().revision();
            assertNull(instance.settingEditForOwner(module, none, revision));
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(fresh, none, revision));

            var next = instance.renderForOwner(module, context(Map.of()), true);
            assertTrue(next.success(), () -> String.valueOf(next.error()));
            assertEquals("1", next.root().props().string("text", ""));
            assertEquals(first.publication().generation(), next.publication().generation());
            assertEquals(revision, next.publication().baseRevision());
            assertTrue(instance.completeOwnerRender(next, true));
            assertThrows(IllegalStateException.class, () -> instance.settingEditForOwner(module, none, revision));
            assertNull(instance.settingEditForOwner(module, none, next.publication().revision()));
        }
    }

    @Test void exactPayloadsAndFailureDoNotReplaceVisualCodecBase() throws Exception {
        var module = module();
        long binding = Long.MAX_VALUE;
        try (var engine = new JavetUiEngine(); var a = engine.openInstance()) {
            long rev = acknowledge(a, module);
            assertEquals(new UiSettingEditCommand.Begin(binding, 1, 0), a.settingEditForOwner(module, event("begin", binding, 1, 0), rev));
            assertEquals(new UiSettingEditCommand.Preview(binding, 2, 1, new UiSettingEditCommand.Int64(Long.MIN_VALUE)),
                    a.settingEditForOwner(module, preview(binding, 2, 1, "i64", Long.MIN_VALUE), rev));
            var text = new String(new char[]{(char) 0xd800, 0, (char) 0xdfff});
            assertEquals(new UiSettingEditCommand.Preview(binding, 3, 1, new UiSettingEditCommand.Text(text)),
                    a.settingEditForOwner(module, event("surrogate", binding, 3, 1), rev));
            assertEquals(new UiSettingEditCommand.Preview(binding, 4, 1, null), a.settingEditForOwner(module, event("oversize", binding, 4, 1), rev));
            var maxText = (UiSettingEditCommand.Preview) a.settingEditForOwner(module, event("maxtext", binding, 5, 1), rev);
            assertEquals(65536, ((UiSettingEditCommand.Text) maxText.value()).value().length());
            assertEquals(new UiSettingEditCommand.Preview(binding, 6, 1, null),
                    a.settingEditForOwner(module, preview(binding, 6, 1, "i32", "not an integer"), rev));
            for (String op : new String[]{"promise", "throw", "sparse", "badid"}) {
                assertThrows(RuntimeException.class, () -> a.settingEditForOwner(module, context(Map.of("op", op)), rev));
            }
            assertEquals(rev, a.acknowledgedOwnerRevision());
            assertEquals(new UiSettingEditCommand.Cancel(binding, 7, 1), a.settingEditForOwner(module, event("cancel", binding, 7, 1), rev));
            long newRevision = acknowledge(a, module);
            assertTrue(newRevision > rev);
        }
    }

    @Test void explicitCommandRoundTripUsesMountedRegistrationAndAuthoritativeModel() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        runtime.setTree(UiNodeSpec.node("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiStyle.DEFAULT));
        var root = runtime.root();
        var component = root.componentIdentities().getFirst();
        var model = new NumberValue<>("wide", 9007199254740992L, Long.MIN_VALUE, Long.MAX_VALUE);
        var binding = UiSettingBinding.open(component.owner(), model, Long.class, () -> true, () -> true);
        var reply = new AtomicReference<UiSettingEditCommand.Reply>();
        binding.registerMountedCommands(runtime.actions(), component, "edit", reply::set);
        var capture = runtime.actions().capture("@mounted.edit", root);
        assertNotNull(capture);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            long id = binding.readCommands().bindingId(), rev = acknowledge(instance, module);
            var begin = instance.settingEditForOwner(module, event("begin", id, 1, 0), rev);
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(root, null, begin)));
            assertEquals(BEGUN, reply.get().result());
            long edit = reply.get().editId();
            var proposal = instance.settingEditForOwner(module, preview(id, 2, edit, "i64", 9007199254740993L), rev);
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(root, null, proposal)));
            assertEquals(PREVIEWED, reply.get().result());
            assertEquals(9007199254740992L, model.get().longValue());
            var commit = instance.settingEditForOwner(module, event("commit", id, 3, edit), rev);
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(root, null, commit)));
            assertEquals(COMMITTED, reply.get().result());
            assertEquals(9007199254740993L, model.get().longValue());
            assertEquals(3L, binding.readCommands().acceptedThrough());
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(root, null, commit)));
            assertEquals(OUT_OF_ORDER, reply.get().result());
            runtime.releaseDocument();
            assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(root, null, commit)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void atomicCallbackReturnsOneGroupCommandAndOneModelPublication() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance();
             var owner = new combatant.client.runtime.OwnerScope(getClass(),
                     combatant.client.runtime.OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            long rev = acknowledge(instance, module);
            var model = new combatant.client.config.values.BooleanGroupValue("group", java.util.List.of(
                    combatant.client.config.values.BooleanGroupValue.Member.of("a", false),
                    combatant.client.config.values.BooleanGroupValue.Member.of("b", false)));
            var binding = UiSettingBinding.openBooleanGroup(owner, model, () -> true, () -> true, key -> true);
            long id = binding.readCommands().bindingId();
            var input = context(Map.of("op", "apply", "binding", id, "sequence", 1L, "operand", 0L,
                    "kind", "boolean-group", "value", java.util.List.of(java.util.List.of("a", true), java.util.List.of("b", true))));
            var command = instance.settingEditForOwner(module, input, rev);
            assertInstanceOf(UiSettingEditCommand.Apply.class, command);
            assertEquals(COMMITTED, binding.execute(command).result());
            assertEquals(Map.of("a", true, "b", true), OptionGroupTestSupport.selectedMap(model));
            assertEquals(1L, model.revision());
            assertFalse(binding.read().editing());
        }
    }

    @Test void colorCallbackUsesTypedCatalogBindingAndOneModelPublication() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance();
             var owner = new combatant.client.runtime.OwnerScope(getClass(),
                     combatant.client.runtime.OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            long rev = acknowledge(instance, module);
            var model = new combatant.client.config.values.RGBAColorValue("color", "#FFFFFFFF");
            var declaration = new UiScriptSettingControls.ColorDeclaration(model, () -> true, () -> true,
                    UiScriptSettingInput.InputMode.CLICK, ignored -> {});
            var binding = declaration.bind(owner, declaration.available(), declaration.writable());
            long id = binding.readCommands().bindingId();
            var input = context(Map.of("op", "apply", "binding", id, "sequence", 1L, "operand", 0L,
                    "kind", "color", "value", java.util.List.of(0x80123456L, true)));
            var command = instance.settingEditForOwner(module, input, rev);
            assertEquals(new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.Color(0x80123456, true)), command);
            assertEquals(COMMITTED, binding.execute(command).result());
            assertEquals("RNB#80123456", model.get());
            assertEquals(1L, model.revision());
            assertEquals(java.util.Map.of("argb", 0x80123456, "rainbow", true, "supportsAlpha", true),
                    binding.readScriptCommands(true).value().committed());
            var invalid = context(Map.of("op", "apply", "binding", id, "sequence", 2L, "operand", 1L,
                    "kind", "color", "value", java.util.List.of(4294967296L, false)));
            var rejected = instance.settingEditForOwner(module, invalid, rev);
            assertEquals(new UiSettingEditCommand.Apply(id, 2, 1, null), rejected);
            assertEquals(INVALID, binding.execute(rejected).result());
            assertEquals(1L, model.revision());
        }
    }

    @Test void ordinaryModuleWithoutCallbackCannotProduceCommands() throws Exception {
        var module = module("export function render(ctx) {return {type:'text',text:'ready'};}");
        try (var engine = new JavetUiEngine(); var a = engine.openInstance()) {
            long rev = acknowledge(a, module);
            assertThrows(IllegalStateException.class, () -> a.settingEditForOwner(module, context(Map.of()), rev));
        }
    }

    @Test void structuredV8ProposalUsesOneMountedGroupCommitAndInvalidPreviewClearsDraft() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            runtime.setTree(UiNodeSpec.node("@component:5:Group:1:g:", UiNodeType.BUTTON, UiStyle.DEFAULT));
            var node = runtime.root();
            var model = new combatant.client.config.values.BooleanGroupValue("group", java.util.List.of(
                    combatant.client.config.values.BooleanGroupValue.Member.of("a", false),
                    combatant.client.config.values.BooleanGroupValue.Member.of("b", false)));
            var binding = UiSettingBinding.openBooleanGroup(node.componentIdentities().getFirst().owner(), model, () -> true, () -> true, key -> true);
            var receipt = new AtomicReference<UiSettingEditCommand.Reply>();
            binding.registerMountedCommands(runtime.actions(), node.componentIdentities().getFirst(), "edit", receipt::set);
            var capture = runtime.actions().capture("@mounted.edit", node);
            long rev = acknowledge(instance, module), id = binding.readCommands().bindingId();
            var updates = new java.util.ArrayList<Map<String, Boolean>>();
            try (var subscription = model.subscribe(ignored -> updates.add(OptionGroupTestSupport.selectedMap(model)))) {
                java.util.function.Function<UiScriptRenderContext, UiSettingBinding.Result> dispatch = ctx -> {
                    var command = instance.settingEditForOwner(module, ctx, rev);
                    return binding.dispatchMountedCommand(runtime.actions(), capture, node, command).result();
                };
                var proposal = java.util.List.of(java.util.List.of("b", true), java.util.List.of("a", true));
                assertEquals(BEGUN, dispatch.apply(event("begin", id, 1, 0)));
                assertEquals(PREVIEWED, dispatch.apply(preview(id, 2, 1, "boolean-group", proposal)));
                assertEquals(Map.of("a", false, "b", false), OptionGroupTestSupport.selectedMap(model));
                var duplicate = java.util.List.of(java.util.List.of("a", true), java.util.List.of("a", false));
                assertEquals(INVALID, dispatch.apply(preview(id, 3, 1, "boolean-group", duplicate)));
                assertEquals(NO_PREVIEW, dispatch.apply(event("commit", id, 4, 1)));
                assertTrue(updates.isEmpty());
                assertEquals(BEGUN, dispatch.apply(event("begin", id, 5, 0)));
                assertEquals(PREVIEWED, dispatch.apply(preview(id, 6, 5, "boolean-group", proposal)));
                assertEquals(COMMITTED, dispatch.apply(event("commit", id, 7, 5)));
                assertEquals(java.util.List.of(Map.of("a", true, "b", true)), updates);
                assertEquals(1L, model.revision());
            }
        } finally { runtime.releaseDocument(); }
    }
}
