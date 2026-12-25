/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EntityIconsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void bundledMobIconSheetHasExpectedDimensions() throws Exception {
        try (InputStream in = getClass().getResourceAsStream(
                "/assets/combatant/textures/hud/entities/mob_icons.png")) {
            assertNotNull(in);
            byte[] header = in.readNBytes(24);
            assertEquals(24, header.length);
            int width = ((header[16] & 0xFF) << 24) | ((header[17] & 0xFF) << 16)
                    | ((header[18] & 0xFF) << 8) | (header[19] & 0xFF);
            int height = ((header[20] & 0xFF) << 24) | ((header[21] & 0xFF) << 16)
                    | ((header[22] & 0xFF) << 8) | (header[23] & 0xFF);
            assertEquals(EntityIcons.SHEET_WIDTH, width);
            assertEquals(EntityIcons.SHEET_HEIGHT, height);
        }
    }

    @Test
    void vanillaMobsResolveToInBoundsCells() {
        EntityIcons.Uv zombie = EntityIcons.find(EntityTypes.ZOMBIE);
        assertNotNull(zombie);
        assertTrue(zombie.u0() >= 0.0 && zombie.u1() <= 1.0 && zombie.u0() < zombie.u1());
        assertTrue(zombie.v0() >= 0.0 && zombie.v1() <= 1.0 && zombie.v0() < zombie.v1());
        assertNotNull(EntityIcons.find(EntityTypes.CREEPER));
        assertNotNull(EntityIcons.find(EntityTypes.SILVERFISH));
        assertNotNull(EntityIcons.find(EntityTypes.COPPER_GOLEM));
        assertNotNull(EntityIcons.find(EntityTypes.CAMEL_HUSK));
        assertNotNull(EntityIcons.find(EntityTypes.PARCHED));
        assertNotNull(EntityIcons.find(EntityTypes.HAPPY_GHAST));
        assertNotNull(EntityIcons.find(EntityTypes.SULFUR_CUBE));
        assertNull(EntityIcons.find(EntityTypes.PLAYER));
    }
}
