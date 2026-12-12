/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ColorValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.COMMITTED;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditStatus.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEditCodec.*;
import static org.junit.jupiter.api.Assertions.*;

class UiColorListWireTest {
    private static final String A = "minecraft:stone", B = "minecraft:tnt", C = "minecraft:dirt";
    private static final long BINDING = 9007199254740993L;
    private static final String ACTION = "@mounted.settingEdit";

    private static ByteBuffer packet(List<ColorListEntry> entries) {
        int units = 0;
        for (var entry : entries) units += entry.id().length() + (entry.override() == null ? 2 : 4);
        var bytes = ByteBuffer.allocate(EDIT_HEADER_BYTES + units * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(0, EDIT_MAGIC).putShort(4, (short) EDIT_VERSION);
        bytes.put(6, (byte) 5).put(7, (byte) COLOR_LIST).putInt(8, bytes.capacity()).putInt(12, units);
        bytes.putLong(16, 1).putLong(24, 2).putLong(32, 3).putLong(40, BINDING);
        bytes.putLong(48, 1).putLong(56, 0).putLong(64, entries.size());
        int cursor = EDIT_HEADER_BYTES;
        for (var entry : entries) {
            String id = entry.id();
            bytes.putChar(cursor, (char) id.length()); cursor += 2;
            for (int i = 0; i < id.length(); i++, cursor += 2) bytes.putChar(cursor, id.charAt(i));
            var color = entry.override();
            bytes.putChar(cursor, (char) (color == null ? 0 : color.rainbow() ? 2 : 1)); cursor += 2;
            if (color != null) { bytes.putInt(cursor, color.argb()); cursor += 4; }
        }
        assertEquals(bytes.capacity(), cursor);
        return bytes;
    }

    private static Apply decode(ByteBuffer bytes) { return (Apply) UiScriptEditCodec.read(bytes, 1, 2, 3); }

    @Test void orderedWireDistinguishesInheritanceStaticAndRainbowAndDetaches() {
        var entries = List.of(new ColorListEntry(B, new Color(0x80123456, true)),
                new ColorListEntry(A, null), new ColorListEntry(C, new Color(0, false)));
        var bytes = packet(entries);
        var command = decode(bytes);
        assertEquals(new Apply(BINDING, 1, 0, new ColorList(entries)), command);
        bytes.putChar(EDIT_HEADER_BYTES + 2, 'x');
        assertEquals(entries, ((ColorList) command.value()).entries());
        assertThrows(UnsupportedOperationException.class, () -> ((ColorList) command.value()).entries().clear());
        assertEquals(new ColorList(List.of()), decode(packet(List.of())).value());
    }

    @Test void malformedWireIsDistinctFromInvalidProposal() {
        var inherit = new ColorListEntry(A, null);
        var explicit = new ColorListEntry(A, new Color(-1, false));
        int modeOffset = EDIT_HEADER_BYTES + 2 + A.length() * 2;
        assertNull(decode(packet(List.of(inherit, explicit))).value());
        assertNull(decode(packet(List.of(new ColorListEntry(" ", null)))).value());
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putChar(modeOffset, (char) 3)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putChar(modeOffset, (char) 1)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(explicit)).putChar(modeOffset, (char) 0)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putLong(64, -1)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putLong(64, 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putLong(64, 0)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putChar(EDIT_HEADER_BYTES, (char) 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(explicit)).limit(modeOffset + 2)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(inherit)).putShort(4, (short) 5)));
    }

    @Test void maximumColorListFitsTheCompleteResponseBudget() {
        var entries = new ArrayList<ColorListEntry>();
        for (int i = 0; i < ColorList.MAX_ENTRIES; i++) {
            entries.add(new ColorListEntry(String.format(Locale.ROOT, "%0256d", i), new Color(i, (i & 1) != 0)));
        }
        var max = packet(entries);
        assertEquals(EDIT_HEADER_BYTES + 2 * ColorList.MAX_ENTRIES * (ColorList.MAX_ID_UNITS + 4), max.capacity());
        assertTrue(max.capacity() <= MAX_RESPONSE_BYTES);
        assertEquals(133192, max.capacity());
        assertEquals(entries, ((ColorList) decode(max).value()).entries());
    }

    @Test void javetWriterAdmitsOnlyDenseBoundedPairsAndSupportsMaximumResponse() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/color_list_wire.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function render(ctx) { return {type:'text',text:'ready'}; }
                export function settingEdit(ctx) {
                  const p = ctx.props;
                  let value;
                  switch (p.variant) {
                    case 'valid': value = [['minecraft:tnt',[0x80123456n,true]],['minecraft:stone',null],
                                           ['minecraft:dirt',[-1,false]]]; break;
                    case 'empty': value = []; break;
                    case 'max': value = Array.from({length:256},(_,i)=>[String(i).padStart(256,'0'),[i,!!(i&1)]]); break;
                    case 'sparse': value = new Array(1); break;
                    case 'sparse-entry': value = [['minecraft:stone',,]]; break;
                    case 'sparse-color': value = [['minecraft:stone',[,false]]]; break;
                    case 'undefined': value = [['minecraft:stone',undefined]]; break;
                    case 'object': value = [['minecraft:stone',{argb:0,rainbow:false}]]; break;
                    case 'duplicate': value = [['minecraft:stone',null],['minecraft:stone',[0,false]]]; break;
                    case 'blank': value = [[' ',null]]; break;
                    case 'long-id': value = [['x'.repeat(257),null]]; break;
                    case 'large-count': value = Array.from({length:257},(_,i)=>[String(i),null]); break;
                    case 'fraction': value = [['minecraft:stone',[1.5,false]]]; break;
                    case 'negative': value = [['minecraft:stone',[-2147483649n,false]]]; break;
                    case 'overflow': value = [['minecraft:stone',[4294967296n,false]]]; break;
                    case 'flag': value = [['minecraft:stone',[0,1]]]; break;
                    default: throw new Error('test variant');
                  }
                  return ['apply',p.binding,1,0,'color-list',value];
                }
                """)), id);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, context("valid"), true);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            long rev = instance.acknowledgedOwnerRevision();
            assertEquals(new Apply(BINDING, 1, 0, new ColorList(List.of(
                    new ColorListEntry(B, new Color(0x80123456, true)), new ColorListEntry(A, null),
                    new ColorListEntry(C, new Color(-1, false))))), instance.settingEditForOwner(module, context("valid"), rev));
            assertEquals(new ColorList(List.of()), ((Apply) instance.settingEditForOwner(module, context("empty"), rev)).value());
            var max = (ColorList) ((Apply) instance.settingEditForOwner(module, context("max"), rev)).value();
            assertEquals(ColorList.MAX_ENTRIES, max.entries().size());
            for (int i = 0; i < max.entries().size(); i++) {
                assertEquals(new ColorListEntry(String.format(Locale.ROOT, "%0256d", i), new Color(i, (i & 1) != 0)),
                        max.entries().get(i));
            }
            for (String invalid : List.of("sparse", "sparse-entry", "sparse-color", "undefined", "object", "duplicate",
                    "blank", "long-id", "large-count", "fraction", "negative", "overflow", "flag")) {
                assertEquals(new Apply(BINDING, 1, 0, null), instance.settingEditForOwner(module, context(invalid), rev), invalid);
            }
            assertEquals(rev, instance.acknowledgedOwnerRevision());
        }
    }

    private static UiScriptRenderContext context(String variant) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100,
                UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(Map.of("variant", variant, "binding", BINDING))));
    }

    @Test void mountedCatalogClickUsesAuthoritativeColorListAndPublishesOneModelRevision() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/mounted_color_list.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Editor = ui.component('SettingControl', {}, (props, scope) =>
                    ui.button({key:scope.key,text:props.text,onClick:'@mounted.settingEdit'}));
                export function render(ctx) {
                    return Editor({key:'colors',text:ctx.props.colors?.available ? 'ready' : 'boot'});
                }
                export function settingEdit(ctx) {
                    const p = ctx.props, v = p.committed;
                    if (p.controlKey !== 'colors' || p.event.type !== 'pointerClick' || v.entries.length !== 1 ||
                        v.entries[0].id !== 'minecraft:stone' || v.entries[0].override !== null ||
                        v.listRevision !== 0 || v.fallbackRevision !== 0 || !v.supportsAlpha ||
                        v.fallback.argb !== (0x80123456 | 0) || v.fallback.rainbow || p.display.entries[0].override !== null)
                        throw new Error('wrong color-list projection');
                    return ['apply',p.bindingId,p.sequence,p.revision,'color-list',[
                        ['minecraft:tnt',[-2147483648,true]],['minecraft:stone',[v.fallback.argb,false]],['minecraft:dirt',null]]];
                }
                """))));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = owner(OwnerScope.Lifetime.CLIENT); var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true, owner);
            try {
                var fallback = new RGBAColorValue("base", "#80123456");
                var model = new ColorListValue("colors", Set.of(A), fallback);
                var replies = new ArrayList<UiSettingEditCommand.Reply>();
                var declaration = new UiScriptSettingControls.ColorListDeclaration(model, () -> true, () -> true,
                        (before, after) -> after.size() <= 3, UiScriptSettingInput.InputMode.CLICK, replies::add);
                var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle, Map.of("colors", declaration));
                UiRuntime runtime = await(() -> {
                    var next = cached.bakeSettingControls(handle, handle.module(), "catalog",
                            100, 100, text, 0, 0, 100, 100, null, null);
                    var progress = cached.ownerProgress("catalog");
                    return next != null && "ready".equals(next.root().props().string("text", ""))
                            && progress != null && progress.applied() != null && progress.applied().equals(progress.acknowledged())
                            ? next : null;
                });
                var view = catalog.stateView("colors");
                assertNotNull(view);
                var first = view.snapshot();
                var initial = (Map<?, ?>) first.get("committed");
                assertSame(first, view.snapshot());
                var node = runtime.root();
                node.setBounds(new UiBounds(0, 0, 100, 100));
                var capture = runtime.actions().capture(ACTION, node);
                assertNotNull(capture);
                var route = assertInstanceOf(UiScriptSettingInput.class, runtime.actions().controlLifecycle(capture, node));
                var click = new UiPointerEvent(10, 10, 0);
                await(() -> {
                    assertTrue(runtime.input().pointerDown(node, click));
                    assertTrue(runtime.input().pointerUp(node, click));
                    // Only a definitely rejected initial gesture may be repeated.
                    if (route.lastAdmission() == STALE) return null;
                    assertEquals(PENDING, route.lastAdmission());
                    return Boolean.TRUE;
                });
                var receipt = await(() -> {
                    var next = route.poll();
                    return next != null && next.status() != PENDING ? next : null;
                });
                assertEquals(DELIVERED, receipt.status());
                assertEquals(COMMITTED, receipt.reply().result());
                assertEquals(1, replies.size());
                assertEquals(1L, model.revision());
                assertEquals(0L, fallback.revision());
                assertEquals(List.of(B, A, C), List.copyOf(model.get()));
                assertEquals(List.of(new ColorListValue.ColorEntry(B, new ColorValue.Semantic(0x80000000, true)),
                        new ColorListValue.ColorEntry(A, new ColorValue.Semantic(0x80123456, false)),
                        new ColorListValue.ColorEntry(C, null)), model.editorSnapshot().entries());
                var next = view.snapshot();
                assertEquals("COMMITTED", next.get("receiptResult"));
                assertEquals(first.get("bindingId"), next.get("bindingId"));
                assertEquals(1L, next.get("revision"));
                var committed = (Map<?, ?>) next.get("committed");
                assertEquals(1L, committed.get("listRevision"));
                assertEquals(0L, committed.get("fallbackRevision"));
                assertEquals(1, ((List<?>) initial.get("entries")).size());
                assertSame(next, view.snapshot());
                fallback.set("#FF112233");
                var changed = view.snapshot();
                assertEquals(2L, changed.get("revision"));
                assertEquals(1L, ((Map<?, ?>) changed.get("committed")).get("fallbackRevision"));
                assertEquals(1L, model.revision());
                assertEquals(0L, committed.get("fallbackRevision"));
                fallback.setSensitive(true);
                var redacted = view.snapshot();
                assertEquals(false, redacted.get("available"));
                assertFalse(redacted.containsKey("committed"));
                assertFalse(redacted.containsKey("display"));
            } finally { cached.reset(); }
        }
    }

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiColorListWireTest.class, lifetime, () -> true);
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            T result = poll.get();
            if (result != null) return result;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        return fail("Timed out waiting for color-list control");
    }
}
