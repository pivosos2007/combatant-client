/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.config.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConfigServerBindingsTest {
    @TempDir Path directory;

    @Test
    void replacesAssignmentForTheSameTargetAndPersistsExactlyOneEntry() throws Exception {
        var file = directory.resolve("server-bindings.properties");
        var bindings = new ConfigServerBindings(file);
        bindings.set(ConfigProfileType.MODULES, "first", "Example.org:25565");
        bindings.set(ConfigProfileType.MODULES, "second", "example.org.");
        bindings.set(ConfigProfileType.MODULES, "local-first", "local:example.org");
        bindings.set(ConfigProfileType.MODULES, "local-second", "local:example.org");
        bindings.reload();
        assertEquals(Map.of("example.org", "second", "local:example.org", "local-second"),
                bindings.bindingsFor(ConfigProfileType.MODULES));
        bindings.unbind(ConfigProfileType.MODULES, "example.org");
        bindings.reload();
        assertEquals(Map.of("local:example.org", "local-second"), bindings.bindingsFor(ConfigProfileType.MODULES));
    }

    @Test
    void reloadNormalizesAliasesWithoutDuplicatingTheCanonicalBinding() throws Exception {
        var file = directory.resolve("server-bindings.properties");
        Files.writeString(file, "modules|Example.org\\:25565=old\nmodules|example.org=current\n");
        var bindings = new ConfigServerBindings(file);
        assertEquals(Map.of("example.org", "current"), bindings.bindingsFor(ConfigProfileType.MODULES));
        bindings.set(ConfigProfileType.MODULES, "replacement", "EXAMPLE.ORG");
        bindings.reload();
        assertEquals(Map.of("example.org", "replacement"), bindings.bindingsFor(ConfigProfileType.MODULES));
    }

    @Test
    void setReplaceToggleAndUnbindRejectInvalidInputsWithoutCorruptingExistingBindings() throws Exception {
        var file = directory.resolve("server-bindings.properties");
        var bindings = new ConfigServerBindings(file);
        bindings.set(ConfigProfileType.MODULES, "valid-id", "example.org");

        assertThrows(NullPointerException.class, () -> bindings.set(null, "p", "example.org"));
        assertThrows(IllegalArgumentException.class, () -> bindings.set(ConfigProfileType.MODULES, null, "example.org"));
        assertThrows(IllegalArgumentException.class, () -> bindings.set(ConfigProfileType.MODULES, "  ", "example.org"));

        assertThrows(NullPointerException.class, () -> bindings.replace(null, "p", "example.org", "other.org"));
        assertThrows(IllegalArgumentException.class, () -> bindings.replace(ConfigProfileType.MODULES, null, "example.org", "other.org"));
        assertThrows(IllegalArgumentException.class, () -> bindings.replace(ConfigProfileType.MODULES, " ", "example.org", "other.org"));

        assertThrows(NullPointerException.class, () -> bindings.toggle(null, "p", "example.org"));
        assertThrows(IllegalArgumentException.class, () -> bindings.toggle(ConfigProfileType.MODULES, null, "example.org"));
        assertThrows(IllegalArgumentException.class, () -> bindings.toggle(ConfigProfileType.MODULES, "", "example.org"));

        assertThrows(NullPointerException.class, () -> bindings.unbind(null, "example.org"));

        bindings.set(ConfigProfileType.MODULES, "second-valid", "second.org");
        bindings.reload();
        assertEquals(Map.of("example.org", "valid-id", "second.org", "second-valid"),
                bindings.bindingsFor(ConfigProfileType.MODULES));
    }
}
