/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Layout regression for the three Cult Halo elements using the real script-to-native
 * pipeline and native layout engine with deterministic Inter-like glyph metrics.
 */
final class CultHaloLayoutTest {
    private static Path repo() { return Path.of("").toAbsolutePath(); }

    static Map<UiScriptModuleId, String> sources(boolean devOverlay) throws Exception {
        Map<UiScriptModuleId, String> map = new HashMap<>();
        for (String root : devOverlay
                ? new String[]{"src/main/resources/assets/combatant/ui/api", "src/dev/resources/assets/combatant/ui/api"}
                : new String[]{"src/main/resources/assets/combatant/ui/api"}) {
            Path dir = repo().resolve(root);
            if (!Files.isDirectory(dir)) continue;
            try (var walk = Files.walk(dir)) {
                walk.filter(p -> p.toString().endsWith(".js")).forEach(p -> {
                    String rel = dir.relativize(p).toString().replace('\\', '/');
                    try {
                        map.put(UiScriptModuleId.of("combatant:api/" + rel), Files.readString(p, StandardCharsets.UTF_8));
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
            }
        }
        return map;
    }

    static TextRenderer fakeFont() {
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

    private static float textWidth(String text, float size) { return text.length() * size * 0.55f; }

    static UiNode find(UiNode root, String key) {
        if (key.equals(root.key())) return root;
        for (UiNode child : root.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private static UiNode mount(String entrySource, float width, float height, TextRenderer font) throws Exception {
        return mount(entrySource, width, height, font, false);
    }

    private static UiNode mount(String entrySource, float width, float height, TextRenderer font, boolean devOverlay)
            throws Exception {
        Map<UiScriptModuleId, String> map = sources(devOverlay);
        var entry = UiScriptModuleId.of("combatant:test/cult-halo-layout.js");
        map.put(entry, entrySource);
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(map), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, width, height, UiProps.EMPTY));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var runtime = new UiRuntime();
            runtime.setTree(result.root());
            assertNotNull(runtime.root(), () -> "runtime rejected tree: " + runtime.diagnostics().counters().lastError());
            try {
                runtime.layout(font, 0, 0, width, height);
                return runtime.root();
            } finally {
                runtime.releaseDocument();
            }
        }
    }

    @Test
    void haloElementsMeasureToSourceGeometryWithoutOverlap() throws Exception {
        UiNode root = mount("""
                import { CultHaloButton, CultHaloCard, CultHaloInput } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column', alignItems:'start',
                    width:760, height:1400, padding:24, gap:24}, children:[
                    CultHaloButton.render({key:'btn', label:'Continue', phase:0.25}),
                    CultHaloButton.render({key:'btn-solid', label:'Solid surface', translucent:false, phase:0.4}),
                    CultHaloButton.render({key:'btn-loading', label:'Continue', isLoading:true, loadingText:'Working on it:', width:260}),
                    CultHaloCard.render({key:'card', width:520, title:'Composable card',
                      description:'Header, content and footer slots share the same frosted surface and gradient rim.',
                      content:'Body copy for the card.', footer:'Updated just now'}),
                    CultHaloCard.render({key:'card-small', width:380, padding:'sm', title:'Minimal layout',
                      description:'Title and description only.'}),
                    CultHaloInput.render({key:'input', width:380, value:'Ada Lovelace', placeholder:'Display name', leadingIcon:'user'}),
                    CultHaloInput.render({key:'input-icons', width:380, value:'Ada', leadingIcon:'user', trailingIcon:'check'}),
                    CultHaloInput.render({key:'input-invalid', width:380, value:'bad@', invalid:true}),
                  ]});
                }
                """, 760, 1400, fakeFont());

        assertEquals(760, root.bounds().width(), 0.01f);
        assertEquals(1400, root.bounds().height(), 0.01f);

        // HaloButton: 46px outer, 26px content inset = 1px rim + 1px border + 24px padding.
        UiNode btn = find(root, "btn");
        assertNotNull(btn);
        float btnWidth = textWidth("Continue", 14) + 52f;
        assertEquals(24f, btn.bounds().x(), 0.01f);
        assertEquals(24f, btn.bounds().y(), 0.01f);
        assertEquals(btnWidth, btn.bounds().width(), 0.02f);
        assertEquals(46f, btn.bounds().height(), 0.01f);
        assertBounds(find(root, "btn:glow"), 24, 24, btnWidth, 46);
        assertBounds(find(root, "btn:frost"), 25, 25, btnWidth - 2, 44);
        assertBounds(find(root, "btn:tint"), 25, 25, btnWidth - 2, 44);
        assertBounds(find(root, "btn:border"), 25, 25, btnWidth - 2, 44);
        assertBounds(find(root, "btn:focus"), 26, 26, btnWidth - 4, 42);
        assertBounds(find(root, "btn:content"), 24, 24, btnWidth, 46);
        UiNode label = find(root, "btn:label");
        assertBounds(label, 24 + 26, 24 + 13, textWidth("Continue", 14), 20);
        UiNode glyph = find(root, "btn:label:glyph:0");
        assertNotNull(glyph);
        assertEquals(14f, glyph.style().fontSize(), 0.001f);
        assertEquals(20f, glyph.style().lineHeight(), 0.001f);
        assertTrue(glyph.style().font().toString().contains("family=Inter"));
        assertTrue(glyph.style().font().toString().contains("weight=500"));

        // Second button stacks below with the 24px column gap.
        UiNode solid = find(root, "btn-solid");
        assertEquals(24f, solid.bounds().x(), 0.01f);
        assertEquals(24f + 46f + 24f, solid.bounds().y(), 0.01f);
        assertEquals(textWidth("Solid surface", 14) + 52f, solid.bounds().width(), 0.02f);
        assertEquals(46f, solid.bounds().height(), 0.01f);

        // Loading button keeps its fixed 260px width and centers label + 10px gap + 28px trailing slot.
        UiNode loading = find(root, "btn-loading");
        assertEquals(260f, loading.bounds().width(), 0.01f);
        assertEquals(46f, loading.bounds().height(), 0.01f);
        UiNode labelRow = find(root, "btn-loading:label-row");
        UiNode trailing = find(root, "btn-loading:trailing");
        assertNotNull(labelRow);
        assertNotNull(trailing);
        assertEquals(loading.bounds().y() + 9f, trailing.bounds().y(), 0.01f);
        assertEquals(28f, trailing.bounds().height(), 0.01f);
        assertEquals(10f, trailing.bounds().x() - (labelRow.bounds().x() + labelRow.bounds().width()), 0.01f);
        // Label fills the flex space left of the trailing slot; the slot is pinned to the 26px inset.
        assertEquals(loading.bounds().x() + 26f, labelRow.bounds().x(), 0.01f);
        assertEquals(loading.bounds().x() + loading.bounds().width() - 26f,
                trailing.bounds().x() + trailing.bounds().width(), 0.01f);
        float labelCentre = find(root, "btn-loading:label").bounds().x()
                + find(root, "btn-loading:label").bounds().width() / 2f;
        assertEquals(labelRow.bounds().x() + labelRow.bounds().width() / 2f, labelCentre, 0.02f);
        assertBounds(find(root, "btn-loading:spinner"),
                trailing.bounds().x() + 7f, trailing.bounds().y() + 7f, 14, 14);

        // HaloCard: 1px shell, 15px inner surface, 26px content inset, 24px section gap.
        UiNode card = find(root, "card");
        assertNotNull(card);
        assertEquals(24f, card.bounds().x(), 0.01f);
        assertEquals(520f, card.bounds().width(), 0.01f);
        assertBounds(find(root, "card:shell:glow"), card.bounds().x(), card.bounds().y(), 520, card.bounds().height());
        assertBounds(find(root, "card:shell:frost"), card.bounds().x() + 1, card.bounds().y() + 1,
                518, card.bounds().height() - 2);
        assertEquals(card.bounds().y() + card.bounds().height() - 1f,
                find(root, "card:shell:border").bounds().y() + find(root, "card:shell:border").bounds().height(), 0.01f);
        UiNode title = find(root, "card:title");
        UiNode description = find(root, "card:description");
        UiNode header = find(root, "card:header");
        UiNode content = find(root, "card:content");
        UiNode body = find(root, "card:body");
        UiNode footer = find(root, "card:footer");
        assertBounds(title, 50, card.bounds().y() + 26, 468, 23);
        assertEquals(title.bounds().y() + 23f + 6f, description.bounds().y(), 0.01f);
        assertEquals(468f, description.bounds().width(), 0.01f);
        assertEquals(0f, description.bounds().height() % 23f, 0.01f);
        assertEquals(23f + 6f + description.bounds().height(), header.bounds().height(), 0.01f);
        assertEquals(header.bounds().y() + header.bounds().height() + 24f, content.bounds().y(), 0.01f);
        assertBounds(body, 50, content.bounds().y(), 468, 23);
        assertEquals(content.bounds().y() + content.bounds().height() + 24f, footer.bounds().y(), 0.01f);
        assertEquals(20f, footer.bounds().height(), 0.01f);
        assertEquals(footer.bounds().y() + 20f + 26f, card.bounds().y() + card.bounds().height(), 0.01f);

        // Small card uses p-4 (16 + rim + border = 18px inset) and 380px width.
        UiNode small = find(root, "card-small");
        assertEquals(380f, small.bounds().width(), 0.01f);
        assertBounds(find(root, "card-small:title"), 42, small.bounds().y() + 18, 344, 23);
        assertEquals(1f, find(root, "card-small:shell:frost").bounds().x() - small.bounds().x(), 0.01f);
        assertEquals(18f + 23f + 6f + 23f + 18f, small.bounds().height(), 0.01f);
        assertEquals(18f, find(root, "card-small:title").bounds().x() - small.bounds().x(), 0.01f);

        // HaloInput: 48px outer, 14px content inset = 1px shell + 1px border + 12px padding.
        UiNode input = find(root, "input");
        assertNotNull(input);
        assertEquals(380f, input.bounds().width(), 0.01f);
        assertEquals(48f, input.bounds().height(), 0.01f);
        assertBounds(find(root, "input:shell:glow"), input.bounds().x(), input.bounds().y(), 380, 48);
        assertBounds(find(root, "input:shell:frost"), input.bounds().x() + 1, input.bounds().y() + 1, 378, 46);
        assertBounds(find(root, "input:shell:border"), input.bounds().x() + 1, input.bounds().y() + 1, 378, 46);
        assertBounds(find(root, "input:content"), input.bounds().x(), input.bounds().y(), 380, 48);
        assertBounds(find(root, "input:leading"), input.bounds().x() + 14, input.bounds().y() + 16, 16, 16);
        UiNode value = find(root, "input:value");
        assertBounds(value, input.bounds().x() + 38, input.bounds().y() + 12, 380 - 38 - 14, 24);
        assertEquals(16f, value.style().fontSize(), 0.001f);
        assertEquals(24f, value.style().lineHeight(), 0.001f);

        // Leading + trailing icons: 8px gaps, text shrinks to the remaining width.
        UiNode icons = find(root, "input-icons");
        UiNode iconsValue = find(root, "input-icons:value");
        UiNode iconsTrailing = find(root, "input-icons:trailing");
        assertEquals(icons.bounds().x() + 14f + 16f + 8f, iconsValue.bounds().x(), 0.01f);
        assertEquals(380f - 14f - 16f - 8f - 8f - 16f - 14f, iconsValue.bounds().width(), 0.01f);
        assertEquals(icons.bounds().x() + 380f - 14f - 16f, iconsTrailing.bounds().x(), 0.01f);
        assertEquals(icons.bounds().y() + 16f, iconsTrailing.bounds().y(), 0.01f);

        // Invalid input keeps the same geometry (border color is a paint-only change).
        UiNode invalid = find(root, "input-invalid");
        assertEquals(380f, invalid.bounds().width(), 0.01f);
        assertEquals(48f, invalid.bounds().height(), 0.01f);

        // No two flow sections overlap.
        assertOrdered(root, "card", "card-small");
        assertOrdered(root, "card-small", "input");
        assertOrdered(root, "input", "input-icons");
        assertOrdered(root, "input-icons", "input-invalid");
    }

    @Test
    void haloNewControlsMeasureToSourceGeometryWithoutOverlap() throws Exception {
        UiNode root = mount("""
                import {
                  CultHaloSwitch, CultHaloSegmented, CultHaloToggleGroup, CultHaloBadge,
                  CultHaloProgress, CultHaloField, CultHaloInput,
                } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column', alignItems:'start',
                    width:760, height:760, padding:24, gap:24}, children:[
                    CultHaloSwitch.render({key:'sw', checked:true, phase:0.4}),
                    CultHaloSwitch.render({key:'sw-sm', size:'sm', translucent:false, shadow:false}),
                    CultHaloSegmented.render({key:'seg', width:360, value:'week', items:[
                      {value:'day', label:'Day'}, {value:'week', label:'Week'}, {value:'month', label:'Month'},
                    ]}),
                    CultHaloToggleGroup.render({key:'tg', width:240, items:[
                      {value:'list', label:'List'}, {value:'grid', label:'Grid'},
                    ]}),
                    CultHaloBadge.render({key:'badge-one', label:'New'}),
                    CultHaloBadge.render({key:'badge-single', label:'7', tabularNums:true}),
                    CultHaloBadge.render({key:'badge-multi', label:'12', tabularNums:true}),
                    CultHaloProgress.render({key:'prog', width:300, value:50, label:'Uploading', showValue:true}),
                    CultHaloProgress.render({key:'prog-ind', width:300, value:null}),
                    CultHaloField.render({key:'field', width:420, label:'Email', description:'Helper text.',
                      error:'Invalid email.', control:CultHaloInput.render({key:'field-input', placeholder:'you@example.com'})}),
                  ]});
                }
                """, 760, 760, fakeFont(), true);

        // HaloSwitch: 42x24 outer, 40x22 track at inset 1, 14px thumb (checked x = 23).
        UiNode sw = find(root, "sw");
        assertBounds(sw, 24, 24, 42, 24);
        assertBounds(find(root, "sw:glow"), 24, 24, 42, 24);
        assertBounds(find(root, "sw:frost"), 24, 24, 42, 24);
        assertBounds(find(root, "sw:tint"), 24, 24, 42, 24);
        assertBounds(find(root, "sw:border"), 24, 24, 42, 24);
        assertBounds(find(root, "sw:track"), 25, 25, 40, 22);
        assertBounds(find(root, "sw:thumb"), 24 + 23, 24 + 5, 14, 14);
        assertBounds(find(root, "sw:focus"), 24, 24, 42, 24);

        // Compact switch: 36x20 outer, 34x18 track, 12px unchecked thumb at (5,4).
        UiNode swSm = find(root, "sw-sm");
        assertBounds(swSm, 24, 72, 36, 20);
        assertNull(find(root, "sw-sm:glow"));
        assertBounds(find(root, "sw-sm:track"), 25, 73, 34, 18);
        assertBounds(find(root, "sw-sm:thumb"), 29, 76, 12, 12);

        // HaloSegmented: 48px shell, content origin (6,6), 116px slots for width 360.
        UiNode seg = find(root, "seg");
        assertBounds(seg, 24, 116, 360, 48);
        assertBounds(find(root, "seg:items"), 30, 122, 348, 36);
        assertBounds(find(root, "seg:thumb"), 30 + 116, 122, 116, 36);
        assertBounds(find(root, "seg:thumb-border"), 30 + 116, 122, 116, 36);
        UiNode day = find(root, "seg:item:day");
        assertBounds(day, 30, 122, 116, 36);
        assertBounds(find(root, "seg:item:week"), 146, 122, 116, 36);
        assertBounds(find(root, "seg:item:month"), 262, 122, 116, 36);
        UiNode weekLabel = find(root, "seg:item:week:label");
        assertBounds(weekLabel, 146 + (116 - textWidth("Week", 14)) / 2f, 122 + 8, textWidth("Week", 14), 20);
        assertBounds(find(root, "seg:item:week:focus"), 146, 122, 116, 36);

        // Toggle group shares the same shell metrics.
        UiNode tg = find(root, "tg");
        assertBounds(tg, 24, 188, 240, 48);
        assertBounds(find(root, "tg:items"), 30, 194, 228, 36);
        assertBounds(find(root, "tg:thumb"), 30, 194, 114, 36);
        assertBounds(find(root, "tg:item:list"), 30, 194, 114, 36);
        assertBounds(find(root, "tg:item:grid"), 144, 194, 114, 36);

        // HaloBadge: 22px pill, content row 18px high at 2px vertical inset, 10px text.
        UiNode badgeOne = find(root, "badge-one");
        float badgeOneWidth = textWidth("New", 10) + 20f;
        assertBounds(badgeOne, 24, 260, badgeOneWidth, 22);
        assertBounds(find(root, "badge-one:content"), 24, 262, badgeOneWidth, 18);
        assertBounds(find(root, "badge-one:label"), 34, 266, textWidth("New", 10), 10);
        assertBounds(find(root, "badge-one:glow"), 24, 260, badgeOneWidth, 22);

        UiNode badgeSingle = find(root, "badge-single");
        assertBounds(badgeSingle, 24, 306, 22, 22);
        assertBounds(find(root, "badge-single:content"), 26, 308, 18, 18);
        assertBounds(find(root, "badge-single:label"),
                26 + (18 - textWidth("7", 10)) / 2f, 312, textWidth("7", 10), 10);

        UiNode badgeMulti = find(root, "badge-multi");
        float badgeMultiWidth = textWidth("12", 10) + 16f;
        assertBounds(badgeMulti, 24, 352, badgeMultiWidth, 22);
        assertBounds(find(root, "badge-multi:content"), 24, 354, badgeMultiWidth, 18);
        assertBounds(find(root, "badge-multi:label"), 32, 358, textWidth("12", 10), 10);

        // HaloProgress: 12px label row, 8px gap, 10px track wrapper.
        UiNode prog = find(root, "prog");
        assertBounds(prog, 24, 398, 300, 36);
        assertBounds(find(root, "prog:header"), 24, 398, 300, 18);
        assertBounds(find(root, "prog:label"), 24, 398, textWidth("Uploading", 12), 18);
        assertBounds(find(root, "prog:value"), 24 + 300 - textWidth("50%", 12), 398,
                textWidth("50%", 12), 18);
        UiNode frame = find(root, "prog:frame");
        assertBounds(frame, 24, 424, 300, 10);
        assertBounds(find(root, "prog:glow"), 24, 424, 300, 10);
        assertBounds(find(root, "prog:track:frost"), 25, 425, 298, 8);
        assertBounds(find(root, "prog:track:fill"), 25, 425, 298, 8);
        assertBounds(find(root, "prog:track:border"), 25, 425, 298, 8);
        assertBounds(find(root, "prog:fill"), 26, 426, 148, 6);
        assertBounds(find(root, "prog:fill:highlight"), 26, 426, 148, 1);

        UiNode progInd = find(root, "prog-ind");
        assertBounds(progInd, 24, 458, 300, 10);
        assertBounds(find(root, "prog-ind:frame"), 24, 458, 300, 10);
        assertBounds(find(root, "prog-ind:indeterminate"), 26, 460, 296, 6);

        // HaloField: 19px label, 8px gap, 4px content gap; 48px input + description + error.
        UiNode field = find(root, "field");
        assertBounds(field, 24, 492, 420, 123);
        assertBounds(find(root, "field:label"), 24, 492, 420, 19);
        assertBounds(find(root, "field:content"), 24, 519, 420, 96);
        assertBounds(find(root, "field-input"), 24, 519, 420, 48);
        assertBounds(find(root, "field:description"), 24, 571, 420, 21);
        assertBounds(find(root, "field:error"), 24, 596, 420, 19);
        assertTrue(find(root, "field:error").bounds().y() + 19f
                <= field.bounds().y() + field.bounds().height(), "field error fits field");

        // Flow order with the 24px column gap.
        assertOrdered(root, "sw", "sw-sm");
        assertOrdered(root, "sw-sm", "seg");
        assertOrdered(root, "seg", "tg");
        assertOrdered(root, "tg", "badge-one");
        assertOrdered(root, "badge-one", "badge-single");
        assertOrdered(root, "badge-single", "badge-multi");
        assertOrdered(root, "badge-multi", "prog");
        assertOrdered(root, "prog", "prog-ind");
        assertOrdered(root, "prog-ind", "field");
    }

    @Test
    void haloFormsTabsAndNoticesMeasureToSourceGeometry() throws Exception {
        UiNode root = mount("""
                import {
                  CultHaloTextarea, CultHaloTabs, CultHaloNotification, CultHaloToast,
                } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column', alignItems:'start',
                    width:760, height:1100, padding:24, gap:24}, children:[
                    CultHaloTextarea.render({key:'ta', width:420, rows:4, value:'Line one'}),
                    CultHaloTabs.render({key:'tabs', width:420, value:'activity', content:'Body copy.', items:[
                      {value:'overview', label:'Overview'}, {value:'activity', label:'Activity'},
                      {value:'settings', label:'Settings'},
                    ]}),
                    CultHaloTabs.render({key:'pill', variant:'pill', width:420, value:'two', content:'Pill body.', items:[
                      {value:'one', label:'One'}, {value:'two', label:'Two'},
                    ]}),
                    CultHaloNotification.render({key:'notice', width:360, title:'Deployment complete',
                      description:'The new build is live.', onDismiss:'dismiss'}),
                    CultHaloToast.render({key:'toast', width:360, title:'Saved', description:'Changes synced.'}),
                  ]});
                }
                """, 760, 1100, fakeFont(), true);

        // HaloTextarea: 4 rows -> 116px tall, 14/10px insets, 16/24 text.
        UiNode ta = find(root, "ta");
        assertBounds(ta, 24, 24, 420, 116);
        assertBounds(find(root, "ta:shell:glow"), 24, 24, 420, 116);
        assertBounds(find(root, "ta:shell:frost"), 25, 25, 418, 114);
        assertBounds(find(root, "ta:content"), 24, 24, 420, 116);
        assertBounds(find(root, "ta:value"), 24 + 14, 24 + 10, 420 - 28, 24);

        // Underline HaloTabs: list 38px, items 36px, 85.6px slots, indicator 2px at y+37.
        UiNode tabs = find(root, "tabs");
        assertBounds(tabs, 24, 164, 420, 73);
        assertBounds(find(root, "tabs:list"), 24, 164, 420, 38);
        assertBounds(find(root, "tabs:items"), 24, 164, 304.8f, 36);
        assertBounds(find(root, "tabs:item:overview"), 24, 164, 85.6f, 36);
        assertBounds(find(root, "tabs:item:activity"), 24 + 109.6f, 164, 85.6f, 36);
        assertBounds(find(root, "tabs:item:settings"), 24 + 219.2f, 164, 85.6f, 36);
        assertBounds(find(root, "tabs:border"), 24, 164 + 37, 420, 1);
        assertBounds(find(root, "tabs:indicator"), 24 + 109.6f, 164 + 37, 85.6f, 2);
        assertBounds(find(root, "tabs:content"), 24, 164 + 38 + 12, 420, 23);
        assertBounds(find(root, "tabs:item:activity:label"),
                24 + 109.6f + (85.6f - textWidth("Activity", 14)) / 2f, 164 + 8,
                textWidth("Activity", 14), 20);

        // Pill HaloTabs: list 46px with 5px inset, 55.1px slots, indicator 36px tall.
        UiNode pill = find(root, "pill");
        assertBounds(pill, 24, 261, 420, 81);
        assertBounds(find(root, "pill:list"), 24, 261, 420, 46);
        assertBounds(find(root, "pill:list:frost"), 24, 261, 420, 46);
        assertBounds(find(root, "pill:list:border"), 24, 261, 420, 46);
        assertBounds(find(root, "pill:items"), 29, 266, 110.2f, 36);
        assertBounds(find(root, "pill:item:one"), 29, 266, 55.1f, 36);
        assertBounds(find(root, "pill:item:two"), 29 + 55.1f, 266, 55.1f, 36);
        assertBounds(find(root, "pill:indicator"), 29 + 55.1f, 266, 55.1f, 36);
        assertBounds(find(root, "pill:indicator:border"), 29 + 55.1f, 266, 55.1f, 36);
        assertBounds(find(root, "pill:content"), 24, 261 + 46 + 12, 420, 23);

        // HaloNotification: 18px inset, 19px title + 6px gap + 23px body = 84px total.
        UiNode notice = find(root, "notice");
        assertBounds(notice, 24, 366, 360, 84);
        assertBounds(find(root, "notice:shell:glow"), 24, 366, 360, 84);
        assertBounds(find(root, "notice:surface"), 24, 366, 360, 84);
        assertBounds(find(root, "notice:row"), 42, 384, 324, 48);
        assertBounds(find(root, "notice:title"), 42, 384, 280, 19);
        assertBounds(find(root, "notice:description"), 42, 409, 280, 23);
        assertBounds(find(root, "notice:dismiss"), 42 + 280 + 12, 384, 32, 32);
        assertBounds(find(root, "notice:dismiss-icon"), 42 + 280 + 12 + 8, 384 + 8, 16, 16);

        // HaloToast uses the same geometry.
        UiNode toast = find(root, "toast");
        assertBounds(toast, 24, 474, 360, 84);
        assertBounds(find(root, "toast:title"), 42, 492, 324, 19);
        assertBounds(find(root, "toast:description"), 42, 517, 324, 23);
    }

    @Test
    void haloSearchMeasuresToSourceGeometry() throws Exception {
        UiNode root = mount("""
                import { CultHaloSearch } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column', alignItems:'start',
                    width:760, height:360, padding:24, gap:24}, children:[
                    CultHaloSearch.render({key:'search', width:560, onClick:'focus'}),
                    CultHaloSearch.render({key:'search-value', width:560, value:'Frosted dropdowns', onClear:'clear'}),
                    CultHaloSearch.render({key:'search-load', width:560, value:'ignored', isLoading:true, loadingText:'Searching:'}),
                  ]});
                }
                """, 760, 360, fakeFont(), true);

        UiNode search = find(root, "search");
        assertBounds(search, 24, 24, 560, 52);
        assertBounds(find(root, "search:glow"), 24, 24, 560, 52);
        assertBounds(find(root, "search:tint"), 25, 25, 558, 50);
        assertBounds(find(root, "search:border"), 25, 25, 558, 50);
        assertBounds(find(root, "search:hit"), 24, 24, 560, 52);
        assertBounds(find(root, "search:content"), 24, 24, 560, 52);
        assertBounds(find(root, "search:avatar"), 42, 34, 32, 32);
        assertBounds(find(root, "search:avatar:bg"), 42, 34, 32, 32);
        assertBounds(find(root, "search:avatar:blob"), 42, 34, 32, 32);
        assertBounds(find(root, "search:avatar:ring"), 42, 34, 32, 32);
        assertBounds(find(root, "search:value"), 86, 38, 480, 24);

        UiNode valueSearch = find(root, "search-value");
        assertBounds(valueSearch, 24, 100, 560, 52);
        assertBounds(find(root, "search-value:value"), 86, 114, 444, 24);
        assertBounds(find(root, "search-value:clear"), 542, 114, 24, 24);
        assertBounds(find(root, "search-value:clear-icon"), 547, 119, 14, 14);

        UiNode loadingSearch = find(root, "search-load");
        assertBounds(loadingSearch, 24, 176, 560, 52);
        assertBounds(find(root, "search-load:frost"), 25, 177, 558, 50);
        assertBounds(find(root, "search-load:value"), 86, 190, 444, 24);
        assertBounds(find(root, "search-load:loading"), 542, 190, 24, 24);
        assertBounds(find(root, "search-load:loading:spinner"), 547, 195, 14, 14);
    }

    @Test
    void haloDropzoneAndUploadRowMeasureToSourceGeometry() throws Exception {
        UiNode root = mount("""
                import { CultHaloDropzone, CultHaloUploadRow } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column', alignItems:'start',
                    width:760, height:520, padding:24, gap:24}, children:[
                    CultHaloDropzone.render({key:'dz', width:560, onClick:'pick'}),
                    CultHaloDropzone.render({key:'dz-ok', width:560, success:true, files:[
                      {name:'brief.pdf'}, {name:'dashboard.xlsx'}, {name:'launch-notes.md'},
                    ]}),
                    CultHaloUploadRow.render({key:'row', width:520, file:{name:'launch-notes.md', sizeLabel:'42 KB'},
                      progress:62, onRemove:'rm'}),
                  ]});
                }
                """, 760, 520, fakeFont(), true);

        UiNode dz = find(root, "dz");
        assertBounds(dz, 24, 24, 560, 204);
        assertBounds(find(root, "dz:shell:glow"), 24, 24, 560, 204);
        assertBounds(find(root, "dz:shell:frost"), 25, 25, 558, 202);
        assertBounds(find(root, "dz:surface"), 24, 24, 560, 204);
        assertBounds(find(root, "dz:idle"), 50, 58, 508, 136);
        assertBounds(find(root, "dz:icon"), 50 + (508 - 48) / 2f, 70.5f, 48, 48);
        assertBounds(find(root, "dz:label"), 50, 130.5f, 508, 23);
        assertBounds(find(root, "dz:hint"), 50, 165.5f, 508, 16);

        UiNode dzOk = find(root, "dz-ok");
        assertBounds(dzOk, 24, 252, 560, 214);
        assertBounds(find(root, "dz-ok:success-header"), 224.25f, 286, 159.5f, 36);
        assertBounds(find(root, "dz-ok:success-icon"), 224.25f, 286, 36, 36);
        assertNull(find(root, "dz-ok:label"));
        assertBounds(find(root, "dz-ok:file:0:tile"), 180, 334, 64, 64);
        assertBounds(find(root, "dz-ok:file:0:badge"), 195, 349, 34, 34);
        assertBounds(find(root, "dz-ok:file:0:name"), 174, 404, 76, 14);

        UiNode row = find(root, "row");
        float rowY = dzOk.bounds().y() + dzOk.bounds().height() + 24f;
        assertBounds(row, 24, rowY, 520, 98);
        assertBounds(find(root, "row:bg"), 24, rowY, 520, 98);
        assertBounds(find(root, "row:content"), 24, rowY, 520, 98);
        assertBounds(find(root, "row:tile"), 37, rowY + 13, 44, 44);
        assertBounds(find(root, "row:name"), 93, rowY + 13, 402, 18);
        assertBounds(find(root, "row:size"), 93, rowY + 33, 402, 16);
        assertBounds(find(root, "row:remove"), 507, rowY + 13, 24, 24);
        assertBounds(find(root, "row:progress"), 37, rowY + 13 + 44 + 12, 494, 16);
        assertBounds(find(root, "row:track"), 37, rowY + 74, 450, 6);
        assertBounds(find(root, "row:track:fill"), 37, rowY + 74, 279, 6);
        assertBounds(find(root, "row:percent"), 499, rowY + 69, 32, 16);
    }

    @Test
    void haloToastOverlayAnchorsToBottomRightWithinViewport() throws Exception {
        UiNode root = mount("""
                import { renderCultOverlay } from '../api/kits/cult/overlays.js';
                export function render() {
                  return ui.root({key:'screen', style:{position:'absolute', left:0, top:0, width:1280, height:720},
                    children:[renderCultOverlay({notifications:[
                      {id:1, title:'First toast', description:'Line one and line two.'},
                      {id:2, title:'Second toast', description:'Another message.', closeButton:true}
                    ]}, {vw:1280, vh:720})]});
                }
                """, 1280, 720, fakeFont(), true);
        UiNode stack = find(root, "cult:toasts");
        assertNotNull(stack);
        assertEquals(true, stack.props().bool("depthStack", false));
        // Collapsed stack: every toast is a full-height retained layer; the front toast
        // paints above the back layer and exposes its 44px title band without clipping.
        UiNode wrap1 = find(root, "cult:toasts:item:cult:toast:1");
        UiNode wrap2 = find(root, "cult:toasts:item:cult:toast:2");
        UiNode toast1 = find(root, "cult:toast:1");
        UiNode toast2 = find(root, "cult:toast:2");
        assertNotNull(wrap1);
        assertNotNull(wrap2);
        assertBounds(stack, 896, 568, 360, 128);
        assertBounds(wrap1, 896, 568, 360, 84);
        assertBounds(wrap2, 896, 612, 360, 84);
        assertBounds(toast1, 896, 568, 360, 84);
        assertBounds(toast2, 896, 612, 360, 84);
        assertEquals(652f, wrap1.bounds().y() + wrap1.bounds().height(), 0.05f);
        assertEquals(612f, wrap2.bounds().y(), 0.05f);
        assertTrue(wrap1.style().layer(), "back toast is an isolated retained layer");
        assertTrue(wrap2.style().layer(), "front toast is an isolated retained layer");
        assertEquals(0, wrap1.style().zIndex(), "back toast z-order");
        assertEquals(1, wrap2.style().zIndex(), "front toast z-order");
        assertEquals(0.5f, wrap1.style().scale(), 0.0001f, "back toast uses fixed transform floor");
        assertEquals(0.5f, wrap2.style().scale(), 0.0001f, "front toast shares fixed transform floor");
        assertEquals(180f, wrap1.style().transformOriginX().resolve(360f), 0.001f);
        assertEquals(0f, wrap1.style().transformOriginY().resolve(84f), 0.001f);
        assertFalse(wrap1.style().clip(), "back toast wrapper never clips");
        assertEquals(combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip.NONE,
                wrap1.style().layerClip(), "back toast layer never clips its card");
        assertEquals(1f, wrap1.props().number("scaleTo", 0f), 0.0001f,
                "back toast expands to full scale");
        assertEquals("depthScale", wrap1.props().string("scaleSignal", ""));
        assertEquals(0.92f, wrap1.props().get("stateValues") instanceof Map<?, ?> values
                ? ((Number) values.get("depthScale")).floatValue() : 0f, 0.0001f,
                "back toast collapsed depth signal");
        assertEquals("#FF171717", find(root, "cult:toast:1:shell:base").props().get("fill"));
        assertEquals(null, toast1.style().shadowColor());
        assertEquals(null, toast2.style().shadowColor());
        UiNode title1 = find(root, "cult:toast:1:title");
        assertNotNull(title1);
        assertEquals("First toast", title1.props().string("text", ""));
        assertBounds(title1, 914, 586, 324, 19);
        assertTrue(title1.bounds().y() + title1.bounds().height() <= wrap2.bounds().y() + 0.05f,
                "collapsed back toast exposes its full title above the front card");
        assertTrue(title1.bounds().y() + title1.bounds().height() <= wrap1.bounds().y()
                + 44f + 0.05f, "title stays inside the visible peek band");
        assertNotNull(find(root, "cult:toast:1:description"), "back toast keeps full content");
        UiNode surface1 = find(root, "cult:toast:1:surface");
        assertNotNull(surface1);
        assertNull(surface1.props().get("stateValues"), "back toast content never fades by opacity state");
        assertEquals(1f, surface1.style().opacity(), 0.0001f, "back toast content keeps full opacity");
    }

    @Test
    void collapsedMixedHeightBackToastKeepsCornerGuardAndVisibleTitle() throws Exception {
        UiNode root = mount("""
                import { renderCultOverlay } from '../api/kits/cult/overlays.js';
                export function render() {
                  return ui.root({key:'screen', style:{position:'absolute', left:0, top:0, width:1280, height:720},
                    children:[renderCultOverlay({notifications:[
                      {id:1, title:'Tall back toast', description:'A much longer description that wraps over several lines so this back card is taller than the short front card and must stay above its rounded bottom corners.'},
                      {id:2, title:'Short front', rim:'success'}
                    ]}, {vw:1280, vh:720})]});
                }
                """, 1280, 720, fakeFont(), true);
        UiNode stack = find(root, "cult:toasts");
        UiNode back = find(root, "cult:toasts:item:cult:toast:1");
        UiNode front = find(root, "cult:toasts:item:cult:toast:2");
        assertNotNull(stack);
        assertNotNull(back);
        assertNotNull(front);
        assertTrue(back.bounds().height() > front.bounds().height(),
                "back card stays taller than front card");
        float stackBottom = stack.bounds().y() + stack.bounds().height();
        assertEquals(stackBottom - 16f, back.bounds().y() + back.bounds().height(), 0.05f,
                "corner guard keeps taller back card above the front rounded bottom");
        assertEquals(stackBottom, front.bounds().y() + front.bounds().height(), 0.05f,
                "front card remains anchored to stack bottom");
        assertTrue(back.bounds().y() < front.bounds().y(),
                "back card peeks above the front card");
        UiNode title = find(root, "cult:toast:1:title");
        assertNotNull(title);
        assertTrue(title.bounds().y() + title.bounds().height() <= front.bounds().y() + 0.05f,
                "taller back card shows its title in the exposed band");
        assertFalse(back.style().clip(), "mixed-height back card is never clipped");
        assertEquals(0.5f, back.style().scale(), 0.0001f, "back card uses fixed layer scale floor");
        assertEquals(0.5f, front.style().scale(), 0.0001f, "front card shares fixed layer scale floor");
    }

    @Test
    void depthStackExpandsWithGapAndKeepsEnteringItemCollapsed() throws Exception {
        UiNode root = mount("""
                import { depthStack } from '../api/depth-stack.js';
                function card(key, height, progress) {
                  return { node: ui.panel({key, style:{width:200, height}, children:[]}), progress };
                }
                export function render() {
                  const collapsed = depthStack.create({key:'stack:collapsed', gap:12, peek:12,
                    style:{position:'absolute', left:20, top:20, width:200},
                    children:[card('c1', 90, 1), card('c2', 110, 1)]});
                  const expanded = depthStack.create({key:'stack:expanded', gap:12, peek:12, expanded:true,
                    style:{position:'absolute', left:240, top:20, width:200},
                    children:[card('e1', 90, 1), card('e2', 110, 1)]});
                  const entering = depthStack.create({key:'stack:entering', gap:12, peek:12,
                    style:{position:'absolute', left:460, top:20, width:200},
                    children:[card('n1', 90, 1), card('n2', 110, 0)]});
                  return ui.root({key:'root', style:{position:'absolute', left:0, top:0, width:720, height:400},
                    children:[collapsed, expanded, entering]});
                }
                """, 720, 400, fakeFont(), true);
        UiNode collapsed = find(root, "stack:collapsed");
        assertBounds(collapsed, 20, 20, 200, 122);
        assertBounds(find(root, "stack:collapsed:item:c1"), 20, 20, 200, 90);
        assertBounds(find(root, "stack:collapsed:item:c2"), 20, 32, 200, 110);
        UiNode expanded = find(root, "stack:expanded");
        assertBounds(expanded, 240, 20, 200, 212);
        assertBounds(find(root, "stack:expanded:item:e1"), 240, 20, 200, 90);
        assertBounds(find(root, "stack:expanded:item:e2"), 240, 122, 200, 110);
        UiNode entering = find(root, "stack:entering");
        assertBounds(entering, 460, 20, 200, 122);
        assertBounds(find(root, "stack:entering:item:n1"), 460, 20, 200, 90);
        assertBounds(find(root, "stack:entering:item:n2"), 460, 32, 200, 110);
    }

    @Test
    void haloEditableFieldsRenderSharedCaretAndSelectionGeometry() throws Exception {
        UiNode root = mount("""
                import { CultHaloInput, CultHaloTextarea, CultHaloSearch } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column', alignItems:'start',
                    width:760, height:420, padding:24, gap:20}, children:[
                    CultHaloInput.render({key:'input', width:420, value:'Hello world', focused:true,
                      onClick:'focus', caretOffset:40, selectionStart:10, selectionEnd:30, scrollOffset:5}),
                    CultHaloTextarea.render({key:'notes', width:420, rows:4, value:'Line one', focused:true,
                      onClick:'focus', caretOffset:20}),
                    CultHaloSearch.render({key:'search', width:560, value:'Frosted', focused:true,
                      onClick:'focus', onClear:'clear', caretOffset:30})
                  ]});
                }
                """, 760, 420, fakeFont(), true);

        UiNode input = find(root, "input");
        assertBounds(input, 24, 24, 420, 48);
        assertBounds(find(root, "input:selection"), 24 + 19, 24 + 12, 20, 24);
        assertBounds(find(root, "input:caret"), 24 + 37.5f, 24 + 12, 1.5f, 24);
        assertEquals(-5f, find(root, "input:value").props().number("textOffsetX", 0f), 0.001f);
        assertEquals("focus", input.events().get("click"));

        UiNode notes = find(root, "notes");
        assertBounds(notes, 24, 92, 420, 116);
        assertBounds(find(root, "notes:caret"), 24 + 34, 92 + 10, 1.5f, 24);
        assertNull(find(root, "notes:selection"));
        assertEquals("focus", notes.events().get("click"));

        UiNode search = find(root, "search");
        assertBounds(search, 24, 228, 560, 52);
        assertBounds(find(root, "search:caret"), 24 + 62 + 30, 228 + 14, 1.5f, 24);
        assertEquals("focus", find(root, "search:hit").events().get("click"));
        assertEquals("clear", find(root, "search:clear").events().get("click"));
    }

    @Test
    void cultExtrasMeasureAndStayInsideExtents() throws Exception {
        UiNode root = mount("""
                import {
                  CultBgAnimateButton, CultBorderBeamButton, CultBorderBeamCard, CultTextureButton,
                  CultCopyButton, CultGradientHeading, CultMinimalCard, CultTextureCard,
                } from '../api/kits/common/cult.js';
                export function render() {
                  return ui.column({key:'root', style:{display:'flex', flexDirection:'column',
                    alignItems:'start', width:760, height:2200, padding:24, gap:18}, children:[
                    ui.row({key:'extras:row', style:{display:'flex', flexDirection:'row', gap:12,
                      alignItems:'center', width:'fill'}, children:[
                      CultBgAnimateButton.render({key:'extras:bg', label:'Launch', gradient:'ocean'}),
                      CultBorderBeamButton.render({key:'extras:beam', label:'Continue'}),
                      CultTextureButton.render({key:'extras:texture', label:'Primary'}),
                      CultTextureButton.render({key:'extras:texture-icon', variant:'icon'}),
                    ]}),
                    ui.row({key:'extras:row2', style:{display:'flex', flexDirection:'row', gap:12,
                      alignItems:'center', width:'fill'}, children:[
                      CultCopyButton.render({key:'extras:copy', copied:false}),
                      CultCopyButton.render({key:'extras:copy-done', copied:true, variant:'outline'}),
                    ]}),
                    CultGradientHeading.render({key:'extras:heading', text:'Gradient heading', size:'lg'}),
                    CultBorderBeamCard.render({key:'extras:beam-card', width:360, title:'Featured',
                      description:'Beamed card copy.', content:'Card body.', footer:['Updated']}),
                    ui.row({key:'extras:cards', style:{display:'flex', flexDirection:'row', gap:20,
                      alignItems:'start', width:'fill'}, children:[
                      CultMinimalCard.render({key:'extras:minimal', width:300, title:'Minimal card',
                        description:'Quiet surface.', content:'Card content.'}),
                      CultTextureCard.render({key:'extras:texture-card', width:320, title:'Texture card',
                        description:'Layered borders.', content:'Card content.'}),
                    ]}),
                  ]});
                }
                """, 760, 2200, fakeFont(), true);

        UiNode bg = find(root, "extras:bg");
        assertNotNull(bg);
        assertEquals(36f, bg.bounds().height(), 0.05f);
        assertEquals(94.2f, bg.bounds().width(), 0.05f);
        assertBounds(find(root, "extras:bg:bg"), 24, 24, bg.bounds().width(), 36);
        assertEquals("rounded-conic-gradient", find(root, "extras:bg:bg").props().string("shape", ""));
        assertNotNull(find(root, "extras:bg:label"));

        UiNode beam = find(root, "extras:beam");
        assertNotNull(beam);
        assertEquals(36f, beam.bounds().height(), 0.05f);
        assertEquals("rounded-stroke-angular", find(root, "extras:beam:beam").props().string("shape", ""));
        assertBounds(find(root, "extras:beam:beam"), beam.bounds().x(), beam.bounds().y(),
                beam.bounds().width(), beam.bounds().height());

        UiNode texture = find(root, "extras:texture");
        assertNotNull(texture);
        assertEquals(36f, texture.bounds().height(), 0.05f);
        assertBounds(find(root, "extras:texture:inner"), texture.bounds().x() + 1, texture.bounds().y() + 1,
                texture.bounds().width() - 2, texture.bounds().height() - 2);
        UiNode textureIcon = find(root, "extras:texture-icon");
        assertNotNull(textureIcon);
        assertBounds(textureIcon, textureIcon.bounds().x(), textureIcon.bounds().y(), 36, 36);

        UiNode copy = find(root, "extras:copy");
        UiNode copyDone = find(root, "extras:copy-done");
        assertNotNull(copy);
        assertNotNull(copyDone);
        assertBounds(copy, copy.bounds().x(), copy.bounds().y(), 32, 32);
        assertBounds(copyDone, copyDone.bounds().x(), copyDone.bounds().y(), 32, 32);
        assertBounds(find(root, "extras:copy:icon"), copy.bounds().x() + 8, copy.bounds().y() + 8, 16, 16);
        assertEquals(1f, find(root, "extras:copy-done:icon:copy").style().scale(), 0.0001f);
        assertEquals(0.25f, find(root, "extras:copy-done:icon:check").style().scale(), 0.0001f);

        UiNode heading = find(root, "extras:heading");
        assertNotNull(heading);
        assertEquals(54f, heading.bounds().height(), 0.05f);
        assertEquals(true, heading.props().bool("textGradient", false));
        assertEquals("#FFA1A1A1", heading.props().string("gradientStartColor", ""));
        assertEquals("#FFEDEDED", heading.props().string("gradientEndColor", ""));

        UiNode beamCard = find(root, "extras:beam-card");
        assertNotNull(beamCard);
        assertEquals(360f, beamCard.bounds().width(), 0.05f);
        assertBounds(find(root, "extras:beam-card:beam"), beamCard.bounds().x(), beamCard.bounds().y(),
                360, beamCard.bounds().height());
        assertNotNull(find(root, "extras:beam-card:title"));
        assertNotNull(find(root, "extras:beam-card:description"));
        assertNotNull(find(root, "extras:beam-card:content"));
        assertNotNull(find(root, "extras:beam-card:footer:0"));

        UiNode minimal = find(root, "extras:minimal");
        UiNode textureCard = find(root, "extras:texture-card");
        assertNotNull(minimal);
        assertNotNull(textureCard);
        assertEquals(300f, minimal.bounds().width(), 0.05f);
        assertEquals(320f, textureCard.bounds().width(), 0.05f);
        assertBounds(find(root, "extras:minimal:bg"), minimal.bounds().x(), minimal.bounds().y(),
                300, minimal.bounds().height());
        assertBounds(find(root, "extras:texture-card:border:3"), textureCard.bounds().x() + 3,
                textureCard.bounds().y() + 3, 314, textureCard.bounds().height() - 6);
        assertNotNull(find(root, "extras:minimal:title"));
        assertNotNull(find(root, "extras:texture-card:title"));
        // Later rows stay below earlier rows and inside the explicit page extent.
        UiNode row2 = find(root, "extras:row2");
        assertTrue(row2.bounds().y() >= bg.bounds().y() + bg.bounds().height() + 18f - 0.05f);
        assertTrue(heading.bounds().y() >= row2.bounds().y() + row2.bounds().height() + 18f - 0.05f);
        assertTrue(beamCard.bounds().y() >= heading.bounds().y() + heading.bounds().height() + 18f - 0.05f);
        assertTrue(minimal.bounds().y() >= beamCard.bounds().y() + beamCard.bounds().height() + 18f - 0.05f);
    }

    @Test
    void haloGalleryPagesHaveNoOverlappingElements() throws Exception {
        String[][] pages = {
                {"actions", "cultg:btn:default", "cultg:btn:solid", "cultg:btn:loading",
                        "cultg:btn:disabled", "cultg:btn:icon", "cultg:btn:hover",
                        "cultg:card:full", "cultg:card:minimal"},
                {"controls", "cultg:bg:default", "cultg:bg:ocean", "cultg:bg:nebula",
                        "cultg:beam:default", "cultg:beam-card:featured",
                        "cultg:texture:primary", "cultg:copy:inline",
                        "cultg:heading:default", "cultg:minimal-card",
                        "cultg:texture-card"},
                {"effects", "cultg:metal:default", "cultg:metal:icon-sparkles",
                        "cultg:cutout:card", "cultg:cutout:hovered",
                        "cultg:compact:ridge", "cultg:compact:coast",
                        "cultg:grid:colorful", "cultg:grid:ocean",
                        "cultg:text-animate:replay",
                        "cultg:text:fadeIn", "cultg:text:rollIn"},
                {"forms", "cultg:input:value", "cultg:input:empty", "cultg:input:invalid",
                        "cultg:input:disabled", "cultg:textarea:value", "cultg:textarea:disabled",
                        "cultg:field:email"},
                {"color-picker", "cultg:color-picker:open", "cultg:color-picker:closed"},
                {"search", "cultg:search:field", "cultg:btn:search-run", "cultg:btn:search-fill",
                        "cultg:btn:search-clear"},
                {"dropzone", "cultg:dropzone", "cultg:btn:drop-pick", "cultg:btn:drop-drag",
                        "cultg:btn:drop-clear", "cultg:upload:active", "cultg:upload:done"},
                {"selection", "cultg:switch:notify", "cultg:switch:compact", "cultg:switch:solid",
                        "cultg:switch:disabled", "cultg:segmented:period", "cultg:toggle:view",
                        "cultg:segmented:solid"},
                {"display", "cultg:badge:count", "cultg:badge:live", "cultg:badge:new",
                        "cultg:badge:action", "cultg:badge:single", "cultg:badge:solid", "cultg:badge:ghost",
                        "cultg:progress:animated", "cultg:btn:reset-upload", "cultg:progress:determinate",
                        "cultg:progress:indeterminate", "cultg:progress:solid"},
                {"overlays", "cultg:btn:toast-default", "cultg:btn:toast-close", "cultg:btn:toast-success",
                        "cultg:btn:toast-error", "cultg:btn:toast-clear", "cultg:notice:primary",
                        "cultg:btn:notice-slide", "cultg:btn:notice-show", "cultg:btn:notice-hide",
                        "cultg:btn:notice-next"},
                {"navigation", "cultg:tabs:main", "cultg:tabs:pill"},
        };
        StringBuilder heightMismatches = new StringBuilder();
        for (String[] pageSpec : pages) {
            String pageName = pageSpec[0];
            for (float pageWidth : new float[]{480f, 720f, 1440f}) {
                float contentWidth = pageWidth - 56f;
                String entry = """
                        import { renderCultGallery } from '../api/kits/cult/gallery.js';
                        export function render() {
                          return ui.stack({key:'page', style:{width:%s, height:3400},
                            children: renderCultGallery({cultTab:'activity', fields:{
                              'cult-name':{value:'Ada Lovelace', display:'Ada Lovelace', focused:true,
                                caretOffset:60, selectionStart:0, selectionEnd:0},
                              'cult-search':{value:'Frosted', display:'Frosted', focused:true, caretOffset:42}
                            }}, %s, '%s')});
                        }
                        """.formatted(pageWidth, pageWidth, pageName);
                UiNode page = mount(entry, pageWidth, 3400, fakeFont(), true);
                UiNode[] nodes = new UiNode[pageSpec.length - 1];
                for (int i = 1; i < pageSpec.length; i++) {
                    String key = pageSpec[i];
                    nodes[i - 1] = find(page, key);
                    assertNotNull(nodes[i - 1], key + " at " + pageName + "@" + pageWidth);
                    var b = nodes[i - 1].bounds();
                    assertTrue(b.width() > 0 && b.height() > 0,
                            key + " has size at " + pageName + "@" + pageWidth);
                    assertTrue(b.x() >= -0.05f && b.x() + b.width() <= pageWidth + 0.05f,
                            key + " fits width at " + pageName + "@" + pageWidth);
                    var root = find(page, "cultg:" + pageName + ":page");
                    assertNotNull(root);
                    assertTrue(b.y() + b.height() <= root.bounds().y() + root.bounds().height() + 0.05f,
                            key + " fits page height at " + pageName + "@" + pageWidth);
                    assertChildrenInside(nodes[i - 1]);
                }
                for (int i = 0; i < nodes.length; i++) {
                    for (int j = i + 1; j < nodes.length; j++) {
                        var a = nodes[i].bounds();
                        var b = nodes[j].bounds();
                        boolean overlap = a.x() < b.x() + b.width() - 0.01f && b.x() < a.x() + a.width() - 0.01f
                                && a.y() < b.y() + b.height() - 0.01f && b.y() < a.y() + a.height() - 0.01f;
                        assertFalse(overlap, pageSpec[i + 1] + " overlaps " + pageSpec[j + 1]
                                + " at " + pageName + "@" + pageWidth);
                    }
                }
                UiNode root = find(page, "cultg:" + pageName + ":page");
                assertNotNull(root);
                UiNode footer = find(page, "cultg:" + pageName + ":footer");
                assertNotNull(footer);
                assertTrue(footer.bounds().y() + footer.bounds().height() <= root.bounds().y() + root.bounds().height(),
                        "footer fits at " + pageName + "@" + pageWidth);
                float desiredHeight = footer.bounds().y() + footer.bounds().height() + 28f - root.bounds().y();
                if (Math.abs(root.bounds().height() - desiredHeight) > 0.05f) {
                    heightMismatches.append(pageName).append('@').append(pageWidth)
                            .append(" needs ").append(desiredHeight).append("; ");
                }
            }
        }
        assertEquals("", heightMismatches.toString(), "gallery page heights must consume content");
    }

    @Test
    void haloGalleryStaysInsideExplicitExtentAcrossNarrowWidths() throws Exception {
        String[] pages = {"actions", "controls", "effects", "forms", "color-picker", "search", "dropzone", "selection", "display", "overlays", "navigation"};
        StringBuilder mismatches = new StringBuilder();
        for (String pageName : pages) {
            for (float pageWidth : new float[]{300f, 360f, 520f, 600f, 900f}) {
                String entry = """
                        import { renderCultGallery } from '../api/kits/cult/gallery.js';
                        export function render() {
                          return ui.stack({key:'page', style:{width:%s, height:3200},
                            children: renderCultGallery({cultTab:'activity', fields:{
                              'cult-name':{value:'Ada Lovelace', display:'Ada Lovelace', focused:true,
                                caretOffset:60}
                            }}, %s, '%s')});
                        }
                        """.formatted(pageWidth, pageWidth, pageName);
                UiNode page = mount(entry, pageWidth, 3200, fakeFont(), true);
                UiNode root = find(page, "cultg:" + pageName + ":page");
                UiNode footer = find(page, "cultg:" + pageName + ":footer");
                assertNotNull(root);
                assertNotNull(footer);
                float bottom = footer.bounds().y() + footer.bounds().height();
                float desired = bottom + 28f - root.bounds().y();
                if (bottom > root.bounds().y() + root.bounds().height()) {
                    mismatches.append(pageName).append('@').append(pageWidth)
                            .append(" needs ").append(desired).append("; ");
                }
            }
        }
        assertEquals("", mismatches.toString(), "narrow gallery pages fit explicit extent");
    }

    private static void assertChildrenInside(UiNode root) {
        var r = root.bounds();
        for (UiNode child : root.children()) {
            var b = child.bounds();
            if (child.style().absolute() || child.props().string("shape", "").equals("halo-glow")
                    || "shadow".equals(child.key())) continue;
            // Layers and shadows may extend to the 1px shell; flow content must stay within the root.
            if (b.x() < r.x() - 0.05f || b.y() < r.y() - 0.05f
                    || b.x() + b.width() > r.x() + r.width() + 0.05f
                    || b.y() + b.height() > r.y() + r.height() + 0.05f) {
                fail(child.key() + " spills outside " + root.key());
            }
            assertChildrenInside(child);
        }
    }

    private static final String InterFontFamily = "Inter";

    private static void assertBounds(UiNode node, float x, float y, float w, float h) {
        assertNotNull(node);
        assertEquals(x, node.bounds().x(), 0.03f, node.key() + " x");
        assertEquals(y, node.bounds().y(), 0.03f, node.key() + " y");
        assertEquals(w, node.bounds().width(), 0.03f, node.key() + " width");
        assertEquals(h, node.bounds().height(), 0.03f, node.key() + " height");
    }

    private static void assertOrdered(UiNode root, String first, String second) {
        UiNode a = find(root, first), b = find(root, second);
        assertNotNull(a);
        assertNotNull(b);
        assertTrue(b.bounds().y() >= a.bounds().y() + a.bounds().height() + 24f - 0.01f,
                first + " must end before " + second + " starts");
    }
}
