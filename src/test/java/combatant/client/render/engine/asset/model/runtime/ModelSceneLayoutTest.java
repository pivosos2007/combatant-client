/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.asset.model.runtime;

import combatant.client.render.engine.asset.model.data.ModelAsset;
import combatant.client.render.engine.asset.obj.io.ObjAssetImporter;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class ModelSceneLayoutTest {
    @Test
    void placementCopyUsesCallerScratchWithoutAliasing() throws Exception {
        String obj = """
                v 0 0 0
                v 1 0 0
                v 0 1 0
                f 1 2 3
                """;
        ModelAsset asset = new ObjAssetImporter().load(
                Identifier.fromNamespaceAndPath("combatant", "copy_test.obj"),
                path -> new ByteArrayInputStream(obj.getBytes(StandardCharsets.UTF_8))
        );
        ModelSceneLayout layout = ModelSceneLayout.build(asset, 0);
        assertFalse(layout.primitives().isEmpty());
        ModelPrimitivePlacement placement = layout.primitives().getFirst();
        Matrix4f expected = placement.localToAsset();
        Matrix4f destination = new Matrix4f().scaling(2.0f);

        assertSame(destination, placement.copyLocalToAsset(destination));
        assertEquals(expected, destination);
        destination.translation(5.0f, 6.0f, 7.0f);
        assertEquals(expected, placement.localToAsset(),
                "mutating caller scratch must not alter the placement transform");
        assertThrows(IllegalArgumentException.class, () -> placement.copyLocalToAsset(null));
    }
}
