/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemCooldownRulesValue.Rule;
import combatant.client.config.values.ItemCooldownRulesValue.Scope;
import combatant.client.config.values.ItemCooldownRulesValue.Trigger;
import combatant.client.config.values.ItemCooldownRulesValue.UseBlockMode;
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
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.COMMITTED;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditStatus.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEditCodec.*;
import static org.junit.jupiter.api.Assertions.*;

class UiCooldownRulesWireTest {
    private static final String A = "minecraft:golden_apple", B = "minecraft:ender_pearl", C = "minecraft:totem_of_undying";
    private static final long BINDING = 9007199254740993L;
    private static final Rule FIRST = new Rule(true, 0, 1, 0, Scope.ALWAYS, Trigger.INTERACT_ACCEPT, UseBlockMode.NONE);
    private static final Rule SECOND = new Rule(false, 3600, 64, 3600, Scope.PVP_ONLY, Trigger.CONSUME_FINISH, UseBlockMode.ANY);
    private static final Rule THIRD = new Rule(true, 30, 2, 10, Scope.PVP_GRACE, Trigger.TOTEM_POP, UseBlockMode.WINDOW);
    private static final Rule FOURTH = new Rule(true, 1, 1, 0, Scope.ALWAYS, Trigger.CONSUME_FINISH, UseBlockMode.COOLDOWN);

    /** Independent explicit wire fixtures; no production encoder or enum ordinal used. */
    private record Entry(String id, int enabled, int seconds, int uses, int window, int scope, int trigger, int block) { }

    private static ByteBuffer packet(List<Entry> entries) {
        int units = 0;
        for (var entry : entries) units += entry.id().length() + 8;
        var bytes = ByteBuffer.allocate(EDIT_HEADER_BYTES + units * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(0, EDIT_MAGIC).putShort(4, (short) EDIT_VERSION);
        bytes.put(6, (byte) 5).put(7, (byte) COOLDOWN_RULES).putInt(8, bytes.capacity()).putInt(12, units);
        bytes.putLong(16, 1).putLong(24, 2).putLong(32, 3).putLong(40, BINDING);
        bytes.putLong(48, 1).putLong(56, 0).putLong(64, entries.size());
        int cursor = EDIT_HEADER_BYTES;
        for (var entry : entries) {
            String id = entry.id();
            bytes.putChar(cursor, (char) id.length()); cursor += 2;
            for (int i = 0; i < id.length(); i++, cursor += 2) bytes.putChar(cursor, id.charAt(i));
            for (int field : new int[]{entry.enabled(), entry.seconds(), entry.uses(), entry.window(),
                    entry.scope(), entry.trigger(), entry.block()}) {
                bytes.putChar(cursor, (char) field); cursor += 2;
            }
        }
        assertEquals(bytes.capacity(), cursor);
        return bytes;
    }

    private static Apply decode(ByteBuffer bytes) { return (Apply) UiScriptEditCodec.read(bytes, 1, 2, 3); }

    @Test void orderedWireUsesStableExplicitCodesAndDetaches() {
        var bytes = packet(List.of(new Entry(B, 0, 3600, 64, 3600, 1, 1, 3),
                new Entry(A, 1, 0, 1, 0, 0, 0, 0), new Entry(C, 1, 30, 2, 10, 2, 2, 2),
                new Entry("minecraft:stone", 1, 1, 1, 0, 0, 1, 1)));
        var result = decode(bytes);
        var expected = new CooldownRules(List.of(new CooldownRuleEntry(B, SECOND), new CooldownRuleEntry(A, FIRST),
                new CooldownRuleEntry(C, THIRD), new CooldownRuleEntry("minecraft:stone", FOURTH)));
        assertEquals(new Apply(BINDING, 1, 0, expected), result);
        bytes.putChar(EDIT_HEADER_BYTES + 2, 'x');
        assertEquals(expected, result.value());
        assertThrows(UnsupportedOperationException.class, () -> ((CooldownRules) result.value()).entries().clear());
        assertEquals(new CooldownRules(List.of()), decode(packet(List.of())).value());
    }

    @Test void malformedWireIsDistinctFromSemanticRejection() {
        var entry = new Entry(A, 1, 0, 1, 0, 0, 0, 0);
        int field = EDIT_HEADER_BYTES + 2 + A.length() * 2;
        assertNull(decode(packet(List.of(entry, entry))).value());
        assertNull(decode(packet(List.of(new Entry(" ", 1, 0, 1, 0, 0, 0, 0)))).value());
        assertNull(decode(packet(List.of(entry)).putChar(field + 2, (char) 3601)).value());
        assertNull(decode(packet(List.of(entry)).putChar(field + 4, (char) 0)).value());
        assertNull(decode(packet(List.of(entry)).putChar(field + 4, (char) 65)).value());
        assertNull(decode(packet(List.of(entry)).putChar(field + 6, (char) 3601)).value());
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putChar(field, (char) 2)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putChar(field + 8, (char) 3)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putChar(field + 10, (char) 3)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putChar(field + 12, (char) 4)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putLong(64, -1)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putLong(64, 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putLong(64, 0)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putChar(EDIT_HEADER_BYTES, (char) 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).limit(field + 12)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(List.of(entry)).putShort(4, (short) 6)));
    }

    @Test void maximumRuleListFitsResponseBudget() {
        var entries = new ArrayList<Entry>();
        var expected = new ArrayList<CooldownRuleEntry>();
        for (int i = 0; i < CooldownRules.MAX_ENTRIES; i++) {
            String key = String.format(Locale.ROOT, "%0256d", i);
            entries.add(new Entry(key, 0, 3600, 64, 3600, 1, 1, 3));
            expected.add(new CooldownRuleEntry(key, SECOND));
        }
        var max = packet(entries);
        assertEquals(135240, max.capacity());
        assertEquals(MAX_RESPONSE_BYTES, max.capacity());
        assertEquals(new CooldownRules(expected), decode(max).value());
    }

    @Test void javetWriterUsesExactTypesAndStableIdsAndAdmitsMaximum() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/cooldown_rules_wire.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function render(ctx) { return {type:'text',text:'ready'}; }
                export function settingEdit(ctx) {
                  const p = ctx.props;
                  const first = ['minecraft:golden_apple',true,0,1,0,'always','interact_accept','none'];
                  const second = ['minecraft:ender_pearl',false,3600,64,3600,'pvp_only','consume_finish','any'];
                  const third = ['minecraft:totem_of_undying',true,30,2,10,'pvp_grace','totem_pop','window'];
                  const fourth = ['minecraft:stone',true,1,1,0,'always','consume_finish','cooldown'];
                  let value = [first];
                  switch (p.variant) {
                    case 'valid': value = [second,first,third,fourth]; break;
                    case 'empty': value = []; break;
                    case 'max': value = Array.from({length:256},(_,i)=>[String(i).padStart(256,'0'), ...second.slice(1)]); break;
                    case 'sparse': value = new Array(1); break;
                    case 'sparse-entry': delete first[4]; break;
                    case 'wrong-arity': first.push(1); break;
                    case 'object': value = [{id:first[0],enabled:true}]; break;
                    case 'duplicate': value = [first,first]; break;
                    case 'blank': first[0] = ' '; break;
                    case 'long-id': first[0] = 'x'.repeat(257); break;
                    case 'large-count': value = Array.from({length:257},(_,i)=>[String(i),...first.slice(1)]); break;
                    case 'fraction': first[2] = 1.5; break;
                    case 'nan': first[2] = NaN; break;
                    case 'infinity': first[4] = Infinity; break;
                    case 'numeric-string': first[2] = '30'; break;
                    case 'bigint': first[2] = 30n; break;
                    case 'seconds': first[2] = 3601; break;
                    case 'uses-zero': first[3] = 0; break;
                    case 'uses-high': first[3] = 65; break;
                    case 'window': first[4] = -1; break;
                    case 'enabled': first[1] = 1; break;
                    case 'scope': first[5] = 'ALWAYS'; break;
                    case 'trigger': first[6] = 0; break;
                    case 'block': first[7] = 'unknown'; break;
                    default: throw new Error('test variant');
                  }
                  return ['apply',p.binding,1,0,'cooldown-rules',value];
                }
                """)), id);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var rendered = instance.renderForOwner(module, context("valid"), true);
            assertTrue(rendered.success(), () -> String.valueOf(rendered.error()));
            assertTrue(instance.completeOwnerRender(rendered, true));
            long rev = instance.acknowledgedOwnerRevision();
            assertEquals(new Apply(BINDING, 1, 0, new CooldownRules(List.of(new CooldownRuleEntry(B, SECOND),
                    new CooldownRuleEntry(A, FIRST), new CooldownRuleEntry(C, THIRD),
                    new CooldownRuleEntry("minecraft:stone", FOURTH)))), instance.settingEditForOwner(module, context("valid"), rev));
            assertEquals(new CooldownRules(List.of()), ((Apply) instance.settingEditForOwner(module, context("empty"), rev)).value());
            var max = (CooldownRules) ((Apply) instance.settingEditForOwner(module, context("max"), rev)).value();
            assertEquals(256, max.entries().size());
            for (int i = 0; i < 256; i++) {
                assertEquals(new CooldownRuleEntry(String.format(Locale.ROOT, "%0256d", i), SECOND), max.entries().get(i));
            }
            for (String invalid : List.of("sparse", "sparse-entry", "wrong-arity", "object", "duplicate", "blank",
                    "long-id", "large-count", "fraction", "nan", "infinity", "numeric-string", "bigint", "seconds",
                    "uses-zero", "uses-high", "window", "enabled", "scope", "trigger", "block")) {
                assertEquals(new Apply(BINDING, 1, 0, null), instance.settingEditForOwner(module, context(invalid), rev), invalid);
            }
            assertEquals(rev, instance.acknowledgedOwnerRevision());
        }
    }

    private static UiScriptRenderContext context(String variant) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100,
                UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(Map.of("variant", variant, "binding", BINDING))));
    }

    @Test void mountedCatalogClickReplacesOrderedRulesWithSinglePublication() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/mounted_cooldown_rules.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Editor = ui.component('SettingControl', {}, (props, scope) =>
                    ui.button({key:scope.key,text:props.text,onClick:'@mounted.settingEdit'}));
                export function render(ctx) {
                    return Editor({key:'rules',text:ctx.props.rules?.available ? 'ready' : 'boot'});
                }
                export function settingEdit(ctx) {
                    const p = ctx.props, v = p.committed;
                    if (p.controlKey !== 'rules' || p.event.type !== 'pointerClick' || v.length !== 1 ||
                        v[0].id !== 'minecraft:golden_apple' || v[0].seconds !== 0 || !v[0].enabled ||
                        v[0].uses !== 1 || v[0].windowSeconds !== 0 || v[0].scope !== 'always' ||
                        v[0].trigger !== 'interact_accept' || v[0].blockMode !== 'none')
                        throw new Error('wrong cooldown-rule projection');
                    return ['apply',p.bindingId,p.sequence,p.revision,'cooldown-rules',[
                        ['minecraft:ender_pearl',false,3600,64,3600,'pvp_only','consume_finish','any'],
                        ['minecraft:totem_of_undying',true,30,2,10,'pvp_grace','totem_pop','window']]];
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
                var model = new ItemCooldownRulesValue("rules", Map.of(A, FIRST));
                var replies = new ArrayList<UiSettingEditCommand.Reply>();
                var declaration = new UiScriptSettingControls.CooldownRulesDeclaration(model, () -> true, () -> true,
                        (before, after) -> after.size() <= 2, UiScriptSettingInput.InputMode.CLICK, replies::add);
                var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle, Map.of("rules", declaration));
                UiRuntime runtime = await(() -> {
                    var next = cached.bakeSettingControls(handle, handle.module(), "catalog",
                            100, 100, text, 0, 0, 100, 100, null, null);
                    var progress = cached.ownerProgress("catalog");
                    return next != null && "ready".equals(next.root().props().string("text", ""))
                            && progress != null && progress.applied() != null && progress.applied().equals(progress.acknowledged())
                            ? next : null;
                });
                var view = catalog.stateView("rules");
                assertNotNull(view);
                var first = view.snapshot();
                assertSame(first, view.snapshot());
                var node = runtime.root();
                node.setBounds(new UiBounds(0, 0, 100, 100));
                var capture = runtime.actions().capture("@mounted.settingEdit", node);
                assertNotNull(capture);
                var route = assertInstanceOf(UiScriptSettingInput.class, runtime.actions().controlLifecycle(capture, node));
                var click = new UiPointerEvent(10, 10, 0);
                await(() -> {
                    assertTrue(runtime.input().pointerDown(node, click));
                    assertTrue(runtime.input().pointerUp(node, click));
                    // Retry only definitely rejected admissions, never an admitted command.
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
                assertEquals(List.of(B, C), List.copyOf(model.get().keySet()));
                assertEquals(SECOND, model.getRule(B));
                assertEquals(THIRD, model.getRule(C));
                assertNull(model.getRule(A));
                var next = view.snapshot();
                assertEquals("COMMITTED", next.get("receiptResult"));
                assertEquals(first.get("bindingId"), next.get("bindingId"));
                assertEquals(1L, next.get("revision"));
                assertEquals(1, ((List<?>) first.get("committed")).size());
                assertEquals(2, ((List<?>) next.get("committed")).size());
                assertSame(next, view.snapshot());
                model.setSensitive(true);
                var redacted = view.snapshot();
                assertEquals(false, redacted.get("available"));
                assertFalse(redacted.containsKey("committed"));
                assertFalse(redacted.containsKey("display"));
            } finally { cached.reset(); }
        }
    }

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiCooldownRulesWireTest.class, lifetime, () -> true);
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            T result = poll.get();
            if (result != null) return result;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        return fail("Timed out waiting for cooldown-rule control");
    }
}
