/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.playermodel;

import combatant.client.render.engine.asset.model.ModelRuntimeAsset;
import combatant.client.render.engine.asset.model.io.ModelImporters;
import combatant.client.render.engine.asset.model.io.ModelResourceResolver;
import combatant.client.render.engine.asset.model.material.ModelMaterialBridge;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** The bundled default models must stay loadable with no external addon or resource pack. */
class PlayerModelDefaultsTest {
    private static final ModelResourceResolver SOURCE = id -> {
        var input = PlayerModelDefaultsTest.class.getResourceAsStream(
                "/assets/" + id.getNamespace() + "/" + id.getPath());
        if (input == null) throw new IOException("Missing bundled resource: " + id);
        return input;
    };

    @Test
    void bundledDefaultsLoadAndCompile() throws Exception {
        var entries = ModelCatalog.load(SOURCE, ModelCatalog.id("combatant:combatant/player_models/defaults.json"));
        assertFalse(entries.isEmpty(), "bundled player model catalog is empty");
        for (ModelCatalog.Entry entry : entries) {
            PlayerModels.validatePng(ModelCatalog.read(SOURCE, entry.texture()));
            PlayerModelProfile profile = PlayerModelProfile.load(SOURCE, entry.profile());
            var imported = ModelImporters.load(ModelCatalog.id(entry.model()), id -> SOURCE.open(
                    id.equals(ModelCatalog.id(entry.atlas())) ? ModelCatalog.id(entry.texture()) : id));
            var runtime = new ModelRuntimeAsset(imported, ModelMaterialBridge.build(imported));
            var surfaces = PlayerModelCompiler.compile(runtime, profile, entry.renderGroups());
            assertFalse(surfaces.isEmpty(), "no compiled surfaces for " + entry.id());
        }
    }
}
