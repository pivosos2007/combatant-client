/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import combatant.client.compat.seedcracker.SeedCrackerRuntime;
import combatant.client.compat.seedcracker.SeedSnapshot;
import combatant.client.compat.seedcracker.SeedSnapshots;
import combatant.client.config.subsystem.SeedCrackerConfig;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(id = "seed", aliases = {"seedcracker"},
        descriptionKey = "command.seed.description")
public final class SeedCommand implements ClientCommand {
    private static final List<String> LOCAL_SUBCOMMANDS = List.of("help", "status", "start", "stop", "reset", "set",
            "forget", "profile", "saved", "persist", "use", "config");
    private static final List<String> OPTIONS = List.of("offers", "autosave", "saved", "nativecommands", "overlay", "hashguard");
    private static final List<String> PROFILES = List.of("auto", "26.3", "26.2", "26.1", "1.21.11", "1.21.4", "1.20.4", "1.18.2", "1.16.5");

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("help"), ctx -> help()));
        root.then(executes(literal("status"), ctx -> CommandOutput.send(SeedCrackerRuntime.status())));
        root.then(executes(literal("start"), ctx -> SeedCrackerRuntime.start()));
        root.then(executes(literal("stop"), ctx -> SeedCrackerRuntime.stop()));
        root.then(executes(literal("reset"), ctx -> SeedCrackerRuntime.reset()));

        LiteralArgumentBuilder<CommandContext> set = literal("set");
        set.then(executes(argument("seed", CommandArguments.longValue()), this::setSeed));
        root.then(set);

        root.then(executes(literal("forget"), ctx -> forget()));
        root.then(executes(literal("saved"), ctx -> saved()));
        root.then(executes(literal("persist"), ctx -> persist()));

        LiteralArgumentBuilder<CommandContext> profile = literal("profile");
        profile = executes(profile, ctx -> profile(null));
        profile.then(executes(argument("version", CommandArguments.choice(PROFILES), CommandSuggestions.choices(PROFILES)),
                ctx -> profile(ctx.string("version"))));
        root.then(profile);

        LiteralArgumentBuilder<CommandContext> use = literal("use");
        use.then(executes(argument("value", CommandArguments.choice("on", "off"), CommandSuggestions.of("on", "off")),
                this::useSaved));
        root.then(use);

        RequiredArgumentBuilder<CommandContext, String> configValue = argument(
                "value", CommandArguments.choice("on", "off"), CommandSuggestions.of("on", "off"));
        configValue = executes(configValue, this::configure);
        RequiredArgumentBuilder<CommandContext, String> configOption = argument(
                "option", CommandArguments.choice(OPTIONS), CommandSuggestions.choices(OPTIONS));
        configOption.then(configValue);
        root.then(literal("config").then(configOption));

        for (String nativeName : nativeNames()) {
            root.then(nativeBranch(nativeName));
        }
        return executes(root, ctx -> CommandOutput.send(SeedCrackerRuntime.status()));
    }

    private static List<String> nativeNames() {
        LinkedHashSet<String> names = new LinkedHashSet<>(List.of(
                "cracker", "data", "finder", "render", "version", "gui", "database"));
        names.addAll(SeedCrackerRuntime.nativeCommands());
        names.removeAll(LOCAL_SUBCOMMANDS);
        return List.copyOf(names);
    }

    private static LiteralArgumentBuilder<CommandContext> nativeBranch(String name) {
        CommandSuggestions nativeSuggestions = (ctx, token) -> SeedCrackerRuntime.nativeSuggestions(ctx.args(), token);
        RequiredArgumentBuilder<CommandContext, String> arguments = executes(
                argument("arguments", CommandArguments.greedyString(), nativeSuggestions),
                ctx -> SeedCrackerRuntime.executeNative(ctx.args()));
        LiteralArgumentBuilder<CommandContext> branch = executes(literal(name),
                ctx -> SeedCrackerRuntime.executeNative(ctx.args()));
        branch.then(arguments);
        return branch;
    }

    private static void help() {
        CommandOutput.send("SeedCrackerX commands (via Combatant @seed):");
        CommandOutput.send("@seed cracker [ON|OFF|debug [ON|OFF]], @seed data <bits|clear|restore>, "
                + "@seed finder <type|category|reload> ..., @seed render outlines [OFF|ON|XRAY]");
        CommandOutput.send("@seed version <mc_version>, @seed gui, @seed database. "
                + "Combatant: @seed status|start|stop|reset|saved|persist|set|forget|profile|use|config.");
    }

    private void setSeed(CommandContext ctx) {
        long seed = ctx.longValue("seed");
        if (SeedSnapshots.save(seed, SeedSnapshot.Origin.MANUAL)) {
            CommandOutput.success("World seed saved to disk for the current server/dimension/profile: " + seed);
        } else {
            CommandOutput.error("Could not save seed: join a world and check the log.");
        }
    }

    private static void forget() {
        if (SeedSnapshots.forget()) CommandOutput.success("Saved seed cleared for this server/dimension/profile.");
        else CommandOutput.warning("No saved seed for this server/dimension/profile.");
    }

    private static void saved() {
        CommandOutput.send(SeedSnapshots.currentStored()
                .map(s -> "Seed " + s.worldSeed() + " (" + s.origin() + ") for " + s.server()
                        + ", dimension=" + s.dimension() + ", profile=" + s.worldgen()
                        + (SeedSnapshots.currentIsPersisted() ? " [on disk]" : " [session only; @seed persist to save]"))
                .orElse("No saved seed for this server/dimension/profile."));
    }

    private static void persist() {
        if (SeedSnapshots.persistCurrent()) CommandOutput.success("Current seed saved to disk for this server/dimension/profile.");
        else CommandOutput.warning("No seed to persist, or disk write failed. Check the log.");
    }

    private static void profile(String value) {
        if (value == null) {
            CommandOutput.send("Current worldgen profile: " + SeedCrackerConfig.get().worldgen()
                    + " for " + SeedCrackerConfig.get().contextDescription());
            return;
        }
        SeedCrackerConfig.get().setWorldgen(value);
        CommandOutput.success("World generation profile for current server/dimension: " + value + ".");
    }

    private void useSaved(CommandContext ctx) {
        String value = ctx.string("value");
        SeedCrackerConfig.get().setUseSaved("on".equals(value));
        CommandOutput.success("Saved seeds for modules: " + value);
    }

    private void configure(CommandContext ctx) {
        String option = ctx.string("option");
        String value = ctx.string("value");
        boolean enabled = "on".equals(value);
        SeedCrackerConfig cfg = SeedCrackerConfig.get();
        switch (option.toLowerCase(Locale.ROOT)) {
            case "offers" -> cfg.setOfferOnDemand(enabled);
            case "autosave" -> cfg.setSaveRecovered(enabled);
            case "saved" -> cfg.setUseSaved(enabled);
            case "nativecommands" -> {
                cfg.setHideNativeCommands(!enabled);
                CommandOutput.warning("Reconnect for native command registration changes to apply.");
            }
            case "overlay" -> cfg.setShowNativeOverlay(enabled);
            case "hashguard" -> {
                cfg.setIgnoreServerHash(enabled);
                CommandOutput.warning(enabled
                        ? "Hash guard enabled: server seed hash will not constrain cracking. Recollect observations after switching."
                        : "Hash guard disabled: reconnect to receive the original server seed hash again.");
            }
            default -> throw new IllegalStateException("Unreachable seed setting: " + option);
        }
        CommandOutput.success("SeedCracker setting " + option + " = " + value);
    }
}
