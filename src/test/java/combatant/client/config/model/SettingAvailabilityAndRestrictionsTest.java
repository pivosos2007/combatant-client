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
import static org.junit.jupiter.api.Assertions.assertThrows;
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

        assertEquals("value.restricted", value.blockingReason().code());
        BooleanSetting setting = new BooleanSetting("indep", value);
        assertFalse(setting.isEditable());
        assertFalse(setting.isAvailable());
        assertEquals("value.restricted", setting.getBlockingReason().code());
    }

    @Test
    void multipleAvailabilityRulesComposeInOrderAndBlankReasonsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Reason.of("   "));
        assertThrows(NullPointerException.class, () -> new Reason(null, List.of()));

        AtomicBoolean applicable = new AtomicBoolean(false);
        AtomicBoolean visible = new AtomicBoolean(true);
        BooleanValue value = new BooleanValue("layered", false)
                .visibleWhen(visible::get, Reason.of("custom.hidden"))
                .visibleWhen(() -> true, Reason.of("custom.hidden.later"))
                .applicableWhen(applicable::get, Reason.of("custom.inapplicable"))
                .unavailableWhen(() -> true, Reason.of("custom.unavailable.later"));
        SettingStatus status = value.status();
        assertTrue(status.visible());
        assertFalse(status.applicable());
        assertEquals("custom.inapplicable", status.inapplicableReason().code());
        assertEquals(SettingStatus.Health.OPERATIONAL, status.health());
        // Inapplicable settings remain editable so a preference can be prepared for later.
        assertEquals(MutationResult.Outcome.APPLIED, value.set(true).outcome());
        assertTrue(value.get());

        visible.set(false);
        SettingStatus hidden = value.status();
        assertFalse(hidden.visible());
        assertEquals("custom.hidden", hidden.hiddenReason().code());
    }

    @Test
    void throwingPredicatesAndReasonProvidersFailClosedWithReportedIncident() {
        BooleanValue throwingVisibility = new BooleanValue("vis_boom", false)
                .visibleWhen(() -> {
                    throw new IllegalStateException("vis down");
                }, Reason.of("custom.hidden"));
        try {
            SettingStatus status = throwingVisibility.status();
            assertFalse(status.visible());
            assertEquals("value.restriction_failed", status.hiddenReason().code());
            assertFalse(String.valueOf(status.hiddenReason().args().get(1)).isBlank());
            assertEquals(SettingStatus.Health.QUARANTINED, status.health());
        } finally {
            ErrorHandler.unregister(throwingVisibility);
        }

        BooleanValue throwingApplicability = new BooleanValue("app_boom", false)
                .unavailableWhen(() -> {
                    throw new IllegalStateException("app down");
                }, Reason.of("custom.unavailable"));
        try {
            SettingStatus status = throwingApplicability.status();
            assertFalse(status.applicable());
            assertEquals("value.restriction_failed", status.inapplicableReason().code());
            assertEquals(SettingStatus.Health.QUARANTINED, status.health());
        } finally {
            ErrorHandler.unregister(throwingApplicability);
        }

        BooleanValue throwingReason = new BooleanValue("reason_boom", false)
                .unavailableWhen(() -> true, () -> {
                    throw new IllegalStateException("reason down");
                });
        try {
            SettingStatus status = throwingReason.status();
            assertFalse(status.applicable());
            assertEquals("value.restriction_failed", status.inapplicableReason().code());
            assertEquals(SettingStatus.Health.QUARANTINED, status.health());
        } finally {
            ErrorHandler.unregister(throwingReason);
        }

        BooleanValue missingReason = new BooleanValue("missing_reason", false)
                .unavailableWhen(() -> true, () -> null);
        try {
            assertEquals("value.not_applicable", missingReason.status().inapplicableReason().code());
            assertFalse(missingReason.isAvailable());
        } finally {
            ErrorHandler.unregister(missingReason);
        }
    }

    @Test
    void suppliedRestrictionFallsBackWhenMissingAndReportsThrowingProvider() {
        Restriction missing = Restriction.supplied("missing", () -> null);
        assertEquals("value.restricted", missing.refuse().code());

        BooleanValue broken = new BooleanValue("supplied_fail", false)
                .restrict(Restriction.supplied("provider", () -> {
                    throw new IllegalStateException("provider down");
                }));
        try {
            Reason refusal = broken.editRefusalReason();
            assertEquals("value.restriction_failed", refusal.code());
            assertEquals("provider", refusal.args().get(0));
            assertFalse(String.valueOf(refusal.args().get(1)).isBlank());
            assertEquals(MutationResult.Outcome.PROHIBITED, broken.set(true).outcome());
            assertFalse(broken.get());
        } finally {
            ErrorHandler.unregister(broken);
        }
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
