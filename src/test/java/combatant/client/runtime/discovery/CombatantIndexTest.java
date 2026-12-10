/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.discovery;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CombatantIndexTest {
    @Test
    void containsTopLevelAndNestedBuiltinComponents() {
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.MODULE)
                .contains("combatant.client.features.module.modules.visuals.Zoom"));
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.SOUND)
                .contains("combatant.client.features.gui.hud.draggable.impl.HudNotifier$NotificationSound"));
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.ASSET_HOOK)
                .contains("combatant.client.util.sound.SoundSystem"));
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.CONFIG)
                .contains("combatant.client.features.relations.PlayerRelations"));
    }

    @Test
    void packageFilterDoesNotLeakOtherComponentPackages() {
        assertTrue(CombatantIndex.classNames(
                        CombatantIndex.Kind.COMMAND,
                        "combatant.client.features.command.impl"
                ).stream()
                .allMatch(name -> name.startsWith("combatant.client.features.command.impl.")));
    }

    @Test
    void parseIndexSkipsMalformedUnknownAndBlankLinesWithoutAborting() throws IOException {
        String content = """
                # header comment
                
                MODULE\tcombatant.client.FirstModule
                UNKNOWN_FUTURE_KIND\tcombatant.client.FutureThing
                MALFORMED_NO_TAB
                \tmissing.kind
                MODULE\t   
                COMMAND\t  combatant.client.TrimmedCommand  
                  # indented comment
                MODULE\tcombatant.client.SecondModule
                """;
        EnumMap<CombatantIndex.Kind, Set<String>> collected = new EnumMap<>(CombatantIndex.Kind.class);
        CombatantIndex.parseIndex(new BufferedReader(new StringReader(content)), collected, "test.idx");

        assertEquals(List.of("combatant.client.FirstModule", "combatant.client.SecondModule"),
                List.copyOf(collected.get(CombatantIndex.Kind.MODULE)));
        assertEquals(List.of("combatant.client.TrimmedCommand"),
                List.copyOf(collected.get(CombatantIndex.Kind.COMMAND)));
        assertEquals(Set.of(CombatantIndex.Kind.MODULE, CombatantIndex.Kind.COMMAND), collected.keySet());
    }
}
