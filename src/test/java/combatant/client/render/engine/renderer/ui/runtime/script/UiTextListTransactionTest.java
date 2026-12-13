/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.SetValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiTextListTransactionTest {
    private static final String A = " Player ", B = "player", C = "\\b1[._\\s-]+8";

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiTextListTransactionTest.class, lifetime, () -> true);
    }

    private static SetValue model() {
        return new SetValue("text", new LinkedHashSet<>(List.of(A, B)));
    }

    @Test void exactTextReorderAndMembershipPublishOnce() throws Exception {
        var model = model();
        var revisions = new ArrayList<Long>();
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT); var ignored = model.subscribe(revisions::add)) {
            var binding = UiSettingBinding.openTextList(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            var initial = binding.readScriptCommands(false).value().committed();
            assertEquals(List.of(A, B), initial);
            assertSame(initial, binding.readScriptCommands(true).value().display());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 1, 0, new StringList(List.of(A, B)))).result());
            assertEquals(0L, model.revision());
            assertSame(initial, binding.readScriptCommands(true).value().committed());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 2, 0, new StringList(List.of(B, A)))).result());
            assertEquals(List.of(B, A), List.copyOf(model.get()));
            assertEquals(COMMITTED, binding.execute(new Apply(id, 3, 1, new StringList(List.of(C, "Player", "player")))).result());
            assertEquals(List.of(C, "Player", "player"), List.copyOf(model.get()));
            assertEquals(List.of(1L, 2L), revisions);
            assertEquals(List.of(A, B), initial);
        }
    }

    @Test void rejectedPreviewCancellationAndPolicyRevocationNeverWrite() {
        var model = model();
        var allowed = new AtomicBoolean(true);
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openTextList(owner, model, () -> true, () -> true, (before, after) -> {
                assertEquals(List.of(A, B), before);
                assertThrows(UnsupportedOperationException.class, () -> before.clear());
                assertThrows(UnsupportedOperationException.class, () -> after.add("extra"));
                return allowed.get();
            });
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new StringList(List.of(C)))).result());
            assertEquals(List.of(C), binding.readScriptCommands(false).value().display());
            assertEquals(List.of(A, B), List.copyOf(model.get()));
            assertEquals(INVALID, binding.execute(new Preview(id, 3, 1, null)).result());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals(BEGUN, binding.execute(new Begin(id, 5, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 6, 5, new StringList(List.of(B, A)))).result());
            assertEquals(CANCELLED, binding.execute(new Cancel(id, 7, 5)).result());
            assertEquals(BEGUN, binding.execute(new Begin(id, 8, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 9, 8, new StringList(List.of(C)))).result());
            allowed.set(false);
            assertEquals(READ_ONLY, binding.execute(new Commit(id, 10, 8)).result());
            assertEquals(0L, model.revision());
            assertEquals(List.of(A, B), List.copyOf(model.get()));
            assertFalse(binding.read().editing());
        }
    }

    @Test void externalOrderedReplacementInvalidatesDraftAndOldRevision() {
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var model = model();
            var binding = UiSettingBinding.openTextList(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new StringList(List.of(C)))).result());
            model.fromJson(List.of(B, A));
            assertEquals(1L, model.revision());
            assertFalse(binding.read().editing());
            assertEquals(STALE, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(STALE, binding.execute(new Apply(id, 4, 0, new StringList(List.of(C)))).result());
            assertEquals(List.of(B, A), List.copyOf(model.get()));
        }
    }

    @Test void declarationRejectsExternalAuthorityAndProjectionRedactsSensitiveValues() {
        try (var services = owner(OwnerScope.Lifetime.CLIENT); var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var external = new SetValue("external") { };
            assertThrows(IllegalArgumentException.class, () -> UiSettingBinding.openTextList(owner, external,
                    () -> true, () -> true, (before, after) -> true));
            assertThrows(IllegalArgumentException.class, () -> new UiScriptSettingControls.TextListDeclaration(external,
                    () -> true, () -> true, (before, after) -> true, UiScriptSettingInput.InputMode.CLICK, ignored -> {}));
            var model = model();
            var declaration = new UiScriptSettingControls.TextListDeclaration(model, () -> true, () -> true,
                    (before, after) -> true, UiScriptSettingInput.InputMode.CLICK, ignored -> {});
            var binding = declaration.bind(owner, declaration.available(), declaration.writable());
            try (var projection = new UiScriptSettingState(owner, binding)) {
                var view = projection.view();
                var first = view.snapshot();
                assertEquals(List.of(A, B), first.get("committed"));
                long id = binding.readCommands().bindingId();
                projection.publishReply(binding.execute(new Begin(id, 1, 0)));
                var begun = view.snapshot();
                assertSame(first.get("committed"), begun.get("committed"));
                projection.publishReply(binding.execute(new Preview(id, 2, 1, new StringList(List.of(B, A)))));
                var preview = view.snapshot();
                assertSame(first.get("committed"), preview.get("committed"));
                assertEquals(List.of(B, A), preview.get("display"));
                model.setSensitive(true);
                var redacted = view.snapshot();
                assertEquals(false, redacted.get("available"));
                assertFalse(redacted.containsKey("committed"));
                assertFalse(redacted.containsKey("display"));
            }
        }
    }

    @Test void invalidStoredTextIsUnavailableRatherThanSilentlyTruncated() {
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var model = new SetValue("text", Set.of(" "));
            var binding = UiSettingBinding.openTextList(owner, model, () -> true, () -> true, (before, after) -> true);
            assertNull(binding.read());
            assertNull(binding.readScriptCommands(true));
            assertEquals(0L, model.revision());
            model.set(Set.of("x".repeat(257)));
            assertNull(binding.read());
            model.set(Set.of("corrected"));
            assertEquals(List.of("corrected"), binding.readScriptCommands(true).value().committed());
        }
    }

    @Test void javetCallbackReusesStringListWireAndPreservesExactText() throws Exception {
        var moduleId = UiScriptModuleId.of("combatant:test/text_list_edit.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(moduleId, """
                export function render(ctx) { return {type:'text', text:'ready'}; }
                export function settingEdit(ctx) {
                  const p = ctx.props;
                  return ['apply', p.binding, p.sequence, p.revision, 'string-list', p.value];
                }
                """)), moduleId);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance();
             var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var model = model();
            var declaration = new UiScriptSettingControls.TextListDeclaration(model, () -> true, () -> true,
                    (before, after) -> true, UiScriptSettingInput.InputMode.CLICK, ignored -> {});
            var binding = declaration.bind(owner, declaration.available(), declaration.writable());
            var visual = instance.renderForOwner(module, new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY), true);
            assertTrue(visual.success(), () -> String.valueOf(visual.error()));
            assertTrue(instance.completeOwnerRender(visual, true));
            long id = binding.readCommands().bindingId(), rev = instance.acknowledgedOwnerRevision();
            var props = UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(Map.of("binding", id, "sequence", 1L,
                    "revision", 0L, "value", List.of(B, A, C))));
            var command = instance.settingEditForOwner(module, new UiScriptRenderContext(1, 0, 0, 100, 100, props), rev);
            assertEquals(new Apply(id, 1, 0, new StringList(List.of(B, A, C))), command);
            assertEquals(COMMITTED, binding.execute(command).result());
            assertEquals(List.of(B, A, C), List.copyOf(model.get()));
            assertEquals(1L, model.revision());
        }
    }
}
