/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.SettingDef;
import combatant.client.config.model.Reason;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.SetValue;
import combatant.client.config.values.StringValue;
import combatant.client.util.combat.protocol.CombatProtocolHeuristicSource;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class SettingsPresentationStateTest {

    @Test
    void modelVisibilityAndAvailabilityApplyToAdapterBackedSettings() {
        AtomicBoolean visible = new AtomicBoolean(false);
        ItemCooldownRulesValue rules = new ItemCooldownRulesValue("cooldown_rules", Map.of());
        CooldownRulesSetting cooldown = (CooldownRulesSetting) SettingFactory.fromDef(null,
                SettingDef.cooldownRules("cooldown_rules", rules)
                        .visibleWhen(visible::get)
                        .unavailableWhen(() -> !visible.get(), Reason.of("value.not_applicable", "rules")));
        assertFalse(cooldown.isVisible());
        assertFalse(cooldown.getStatus().visible());
        assertFalse(cooldown.getStatus().canEdit());
        assertNotNull(cooldown.getStatus().blockingReason());
        visible.set(true);
        assertTrue(cooldown.isVisible());
        assertTrue(cooldown.getStatus().canEdit());

        FlagSetValue<CombatProtocolHeuristicSource> sources = new FlagSetValue<>(
                "protocol_heuristics", List.of(CombatProtocolHeuristicSource.values()));
        ProtocolHeuristicsSetting protocol = (ProtocolHeuristicsSetting) SettingFactory.fromDef(null,
                SettingDef.protocolHeuristics("protocol_heuristics", sources).visibleWhen(visible::get));
        visible.set(false);
        assertFalse(protocol.isVisible());
        visible.set(true);
        assertTrue(protocol.isVisible());
    }

    @Test
    void ruleEditorSyncDoesNotWriteIntermediateModelStates() throws Exception {
        ItemCooldownRulesValue.Rule initial = new ItemCooldownRulesValue.Rule(
                true, 30, 2, 10,
                ItemCooldownRulesValue.Scope.ALWAYS,
                ItemCooldownRulesValue.Trigger.TOTEM_POP,
                ItemCooldownRulesValue.UseBlockMode.WINDOW);
        ItemCooldownRulesValue rules = new ItemCooldownRulesValue(
                "cooldown_rules", Map.of("minecraft:ender_pearl", initial));
        CooldownRulesSetting setting = new CooldownRulesSetting("cooldown_rules", rules);

        long revision = rules.revision();
        Method editorFor = CooldownRulesSetting.class.getDeclaredMethod("editorFor", String.class);
        editorFor.setAccessible(true);
        Object editor = editorFor.invoke(setting, "minecraft:ender_pearl");
        Method syncFromRule = editor.getClass().getDeclaredMethod("syncFromRule");
        syncFromRule.setAccessible(true);
        syncFromRule.invoke(editor);

        assertEquals(revision, rules.revision());
        assertEquals(initial, rules.getRule("minecraft:ender_pearl"));
    }

    @Test
    void unavailableSettingsIgnoreSafeClicks() {
        AtomicBoolean available = new AtomicBoolean(false);
        BooleanValue value = new BooleanValue("probe", false)
                .unavailableWhen(() -> !available.get(), Reason.of("value.not_applicable", "probe"));
        ProbeSetting setting = new ProbeSetting(value);
        setting.mouseClickedSafely(0, 0, 0, 0, 0, 10);
        assertFalse(setting.clicked);
        available.set(true);
        setting.mouseClickedSafely(0, 0, 0, 0, 0, 10);
        assertTrue(setting.clicked);
    }

    @Test
    void widgetVisibilityContributesToStatusWithoutBlockingMutation() {
        BooleanValue value = new BooleanValue("visible_row", false);
        Setting setting = new Setting("visible_row", value) {
            @Override
            public void render(float x, float y, float width, float mouseX, float mouseY) {
            }

            @Override
            public void mouseClicked(double mx, double my, int button) {
            }

            @Override
            public float getHeight() {
                return 10f;
            }
        };
        setting.visibleWhen(() -> false);
        assertFalse(setting.isVisible());
        assertFalse(setting.getStatus().visible());
        assertEquals("value.hidden", setting.getStatus().hiddenReason().code());
        assertNull(setting.getBlockingReason());
    }

    @Test
    void refreshFromValueDropsStaleEditingState() {
        TextSetting text = new TextSetting("text", new StringValue("text", "loaded"));
        text.ui().editing = true;
        text.ui().editBuffer = "stale";
        text.ui().editCursor = 5;
        text.ui().editSelection.begin(0, 0);
        text.ui().editSelection.updateCaret(0, 5);
        text.refreshFromValue();
        assertFalse(text.ui().editing);
        assertEquals("", text.ui().editBuffer);
        assertEquals(0, text.ui().editCursor);
        assertFalse(text.ui().editSelection.hasRange());

        SliderSetting<Integer> slider = new SliderSetting<>("slider", new NumberValue<>("slider", 5, 0, 10));
        slider.ui().dragging = true;
        slider.ui().editing = true;
        slider.ui().editBuffer = "9";
        slider.refreshFromValue();
        assertFalse(slider.ui().dragging);
        assertFalse(slider.ui().editing);
        assertEquals("", slider.ui().editBuffer);

        ColorSetting color = new ColorSetting("color", new RGBAColorValue("color", "#FF112233"));
        color.ui().hexFocused = true;
        color.ui().sbFocused = true;
        color.ui().aRgbFocused = true;
        color.ui().hexBuffer = "FF445566";
        color.refreshFromValue();
        assertFalse(color.ui().hexFocused);
        assertFalse(color.ui().sbFocused);
        assertFalse(color.ui().aRgbFocused);
        assertEquals("", color.ui().hexBuffer);

        TextListSetting list = new TextListSetting("list", new SetValue("list", Set.of("a")));
        list.ui().editing = true;
        list.ui().editBuffer = "a";
        list.refreshFromValue();
        assertFalse(list.ui().editing);
        assertEquals("", list.ui().editBuffer);
    }

    private static final class ProbeSetting extends Setting {
        private boolean clicked;

        private ProbeSetting(ConfigValue<?> value) {
            super("probe", value);
        }

        @Override
        public void render(float x, float y, float width, float mouseX, float mouseY) {
        }

        @Override
        public void mouseClicked(double mx, double my, int button) {
            clicked = true;
        }

        @Override
        public float getHeight() {
            return 10f;
        }
    }
}
