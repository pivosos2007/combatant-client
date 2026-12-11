/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.JsonObject;
import combatant.client.config.model.LoadResult;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.StringValue;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigSerializerTest {

    private static final class ThrowingConfigValue extends ConfigValue<String> {
        ThrowingConfigValue(String name, String def) {
            super(name, def);
        }

        @Override
        public Object toJson() {
            return value;
        }

        @Override
        public LoadResult fromJson(Object json) {
            throw new IllegalStateException("corrupt value");
        }
    }

    @Test
    void perValueExceptionIsolationLoadsRemainingJsonAndJson5Values() {
        ThrowingConfigValue broken = new ThrowingConfigValue("broken", "default");
        StringValue intact = new StringValue("intact", "before");
        BooleanValue flag = new BooleanValue("flag", false);
        ConfigObject obj = () -> List.of(broken, intact, flag);

        JsonObject json = new JsonObject();
        json.addProperty("broken", "bad");
        json.addProperty("intact", "after-json");
        json.addProperty("flag", true);
        ConfigSerializer.applyJsonObject(obj, json, Path.of("test.json"));
        assertEquals("after-json", intact.get());
        assertTrue(flag.get());

        String json5 = """
                {
                  broken: 'bad',
                  intact: 'after-json5',
                  flag: false,
                }
                """;
        ConfigSerializer.applyJson5Text(obj, json5, Path.of("test.json5"));
        assertEquals("after-json5", intact.get());
        assertFalse(flag.get());
    }

    @Test
    void json5ExplicitNullFallsBackToLegacyAlias() {
        StringValue setting = new StringValue("newName", "default");
        class AliasedConfig implements ConfigObject, ConfigValueAliasProvider {
            @Override
            public List<ConfigValue<?>> getConfigValues() {
                return List.of(setting);
            }

            @Override
            public List<String> getLegacyValueNames(String currentValueName) {
                return "newName".equals(currentValueName) ? List.of("oldName") : List.of();
            }
        }

        String json5 = """
                {
                  newName: null,
                  oldName: 'migrated-value',
                }
                """;
        ConfigSerializer.applyJson5Text(new AliasedConfig(), json5, Path.of("alias.json5"));

        assertEquals("migrated-value", setting.get());
    }

    @Test
    void sanitizeConfigNameNeutralizesTraversalDotsAndWindowsDevices() {
        assertEquals("config", ConfigSerializer.sanitizeConfigName(".."));
        assertEquals("config", ConfigSerializer.sanitizeConfigName("."));
        assertEquals("foo", ConfigSerializer.sanitizeConfigName("foo."));
        assertEquals("_con", ConfigSerializer.sanitizeConfigName("CON"));
        assertEquals("_nul", ConfigSerializer.sanitizeConfigName("NUL"));
        assertEquals("_com1.json", ConfigSerializer.sanitizeConfigName("COM1.json"));
        assertEquals("my.config", ConfigSerializer.sanitizeConfigName("my.config"));
    }
}
