/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CultEffectsLayoutTest {
    private static TextRenderer fakeFont() {
        final float[] size = {14f};
        return (TextRenderer) java.lang.reflect.Proxy.newProxyInstance(
                TextRenderer.class.getClassLoader(), new Class<?>[]{TextRenderer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "beginSize" -> { size[0] = args[0] instanceof Number n ? n.floatValue() : 14f; yield null; }
                    case "getWidth" -> {
                        String text = args != null && args.length > 0 && args[0] instanceof String s ? s : "";
                        int end = args != null && args.length > 1 && args[1] instanceof Number n ? n.intValue() : text.length();
                        int count = Math.max(0, Math.min(text.length(), end));
                        yield (double) count * size[0] * 0.55;
                    }
                    case "getHeight" -> (double) size[0] * 1.2;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "fake-font";
                    default -> null;
                });
    }

    private static UiNode find(UiNode root, String key) {
        if (root == null) return null;
        if (key.equals(root.key())) return root;
        for (UiNode child : root.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private static UiNode require(UiNode root, String key) {
        UiNode node = find(root, key);
        assertNotNull(node, key);
        return node;
    }

    private static UiNode mount(String entrySource, float width, float height) throws Exception {
        Path repo = Path.of("").toAbsolutePath();
        Map<UiScriptModuleId, String> map = new HashMap<>();
        for (String root : new String[]{"src/main/resources/assets/combatant/ui/api",
                "src/dev/resources/assets/combatant/ui/api"}) {
            Path dir = repo.resolve(root);
            try (var walk = Files.walk(dir)) {
                walk.filter(p -> p.toString().endsWith(".js")).forEach(p -> {
                    String rel = dir.relativize(p).toString().replace('\\', '/');
                    try {
                        map.put(UiScriptModuleId.of("combatant:api/" + rel), Files.readString(p, StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        }
        var entry = UiScriptModuleId.of("combatant:test/cult-effects-layout.js");
        map.put(entry, entrySource);
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(map), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, width, height, UiProps.EMPTY));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var runtime = new UiRuntime();
            runtime.setTree(result.root());
            assertNotNull(runtime.root(), () -> "runtime rejected tree: " + runtime.diagnostics().counters().lastError());
            try {
                runtime.layout(fakeFont(), 0, 0, width, height);
                return runtime.root();
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    private static void assertBounds(UiNode node, float x, float y, float w, float h, float tolerance) {
        var b = node.bounds();
        assertEquals(x, b.x(), tolerance, node.key() + " x");
        assertEquals(y, b.y(), tolerance, node.key() + " y");
        assertEquals(w, b.width(), tolerance, node.key() + " width");
        assertEquals(h, b.height(), tolerance, node.key() + " height");
    }

    @Test
    void cutoutCardKeepsActionAndCornerGeometryInsideFlow() throws Exception {
        UiNode root = mount("""
                import { CultCutoutCard } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'host', style:{width:600, height:800, padding:20, alignItems:'start'}, children:[
                    CultCutoutCard.render({
                      key: 'cutout', width: 448, title: 'Alpine Adventures',
                      description: 'Discover breathtaking mountain landscapes and experience the serenity of nature at its finest.',
                      footer: 'Sarah Chen', footerMeta: '5 min read', insetLabel: 'Featured', pin: 'New',
                      actionLabel: 'Read More', onClick: 'read',
                    }),
                  ]});
                }
                """, 600, 800);
        UiNode card = require(root, "cutout");
        UiNode media = require(root, "cutout:media");
        UiNode content = require(root, "cutout:content");
        UiNode action = require(root, "cutout:action");
        UiNode button = require(root, "cutout:action:button");
        UiNode buttonBg = require(root, "cutout:action:bg");
        UiNode body = require(root, "cutout:action:body");
        UiNode label = require(root, "cutout:action:label");
        assertBounds(buttonBg, button.bounds().x(), button.bounds().y(),
                button.bounds().width(), button.bounds().height(), 0.05f);
        assertBounds(body, button.bounds().x(), button.bounds().y(),
                button.bounds().width(), button.bounds().height(), 0.05f);
        assertEquals(36f, button.bounds().height(), 0.05f);
        assertEquals(label.bounds().width() + 32f, button.bounds().width(), 0.1f);
        assertTrue(label.bounds().x() >= button.bounds().x() + 15.5f);
        assertTrue(label.bounds().x() + label.bounds().width() <= button.bounds().x() + button.bounds().width() - 15.5f);
        assertEquals(card.bounds().y() + card.bounds().height() - 20f, action.bounds().y() + action.bounds().height(), 0.05f);
        assertEquals(card.bounds().x() + card.bounds().width() - 20f, action.bounds().x() + action.bounds().width(), 0.05f);
        UiNode footerMeta = require(root, "cutout:footer:meta");
        assertTrue(footerMeta.bounds().x() + footerMeta.bounds().width()
                        <= button.bounds().x() - 8f,
                "footer reserves horizontal space for the action");
        assertEquals(card.bounds().y() + card.bounds().height(), content.bounds().y() + content.bounds().height(), 0.05f);

        UiNode inset = require(root, "cutout:inset");
        UiNode insetBg = require(root, "cutout:inset:bg");
        assertBounds(insetBg, inset.bounds().x(), inset.bounds().y(),
                inset.bounds().width(), inset.bounds().height(), 0.05f);
        UiNode insetTl = require(root, "cutout:inset:corner:tl");
        UiNode insetBr = require(root, "cutout:inset:corner:br");
        assertBounds(insetTl, inset.bounds().x() - 1f, inset.bounds().y() - 31f, 32f, 32f, 0.05f);
        assertBounds(insetBr, inset.bounds().x() + inset.bounds().width() - 1f,
                inset.bounds().y() + inset.bounds().height() - 31f, 32f, 32f, 0.05f);
        assertEquals(media.bounds().y() + media.bounds().height(), inset.bounds().y() + inset.bounds().height(), 0.05f);

        UiNode pin = require(root, "cutout:pin");
        UiNode pinBg = require(root, "cutout:pin:bg");
        assertBounds(pinBg, pin.bounds().x(), pin.bounds().y(),
                pin.bounds().width(), pin.bounds().height(), 0.05f);
        UiNode pinL = require(root, "cutout:pin:corner:l");
        UiNode pinR = require(root, "cutout:pin:corner:r");
        assertBounds(pinL, pin.bounds().x() - 23f, pin.bounds().y(), 24f, 24f, 0.05f);
        assertBounds(pinR, pin.bounds().x() + pin.bounds().width() - 24f,
                pin.bounds().y() + pin.bounds().height() - 1f, 24f, 24f, 0.05f);
    }

    @Test
    void gridBeamAutoHeightAndContentBoundsFollowParent() throws Exception {
        UiNode root = mount("""
                import { CultGridBeam } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{width:900, height:700, padding:20, gap:20, alignItems:'stretch'}, children:[
                    CultGridBeam.render({key:'auto', width:420, rows:2, cols:3, borderRadius:12,
                      children:[ui.column({key:'auto:body', style:{width:'fill', padding:18, gap:6}, children:[
                        ui.text({key:'auto:t1', text:'Auto height content'}),
                        ui.text({key:'auto:t2', text:'Second row defines the surface height'}),
                      ]})]}),
                    CultGridBeam.render({key:'fixed', width:520, height:180, rows:3, cols:4, borderRadius:10}),
                    CultGridBeam.render({key:'empty'})
                  ]});
                }
                """, 900, 700);
        UiNode auto = require(root, "auto");
        UiNode autoContent = require(root, "auto:content");
        assertTrue(auto.bounds().height() > 60f, "auto content determines height");
        assertEquals(autoContent.bounds().height(), auto.bounds().height(), 0.05f);
        assertBounds(require(root, "auto:surface"), auto.bounds().x(), auto.bounds().y(),
                auto.bounds().width(), auto.bounds().height(), 0.05f);
        assertBounds(require(root, "auto:beam"), auto.bounds().x(), auto.bounds().y(),
                auto.bounds().width(), auto.bounds().height(), 0.05f);
        assertNull(find(root, "auto:divider:rows"), "auto grid omits static row dividers");
        assertNull(find(root, "auto:divider:cols"), "auto grid omits static column dividers");
        assertNull(find(root, "auto:divider:h:0:line"), "auto grid omits static horizontal strokes");
        assertNull(find(root, "auto:divider:v:0:line"), "auto grid omits static vertical strokes");

        UiNode fixed = require(root, "fixed");
        assertBounds(fixed, 20, auto.bounds().y() + auto.bounds().height() + 20, 520, 180, 0.05f);
        assertBounds(require(root, "fixed:beam"), 20, fixed.bounds().y(), 520, 180, 0.05f);
        assertNull(find(root, "fixed:divider:h:0:line"), "fixed grid omits static horizontal strokes");
        assertNull(find(root, "fixed:divider:v:0:line"), "fixed grid omits static vertical strokes");
        UiNode empty = require(root, "empty");
        assertEquals(0f, empty.bounds().height(), 0.05f);
        assertTrue(empty.bounds().y() >= fixed.bounds().y() + fixed.bounds().height() + 19.9f);
    }

    @Test
    void compactCardFitsDensePickerGeometry() throws Exception {
        UiNode root = mount("""
                import { CultCompactCard } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.row({key:'host', style:{display:'flex', flexDirection:'row', alignItems:'start', gap:12, width:600, padding:20}, children:[
                    CultCompactCard.render({
                      key: 'compact', title: 'Misty Ridge', meta: 'Landscape', tag: 'Neutral',
                      onClick: 'pick',
                    }),
                    CultCompactCard.render({
                      key: 'compact-selected', title: 'Quiet Coast', meta: 'Selected', tag: 'Pick',
                      selected: true, onClick: 'pick-selected',
                    }),
                  ]});
                }
                """, 600, 400);
        UiNode compact = require(root, "compact");
        UiNode media = require(root, "compact:media");
        UiNode content = require(root, "compact:content");
        UiNode title = require(root, "compact:title");
        UiNode meta = require(root, "compact:meta");
        assertBounds(compact, 20, 20, 164, 150, 0.05f);
        assertTrue(compact.bounds().height() <= 160f, "compact card keeps dense footprint");
        assertBounds(media, 20, 20, 164, 92, 0.05f);
        assertBounds(content, 20, 112, 164, 58, 0.05f);
        assertBounds(title, 32, 122, 140, 18, 0.05f);
        assertBounds(meta, 32, 143, 140, 15, 0.05f);

        UiNode tag = require(root, "compact:tag");
        UiNode tagBg = require(root, "compact:tag:bg");
        UiNode tagLabel = require(root, "compact:tag:label");
        assertBounds(tagBg, tag.bounds().x(), tag.bounds().y(), tag.bounds().width(), tag.bounds().height(), 0.05f);
        assertEquals(media.bounds().y() + media.bounds().height(), tag.bounds().y() + tag.bounds().height(), 0.05f);
        assertEquals(compact.bounds().x(), tag.bounds().x(), 0.05f);
        assertTrue(tag.bounds().height() >= 24f, "tag strip height");
        assertBounds(require(root, "compact:tag:corner:tl"), tag.bounds().x() - 1f,
                tag.bounds().y() - 13f, 14f, 14f, 0.05f);
        assertBounds(require(root, "compact:tag:corner:br"), tag.bounds().x() + tag.bounds().width() - 1f,
                tag.bounds().y() + tag.bounds().height() - 13f, 14f, 14f, 0.05f);
        assertTrue(tagLabel.bounds().x() >= tag.bounds().x() + 9.5f);
        assertTrue(tagLabel.bounds().x() + tagLabel.bounds().width() <= tag.bounds().x() + tag.bounds().width() - 9.5f);

        UiNode selected = require(root, "compact-selected");
        assertBounds(selected, 196, 20, 164, 150, 0.05f);
        assertBounds(require(root, "compact-selected:selected-ring"), 196, 20, 164, 150, 0.05f);
        UiNode check = require(root, "compact-selected:check");
        assertBounds(check, 196 + 164 - 8 - 22, 20 + 8, 22, 22, 0.05f);
        assertBounds(require(root, "compact-selected:check:bg"), check.bounds().x(), check.bounds().y(), 22, 22, 0.05f);
        assertNull(find(root, "compact:check"), "unselected compact omits check badge");
    }

    @Test
    void galleryGridTracksMatchUniformBeamCells() throws Exception {
        UiNode root = mount("""
                import { renderCultGallery } from '../api/kits/cult/gallery.js';
                export function render() {
                  return ui.stack({key:'host', style:{width:1440, height:2600}, children: renderCultGallery({}, 1440, 'effects')});
                }
                """, 1440, 2600);
        UiNode grid = require(root, "cultg:grid:colorful");
        assertEquals(240f, grid.bounds().height(), 0.1f);
        float cellW = grid.bounds().width() / 4f;
        for (int c = 0; c < 4; c++) {
            assertBounds(require(root, "cultg:grid:table:head:" + c), grid.bounds().x() + cellW * c,
                    grid.bounds().y(), cellW, 48f, 0.1f);
        }
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                assertBounds(require(root, "cultg:grid:table:r" + r + ":c" + c),
                        grid.bounds().x() + cellW * c, grid.bounds().y() + 48f * (r + 1),
                        cellW, 48f, 0.1f);
            }
        }
        UiNode metrics = require(root, "cultg:grid:ocean");
        float metricW = metrics.bounds().width() / 3f;
        float metricH = metrics.bounds().height() / 2f;
        assertTrue(metricH > 40f, "metrics rows have size");
        for (int index = 0; index < 6; index++) {
            int column = index % 3;
            int row = index / 3;
            assertBounds(require(root, "cultg:grid:metrics:" + index),
                    metrics.bounds().x() + metricW * column,
                    metrics.bounds().y() + metricH * row, metricW, metricH, 0.1f);
        }
    }
}
