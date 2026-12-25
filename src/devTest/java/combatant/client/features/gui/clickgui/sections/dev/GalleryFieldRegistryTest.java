/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections.dev;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GalleryFieldRegistryTest {
    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> snapshots(UiComponentLabSection section) throws Exception {
        Method model = UiComponentLabSection.class.getDeclaredMethod("model");
        model.setAccessible(true);
        Map<String, Object> result = (Map<String, Object>) model.invoke(section);
        return (Map<String, Map<String, Object>>) result.get("fields");
    }

    @Test
    void everyGalleryInputSharesStandardSnapshotAndActionContract() throws Exception {
        UiComponentLabSection section = new UiComponentLabSection();
        Map<String, Map<String, Object>> fields = snapshots(section);
        assertEquals(List.of("catalog-search", "filled", "outlined", "search", "adobe-field",
                "adobe-search", "adobe-number", "adobe-combo", "adobe-color", "cult-name",
                "cult-filter", "cult-invalid", "cult-notes", "cult-email", "cult-search"),
                List.copyOf(fields.keySet()));
        for (Map.Entry<String, Map<String, Object>> entry : fields.entrySet()) {
            Map<String, Object> state = entry.getValue();
            for (String key : List.of("value", "display", "focused", "caretOffset",
                    "selectionStart", "selectionEnd", "hasSelection", "scrollOffset",
                    "compositionStart", "compositionWidth", "textWidth")) {
                assertTrue(state.containsKey(key), entry.getKey() + " missing " + key);
            }
            assertEquals(false, state.get("focused"), entry.getKey() + " starts unfocused");
        }
        assertEquals("Ada Lovelace", fields.get("cult-name").get("value"));
        assertEquals("not-an-email", fields.get("cult-invalid").get("value"));
        assertEquals("ada@", fields.get("cult-email").get("value"));
        assertEquals("#7B61FF", fields.get("adobe-color").get("value"));
        assertEquals(true, fields.get("cult-notes").get("value").toString().startsWith("A few lines"));

        UiRuntime runtime = new UiRuntime();
        try {
            Method register = UiComponentLabSection.class.getDeclaredMethod("registerActions", UiRuntime.class);
            register.setAccessible(true);
            register.invoke(section, runtime);
            var context = new UiActionContext(null, null, null);
            for (String id : fields.keySet()) {
                assertTrue(runtime.actions().dispatch("lab:input:focus:" + id, context),
                        "missing focus action for " + id);
                assertTrue(runtime.actions().dispatch("lab:input:clear:" + id, context),
                        "missing clear action for " + id);
            }
            assertEquals("", fields.get("cult-filter").get("value"));
            assertNotNull(fields.get("cult-search").get("display"));
        } finally {
            runtime.releaseDocument();
        }
    }
}
