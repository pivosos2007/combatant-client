/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.INTRINSIC_WIDTH;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.RUNTIME_OPACITY;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptScalarAuthoringTest {
    @Test void authoredExpressionTraversesActualJavetTransportAndNativeDecoder() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/mounted-scalar-authoring.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const {value} = s.sources({value:{field:0,unit:'scalar'}});
                const twice = s.multiply(value,s.literal(2));
                const meta = s.bind('runtimeOpacity',s.add(twice,twice));
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key: scope.key, props: {runtimeOpacity: 1}, meta
                }));
                export function render(ctx) { return Row({key:'a'}); }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of())));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(result.root().isDetachedSnapshot());
            assertInstanceOf(Float.class, result.root().props().get("runtimeOpacity"));
            var declaration = UiScriptScalarDeclaration.decodeMetadata(result.root().metadata());
            assertNotNull(declaration);
            assertSame(declaration, UiScriptScalarDeclaration.decodeMetadata(result.root().metadata()));
            assertEquals(RUNTIME_OPACITY, declaration.destination());
            assertArrayEquals(new int[]{0}, declaration.inputFields());
            assertEquals(UiScriptScalarDeclaration.decode(Map.of("destination", "runtimeOpacity",
                    "inputs", List.of(List.of(0, "scalar")), "instructions", List.of(
                            List.of(INPUT, 0, -1, -1, 0, "scalar"),
                            List.of(CONSTANT, -1, -1, -1, 2, "scalar"),
                            List.of(MULTIPLY, 0, 1, -1, 0, "scalar"),
                            List.of(ADD, 2, 2, -1, 0, "scalar")))), declaration);
        }
    }

    @Test void declaredSourcePresenceGatesIndependentNestedMetadata() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/projected-scalar-authoring.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const {opacity} = s.sources({opacity:{field:0,unit:'scalar'}});
                const meta = s.bind('runtimeOpacity',opacity);
                const left = mounted.project({name:'left'},{opacity:'double'});
                const right = mounted.project({name:'right'},{opacity:'double'});
                const Part = ui.component('Part', {}, (props, scope) => ui.node('shape', {
                    key:scope.key, props:{runtimeOpacity:1}, meta:props.source === null ? {} : meta
                }));
                export function render(ctx) { return ui.column({key:'root', children:[
                    Part({key:'left',source:left.read(ctx.props)}),
                    Part({key:'right',source:right.read(ctx.props)})
                ]}); }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var bootstrap = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, UiProps.EMPTY));
            assertTrue(bootstrap.success(), () -> String.valueOf(bootstrap.error()));
            var initial = bootstrap.root().children();
            assertEquals(2, initial.size());
            assertNull(UiScriptScalarDeclaration.decodeMetadata(initial.getFirst().metadata()));
            assertNull(UiScriptScalarDeclaration.decodeMetadata(initial.getLast().metadata()));
            var active = instance.renderTracked(module, new UiScriptRenderContext(2, 0, 0, 100, 40,
                    UiProps.fromDetachedSnapshot(Map.of("left", Map.of("opacity", .3), "right", Map.of("opacity", .7)))));
            assertTrue(active.success(), () -> String.valueOf(active.error()));
            var children = active.root().children();
            for (int i = 0; i < children.size(); i++) {
                assertEquals(initial.get(i).key(), children.get(i).key());
                var declaration = UiScriptScalarDeclaration.decodeMetadata(children.get(i).metadata());
                assertNotNull(declaration);
                assertEquals(RUNTIME_OPACITY, declaration.destination());
                assertArrayEquals(new int[]{0}, declaration.inputFields());
            }
            var retired = instance.renderTracked(module, new UiScriptRenderContext(3, 0, 0, 100, 40,
                    UiProps.fromDetachedSnapshot(Map.of("right", Map.of("opacity", .7)))));
            assertTrue(retired.success(), () -> String.valueOf(retired.error()));
            assertNull(UiScriptScalarDeclaration.decodeMetadata(retired.root().children().getFirst().metadata()));
            assertNotNull(UiScriptScalarDeclaration.decodeMetadata(retired.root().children().getLast().metadata()));
        }
    }

    @Test void namedAuthoringTraversesJavetAndCompleteSetDecoder() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/named-scalar-authoring.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const {opacity,width} = s.sources({opacity:{field:0,unit:'scalar'},width:{field:1,unit:'px'}});
                const fade = {id:'nativeScalar',destination:'runtimeOpacity',expression:opacity};
                const size = {id:'size',destination:'intrinsicWidth',expression:width};
                const forward = s.bindAll([fade,size]);
                const reverse = s.bindAll([size,fade]);
                const singleton = s.bind('runtimeOpacity',opacity);
                export function render(ctx) {
                    const mode = ctx.props.mode;
                    const meta = mode === 0 ? {} : mode === 1 ? singleton : mode === 2 ? forward : reverse;
                    return ui.node('shape',{key:'node',props:{runtimeOpacity:1,intrinsicWidth:30},meta});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            UiScriptScalarDeclaration singleton = null;
            List<UiScriptScalarDeclaration.NamedDeclaration> forward = null;
            for (int mode = 0; mode < 5; mode++) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(mode + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(Map.of("mode", mode == 4 ? 0 : mode))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var root = result.root();
                var declarations = UiScriptScalarDeclaration.decodeSet(root.metadata());
                if (mode == 0 || mode == 4) {
                    assertTrue(declarations.isEmpty());
                    continue;
                }
                assertSame(declarations, UiScriptScalarDeclaration.decodeSet(root.metadata()));
                assertThrows(UnsupportedOperationException.class, declarations::clear);
                assertInstanceOf(Float.class, root.props().get("runtimeOpacity"));
                if (mode == 1) {
                    assertEquals(1, declarations.size());
                    singleton = declarations.getFirst().descriptor();
                    assertEquals(RUNTIME_OPACITY, singleton.destination());
                    continue;
                }
                assertInstanceOf(Float.class, root.props().get("intrinsicWidth"));
                assertEquals(2, declarations.size());
                if (mode == 2) forward = declarations;
                var fade = declarations.get(mode == 2 ? 0 : 1);
                var size = declarations.get(mode == 2 ? 1 : 0);
                assertEquals("nativeScalar", fade.localId());
                assertEquals(singleton, fade.descriptor());
                assertEquals("size", size.localId());
                assertEquals(INTRINSIC_WIDTH, size.descriptor().destination());
                assertArrayEquals(new int[]{1}, size.descriptor().inputFields());
                if (mode == 3) {
                    assertNotNull(forward);
                    assertEquals(List.of(fade, size), forward);
                }
            }
            assertNotNull(forward);
            assertEquals(List.of("nativeScalar", "size"), forward.stream()
                    .map(UiScriptScalarDeclaration.NamedDeclaration::localId).toList());
        }
    }

    @Test void projectedProgramRetainsFallbacksAcrossSourceAppearanceAndRetirement() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/projected-program.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const program = mounted.program({name:'panel'}, {
                    opacity:{field:0,unit:'scalar'},width:{field:1,unit:'px'}
                }, ({opacity,width}) => ({
                    fade:{destination:'runtimeOpacity',expression:opacity,fallback:1},
                    size:{destination:'intrinsicWidth',expression:width,fallback:30}
                }));
                export function render(ctx) {
                    return ui.node('shape',{key:'panel',...program.attributes(ctx.props)});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (int frame = 0; frame < 3; frame++) {
                Map<String, Object> snapshot = frame == 1
                        ? Map.of("panel", Map.of("opacity", .5, "width", 80.0)) : Map.of();
                var result = instance.renderTracked(module, new UiScriptRenderContext(frame + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(snapshot)));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var root = result.root();
                assertEquals(1.0, ((Number) root.props().get("runtimeOpacity")).doubleValue());
                assertEquals(30.0, ((Number) root.props().get("intrinsicWidth")).doubleValue());
                var declarations = UiScriptScalarDeclaration.decodeSet(root.metadata());
                assertEquals(frame == 1 ? 2 : 0, declarations.size());
                if (frame == 1) {
                    assertEquals("fade", declarations.getFirst().localId());
                    assertEquals(RUNTIME_OPACITY, declarations.getFirst().descriptor().destination());
                    assertEquals("size", declarations.getLast().localId());
                    assertEquals(INTRINSIC_WIDTH, declarations.getLast().descriptor().destination());
                    assertArrayEquals(new int[]{1}, declarations.getLast().descriptor().inputFields());
                }
            }
        }
    }

    @Test void composedProgramPreservesComponentPropsAndMetadataOnRetirement() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/composed-program.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const program = mounted.program({name:'panel'},{opacity:{field:0,unit:'scalar'}},
                    ({opacity}) => ({fade:{destination:'runtimeOpacity',expression:opacity,fallback:1}}));
                const fixed = program.prepare({key:'fixed',props:{label:'fixed'},meta:{trace:'fixed'}});
                const Fixed = ui.component('Fixed', {}, (props, scope) =>
                    ui.node('shape',{...fixed(props.snapshot),key:scope.key}));
                const Part = ui.component('Part', {}, (props, scope) => ui.node('shape',
                    program.apply(props.snapshot,{key:scope.key,props:{label:props.label},meta:{trace:'part'},
                        children:[ui.text('child')]})));
                export function render(ctx) { return ui.column({key:'root',children:[
                    Fixed({key:'fixed',snapshot:ctx.props}),
                    Part({key:'part',snapshot:ctx.props,label:ctx.props.label})
                ]}); }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            List<String> keys = null;
            for (int frame = 0; frame < 3; frame++) {
                Map<String, Object> snapshot = frame == 1
                        ? Map.of("panel", Map.of("opacity", .5), "label", "active") : Map.of("label", "fallback");
                var result = instance.renderTracked(module, new UiScriptRenderContext(frame + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(snapshot)));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var nodes = result.root().children();
                assertEquals(2, nodes.size());
                var currentKeys = nodes.stream().map(node -> node.key()).toList();
                if (keys == null) keys = currentKeys;
                else assertEquals(keys, currentKeys);
                assertEquals("fixed", nodes.getFirst().props().get("label"));
                assertEquals(snapshot.get("label"), nodes.getLast().props().get("label"));
                assertEquals("fixed", nodes.getFirst().metadata().get("trace"));
                assertEquals("part", nodes.getLast().metadata().get("trace"));
                assertEquals(1, nodes.getLast().children().size());
                for (var node : nodes) {
                    assertEquals(1.0, ((Number) node.props().get("runtimeOpacity")).doubleValue());
                    var bindings = UiScriptScalarDeclaration.decodeSet(node.metadata());
                    assertEquals(frame == 1 ? 1 : 0, bindings.size());
                    if (frame == 1) assertEquals("fade", bindings.getFirst().localId());
                }
            }
        }
    }

    @Test void generatedOpcodeTableAgreesWithNativeInstructionConstants() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/generated-scalar-opcodes.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const {v} = s.sources({v:{field:0,unit:'scalar'}});
                const expressions = [v,s.literal(.5),s.negate(v),s.abs(v),s.add(v,v),s.subtract(v,v),
                    s.multiply(v,v),s.divide(v,v),s.min(v,v),s.max(v,v),s.clamp(v,v,v),
                    s.lerp(v,v,v),s.smoothstep(v,v,v)];
                const bindings = expressions.map(expr => s.bind('runtimeOpacity',expr));
                export function render(ctx) {
                    return ui.node('shape',{key:'node',props:{runtimeOpacity:1},meta:bindings[ctx.props.index]});
                }
                """)), entry);
        int[] opcodes = {INPUT, CONSTANT, NEGATE, ABS, ADD, SUBTRACT, MULTIPLY, DIVIDE,
                MIN, MAX, CLAMP, LERP, SMOOTHSTEP};
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (int i = 0; i < opcodes.length; i++) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(i + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(Map.of("index", i))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var decoded = UiScriptScalarDeclaration.decodeMetadata(result.root().metadata());
                assertNotNull(decoded);
                int op = opcodes[i];
                var input = List.of(INPUT, 0, -1, -1, 0, "scalar");
                List<?> inputs = op == CONSTANT ? List.of() : List.of(List.of(0, "scalar"));
                List<?> instructions = switch (op) {
                    case INPUT -> List.of(input);
                    case CONSTANT -> List.of(List.of(CONSTANT, -1, -1, -1, .5, "scalar"));
                    case NEGATE, ABS -> List.of(input, List.of(op, 0, -1, -1, 0, "scalar"));
                    case CLAMP, LERP, SMOOTHSTEP -> List.of(input, List.of(op, 0, 0, 0, 0, "scalar"));
                    default -> List.of(input, List.of(op, 0, 0, -1, 0, "scalar"));
                };
                assertEquals(UiScriptScalarDeclaration.decode(Map.of("destination", "runtimeOpacity",
                        "inputs", inputs, "instructions", instructions)), decoded, "opcode " + op);
            }
        }
    }

    @Test void projectedSelectorsReadCurrentSourceWithoutCapturingPreviousFrame() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/projected-selector.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const projection = mounted.project({name:'panel'}, {revision:'long',width:'double',unused:'boolean'});
                const label = projection.select(['revision','width'], (revision,width) => `${revision}:${width}`);
                export function render(ctx) {
                    return ui.node('shape',{key:'panel',props:{label:label(ctx.props) ?? 'bootstrap'}});
                }
                """)), entry);
        List<Map<String, Object>> snapshots = List.of(Map.of(),
                Map.of("panel", Map.of("revision", 9007199254740993L, "width", 12.5, "unused", "not selected")),
                Map.of("panel", Map.of("revision", 9007199254740994L, "width", 20.0)),
                Map.of());
        List<String> expected = List.of("bootstrap", "9007199254740993:12.5", "9007199254740994:20", "bootstrap");
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (int i = 0; i < snapshots.size(); i++) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(i + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(snapshots.get(i))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                assertEquals(expected.get(i), result.root().props().get("label"));
                assertEquals("panel", result.root().key());
            }
        }
    }

    @Test void conditionalProgramPublishesOnlySelectedNativeDeclarations() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/conditional-program.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String source;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import {mounted} from '../api/mounted.js';
                const program = mounted.program({name:'panel'}, {
                    opacity:{field:0,unit:'scalar'},width:{field:1,unit:'px'},enabled:'boolean'
                }, ({opacity,width}) => ({
                    fade:{destination:'runtimeOpacity',expression:opacity,fallback:1,
                        when:{field:'enabled',equals:true}},
                    size:{destination:'intrinsicWidth',expression:width,fallback:30}
                }));
                const prepared = program.prepare({key:'stable',meta:{trace:'gated'}});
                const Part = ui.component('Part', {}, (props, scope) =>
                    ui.node('shape',{...prepared(props.snapshot),key:scope.key}));
                export function render(ctx) { return Part({key:'part',snapshot:ctx.props}); }
                """)), entry);
        List<Map<String, Object>> snapshots = List.of(Map.of(),
                Map.of("panel", Map.of("opacity", .5, "width", 80.0, "enabled", true)),
                Map.of("panel", Map.of("opacity", .7, "width", 90.0, "enabled", false)),
                Map.of("panel", Map.of("opacity", .2, "width", 100.0, "enabled", true)), Map.of());
        List<List<String>> expected = List.of(List.of(), List.of("fade", "size"), List.of("size"),
                List.of("fade", "size"), List.of());
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            String key = null;
            UiScriptScalarDeclaration fade = null, size = null;
            for (int i = 0; i < snapshots.size(); i++) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(i + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(snapshots.get(i))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var root = result.root();
                if (key == null) key = root.key();
                else assertEquals(key, root.key());
                assertEquals(1.0, ((Number) root.props().get("runtimeOpacity")).doubleValue());
                assertEquals(30.0, ((Number) root.props().get("intrinsicWidth")).doubleValue());
                assertEquals("gated", root.metadata().get("trace"));
                var declarations = UiScriptScalarDeclaration.decodeSet(root.metadata());
                assertEquals(expected.get(i), declarations.stream()
                        .map(UiScriptScalarDeclaration.NamedDeclaration::localId).toList());
                if (i == 1) {
                    fade = declarations.getFirst().descriptor();
                    size = declarations.getLast().descriptor();
                } else if (i == 2) {
                    assertEquals(size, declarations.getFirst().descriptor());
                } else if (i == 3) {
                    assertEquals(fade, declarations.getFirst().descriptor());
                    assertEquals(size, declarations.getLast().descriptor());
                }
            }
        }
    }
}
