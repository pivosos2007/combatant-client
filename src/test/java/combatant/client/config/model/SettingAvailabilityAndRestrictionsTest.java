/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.values.BooleanValue;
import combatant.client.features.gui.clickgui.settings.BooleanSetting;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingAvailabilityAndRestrictionsTest {

    @Test
    void visibilityEditabilityApplicabilityAndHealthRemainIndependent() {
        AtomicBoolean visible = new AtomicBoolean(false);
        AtomicBoolean blocked = new AtomicBoolean(true);
        AtomicBoolean applicable = new AtomicBoolean(true);

        BooleanValue value = new BooleanValue("indep", false)
                .visibleWhen(visible::get, Reason.of("value.hidden", "indep"))
                .editableWhen(blocked::get, Reason.of("value.restricted", "indep"))
                .applicableWhen(applicable::get, Reason.of("value.not_applicable", "indep"));

        SettingStatus status = value.status();
        assertFalse(status.visible());
        assertTrue(status.applicable());
        assertFalse(status.editable());
        assertEquals(SettingStatus.Health.OPERATIONAL, status.health());
        assertFalse(status.canEdit());
        assertEquals("value.restricted", status.blockingReason().code());

        // Edit refusal is exposed via ConfigValue.unavailableReason() and Setting.getUnavailableReason()
        assertEquals("value.restricted", value.unavailableReason());
        BooleanSetting setting = new BooleanSetting("indep", value);
        assertFalse(setting.isEditable());
        assertFalse(setting.getUnavailableReason().isEmpty());
    }

    @Test
    void restrictionComposeIsDeterministicAndFailClosedOnMissingOrThrowingSupplier() {
        Restriction nullReason = Restriction.when("null_supplier", () -> true, () -> null);
        assertEquals("value.restricted", nullReason.refuse().code());

        Restriction throwing = new Restriction() {
            @Override public String id() { return "exploding"; }
            @Override public Reason refuse() { throw new IllegalStateException("predicate crashed"); }
        };
        Restriction second = Restriction.when("second", () -> true, Reason.of("custom.second"));

        Restriction composed = Restriction.compose("group", List.of(throwing, second));
        Reason refused = composed.refuse();
        assertNotNull(refused);
        assertEquals("value.restriction_failed", refused.code());

        Restriction ordered = Restriction.compose("ordered", List.of(
                Restriction.when("first", () -> false, Reason.of("custom.first")),
                second
        ));
        assertEquals("custom.second", ordered.refuse().code());
    }

    @Test
    void enAndRuLangFilesContainAllValueReasonKeysWithMatchingPlaceholders() throws IOException {
        JsonObject en = JsonParser.parseString(
                Files.readString(Path.of("src/main/resources/assets/combatant/lang/en_us.json"), StandardCharsets.UTF_8)
        ).getAsJsonObject();
        JsonObject ru = JsonParser.parseString(
                Files.readString(Path.of("src/main/resources/assets/combatant/lang/ru_ru.json"), StandardCharsets.UTF_8)
        ).getAsJsonObject();

        List<String> keys = List.of(
                "value.disposed",
                "value.invalid",
                "value.restricted",
                "value.restriction_failed",
                "value.not_applicable",
                "value.hidden",
                "value.unhealthy",
                "value.failed",
                "value.observer_failed",
                "value.wrong_thread",
                "value.unknown_member",
                "value.option_unknown"
        );
        for (String key : keys) {
            assertTrue(en.has(key), "Missing EN key: " + key);
            assertTrue(ru.has(key), "Missing RU key: " + key);
            int enPlaceholders = countPlaceholders(en.get(key).getAsString());
            int ruPlaceholders = countPlaceholders(ru.get(key).getAsString());
            assertEquals(enPlaceholders, ruPlaceholders, "Placeholder mismatch for " + key);
        }
    }

    private static int countPlaceholders(String text) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf("%s", idx)) >= 0) {
            count++;
            idx += 2;
        }
        return count;
    }
}
