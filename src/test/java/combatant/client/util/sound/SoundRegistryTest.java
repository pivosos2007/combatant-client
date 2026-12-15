/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import combatant.client.features.gui.clickgui.sound.GuiSound;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SoundRegistryTest {
    @Test
    void discoveryScopeUsesDotBoundariesAndExactNames() {
        String[] scopes = {"a.b", "x.y.Sound"};
        assertTrue(SoundRegistry.matchesScope("a.b", scopes));
        assertTrue(SoundRegistry.matchesScope("a.b.Sound$Nested", scopes));
        assertTrue(SoundRegistry.matchesScope("x.y.Sound", scopes));
        assertTrue(SoundRegistry.matchesScope("x.y.Sound.Child", scopes));
        assertFalse(SoundRegistry.matchesScope("a.bc.Sound", scopes));
        assertFalse(SoundRegistry.matchesScope("x.y.Sound$Nested", scopes));
        assertFalse(SoundRegistry.matchesScope("x.y.Soundtrack", scopes));
        assertTrue(SoundRegistry.matchesScope("other.Sound", new String[0]));
    }

    @Test
    void catalogPathsNormalizeEdgesAndBackslashesIndependently() {
        assertEquals("audio/test/chime.wav", SoundRegistry.join("/audio\\test/", "//chime.wav//"));
        assertEquals("logical/sub/entry", SoundRegistry.join("/logical\\sub/", "entry"));
        assertEquals("entry", SoundRegistry.join(null, "/entry/"));
        assertEquals("audio", SoundRegistry.join("/audio/", "///"));
        assertEquals("audio//nested/entry", SoundRegistry.join("audio//nested", "entry"));
        assertEquals("", SoundRegistry.join(null, null));
    }

    @Test
    void generatedIndexDiscoversAnnotatedCatalog() {
        SoundRegistry registry = SoundRegistry.get();
        registry.discover("combatant.client.features.gui.clickgui.sound");

        Identifier id = Identifier.fromNamespaceAndPath("combatant", "gui/guiscroll");
        SoundDefinition definition = registry.find(id);
        assertNotNull(definition);
        assertEquals(Identifier.fromNamespaceAndPath("combatant", "sounds/gui/guiscroll.wav"),
                definition.resource());
        assertEquals(definition, GuiSound.SCROLL.soundDefinition());
    }

    @Test
    void discoversCatalogNestedInsideItsOwner() {
        SoundRegistry registry = SoundRegistry.get();
        registry.discover("combatant.client.features.gui.hud.draggable.impl");

        SoundDefinition definition = registry.find(
                Identifier.fromNamespaceAndPath("combatant", "notifications/enable_1")
        );
        assertNotNull(definition);
        assertEquals(Identifier.fromNamespaceAndPath("combatant", "sounds/enable/enable1.wav"),
                definition.resource());
    }
}
