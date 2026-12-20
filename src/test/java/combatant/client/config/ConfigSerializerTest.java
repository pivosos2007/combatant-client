/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.JsonObject;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.StringValue;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigSerializerTest {
    @Test
    void jsonReadUsesValidatedBackupWhenPrimaryIsInvalid(@org.junit.jupiter.api.io.TempDir Path dir)
            throws java.io.IOException {
        Path path = dir.resolve("module.json");
        assertNull(ConfigSerializer.readJsonObject(path));
        java.nio.file.Files.writeString(path, "[]");
        java.nio.file.Files.writeString(dir.resolve("module.json.bak"), "{\"value\":42}");
        assertEquals(42, ConfigSerializer.readJsonObject(path).get("value").getAsInt());
        assertEquals(42, ConfigSerializer.readJsonObject(path).get("value").getAsInt());
    }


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

    private static final class RejectingConfigValue extends ConfigValue<String> {
        RejectingConfigValue(String name, String def) {
            super(name, def);
        }

        @Override
        public Object toJson() {
            return value;
        }

        @Override
        public LoadResult fromJson(Object json) {
            if ("bad".equals(json)) {
                return LoadResult.invalid(Reason.of("test.invalid_value"));
            }
            return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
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
    void jsonInvalidValueOutcomeIsRejectedWhileValidValuesApply() {
        RejectingConfigValue reject = new RejectingConfigValue("reject", "default");
        StringValue intact = new StringValue("intact", "before");
        ConfigObject obj = () -> List.of(reject, intact);

        JsonObject json = new JsonObject();
        json.addProperty("reject", "bad");
        json.addProperty("intact", "after");
        ConfigSerializer.ApplyOutcome outcome =
                ConfigSerializer.applyJsonObjectOutcome(obj, json, Path.of("test.json"));

        assertTrue(outcome.rejected());
        assertEquals("default", reject.get());
        assertEquals("after", intact.get());
    }

    @Test
    void jsonValidValueOutcomeIsNotRejected() {
        RejectingConfigValue reject = new RejectingConfigValue("reject", "default");
        ConfigObject obj = () -> List.of(reject);

        JsonObject json = new JsonObject();
        json.addProperty("reject", "good");
        ConfigSerializer.ApplyOutcome outcome =
                ConfigSerializer.applyJsonObjectOutcome(obj, json, Path.of("test.json"));

        assertFalse(outcome.rejected());
        assertFalse(outcome.missing());
        assertEquals("good", reject.get());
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

    @Test
    void rejectedLoadOrFailedLegacyAliasNeverSchedulesDestructiveSave() {
        RejectingConfigValue reject = new RejectingConfigValue("newKey", "default");
        class AliasedRejectingConfig implements ConfigObject, ConfigValueAliasProvider {
            @Override public List<ConfigValue<?>> getConfigValues() { return List.of(reject); }
            @Override public List<String> getLegacyValueNames(String currentValueName) {
                return "newKey".equals(currentValueName) ? List.of("oldKey") : List.of();
            }
        }

        JsonObject json = new JsonObject();
        json.addProperty("oldKey", "bad");
        ConfigSerializer.ApplyOutcome outcome =
                ConfigSerializer.applyJsonObjectOutcome(new AliasedRejectingConfig(), json, Path.of("bad-alias.json"));

        assertTrue(outcome.rejected());
        assertFalse(outcome.usedLegacyAlias());
        assertFalse(outcome.shouldScheduleSave());
        assertEquals("default", reject.get());
    }
}
