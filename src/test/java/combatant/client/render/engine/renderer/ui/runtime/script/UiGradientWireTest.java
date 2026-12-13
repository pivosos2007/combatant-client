/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ColorValue;
import combatant.client.config.values.GradientValue;
import combatant.client.config.values.GradientValue.Constraints;
import combatant.client.config.values.GradientValue.Spec;
import combatant.client.config.values.GradientValue.Stop;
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

class UiGradientWireTest {
    private static final long BINDING = 9007199254740993L;
    private static final Spec INITIAL = Spec.twoStop(true, -1, 0xff112233, 90f);
    private static final Spec NEXT = new Spec(false, 120f, List.of(
            stop("start", 0f, 0x80123456, false), stop("left", .5f, -1, true),
            stop("right", .5f, 0, false), stop("end", 1f, 0xffabcdef, false)));

    private static Stop stop(String id, float position, int argb, boolean rainbow) {
        return new Stop(id, position, new ColorValue.Semantic(argb, rainbow));
    }

    /** Independent little-endian fixture, not a call to the production writer. */
    private static ByteBuffer packet(Spec spec) {
        int units = 3;
        for (var stop : spec.stops()) units += stop.id().length() + 6;
        var bytes = ByteBuffer.allocate(EDIT_HEADER_BYTES + units * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(0, EDIT_MAGIC).putShort(4, (short) EDIT_VERSION);
        bytes.put(6, (byte) 5).put(7, (byte) GRADIENT).putInt(8, bytes.capacity()).putInt(12, units);
        bytes.putLong(16, 1).putLong(24, 2).putLong(32, 3).putLong(40, BINDING);
        bytes.putLong(48, 1).putLong(56, 0).putLong(64, spec.stops().size());
        bytes.position(EDIT_HEADER_BYTES);
        bytes.putChar((char) (spec.enabled() ? 1 : 0)).putFloat(spec.angleDegrees());
        for (var stop : spec.stops()) {
            bytes.putChar((char) stop.id().length());
            for (int i = 0; i < stop.id().length(); i++) bytes.putChar(stop.id().charAt(i));
            bytes.putFloat(stop.position()).putInt(stop.color().argb()).putChar((char) (stop.color().rainbow() ? 1 : 0));
        }
        assertEquals(bytes.capacity(), bytes.position());
        bytes.position(0);
        return bytes;
    }

    private static Apply decode(ByteBuffer bytes) { return (Apply) UiScriptEditCodec.read(bytes, 1, 2, 3); }

    @Test void exactSemanticBitsHardEdgesAndDetachedIds() {
        var bytes = packet(NEXT);
        var result = decode(bytes);
        assertEquals(new Apply(BINDING, 1, 0, new Gradient(NEXT)), result);
        bytes.putChar(EDIT_HEADER_BYTES + 8, 'x');
        assertEquals(new Gradient(NEXT), result.value());
        assertThrows(UnsupportedOperationException.class, () -> ((Gradient) result.value()).spec().stops().clear());
    }

    @Test void malformedWireIsDistinctFromSemanticRejection() {
        int first = EDIT_HEADER_BYTES + 6;
        int firstPosition = first + 2 + "start".length() * 2;
        int second = firstPosition + 10;
        int secondPosition = second + 2 + "left".length() * 2;
        int third = secondPosition + 10;
        int thirdPosition = third + 2 + "right".length() * 2;
        assertNull(decode(packet(NEXT).putFloat(EDIT_HEADER_BYTES + 2, Float.NaN)).value());
        assertNull(decode(packet(NEXT).putFloat(EDIT_HEADER_BYTES + 2, 361f)).value());
        assertNull(decode(packet(NEXT).putFloat(firstPosition, .1f)).value());
        assertNull(decode(packet(NEXT).putFloat(secondPosition, Float.POSITIVE_INFINITY)).value());
        assertNull(decode(packet(NEXT).putFloat(thirdPosition, .25f)).value());
        var blank = packet(NEXT);
        for (int i = 0; i < "start".length(); i++) blank.putChar(first + 2 + i * 2, ' ');
        assertNull(decode(blank).value());
        var duplicate = packet(new Spec(true, 0f, List.of(stop("a", 0f, -1, false), stop("b", 1f, 0, false))));
        duplicate.putChar(EDIT_HEADER_BYTES + 6 + 14 + 2, 'a');
        assertNull(decode(duplicate).value());
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putChar(EDIT_HEADER_BYTES, (char) 2)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putChar(firstPosition + 8, (char) 2)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putChar(first, (char) 65)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putLong(64, 1)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putLong(64, 257)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putLong(64, 3)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).limit(thirdPosition + 8)));
        assertThrows(IllegalArgumentException.class, () -> decode(packet(NEXT).putShort(4, (short) 7)));
    }

    @Test void maximumGradientFitsExistingResponseBudget() {
        var stops = new ArrayList<Stop>();
        for (int i = 0; i < GradientValue.MAX_STOPS; i++) {
            stops.add(stop(String.format(Locale.ROOT, "%064d", i), i / 255f, 0x80123456, true));
        }
        var spec = new Spec(true, 360f, stops);
        var max = packet(spec);
        assertEquals(35918, max.capacity());
        assertEquals(135240, MAX_RESPONSE_BYTES);
        assertTrue(max.capacity() < MAX_RESPONSE_BYTES);
        assertEquals(new Gradient(spec), decode(max).value());
    }

    @Test void javetWriterChecksDenseShapeExactTypesAndMaximum() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/gradient_wire.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function render(ctx) { return {type:'text',text:'ready'}; }
                export function settingEdit(ctx) {
                  const p = ctx.props;
                  const first = ['start',0,0x80123456,false], left = ['left',.5,-1n,true];
                  const right = ['right',.5,0,false], end = ['end',1,0xffabcdef,false];
                  let value = [false,120,[first,left,right,end]];
                  switch (p.variant) {
                    case 'valid': break;
                    case 'max': value = [true,360,Array.from({length:256},(_,i)=>[
                      String(i).padStart(64,'0'),i/255,0x80123456,true])]; break;
                    case 'sparse-root': delete value[1]; break;
                    case 'sparse-stops': delete value[2][1]; break;
                    case 'sparse-stop': delete first[3]; break;
                    case 'wrong-arity': first.push(1); break;
                    case 'extra-root-field': value.push(true); break;
                    case 'object': value = {enabled:false,angleDegrees:120,stops:[first,end]}; break;
                    case 'duplicate': right[0] = 'left'; break;
                    case 'blank': first[0] = ' '; break;
                    case 'long-id': first[0] = 'x'.repeat(65); break;
                    case 'one-stop': value[2] = [first]; break;
                    case 'large-count': value[2] = Array.from({length:257},(_,i)=>[String(i),i/256,0,false]); break;
                    case 'start': first[1] = .1; break;
                    case 'end': end[1] = .9; break;
                    case 'order': right[1] = .25; break;
                    case 'nan': left[1] = NaN; break;
                    case 'infinity': value[1] = Infinity; break;
                    case 'angle': value[1] = 360.1; break;
                    case 'angle-string': value[1] = '120'; break;
                    case 'position-bigint': left[1] = 0n; break;
                    case 'enabled': value[0] = 1; break;
                    case 'argb': first[2] = 4294967296n; break;
                    case 'fraction-color': first[2] = 1.5; break;
                    case 'rainbow': first[3] = 1; break;
                    default: throw new Error('test variant');
                  }
                  return ['apply',p.binding,1,0,'gradient',value];
                }
                """)), id);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var rendered = instance.renderForOwner(module, context("valid"), true);
            assertTrue(rendered.success(), () -> String.valueOf(rendered.error()));
            assertTrue(instance.completeOwnerRender(rendered, true));
            long rev = instance.acknowledgedOwnerRevision();
            assertEquals(new Apply(BINDING, 1, 0, new Gradient(NEXT)), instance.settingEditForOwner(module, context("valid"), rev));
            var max = (Gradient) ((Apply) instance.settingEditForOwner(module, context("max"), rev)).value();
            assertEquals(256, max.spec().stops().size());
            assertEquals(0f, max.spec().angleDegrees());
            for (int i = 0; i < 256; i++) {
                assertEquals(stop(String.format(Locale.ROOT, "%064d", i), i / 255f, 0x80123456, true), max.spec().stops().get(i));
            }
            for (String invalid : List.of("sparse-root", "sparse-stops", "sparse-stop", "wrong-arity", "extra-root-field",
                    "object", "duplicate", "blank", "long-id", "one-stop", "large-count", "start", "end", "order",
                    "nan", "infinity", "angle", "angle-string", "position-bigint", "enabled", "argb", "fraction-color", "rainbow")) {
                assertEquals(new Apply(BINDING, 1, 0, null), instance.settingEditForOwner(module, context(invalid), rev), invalid);
            }
            assertEquals(rev, instance.acknowledgedOwnerRevision());
        }
    }

    private static UiScriptRenderContext context(String variant) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100,
                UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(Map.of("variant", variant, "binding", BINDING))));
    }

    @Test void mountedCatalogPublishesOneCompleteGradient() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/mounted_gradient.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Editor = ui.component('SettingControl', {}, (props, scope) =>
                    ui.button({key:scope.key,text:props.text,onClick:'@mounted.settingEdit'}));
                export function render(ctx) {
                    return Editor({key:'gradient',text:ctx.props.gradient?.available ? 'ready' : 'boot'});
                }
                export function settingEdit(ctx) {
                    const p = ctx.props, v = p.committed;
                    if (p.controlKey !== 'gradient' || p.event.type !== 'pointerClick' || !v.enabled ||
                        v.angleDegrees !== 90 || v.maxStops !== 8 || !v.supportsAlpha || !v.supportsRainbow ||
                        v.stops.length !== 2 || v.stops[0].id !== 'start' || v.stops[0].position !== 0 ||
                        v.stops[0].argb !== -1 || v.stops[0].rainbow || v.stops[1].position !== 1)
                        throw new Error('wrong gradient projection');
                    return ['apply',p.bindingId,p.sequence,p.revision,'gradient',[false,120,[
                        ['start',0,0x80123456,false],['left',.5,-1,true],['right',.5,0,false],['end',1,0xffabcdef,false]]]];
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
                var model = new GradientValue("gradient", INITIAL, new Constraints(8, true, true));
                var replies = new ArrayList<UiSettingEditCommand.Reply>();
                var changes = new ArrayList<Spec>();
                try (var subscription = model.subscribe(ignored -> changes.add(model.get()))) {
                    var declaration = new UiScriptSettingControls.GradientDeclaration(model, () -> true, () -> true,
                            (before, after) -> after.stops().size() <= 4, UiScriptSettingInput.InputMode.CLICK, replies::add);
                    var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle, Map.of("gradient", declaration));
                    UiRuntime runtime = await(() -> {
                        var next = cached.bakeSettingControls(handle, handle.module(), "catalog",
                                100, 100, text, 0, 0, 100, 100, null, null);
                        var progress = cached.ownerProgress("catalog");
                        return next != null && "ready".equals(next.root().props().string("text", ""))
                                && progress != null && progress.applied() != null && progress.applied().equals(progress.acknowledged())
                                ? next : null;
                    });
                    var view = catalog.stateView("gradient");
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
                    assertEquals(NEXT, model.get());
                    assertEquals(List.of(NEXT), changes);
                    var next = view.snapshot();
                    assertEquals("COMMITTED", next.get("receiptResult"));
                    assertEquals(first.get("bindingId"), next.get("bindingId"));
                    assertEquals(1L, next.get("revision"));
                    assertEquals(2, ((List<?>) ((Map<?, ?>) first.get("committed")).get("stops")).size());
                    assertEquals(4, ((List<?>) ((Map<?, ?>) next.get("committed")).get("stops")).size());
                    assertSame(next, view.snapshot());
                    model.setSensitive(true);
                    var redacted = view.snapshot();
                    assertEquals(false, redacted.get("available"));
                    assertFalse(redacted.containsKey("committed"));
                    assertFalse(redacted.containsKey("display"));
                }
            } finally { cached.reset(); }
        }
    }

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiGradientWireTest.class, lifetime, () -> true);
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            T result = poll.get();
            if (result != null) return result;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        return fail("Timed out waiting for gradient control");
    }
}
