/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.FilePathValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.config.values.SetValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.gui.adapter.config.ConfigBinding;
import combatant.client.features.gui.adapter.config.ConfigSettingType;
import combatant.client.features.gui.adapter.config.ConfigSettingTypes;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.setting.BindSetting;
import combatant.client.features.gui.domain.setting.BooleanSetting;
import combatant.client.features.gui.domain.setting.ChoiceSetting;
import combatant.client.features.gui.domain.setting.ColorListSetting;
import combatant.client.features.gui.domain.setting.ColorSetting;
import combatant.client.features.gui.domain.setting.CooldownRulesSetting;
import combatant.client.features.gui.domain.setting.FilePathSetting;
import combatant.client.features.gui.domain.setting.ItemListSetting;
import combatant.client.features.gui.domain.setting.NumberSetting;
import combatant.client.features.gui.domain.setting.OptionGroupSetting;
import combatant.client.features.gui.domain.setting.ProtocolHeuristicsSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.features.gui.domain.setting.TextListSetting;
import combatant.client.features.gui.domain.setting.TextSetting;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConfigSettingTypesTest {

    private static final GuiOwner OWNER = GuiOwner.module("testmodule");
    private static final List<ConfigSettingType> TYPES = ConfigSettingTypes.defaults();

    private static ConfigBinding binding(String id, SettingDef def, ConfigValue<?> value) {
        return new ConfigBinding(OWNER, def, value);
    }

    private static ConfigSettingType typeFor(SettingDef def, ConfigValue<?> value) {
        return TYPES.stream().filter(type -> type.supports(def, value)).findFirst().orElseThrow();
    }

    private static <S extends Setting> S readOne(String id, SettingDef def, ConfigValue<?> value, Class<S> type) {
        List<? extends Setting> settings = typeFor(def, value).read(binding(id, def, value));
        assertEquals(1, settings.size());
        return assertInstanceOf(type, settings.getFirst());
    }

    private static EditReceipt apply(SettingDef def, ConfigValue<?> value, Setting setting, SettingEdit edit) {
        return typeFor(def, value).apply(binding(setting.key().localId(), def, value), setting, edit);
    }

    @Test
    void booleanNumberAndChoiceAdaptersApplyTypedEdits() {
        BooleanValue bool = new BooleanValue("flag", false);
        SettingDef boolDef = SettingDef.bool("flag", bool);
        BooleanSetting booleanSetting = readOne("flag", boolDef, bool, BooleanSetting.class);
        assertFalse(booleanSetting.value());
        assertTrue(apply(boolDef, bool, booleanSetting, new BooleanSetting.Toggle(booleanSetting.key(), true)).isApplied());
        assertTrue(bool.get());

        NumberValue<Integer> number = new NumberValue<>("num", 5, 0, 10);
        SettingDef numberDef = SettingDef.number("num", number);
        NumberSetting numberSetting = readOne("num", numberDef, number, NumberSetting.class);
        assertEquals(5.0, numberSetting.value());
        assertTrue(numberSetting.integer());
        assertEquals(0.0, numberSetting.range().min());
        assertTrue(apply(numberDef, number, numberSetting, new NumberSetting.Set(numberSetting.key(), 20)).isApplied());
        assertEquals(10, number.get());

        ModeValue mode = new ModeValue("mode", "a", "a", "b");
        SettingDef modeDef = SettingDef.mode("mode", mode);
        ChoiceSetting choice = readOne("mode", modeDef, mode, ChoiceSetting.class);
        assertEquals("a", choice.selectedId());
        assertEquals(List.of("a", "b"), choice.options().stream().map(option -> option.id()).toList());
        assertTrue(apply(modeDef, mode, choice, new ChoiceSetting.Select(choice.key(), "b")).isApplied());
        assertEquals("b", mode.selectedId());
    }

    @Test
    void rainbowKeepsItsStaticFallbackAndAlphaWhenReopened() {
        RGBAColorValue rgba = new RGBAColorValue("rgba", "#80102030");
        var def = SettingDef.color(rgba);
        var color = readOne("rgba", def, rgba, ColorSetting.class);
        assertTrue(apply(def, rgba, color, new ColorSetting.SetArgb(color.key(), color.argb(), true)).isApplied());
        var reopened = readOne("rgba", def, rgba, ColorSetting.class);
        assertTrue(reopened.rainbow());
        assertEquals(0x80102030, reopened.argb());
        assertTrue(apply(def, rgba, reopened, new ColorSetting.SetArgb(color.key(), reopened.argb())).isApplied());
        assertFalse(rgba.isRainbow());
        assertEquals(0x80102030, rgba.getArgb());
    }

    @Test
    void colorTextAndListAdaptersKeepAlphaAndExtensions() {
        RGBAColorValue rgba = new RGBAColorValue("rgba", "#FF102030");
        SettingDef rgbaDef = SettingDef.color("rgba", rgba);
        ColorSetting color = readOne("rgba", rgbaDef, rgba, ColorSetting.class);
        assertTrue(color.alphaAllowed());
        assertEquals(0xFF102030, color.argb());
        assertTrue(apply(rgbaDef, rgba, color, new ColorSetting.SetArgb(color.key(), 0x80203040)).isApplied());
        assertEquals(0x80203040, rgba.getArgb());

        RGBColorValue rgb = new RGBColorValue("rgb", "#102030");
        SettingDef rgbDef = SettingDef.colorNoAlpha("rgb", rgb);
        ColorSetting noAlpha = readOne("rgb", rgbDef, rgb, ColorSetting.class);
        assertFalse(noAlpha.alphaAllowed());
        assertTrue(apply(rgbDef, rgb, noAlpha, new ColorSetting.SetArgb(noAlpha.key(), 0xFFAABBCC)).isApplied());
        assertEquals("#AABBCC", rgb.get());

        StringValue text = new StringValue("text", "old");
        SettingDef textDef = SettingDef.text("text", text);
        TextSetting textSetting = readOne("text", textDef, text, TextSetting.class);
        assertTrue(apply(textDef, text, textSetting, new TextSetting.SetText(textSetting.key(), "new")).isApplied());
        assertEquals("new", text.get());

        FilePathValue path = new FilePathValue("path", List.of("json", "cbcfg"));
        SettingDef pathDef = SettingDef.text("path", path);
        FilePathSetting pathSetting = readOne("path", pathDef, path, FilePathSetting.class);
        assertEquals(List.of("json", "cbcfg"), pathSetting.extensions());
        assertTrue(apply(pathDef, path, pathSetting, new FilePathSetting.SetPath(pathSetting.key(), "a/b.json")).isApplied());
        assertEquals("a/b.json", path.get());

        SetValue list = new SetValue("list", new LinkedHashSet<>(List.of("a")));
        SettingDef listDef = SettingDef.textList("list", list);
        TextListSetting textList = readOne("list", listDef, list, TextListSetting.class);
        assertEquals(List.of("a"), textList.values());
        assertTrue(apply(listDef, list, textList,
                new TextListSetting.SetEntries(textList.key(), List.of("a", "b"))).isApplied());
        assertEquals(Set.of("a", "b"), list.get());

        ItemIdSetValue items = new ItemIdSetValue("items", new LinkedHashSet<>(List.of("minecraft:stone")));
        SettingDef itemsDef = SettingDef.textList("items", items);
        ItemListSetting itemList = readOne("items", itemsDef, items, ItemListSetting.class);
        assertEquals(List.of("minecraft:stone"), itemList.entries());
        assertTrue(apply(itemsDef, items, itemList,
                new ItemListSetting.SetEntries(itemList.key(), List.of("minecraft:dirt"))).isApplied());
        assertEquals(Set.of("minecraft:dirt"), items.get());
    }

    @Test
    void bindGroupProtocolColorListAndCooldownAdaptersStayLocal() {
        KeyBindValue bind = new KeyBindValue("bind", "NONE");
        SettingDef bindDef = SettingDef.bind("bind", bind);
        BindSetting bindSetting = readOne("bind", bindDef, bind, BindSetting.class);
        assertEquals("NONE", bindSetting.serializedChord());
        assertTrue(apply(bindDef, bind, bindSetting,
                new BindSetting.SetChord(bindSetting.key(), "RIGHT_SHIFT")).isApplied());
        assertEquals("RIGHT_SHIFT", bind.serialized());
        assertFalse(apply(bindDef, bind, bindSetting,
                new BindSetting.SetChord(bindSetting.key(), "not a chord")).isApplied());

        BooleanGroupValue group = new BooleanGroupValue("group",
                List.of(BooleanGroupValue.Member.of("first", true), BooleanGroupValue.Member.of("second", false)));
        SettingDef groupDef = SettingDef.group("group", group);
        List<? extends Setting> groupRead = typeFor(groupDef, group).read(binding("group", groupDef, group));
        assertEquals(1, groupRead.size());
        OptionGroupSetting groupSetting = assertInstanceOf(OptionGroupSetting.class, groupRead.getFirst());
        assertEquals(2, groupSetting.options().size());
        assertTrue(groupSetting.options().getFirst().selected());
        assertTrue(apply(groupDef, group, groupSetting,
                new OptionGroupSetting.SetOption(groupSetting.key(), "first", false)).isApplied());
        assertFalse(group.get(group.members().getFirst()));

        BooleanGroupValue flags = new BooleanGroupValue("heur",
                List.of(BooleanGroupValue.Member.of("flag.a", true), BooleanGroupValue.Member.of("flag.b", false)));
        SettingDef heuristicDef = SettingDef.protocolHeuristics("heur", flags);
        ProtocolHeuristicsSetting heuristic = readOne("heur", heuristicDef, flags, ProtocolHeuristicsSetting.class);
        assertEquals(2, heuristic.flags().size());
        assertTrue(apply(heuristicDef, flags, heuristic,
                new ProtocolHeuristicsSetting.SetFlag(heuristic.key(), "flag.b", true)).isApplied());
        assertTrue(flags.get().effective(flags.members().get(1)));

        ColorListValue colors = new ColorListValue("colors",
                new LinkedHashSet<>(List.of("minecraft:stone")), new RGBAColorValue("fallback", "#FF102030"));
        SettingDef colorsDef = SettingDef.colorList("colors", colors, null);
        ColorListSetting colorList = readOne("colors", colorsDef, colors, ColorListSetting.class);
        assertTrue(colorList.alphaAllowed());
        assertInstanceOf(combatant.client.features.gui.domain.DataValue.ListValue.class, colorList.entries());
        assertFalse(apply(colorsDef, colors, colorList,
                new ColorListSetting.Replace(colorList.key(), colorList.entries())).isApplied());

        ItemCooldownRulesValue rules = new ItemCooldownRulesValue("rules", Map.of());
        SettingDef rulesDef = SettingDef.cooldownRules("rules", rules);
        CooldownRulesSetting cooldown = readOne("rules", rulesDef, rules, CooldownRulesSetting.class);
        assertInstanceOf(combatant.client.features.gui.domain.DataValue.ObjectValue.class, cooldown.rules());
        EditReceipt edit = apply(rulesDef, rules, cooldown,
                new CooldownRulesSetting.Replace(cooldown.key(), cooldown.rules()));
        assertFalse(edit.isApplied());
        assertTrue(edit.outcome() == combatant.client.features.gui.domain.EditOutcome.UNCHANGED
                || edit.outcome() == combatant.client.features.gui.domain.EditOutcome.INVALID);
    }
}
