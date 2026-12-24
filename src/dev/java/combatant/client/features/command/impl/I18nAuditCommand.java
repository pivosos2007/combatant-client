/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.events.Events;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.gui.clickgui.settings.GroupSetting;
import combatant.client.features.gui.clickgui.settings.I18nPreflightCollectEvent;
import combatant.client.features.gui.clickgui.settings.ModeSetting;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.mainmenu.CombatantMainMenuScreen;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.util.screen.ClientScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;

/**
 * Dumps the translation-key fallback chain of every setting, option and module to JSON, so a
 * script can check en_us/ru_ru statically without launching the game once per language.
 *
 * <p>The chains come from the same {@link Setting} methods the GUI resolves labels with, which
 * is why this runs in the game instead of guessing keys from source. Start the client with
 * {@code -Dcombatant.i18n.audit=<file>} to write the report on the title screen and quit, or
 * run {@code @i18naudit <file>} in game.</p>
 */
@CommandInfo(
        id = "i18naudit",
        descriptionKey = "command.i18naudit.description"
)
public final class I18nAuditCommand implements ClientCommand {
    private static final String AUTO_PROPERTY = "combatant.i18n.audit";
    private static boolean autoRunDone;

    public I18nAuditCommand() {
        String target = System.getProperty(AUTO_PROPERTY);
        if (target == null || target.isBlank()) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // The main menu means resources, modules and HUD elements have all loaded.
            Screen screen = ClientScreen.current(client);
            if (autoRunDone || !(screen instanceof TitleScreen || screen instanceof CombatantMainMenuScreen)) return;
            autoRunDone = true;
            try {
                int entries = write(Path.of(target));
                System.out.println("[i18n-audit] wrote " + entries + " entries to " + target);
            } catch (Exception e) {
                System.out.println("[i18n-audit] failed: " + e);
            }
            client.stop();
        });
    }

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        return root.then(executes(argument("target", CommandArguments.string()), this::audit));
    }

    private void audit(CommandContext ctx) {
        String target = ctx.string("target");
        try {
            CommandOutput.success("i18n audit: " + write(Path.of(target)) + " entries -> " + target);
        } catch (Exception e) {
            CommandOutput.error("i18n audit failed: " + e.getMessage());
        }
    }

    private static int write(Path target) throws Exception {
        JsonArray settings = new JsonArray();
        I18nPreflightCollectEvent event = Events.BUS.post(new I18nPreflightCollectEvent("i18n audit"));
        for (I18nPreflightCollectEvent.Entry entry : event.entries()) {
            if (entry == null || entry.setting() == null) continue;
            settings.add(describe(entry.path(), entry.setting()));
        }

        JsonArray modules = new JsonArray();
        Field description = Module.class.getDeclaredField("description");
        description.setAccessible(true);
        for (Module module : ModuleManager.getModules()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", module.name());
            row.addProperty("descriptionKey", (String) description.get(module));
            modules.add(row);
        }

        JsonObject root = new JsonObject();
        root.add("modules", modules);
        root.add("settings", settings);
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(target, new GsonBuilder().setPrettyPrinting().create().toJson(root), StandardCharsets.UTF_8);
        return settings.size() + modules.size();
    }

    private static JsonObject describe(String path, Setting setting) throws Exception {
        JsonObject row = new JsonObject();
        row.addProperty("path", path);
        row.addProperty("id", setting.getId());
        row.addProperty("type", setting.getClass().getSimpleName());
        boolean nameEnabled = setting.text().isNameI18nEnabled();
        boolean optionsEnabled = setting.text().isOptionsI18nEnabled();
        row.addProperty("nameEnabled", nameEnabled);
        row.add("keys", array(setting.text().translationKeys()));

        JsonObject options = new JsonObject();
        if (optionsEnabled) {
            for (String option : optionIds(setting)) {
                options.add(option, array(setting.text().optionTranslationKeys(option)));
            }
        }
        row.add("options", options);
        return row;
    }

    private static Collection<String> optionIds(Setting setting) throws Exception {
        if (setting instanceof ModeSetting) {
            Method ids = ModeSetting.class.getDeclaredMethod("optionIds");
            ids.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<String> result = (List<String>) ids.invoke(setting);
            return result;
        }
        if (setting instanceof GroupSetting && setting.getConfigValue() instanceof OptionGroupValue group) {
            return group.options().stream().map(OptionGroupValue.OptionHandle::id).toList();
        }
        return List.of();
    }

    private static JsonArray array(List<String> values) {
        JsonArray out = new JsonArray();
        for (String value : values) {
            if (value != null && !value.isBlank()) out.add(value);
        }
        return out;
    }
}
