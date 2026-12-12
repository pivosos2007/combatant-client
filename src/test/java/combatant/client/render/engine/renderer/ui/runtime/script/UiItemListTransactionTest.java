/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEditCodec.*;
import static org.junit.jupiter.api.Assertions.*;

class UiItemListTransactionTest {
    private static final String A = "minecraft:stone", B = "minecraft:tnt", C = "minecraft:dirt";

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiItemListTransactionTest.class, lifetime, () -> true);
    }

    private static ItemIdSetValue model() {
        return new ItemIdSetValue("items", new LinkedHashSet<>(List.of(A, B)));
    }

    @Test void reorderAndMembershipPublishOnceAndNoOpPreservesIdentity() throws Exception {
        var model = model();
        var revisions = new ArrayList<Long>();
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT); var ignored = model.subscribe(revisions::add)) {
            var binding = UiSettingBinding.openItemIds(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            Object initial = binding.readScriptCommands(false).value().committed();
            assertEquals(List.of(A, B), initial);
            assertSame(initial, binding.readScriptCommands(true).value().display());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 1, 0, new StringList(List.of("STONE", B)))).result());
            assertEquals(0L, model.revision());
            assertSame(initial, binding.readScriptCommands(true).value().committed());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 2, 0, new StringList(List.of(B, A)))).result());
            assertEquals(List.of(B, A), List.copyOf(model.get()));
            assertEquals(List.of(A, B), initial);
            assertEquals(COMMITTED, binding.execute(new Apply(id, 3, 1, new StringList(List.of(C)))).result());
            assertEquals(List.of(C), List.copyOf(model.get()));
            assertEquals(List.of(1L, 2L), revisions);
            assertEquals(OUT_OF_ORDER, binding.execute(new Apply(id, 3, 1, new StringList(List.of(A)))).result());
            assertEquals(STALE, binding.execute(new Apply(id, 4, 1, new StringList(List.of(A)))).result());
            assertEquals(2L, model.revision());
        }
    }

    @Test void invalidPreviewAndRevokedProposalPolicyCannotPublish() {
        var model = model();
        var allowed = new AtomicBoolean(true);
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openItemIds(owner, model, () -> true, () -> true, (before, after) -> {
                assertThrows(UnsupportedOperationException.class, () -> after.add(C));
                return allowed.get();
            });
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new StringList(List.of(C)))).result());
            assertEquals(List.of(C), binding.readScriptCommands(false).value().display());
            assertEquals(INVALID, binding.execute(new Preview(id, 3, 1, new StringList(List.of("STONE", A)))).result());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals(INVALID, binding.execute(new Apply(id, 5, 0, new StringList(List.of("bad id")))).result());
            assertEquals(BEGUN, binding.execute(new Begin(id, 6, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 7, 6, new StringList(List.of(C)))).result());
            allowed.set(false);
            assertEquals(READ_ONLY, binding.execute(new Commit(id, 8, 6)).result());
            assertEquals(0L, model.revision());
            assertEquals(List.of(A, B), List.copyOf(model.get()));
            assertFalse(binding.read().editing());
            assertThrows(IllegalArgumentException.class, () -> UiSettingBinding.openItemIds(owner,
                    new ColorListValue("colors", Set.of(A), new RGBColorValue("base", "#112233")),
                    () -> true, () -> true, (before, after) -> true));
        }
    }

    @Test void trackedProjectionPreservesOrderAndDoesNotRepublishUnchangedReads() {
        try (var services = owner(OwnerScope.Lifetime.CLIENT); var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var model = model();
            var binding = UiSettingBinding.openItemIds(owner, model, () -> true, () -> true, (before, after) -> true);
            try (var projection = new UiScriptSettingState(owner, binding)) {
                var view = projection.view();
                var first = view.snapshot();
                assertEquals(List.of(A, B), first.get("committed"));
                assertSame(first, view.snapshot());
                long id = binding.readCommands().bindingId();
                projection.publishReply(binding.execute(new Apply(id, 1, 0, new StringList(List.of(B, A)))));
                var next = view.snapshot();
                assertEquals(List.of(B, A), next.get("committed"));
                assertEquals(List.of(B, A), next.get("display"));
                assertEquals("COMMITTED", next.get("receiptResult"));
                assertSame(next, view.snapshot());
                model.setSensitive(true);
                var redacted = view.snapshot();
                assertEquals(false, redacted.get("available"));
                assertFalse(redacted.containsKey("committed"));
            }
        }
    }

    private static ByteBuffer packet(String... values) {
        int units = 0;
        for (String value : values) units += value.length() + 1;
        var bytes = ByteBuffer.allocate(EDIT_HEADER_BYTES + units * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(0, EDIT_MAGIC).putShort(4, (short) EDIT_VERSION);
        bytes.put(6, (byte) 5).put(7, (byte) STRING_LIST).putInt(8, bytes.capacity()).putInt(12, units);
        bytes.putLong(16, 1).putLong(24, 2).putLong(32, 3).putLong(40, 9007199254740993L);
        bytes.putLong(48, 1).putLong(56, 0).putLong(64, values.length);
        int offset = EDIT_HEADER_BYTES;
        for (String value : values) {
            bytes.putChar(offset, (char) value.length()); offset += 2;
            for (int i = 0; i < value.length(); i++, offset += 2) bytes.putChar(offset, value.charAt(i));
        }
        return bytes;
    }

    private static Apply decode(ByteBuffer bytes) { return (Apply) UiScriptEditCodec.read(bytes, 1, 2, 3); }

    @Test void wireIsBoundedDetachedAndOrdered() {
        var bytes = packet(B, A);
        var proposal = (StringList) decode(bytes).value();
        bytes.putChar(EDIT_HEADER_BYTES + 2, 'x');
        assertEquals(List.of(B, A), proposal.values());
        assertEquals(9007199254740993L, decode(packet(A)).bindingId());
        assertEquals(List.of(), ((StringList) decode(packet()).value()).values());
        assertNull(decode(packet(A, A)).value());
        assertNull(decode(packet(" ")).value());
        assertThrows(IllegalArgumentException.class, () -> decode(packet(A).putLong(64, 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(A).putChar(EDIT_HEADER_BYTES, (char) 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(A).putShort(4, (short) 4)));
        var source = new ArrayList<>(List.of(A));
        var detached = new StringList(source);
        source.clear();
        assertEquals(List.of(A), detached.values());
        assertThrows(UnsupportedOperationException.class, () -> detached.values().clear());
    }

    @Test void javetCallbackProducesOneTypedCatalogTransaction() throws Exception {
        var moduleId = UiScriptModuleId.of("combatant:test/item_list_edit.js");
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
            var declaration = new UiScriptSettingControls.ItemIdsDeclaration(model, () -> true, () -> true,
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
