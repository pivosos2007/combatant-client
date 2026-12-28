/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Renderer3DTextureBindingsTest {
    @Test
    void defaultTextureBindingsReuseIdentifierBindingsAndMatchFreshBindings() {
        var renderer = new Renderer3D(null, null);
        Identifier fire = Identifier.fromNamespaceAndPath("combatant", "fire");
        Identifier fireEqual = Identifier.fromNamespaceAndPath("combatant", "fire");
        Identifier glow = Identifier.fromNamespaceAndPath("combatant", "glow");

        assertSame(Renderer3D.BatchBindings.none(), renderer.defaultTextureBindings(null));
        var fireBinding = renderer.defaultTextureBindings(fire);
        assertSame(fireBinding, renderer.defaultTextureBindings(fire));
        assertSame(fireBinding, renderer.defaultTextureBindings(fireEqual));
        var glowBinding = renderer.defaultTextureBindings(glow);
        assertNotSame(fireBinding, glowBinding);
        assertTrue(fireBinding.compatibleWith(Renderer3D.BatchBindings.none().withSampler("u_Texture", fire)));
        assertFalse(fireBinding.compatibleWith(glowBinding));
    }

    @Test
    void defaultTextureBindingCacheClearsAtBound() {
        var renderer = new Renderer3D(null, null);
        Identifier firstId = Identifier.fromNamespaceAndPath("combatant", "texture_0");
        var firstBinding = renderer.defaultTextureBindings(firstId);
        for (int index = 1; index < 128; index++) {
            renderer.defaultTextureBindings(
                    Identifier.fromNamespaceAndPath("combatant", "texture_" + index));
        }
        assertSame(firstBinding, renderer.defaultTextureBindings(firstId));
        renderer.defaultTextureBindings(Identifier.fromNamespaceAndPath("combatant", "texture_128"));
        assertNotSame(firstBinding, renderer.defaultTextureBindings(firstId));
    }
}
