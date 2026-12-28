/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.persist.AtomicFileStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Small JSON store for {@link SettingsUiState}. IO failures never propagate into the UI;
 * a missing or corrupt document yields defaults and a failed save returns false.
 */
public final class SettingsUiStateStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final AtomicFileStore.Validator JSON_OBJECT = bytes -> {
        try {
            JsonElement root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            return root != null && root.isJsonObject();
        } catch (RuntimeException invalid) {
            return false;
        }
    };

    private final Path file;

    public SettingsUiStateStore(Path file) {
        this.file = file;
    }

    public Path file() {
        return file;
    }

    public SettingsUiState load() {
        SettingsUiState state = new SettingsUiState();
        if (file == null) return state;
        try {
            AtomicFileStore.ReadResult result = AtomicFileStore.readRecovering(file, JSON_OBJECT);
            if (!result.found()) return state;
            JsonElement parsed = JsonParser.parseString(new String(result.bytes(), StandardCharsets.UTF_8));
            if (parsed == null || !parsed.isJsonObject()) return state;
            JsonObject root = parsed.getAsJsonObject();
            if (root.has("pinned") && root.get("pinned").isJsonArray()) {
                List<String> pinned = new ArrayList<>();
                JsonArray array = root.getAsJsonArray("pinned");
                for (JsonElement element : array) {
                    if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                        pinned.add(element.getAsString());
                    }
                }
                state.replacePinned(pinned);
            }
            if (root.has("previewCollapsed") && root.get("previewCollapsed").isJsonPrimitive()
                    && root.getAsJsonPrimitive("previewCollapsed").isBoolean()) {
                state.setPreviewCollapsed(root.get("previewCollapsed").getAsBoolean());
            }
        } catch (RuntimeException ignored) {
            // Corrupt or unreadable state must never break the settings screen.
        }
        return state;
    }

    public boolean save(SettingsUiState state) {
        if (file == null) return false;
        SettingsUiState snapshot = state == null ? new SettingsUiState() : state;
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray pinned = new JsonArray();
        for (String id : snapshot.pinnedSectionIds()) pinned.add(id);
        root.add("pinned", pinned);
        root.addProperty("previewCollapsed", snapshot.previewCollapsed());
        try {
            byte[] bytes = GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
            AtomicFileStore.write(file, bytes, JSON_OBJECT);
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }
}
