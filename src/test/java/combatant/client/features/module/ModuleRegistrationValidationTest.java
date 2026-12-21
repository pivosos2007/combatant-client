/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleRegistrationValidationTest {
    @ModuleInfo(id = "test_reg_alias_owner_module", displayName = "Test Alias Owner",
            category = ModuleCategory.MISC, aliases = {"test_reg_shared_alias"})
    private static final class AliasOwnerModule extends Module { }

    @ModuleInfo(id = "test_reg_alias_conflict_module", displayName = "Test Alias Conflict",
            category = ModuleCategory.MISC, aliases = {"TEST_REG_SHARED_ALIAS"})
    private static final class AliasConflictModule extends Module { }

    @ModuleInfo(id = "test_reg_shared_alias", displayName = "Test Id Alias Conflict", category = ModuleCategory.MISC)
    private static final class IdAliasConflictModule extends Module { }

    @ModuleInfo(id = "test_reg_duplicate_alias_module", displayName = "Test Duplicate Alias",
            category = ModuleCategory.MISC, aliases = {"first_alias", "FIRST_ALIAS"})
    private static final class DuplicateAliasModule extends Module { }

    @ModuleInfo(id = "test_reg_alias_same_id_module", displayName = "Test Alias Same As Id",
            category = ModuleCategory.MISC, aliases = {"test_reg_alias_same_id_module"})
    private static final class AliasSameAsIdModule extends Module { }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModuleRegistrationValidationTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModuleRegistrationValidationTest cleanup");
    }

    @Test
    void constructorRejectsInvalidAliasMetadataBeforeBinding() {
        assertThrows(IllegalArgumentException.class, DuplicateAliasModule::new);
        assertThrows(IllegalArgumentException.class, AliasSameAsIdModule::new);
    }

    @Test
    void registrationRejectsAliasAndIdConflictsWithoutPartialStateOrBindings() {
        AliasOwnerModule owner = new AliasOwnerModule();
        ModuleManager.register(owner);
        assertSame(owner, ModuleManager.get(AliasOwnerModule.class));
        int registeredBefore = ModuleManager.registeredCount();

        AliasConflictModule aliasConflict = new AliasConflictModule();
        IdAliasConflictModule idConflict = new IdAliasConflictModule();
        ModuleManager.register(aliasConflict);
        ModuleManager.register(idConflict);

        assertEquals(registeredBefore, ModuleManager.registeredCount());
        assertNull(ModuleManager.get(AliasConflictModule.class));
        assertNull(ModuleManager.get(IdAliasConflictModule.class));
        assertFalse(aliasConflict.toggleBind().isAttached());
        assertFalse(idConflict.toggleBind().isAttached());
        assertTrue(aliasConflict.toggleBind().value().disposed());
        assertTrue(idConflict.toggleBind().value().disposed());
        assertSame(owner, ModuleManager.get(AliasOwnerModule.class));
        assertTrue(owner.toggleBind().isAttached());
    }
}
