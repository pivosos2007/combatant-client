/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class SettingGroupTest {

    private enum Mode { FAST, SAFE }

    private static final class TestOwner implements SettingOwner {
        private final String name;
        TestOwner(String name) { this.name = name; }
        @Override public String name() { return name; }
        @Override public void saveConfig() { }
    }

    @Test
    void heterogeneousGroupReusesNormalDeclarationsAndOneOwner() throws Exception {
        AtomicBoolean locked = new AtomicBoolean(false);
        AtomicBoolean applicable = new AtomicBoolean(true);
        BooleanValue enabled = new BooleanValue("enabled", false);
        NumberValue<Integer> amount = new NumberValue<>("amount", 2, 1, 10)
                .visibleWhen(enabled::get)
                .editableWhen(locked::get, Reason.of("value.locked", "amount"))
                .applicableWhen(applicable::get, Reason.of("value.not_applicable", "amount"));
        EnumValue<Mode> mode = new EnumValue<>("mode", Mode.SAFE, Mode.class);

        SettingGroup.SettingMember enabledMember =
                SettingGroup.setting("enabled", SettingDef.bool("enabled", enabled));
        SettingGroup.SettingMember amountMember =
                SettingGroup.setting("amount", SettingDef.number("amount", amount));
        SettingGroup.SettingMember modeMember =
                SettingGroup.setting("mode", SettingDef.mode("mode", mode));
        SettingGroup nested = SettingGroup.of("behavior", modeMember);
        SettingGroup group = SettingGroup.of("advanced", enabledMember, amountMember,
                SettingGroup.group("behavior", nested));

        assertSame(enabled, group.values().get(0));
        assertSame(amount, group.values().get(1));
        assertSame(mode, group.values().get(2));
        assertSame(enabledMember.definition(), group.definitions().get(0));
        assertSame(amountMember.definition(), group.definitions().get(1));
        assertSame(modeMember.definition(), group.definitions().get(2));
        assertEquals("advanced", group.id());
        assertEquals(List.of("enabled", "amount", "behavior"), group.members().stream().map(SettingGroup.Member::id).toList());

        TestOwner owner = new TestOwner("group-test");
        group.attachOwner(owner);
        for (var value : group.values()) assertSame(owner, value.owner());

        assertFalse(enabled.get());
        assertFalse(amount.isVisible());
        assertEquals(MutationResult.Outcome.APPLIED, amount.set(3).outcome(),
                "hiding alone does not prohibit mutation");
        assertEquals(3, amount.get());

        assertTrue(enabled.set(true).isApplied());
        assertTrue(amount.isVisible());
        locked.set(true);
        MutationResult blocked = amount.set(4);
        assertEquals(MutationResult.Outcome.PROHIBITED, blocked.outcome());
        assertEquals("value.locked", blocked.reason().code());
        assertEquals(3, amount.get());
        locked.set(false);
        assertTrue(amount.set(4).isApplied());
        assertEquals(4, amount.get());

        applicable.set(false);
        assertFalse(amount.isApplicable());
        assertEquals("value.not_applicable", amount.status().blockingReason().code());
        assertTrue(amount.set(5).isApplied(), "applicability and editability are independent");
        assertEquals(5, amount.get());

        List<Long> groupNotifications = new ArrayList<>();
        try (AutoCloseable ignored = group.subscribe(groupNotifications::add)) {
            assertTrue(enabled.set(false).isApplied());
            assertTrue(enabled.set(true).isApplied());
            MutationResult unchanged = enabled.set(true);
            assertEquals(MutationResult.Outcome.UNCHANGED, unchanged.outcome());
            assertTrue(mode.select("fast").isApplied());
            assertEquals(List.of(1L, 2L, 3L), groupNotifications);
        }
        assertTrue(enabled.set(false).isApplied());
        assertEquals(3, groupNotifications.size());
    }

    @Test
    void duplicateAndBlankMemberIdsAreRejectedAtDeclaration() {
        BooleanValue enabled = new BooleanValue("enabled", false);
        SettingDef def = SettingDef.bool("enabled", enabled);
        assertThrows(IllegalArgumentException.class,
                () -> SettingGroup.of("duplicate",
                        SettingGroup.setting("enabled", def),
                        SettingGroup.setting("enabled", SettingDef.bool("other", new BooleanValue("other", false)))));
        assertThrows(IllegalArgumentException.class,
                () -> SettingGroup.of("blank", SettingGroup.setting(" ", def)));
        assertThrows(IllegalArgumentException.class,
                () -> SettingGroup.of(" ", SettingGroup.setting("enabled", def)));
        SettingGroup nested = SettingGroup.of("nested", SettingGroup.setting("enabled", def));
        assertThrows(IllegalArgumentException.class,
                () -> SettingGroup.of("parent", SettingGroup.setting("enabled", def),
                        SettingGroup.group("child", nested)));
    }
}
