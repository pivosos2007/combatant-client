/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiProgramCompilerTest {
    private static Object find(UiNodeSpec spec, String key) {
        if (key.equals(spec.key())) return spec;
        for (UiNodeSpec child : spec.children()) {
            Object found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private static String textOf(UiNodeSpec root, String key) {
        UiNodeSpec node = (UiNodeSpec) find(root, key);
        assertNotNull(node, key);
        return node.props().string("text", "");
    }

    @Test
    void compilesGenericModuleInGameAndExecutesWithoutV8() throws Exception {
        UiScriptModuleId id = UiScriptModuleId.of("combatant:test/program.js");
        String source = """
                import { ui } from '../../api/ui.js';
                const kinds = { combat: [1, '#FF89170D'], misc: [3, '#FF073D66'] };
                function label(item, index) {
                  return ui.text({ key: 'item:' + index, text: '#' + index + ' ' + item.name.trim(),
                    style: { width: 10 + item.size } });
                }
                export function render(ctx) {
                  const p = ctx.props;
                  const [mode, color] = kinds[p.kind] ?? kinds.misc;
                  const items = (p.items ?? []).map((item, index) => label(item, index));
                  return ui.root({ key: 'root', style: ui.absolute(0, 0, ctx.width, ctx.height), children: [
                    ui.shape({ key: 'surface', shape: 'rounded', fill: color,
                      style: { width: Math.max(10, p.width), height: 20 + mode } }),
                    ui.text({ key: 'title', text: p.title?.trim() ?? 'none' }), ...items ] });
                }
                """;
        UiScriptModule module = UiScriptModuleLoader.load(
                new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
        UiProgram program = UiProgramCompiler.compile(module);
        assertEquals(UiProgram.FORMAT, UiProgram.FORMAT);
        assertNotNull(program.autoProgram(), "helper functions, constants and collection callbacks should lower automatically");
        assertTrue(program.functionCount() >= 3);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("kind", "combat");
        props.put("title", "  Hello  ");
        props.put("width", 42);
        List<Object> items = new ArrayList<>();
        items.add(new LinkedHashMap<>(Map.of("name", " alpha ", "size", 3)));
        items.add(new LinkedHashMap<>(Map.of("name", "beta", "size", 5)));
        props.put("items", items);
        UiScriptRenderContext context = new UiScriptRenderContext(1, 0.5, 0.016, 800, 600, new UiProps(props));
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module, context);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            UiNodeSpec root = result.root();
            assertEquals("root", root.key());
            assertEquals("Hello", textOf(root, "title"));
            assertEquals("#0 alpha", textOf(root, "item:0"));
            assertEquals("#1 beta", textOf(root, "item:1"));
            UiNodeSpec surface = (UiNodeSpec) find(root, "surface");
            assertNotNull(surface);
            assertEquals("#FF89170D", surface.props().string("fill", ""));
            assertNotNull(result.dependencies());
            assertTrue(result.dependencies().stream().anyMatch(d -> d.path().size() >= 2 && "props".equals(d.path().get(0))));
            assertTrue(result.dependencies().stream().anyMatch(d -> d.path().equals(List.of("width"))));

            // Unchanged tracked inputs return the retained root without re-entering generated code.
            UiScriptRenderResult cached = instance.render(module, context);
            assertTrue(cached.success(), () -> String.valueOf(cached.error()));
            assertSame(result.root(), cached.root());
            assertEquals(result.dependencies(), cached.dependencies());

            Map<String, Object> updated = new LinkedHashMap<>(props);
            updated.put("title", " Changed ");
            UiScriptRenderResult changed = instance.render(module,
                    new UiScriptRenderContext(2, 0.5, 0.016, 800, 600, new UiProps(updated)));
            assertTrue(changed.success(), () -> String.valueOf(changed.error()));
            assertEquals("Changed", textOf(changed.root(), "title"));
            assertNotSame(result.root(), changed.root());
        }
    }

    @Test
    void automaticallyLowersLegacyRenderToRetainedTemplateWithPerFieldUpdates() throws Exception {
        UiScriptModuleId id = UiScriptModuleId.of("combatant:test/auto_retained.js");
        String source = """
                import { ui } from '../../api/ui.js';
                export function render(ctx) {
                  const p = ctx.props;
                  return ui.root({ key: 'root', style: ui.absolute(0, 0, ctx.width, ctx.height), children: [
                    ui.text({ key: 'title', text: String(p.title ?? 'none').trim(),
                      style: { width: Math.max(10, ui.num(p.width, 20)) } }),
                    ui.text({ key: 'other', text: p.other ?? 'stable' })
                  ] });
                }
                """;
        UiScriptModule module = UiScriptModuleLoader.load(
                new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
        UiProgram program = UiProgramCompiler.compile(module);
        assertNotNull(program.autoProgram(), "render(ctx) should be automatically lowered to a retained template");
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", "  Hello  ");
        props.put("other", "second");
        props.put("width", 42);
        UiScriptRenderContext context = new UiScriptRenderContext(1, 0.5, 0.016, 800, 600, new UiProps(props));
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module, context);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(engine.usesRetainedProgram(instance));
            assertEquals("Hello", textOf(result.root(), "title"));
            assertEquals("second", textOf(result.root(), "other"));
            UiNodeSpec title = (UiNodeSpec) find(result.root(), "title");
            assertEquals(42.0, title.inlineStyle().values().get("width"));

            UiScriptRenderResult unchanged = instance.render(module, context);
            assertSame(result.root(), unchanged.root());

            Map<String, Object> updated = new LinkedHashMap<>(props);
            updated.put("title", "Changed");
            UiScriptRenderResult changed = instance.render(module,
                    new UiScriptRenderContext(2, 0.5, 0.016, 800, 600, new UiProps(updated)));
            assertTrue(changed.success(), () -> String.valueOf(changed.error()));
            assertEquals("Changed", textOf(changed.root(), "title"));
            assertEquals("Changed", ((UiNodeSpec) find(changed.root(), "title")).props().string("text", ""));
            assertNotSame(result.root(), changed.root());
            assertSame(find(result.root(), "other"), find(changed.root(), "other"),
                    "unchanged leaf must retain identity");
        }
    }

    static final UiScriptModuleId CLICK_GUI = UiScriptModuleId.of("combatant:modules/clickgui/workspace.js");

    static UiScriptModuleLoader.SourceSet clickGuiSources() throws Exception {
        Path dir = Path.of("src/main/resources/assets/combatant/ui/modules/clickgui");
        Map<UiScriptModuleId, String> sources = new LinkedHashMap<>();
        try (var files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".js")).toList()) {
                sources.put(UiScriptModuleId.of("combatant:modules/clickgui/" + file.getFileName()), Files.readString(file));
            }
        }
        return new UiScriptModuleLoader.SourceSet(sources);
    }

    @Test
    void compilesClickGuiWorkspaceModulesAndBuildsTheTree() throws Exception {
        UiScriptModule module = UiScriptModuleLoader.load(clickGuiSources(), CLICK_GUI);
        UiProgram program = UiProgramCompiler.compile(module);
        assertNotNull(program.autoProgram());
        assertTrue(program.functionCount() > 20);
        Map<String, Object> props = clickGuiProps();
        UiScriptRenderContext context = new UiScriptRenderContext(1, 0.016, 0.016, 1920, 1080, new UiProps(props));
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module, context);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            UiNodeSpec root = result.root();
            assertEquals("workspace", root.key());
            assertNotNull(find(root, "categories"));
            assertNotNull(find(root, "category:combat"));
            assertNotNull(find(root, "category:movement"));
            assertNotNull(find(root, "module:combat"));
            assertNotNull(find(root, "module:movement"));
            assertNotNull(result.dependencies());
            assertFalse(result.dependencies().isEmpty());
        }
    }

    @Test
    void compilesRetainedTemplateProgramWithPerFieldInstructions() throws Exception {
        UiScriptModuleId id = UiScriptModuleId.of("combatant:modules/test/native_program.js");
        String source = """
                import { defineProgram } from '../../api/program.js';
                export const program = defineProgram((p) => {
                  const title = p.input('props', 'title');
                  const count = p.input('props', 'count');
                  const items = p.input('props', 'items');
                  return p.root({ key: 'root', style: p.absolute(0, 0, p.input('width'), p.input('height')), children: [
                    p.text({ key: 'title', text: p.trim(title), style: { width: p.mul(count, 10) } }),
                    p.each(items, (item, index) => p.text({
                      key: p.concat('item:', p.get(index, 'toString') === undefined ? index : index),
                      text: p.concat('#', index, ' ', p.trim(p.get(item, 'name')))
                    }))
                  ] });
                });
                """;
        UiScriptModuleId builderId = UiScriptModuleId.of("combatant:api/program.js");
        Map<UiScriptModuleId, String> modules = new LinkedHashMap<>();
        modules.put(id, source);
        modules.put(builderId, Files.readString(Path.of("src/main/resources/assets/combatant/ui/api/program.js")));
        UiScriptModule module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(modules), id);
        UiProgram bytecode = UiProgramCompiler.compile(module);
        assertNotNull(bytecode);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", "  Hello  ");
        props.put("count", 3);
        List<Object> items = new ArrayList<>();
        items.add(new LinkedHashMap<>(Map.of("name", " a ")));
        items.add(new LinkedHashMap<>(Map.of("name", "b")));
        props.put("items", items);
        UiScriptRenderContext context = new UiScriptRenderContext(1, 0.016, 0.016, 640, 480, new UiProps(props));
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module, context);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            UiNodeSpec root = result.root();
            assertEquals("root", root.key());
            assertEquals("Hello", textOf(root, "title"));
            assertEquals("#0 a", textOf(root, "item:0"));
            assertEquals("#1 b", textOf(root, "item:1"));
            assertEquals(30.0, ((UiNodeSpec) find(root, "title")).inlineStyle().values().get("width"));
            assertTrue(result.dependencies().stream().anyMatch(d -> d.path().equals(List.of("props", "title"))));
            assertTrue(result.dependencies().stream().anyMatch(d -> d.path().equals(List.of("props", "items"))));

            // The second update must rebuild only changed leaves while preserving the root
            // and the untouched second item by identity.
            Map<String, Object> changed = new LinkedHashMap<>(props);
            changed.put("title", "Updated");
            UiScriptRenderResult next = instance.render(module,
                    new UiScriptRenderContext(2, 0.032, 0.016, 640, 480, new UiProps(changed)));
            assertTrue(next.success(), () -> String.valueOf(next.error()));
            assertEquals("Updated", textOf(next.root(), "title"));
            assertEquals("#1 b", textOf(next.root(), "item:1"));
            assertSame(find(result.root(), "item:1"), find(next.root(), "item:1"));
            assertSame(find(result.root(), "item:0"), find(next.root(), "item:0"));
        }
    }

    @Test
    void retainedProgramCollectionInstructionsWorkWithLocalsAndDependencies() throws Exception {
        UiScriptModuleId id = UiScriptModuleId.of("combatant:modules/test/native_collections.js");
        String source = """
                import { defineProgram } from '../../api/program.js';
                export const program = defineProgram((p) => {
                  const items = p.input('props', 'items');
                  const weighted = p.map(items, (item, index) =>
                    p.mul(p.num(p.get(item, 'value')), p.add(index, 1)));
                  const total = p.reduce(weighted, (acc, value) => p.add(acc, value), 0);
                  const names = p.join(p.map(items, (item) => p.str(p.get(item, 'name'))), '|');
                  const largeItems = p.filter(items, (item) => p.gt(p.num(p.get(item, 'value')), 2));
                  const large = p.join(p.map(largeItems, (item) => p.str(p.get(item, 'name'))), ',');
                  return p.root({ key: 'root',
                    style: p.absolute(0, 0, p.input('width'), p.input('height')),
                    children: [
                      p.text({ key: 'total', text: p.fmt(total, 0, '0') }),
                      p.text({ key: 'names', text: names }),
                      p.text({ key: 'large', text: large }),
                    ] });
                });
                """;
        Map<UiScriptModuleId, String> modules = new LinkedHashMap<>();
        modules.put(id, source);
        modules.put(UiScriptModuleId.of("combatant:api/program.js"),
                Files.readString(Path.of("src/main/resources/assets/combatant/ui/api/program.js")));
        UiScriptModule module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(modules), id);
        List<Object> items = new ArrayList<>();
        items.add(new LinkedHashMap<>(Map.of("name", "a", "value", 2)));
        items.add(new LinkedHashMap<>(Map.of("name", "b", "value", 3)));
        items.add(new LinkedHashMap<>(Map.of("name", "c", "value", 4)));
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("items", items);
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module,
                    new UiScriptRenderContext(1, 0, 0, 300, 100, new UiProps(props)));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertEquals("20", textOf(result.root(), "total"));
            assertEquals("a|b|c", textOf(result.root(), "names"));
            assertEquals("b,c", textOf(result.root(), "large"));
            assertSame(find(result.root(), "names"), find(result.root(), "names"));
            UiScriptRenderResult unchanged = instance.render(module,
                    new UiScriptRenderContext(2, 0.016, 0.016, 300, 100, new UiProps(props)));
            assertSame(result.root(), unchanged.root());
        }
    }

    @Test
    void compilesRetainedClickGuiWorkspaceProgramAndRendersRetainedTree() throws Exception {
        UiScriptModule module = UiScriptModuleLoader.load(clickGuiSources(), CLICK_GUI);
        UiScriptRenderContext context = new UiScriptRenderContext(1, 0.016, 0.016, 1920, 1080, new UiProps(clickGuiProps()));
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult warm = instance.render(module, context);
            assertTrue(warm.success(), () -> String.valueOf(warm.error()));
            UiScriptRenderResult result = warm;
            for (int i = 0; i < 200; i++) result = instance.render(module, context);
            UiScriptRenderResult rendered = result;
            assertTrue(rendered.success(), () -> String.valueOf(rendered.error()));
            assertSame(warm.root(), rendered.root());
            UiNodeSpec root = rendered.root();
            assertEquals("workspace", root.key());
            assertNotNull(find(root, "categories"));
            assertNotNull(find(root, "category:combat"));
            assertNotNull(find(root, "category:movement"));
            assertNotNull(find(root, "module:combat"));
            assertNotNull(find(root, "module:movement"));
            assertNotNull(find(root, "groups:combat:basic"));
            assertNull(find(root, "workspace:search"));
            UiNodeSpec moduleButton = (UiNodeSpec) find(root, "module:combat");
            assertEquals("workspace:module:toggle:combat", moduleButton.events().get("click"));
            assertEquals("workspace:module:select:combat", moduleButton.events().get("secondaryClick"));
            assertEquals("workspace:bind:module:combat/bind", moduleButton.events().get("auxiliaryClick"));
            UiNodeSpec tabButton = (UiNodeSpec) find(root, "groups:combat:basic");
            assertEquals("workspace:filter:combat:basic", tabButton.events().get("click"));
            assertFalse(rendered.dependencies().isEmpty());
            // Change one field: the native field instructions must update the rendered text.
            Map<String, Object> changed = clickGuiProps();
            changed.put("search", "alpha");
            changed.put("searchFocused", true);
            UiScriptRenderResult updated = instance.render(module,
                    new UiScriptRenderContext(2, 0.032, 0.016, 1920, 1080, new UiProps(changed)));
            assertTrue(updated.success(), () -> String.valueOf(updated.error()));
            assertNotNull(find(updated.root(), "workspace:search"));
            UiNodeSpec value = (UiNodeSpec) find(updated.root(), "workspace:search:value");
            assertNotNull(value);
            assertEquals("alpha", value.props().string("text", ""));
            assertNotNull(find(updated.root(), "workspace:search:caret"));
            assertNotNull(find(updated.root(), "workspace:search:clear"));

            Map<String, Object> propsA = clickGuiProps();
            propsA.put("search", "a");
            Map<String, Object> propsB = clickGuiProps();
            propsB.put("search", "ab");
            UiProps uiA = new UiProps(propsA), uiB = new UiProps(propsB);
            UiScriptRenderContext ctxA = new UiScriptRenderContext(10, 0.1, 0.016, 1920, 1080, uiA);
            UiScriptRenderContext ctxB = new UiScriptRenderContext(11, 0.1, 0.016, 1920, 1080, uiB);
            instance.render(module, ctxA);
            UiScriptRenderResult updateResult = null;
            for (int i = 0; i < 500; i++) updateResult = instance.render(module, (i & 1) == 0 ? ctxB : ctxA);
            UiScriptRenderResult checkedUpdate = updateResult;
            assertTrue(checkedUpdate.success(), () -> String.valueOf(checkedUpdate.error()));
            UiNodeSpec finalValue = (UiNodeSpec) find(checkedUpdate.root(), "workspace:search:value");
            assertEquals("a", finalValue.props().string("text", ""));

            // Also exercise the realistic host shape where every presentation rebuild allocates new
            // deeply-equal panel maps/lists while only the search field differs.
            Map<String, Object> sharedPanels = clickGuiProps();
            Map<String, Object> sharedA = new LinkedHashMap<>(sharedPanels);
            sharedA.put("search", "x");
            Map<String, Object> sharedB = new LinkedHashMap<>(sharedPanels);
            sharedB.put("search", "xy");
            UiScriptRenderContext sharedCtxA = new UiScriptRenderContext(20, 0.1, 0.016, 1920, 1080, new UiProps(sharedA));
            UiScriptRenderContext sharedCtxB = new UiScriptRenderContext(21, 0.1, 0.016, 1920, 1080, new UiProps(sharedB));
            instance.render(module, sharedCtxA);
            UiScriptRenderResult sharedResult = null;
            for (int i = 0; i < 500; i++) sharedResult = instance.render(module, (i & 1) == 0 ? sharedCtxB : sharedCtxA);
            assertSame(find(sharedResult.root(), "workspace:search:value"),
                    find(instance.render(module, sharedCtxA).root(), "workspace:search:value"),
                    "unchanged search fields reuse retained native leaves");
            assertEquals("x", ((UiNodeSpec) find(sharedResult.root(), "workspace:search:value"))
                    .props().string("text", ""));

            // Detail view with every setting kind exercises nested each/if retained branches.
            Map<String, Object> detail = clickGuiProps();
            detail.put("searchFocused", true);
            detail.put("search", "alpha");
            @SuppressWarnings("unchecked")
            List<Object> detailPanels = (List<Object>) detail.get("panels");
            Map<String, Object> firstPanel = (Map<String, Object>) detailPanels.get(0);
            firstPanel.put("moduleId", "combat");
            firstPanel.put("title", "Combat module");
            firstPanel.put("previews", List.of(Map.of("label", "Preview", "action", "workspace:preview:combat:main")));
            List<Object> settings = new ArrayList<>();
            settings.add(new LinkedHashMap<>(Map.of("key", "module:combat:enabled", "kind", "boolean",
                    "label", "Enabled", "value", "ON", "selected", true, "editable", true,
                    "action", "workspace:setting:toggle:module:combat:enabled")));
            Map<String, Object> number = new LinkedHashMap<>();
            number.put("key", "module:combat:speed"); number.put("kind", "number"); number.put("label", "Speed");
            number.put("value", "1.5"); number.put("numericValue", 1.5); number.put("min", 0.0);
            number.put("max", 3.0); number.put("editable", true);
            settings.add(number);
            Map<String, Object> color = new LinkedHashMap<>();
            color.put("key", "module:combat:color"); color.put("kind", "color"); color.put("label", "Color");
            color.put("value", "#FFFF0000"); color.put("editable", true); color.put("expanded", true); color.put("progress", 1.0);
            color.put("hueColor", "#FFFF0000"); color.put("hue", 0.0);
            color.put("saturation", 1.0); color.put("brightness", 1.0); color.put("alpha", 1.0);
            color.put("presets", List.of("#FFFF0000", "#FF00FF00", "#FF0000FF"));
            settings.add(color);
            Map<String, Object> choice = new LinkedHashMap<>();
            choice.put("key", "module:combat:mode"); choice.put("kind", "choice"); choice.put("label", "Mode");
            choice.put("value", "B"); choice.put("editable", true);
            choice.put("options", List.of(
                    new LinkedHashMap<>(Map.of("id", "a", "label", "Alpha", "labelWidth", 19, "selected", false,
                            "action", "workspace:setting:choice:module:combat:mode:a")),
                    new LinkedHashMap<>(Map.of("id", "b", "label", "Beta", "labelWidth", 19, "selected", true,
                            "action", "workspace:setting:choice:module:combat:mode:b"))));
            settings.add(choice);
            settings.add(new LinkedHashMap<>(Map.of("key", "module:combat:bind", "kind", "bind", "label", "Bind",
                    "value", "R", "binding", true, "editable", true)));
            settings.add(new LinkedHashMap<>(Map.of("key", "module:combat:text", "kind", "text", "label", "Text",
                    "value", "abc", "editing", true, "editable", true)));
            firstPanel.put("settings", settings);
            UiScriptRenderResult detailResult = instance.render(module,
                    new UiScriptRenderContext(30, 0.2, 0.016, 1920, 1080, new UiProps(detail)));
            assertTrue(detailResult.success(), () -> String.valueOf(detailResult.error()));
            assertNotNull(find(detailResult.root(), "workspace:search:caret"));
            assertNotNull(find(detailResult.root(), "category:combat:back"));
            assertNotNull(find(detailResult.root(), "module:combat:enabled"));
            assertNotNull(find(detailResult.root(), "module:combat:enabled:track"));
            assertNotNull(find(detailResult.root(), "module:combat:speed:number"));
            assertNotNull(find(detailResult.root(), "module:combat:color:preset:FFFF0000"));
            assertNotNull(find(detailResult.root(), "module:combat:mode:option:b"));
            assertNotNull(find(detailResult.root(), "module:combat:bind"));
            assertNotNull(find(detailResult.root(), "module:combat:text"));
            UiNodeSpec clear = (UiNodeSpec) find(detailResult.root(), "workspace:search:clear");
            assertEquals("workspace:search:clear", clear.events().get("click"));
            UiNodeSpec toggle = (UiNodeSpec) find(detailResult.root(), "module:combat:enabled");
            assertEquals("workspace:setting:toggle:module:combat:enabled", toggle.events().get("click"));
        }
    }

    @Test
    void compilesUiComponentAndControlKitWithoutV8() throws Exception {
        Path api = Path.of("src/main/resources/assets/combatant/ui/api");
        Map<UiScriptModuleId, String> sources = new LinkedHashMap<>();
        for (String name : new String[]{"ui.js", "interaction.js", "control.js"}) {
            sources.put(UiScriptModuleId.of("combatant:api/" + name), Files.readString(api.resolve(name)));
        }
        UiScriptModuleId id = UiScriptModuleId.of("combatant:test/component_kit.js");
        sources.put(id, """
                import { ui } from '../api/ui.js';
                import { control } from '../api/control.js';
                const Kit = control.defineButton('TestCheckbox', 'checkbox', {
                  present: props => ({ style: { width: 80, height: 20 },
                    children: ui.text({ key: 'label', text: props.label }) })
                });
                export function render(ctx) {
                  return Kit({ key: 'toggle', label: ctx.props.label, selected: false,
                    indeterminate: false, onClick: '@mounted.probe:run' });
                }
                """);
        UiScriptModule module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), id);
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module,
                    new UiScriptRenderContext(1, 0, 0.016, 400, 200, new UiProps(Map.of("label", "flag"))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(result.root().key().startsWith("@component:"));
            assertEquals("flag", textOf(result.root(), "label"));
        }
    }

    @Test
    void compilesClassesInheritanceTryCatchAndRegexWithoutV8() throws Exception {
        UiScriptModuleId id = UiScriptModuleId.of("combatant:test/language_features.js");
        String source = """
                class Base {
                  constructor(ctx) { this.ctx = ctx; this.base = 2; }
                  value() { return ui.num(this.ctx.props.value, 0) + this.base; }
                }
                class Child extends Base {
                  constructor(ctx) { super(ctx); this.extra = 3; }
                  total() { return this.value() + this.extra; }
                }
                export function render(ctx) {
                  const color = ctx.props.color || "#00000000";
                  let verdict = "no";
                  try {
                    if (!/^#[0-9a-fA-F]{8}$/.test(color)) throw "bad";
                    verdict = "yes";
                  } catch (e) {
                    verdict = "caught:" + e;
                  }
                  return ui.text({ key: "out", text: String(new Child(ctx).total()) + "|" + verdict });
                }
                """;
        UiScriptModule module = UiScriptModuleLoader.load(
                new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
        assertTrue(UiProgramCompiler.canCompile(module));
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("value", 5);
        props.put("color", "#FF112233");
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult result = instance.render(module,
                    new UiScriptRenderContext(1, 0, 0.016, 400, 200, new UiProps(props)));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertEquals("10|yes", result.root().props().string("text", ""));

            props.put("color", "bad");
            UiScriptRenderResult caught = instance.render(module,
                    new UiScriptRenderContext(2, 0, 0.016, 400, 200, new UiProps(props)));
            assertTrue(caught.success(), () -> String.valueOf(caught.error()));
            assertEquals("10|caught:bad", caught.root().props().string("text", ""));
        }
    }

    @Test
    void automaticallyLoweredHudModulesUpdateOnlyChangedFields() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/ui");
        Map<UiScriptModuleId, String> sources = new LinkedHashMap<>();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".js")).toList()) {
                String rel = root.relativize(file).toString().replace('\\', '/');
                sources.put(UiScriptModuleId.of("combatant:" + rel), Files.readString(file));
            }
        }
        UiScriptModuleLoader.SourceSet set = new UiScriptModuleLoader.SourceSet(sources);

        UiScriptModule island = UiScriptModuleLoader.load(set,
                UiScriptModuleId.of("combatant:modules/hud/static/dynamic_island.js"));
        assertNotNull(UiProgramCompiler.compile(island).autoProgram());
        Map<String, Object> islandProps = new LinkedHashMap<>();
        islandProps.put("mode", "music");
        islandProps.put("width", 338);
        islandProps.put("height", 72);
        islandProps.put("title", "Track one");
        islandProps.put("titleWidthExpanded", 440);
        islandProps.put("titleScrollTime", 12);
        islandProps.put("artist", "Artist");
        islandProps.put("artistWidthExpanded", 440);
        islandProps.put("artworkTexture", "textures/test.png");
        islandProps.put("progress", 0.25);
        islandProps.put("progressHover", 0.2);
        islandProps.put("showShuffle", true);
        islandProps.put("showRepeat", true);
        islandProps.put("expandedAlpha", 1);
        islandProps.put("compactAlpha", 1);
        islandProps.put("phosphor", "#FF7FE8FF");
        islandProps.put("textPrimary", "#FFFFFFFF");
        islandProps.put("textSecondary", "#FFB0B0B0");
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult first = instance.render(island,
                    new UiScriptRenderContext(1, 0, 0.016, 400, 120, new UiProps(islandProps)));
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            assertTrue(engine.usesRetainedProgram(instance));
            assertNotNull(find(first.root(), "music:progress:bg"));
            assertNotNull(find(first.root(), "music:progress:fill"));
            assertNotNull(find(first.root(), "music:progress:thumb"));
            assertNotNull(find(first.root(), "music:repeat"));
            assertNotNull(find(first.root(), "artwork:expanded"));
            UiNodeSpec shell = (UiNodeSpec) find(first.root(), "shell:shadow");
            UiNodeSpec artwork = (UiNodeSpec) find(first.root(), "artwork:expanded");
            assertNotNull(shell);
            assertNotNull(artwork);

            Map<String, Object> changedTitle = new LinkedHashMap<>(islandProps);
            changedTitle.put("title", "Track two");
            UiScriptRenderResult second = instance.render(island,
                    new UiScriptRenderContext(2, 0.016, 0.016, 400, 120, new UiProps(changedTitle)));
            assertTrue(second.success(), () -> String.valueOf(second.error()));
            assertNotSame(first.root(), second.root());
            assertSame(artwork, find(second.root(), "artwork:expanded"),
                    "unrelated expanded artwork must retain identity");
            assertSame(shell, find(second.root(), "shell:shadow"),
                    "unchanged shell subtree must retain identity");
            assertEquals("Track two", ((UiNodeSpec) find(second.root(), "music:title:expanded"))
                    .props().string("text", ""));

            Map<String, Object> pvp = new LinkedHashMap<>(islandProps);
            pvp.put("mode", "pvp");
            pvp.put("pvpTimer", "12s");
            UiScriptRenderResult third = instance.render(island,
                    new UiScriptRenderContext(3, 0.032, 0.016, 400, 120, new UiProps(pvp)));
            assertTrue(third.success(), () -> String.valueOf(third.error()));
            assertEquals("12s", ((UiNodeSpec) find(third.root(), "pvp:timer")).props().string("text", ""));
            assertNull(find(third.root(), "artwork:expanded"));

            int frames = 2000;
            long unchangedStarted = System.nanoTime();
            UiScriptRenderResult baseline = instance.render(island, new UiScriptRenderContext(4, 0.5, 0.016, 400, 120,
                    new UiProps(islandProps)));
            for (int i = 0; i < frames; i++) {
                UiScriptRenderResult stable = instance.render(island, new UiScriptRenderContext(4, 0.5, 0.016,
                        400, 120, new UiProps(islandProps)));
                assertTrue(stable.success());
                assertSame(baseline.root(), stable.root());
            }
            long unchangedElapsed = System.nanoTime() - unchangedStarted;
            long updateStarted = System.nanoTime();
            for (int i = 0; i < frames; i++) {
                Map<String, Object> changing = new LinkedHashMap<>(islandProps);
                changing.put("title", i % 2 == 0 ? "Track two" : "Track one");
                UiScriptRenderResult changed = instance.render(island, new UiScriptRenderContext(5 + i, 0.5, 0.016,
                        400, 120, new UiProps(changing)));
                assertTrue(changed.success(), () -> String.valueOf(changed.error()));
            }
            long updateElapsed = System.nanoTime() - updateStarted;
            System.out.printf("Automatic retained dynamic island: stable %.3f us/frame, changed title %.3f us/frame%n",
                    unchangedElapsed / frames / 1e3, updateElapsed / frames / 1e3);
        }

        UiScriptModule models = UiScriptModuleLoader.load(set,
                UiScriptModuleId.of("combatant:modules/preview/player_models.js"));
        assertNotNull(UiProgramCompiler.compile(models).autoProgram());
        Map<String, Object> modelProps = new LinkedHashMap<>();
        modelProps.put("title", "Models");
        modelProps.put("subtitle", "Collection");
        modelProps.put("width", 408);
        modelProps.put("height", 780);
        modelProps.put("selected", "a");
        List<Object> items = new ArrayList<>();
        for (String id : List.of("a", "b")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", id);
            item.put("label", "Model " + id);
            item.put("detail", "detail-" + id);
            items.add(item);
        }
        modelProps.put("items", items);
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("background", "#FF1D1D1D");
        palette.put("raised", "#FF292929");
        palette.put("field", "#FF242424");
        palette.put("border", "#FF737373");
        palette.put("text", "#FFF4F4F4");
        palette.put("muted", "#FFB9B9B9");
        palette.put("accent", "#FF4069FD");
        palette.put("selected", "#FF394A79");
        palette.put("onAccent", "#FFFFFFFF");
        modelProps.put("palette", palette);
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            UiScriptRenderResult first = instance.render(models,
                    new UiScriptRenderContext(1, 0, 0.016, 500, 900, new UiProps(modelProps)));
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            assertTrue(engine.usesRetainedProgram(instance));
            UiNodeSpec entryA = (UiNodeSpec) find(first.root(), "models:entry:a");
            UiNodeSpec entryB = (UiNodeSpec) find(first.root(), "models:entry:b");
            assertNotNull(entryA);
            assertNotNull(entryB);
            assertEquals("Model a", textOf(first.root(), "models:entry:a:title"));
            assertEquals("detail-b", textOf(first.root(), "models:entry:b:id"));

            Map<String, Object> changed = new LinkedHashMap<>(modelProps);
            changed.put("title", "Changed heading");
            UiScriptRenderResult second = instance.render(models,
                    new UiScriptRenderContext(2, 0.016, 0.016, 500, 900, new UiProps(changed)));
            assertTrue(second.success(), () -> String.valueOf(second.error()));
            assertSame(entryA, find(second.root(), "models:entry:a"),
                    "unchanged entry subtree must retain identity");
            assertSame(entryB, find(second.root(), "models:entry:b"),
                    "unchanged entry subtree must retain identity");
            assertEquals("Changed heading", textOf(second.root(), "models:heading"));
        }
    }

    @Test
    void shippedHudModulesCompileAndRenderWithoutV8Fallback() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/ui");
        Map<UiScriptModuleId, String> sources = new LinkedHashMap<>();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".js")).toList()) {
                String rel = root.relativize(file).toString().replace('\\', '/');
                sources.put(UiScriptModuleId.of("combatant:" + rel), Files.readString(file));
            }
        }
        UiScriptModuleLoader.SourceSet set = new UiScriptModuleLoader.SourceSet(sources);
        String[] modules = {
                "modules/hud/draggable/compact_stat.js",
                "modules/hud/draggable/inventory_panel.js",
                "modules/hud/draggable/list_panel.js",
                "modules/hud/draggable/statistics_panel.js",
                "modules/hud/draggable/triangulator.js",
                "modules/hud/static/dynamic_island.js",
                "modules/hud/static/tooltip_panel.js",
                "modules/preview/player_models.js"
        };
        List<String> automatic = List.of(
                "modules/hud/draggable/compact_stat.js",
                "modules/hud/draggable/inventory_panel.js",
                "modules/hud/draggable/statistics_panel.js",
                "modules/hud/draggable/triangulator.js",
                "modules/hud/static/dynamic_island.js",
                "modules/preview/player_models.js");
        for (String path : modules) {
            UiScriptModule module = UiScriptModuleLoader.load(set, UiScriptModuleId.of("combatant:" + path));
            UiProgram program = UiProgramCompiler.compile(module);
            assertNotNull(program, path);
            boolean expectsAutomatic = automatic.contains(path);
            assertEquals(expectsAutomatic, program.autoProgram() != null, path + " automatic template lowering");
            try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
                UiScriptRenderResult result = instance.render(module,
                        new UiScriptRenderContext(1, 0, 0.016, 400, 200, new UiProps(new LinkedHashMap<>())));
                assertTrue(result.success(), () -> path + ": " + result.error());
                assertNotNull(result.root(), path);
                if (expectsAutomatic) {
                    assertTrue(engine.usesRetainedProgram(instance), path + " not using automatic retained template");
                }
            }
        }
    }

    static Map<String, Object> clickGuiProps() {
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("surface", "#FF111521"); palette.put("raised", "#FF222532"); palette.put("field", "#FF191B21");
        palette.put("text", "#FFFFFFFF"); palette.put("muted", "#FFC3C4C6"); palette.put("border", "#55333333");
        palette.put("accent", "#FFEE9955"); palette.put("accentSoft", "#FFFABC66"); palette.put("onAccent", "#FF000000");
        palette.put("selected", "#FF444444"); palette.put("danger", "#FFFF8888"); palette.put("legacyWeight", 0.0);
        Map<String, Object> glass = new LinkedHashMap<>();
        glass.put("liquidGlass", true); glass.put("glassRefraction", 0.012); glass.put("glassThemeBlend", 0.3);
        glass.put("glassTint", "#FFB4DBF3"); glass.put("glassTintStrength", 0.16); glass.put("glassBlurScale", 1.65);
        List<Object> panels = new ArrayList<>();
        String[] categories = {"combat", "movement", "player", "visuals", "misc"};
        for (String category : categories) {
            Map<String, Object> panel = new LinkedHashMap<>();
            panel.put("id", category); panel.put("label", category); panel.put("icon", "swords"); panel.put("filter", "");
            List<Object> groups = new ArrayList<>();
            groups.add(new LinkedHashMap<>(Map.of("id", "basic", "label", "General", "labelWidth", 19)));
            panel.put("groups", groups);
            List<Object> modules = new ArrayList<>();
            Map<String, Object> module = new LinkedHashMap<>();
            module.put("id", category); module.put("label", "Very long example module label");
            module.put("enabled", true); module.put("available", true);
            module.put("listEdit", false); module.put("listed", true); module.put("binding", false);
            modules.add(module);
            if (category.equals("movement")) {
                for (int i = 0; i < 20; i++) {
                    Map<String, Object> extra = new LinkedHashMap<>();
                    extra.put("id", "list-" + i); extra.put("label", "Module " + i);
                    extra.put("enabled", false); extra.put("available", true);
                    extra.put("listEdit", false); extra.put("listed", true); extra.put("binding", false);
                    modules.add(extra);
                }
            }
            panel.put("previews", List.of());
            panel.put("modules", modules);
            panels.add(panel);
        }
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("width", 1920); props.put("height", 1080);
        props.put("panels", panels); props.put("palette", palette); props.put("glass", glass);
        props.put("search", ""); props.put("searchFocused", false); props.put("statusText", "");
        return props;
    }
}
