/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import combatant.client.automation.compat.litematica.LitematicaCompat;
import combatant.client.automation.compat.litematica.LitematicaWorkspace;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;
import combatant.client.features.gui.schematic.SchematicActions;
import combatant.client.util.schematic.LayerStats;
import combatant.client.util.schematic.Schematic;
import combatant.client.util.schematic.SchematicLibrary;
import combatant.client.util.schematic.SchematicMaterials;
import combatant.client.util.schematic.SchematicState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.List;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "schematic",
        aliases = {"schem", "litematic", "build"},
        descriptionKey = "command.schematic.description"
)
public final class SchematicCommand implements ClientCommand {
    private static final int MATERIAL_LINES = 12;

    private record LayerTarget(Integer layer, int step) {
    }

    private static final ArgumentType<LayerTarget> LAYER_TARGET = new ArgumentType<>() {
        @Override
        public LayerTarget parse(StringReader reader) throws CommandSyntaxException {
            String raw = reader.getRemaining();
            reader.setCursor(reader.getTotalLength());
            String value = raw.trim();
            return switch (value.toLowerCase(java.util.Locale.ROOT)) {
                case "up", "+" -> new LayerTarget(null, 1);
                case "down", "-" -> new LayerTarget(null, -1);
                default -> {
                    try {
                        yield new LayerTarget(Integer.parseInt(value), 0);
                    } catch (NumberFormatException failure) {
                        throw CommandArguments.error("Not a layer number: " + value);
                    }
                }
            };
        }
    };

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("menu"), ctx -> menu()));
        root.then(executes(literal("gui"), ctx -> menu()));
        root.then(executes(literal("open"), ctx -> menu()));

        CommandSuggestions schematics = (ctx, token) -> {
            if (ctx.args().size() > 1) return List.of();
            return CommandSuggestions.matching(token, SchematicLibrary.INSTANCE.fileNames());
        };
        LiteralArgumentBuilder<CommandContext> load = literal("load");
        load.then(executes(argument("name", CommandArguments.greedyString(), schematics), this::load));
        root.then(load);

        LiteralArgumentBuilder<CommandContext> origin = literal("origin");
        RequiredArgumentBuilder<CommandContext, String> originMode =
                executes(argument("mode", CommandArguments.string(), CommandSuggestions.of("here", "look")), this::origin);
        origin = executes(origin, this::origin);
        origin.then(originMode);
        root.then(origin);

        RequiredArgumentBuilder<CommandContext, LayerTarget> layerTarget =
                executes(argument("target", LAYER_TARGET, CommandSuggestions.of("up", "down")), this::applyLayer);
        LiteralArgumentBuilder<CommandContext> layer = executes(literal("layer"), ctx -> showLayer());
        layer.then(layerTarget);
        root.then(layer);

        root.then(executes(literal("materials"), ctx -> materials()));
        root.then(executes(literal("mats"), ctx -> materials()));

        LiteralArgumentBuilder<CommandContext> supply = literal("supply");
        supply = executes(supply, ctx -> supply(ctx));
        supply.then(executes(argument("action", CommandArguments.choice("clear", "off")), this::supply));
        root.then(supply);
        LiteralArgumentBuilder<CommandContext> chest = literal("chest");
        chest = executes(chest, ctx -> supply(ctx));
        chest.then(executes(argument("action", CommandArguments.choice("clear", "off")), this::supply));
        root.then(chest);

        root.then(executes(literal("unload"), ctx -> unload()));
        root.then(executes(literal("clear"), ctx -> unload()));
        return executes(root, ctx -> menu());
    }

    private boolean requireAvailable() {
        if (LitematicaCompat.isAvailable()) return true;
        CommandOutput.warning("Schematics requires the optional Litematica mod");
        return false;
    }

    private void menu() {
        if (!requireAvailable()) return;
        SchematicActions.openMenu();
    }

    private void load(CommandContext ctx) {
        if (!requireAvailable()) return;
        String name = ctx.string("name");
        Path path = SchematicLibrary.INSTANCE.resolve(name);
        if (path == null) {
            CommandOutput.error("No schematic named '" + name + "' in " + SchematicLibrary.INSTANCE.directory());
            return;
        }
        CommandOutput.send("Loading " + path.getFileName() + "...");
        SchematicActions.load(path);
    }

    private void origin(CommandContext ctx) {
        if (!requireAvailable()) return;
        String mode = ctx.string("mode");
        LitematicaWorkspace bridge = LitematicaCompat.workspace();
        if (bridge == null || bridge.placements().stream().noneMatch(LitematicaWorkspace.Placement::selected)) {
            CommandOutput.error("Select a Litematica placement first");
            return;
        }
        boolean looked = mode != null && (mode.equalsIgnoreCase("look") || mode.equalsIgnoreCase("looked"));
        boolean ok = looked ? SchematicActions.setOriginLooked() : SchematicActions.setOriginHere();
        if (!ok) {
            CommandOutput.error(looked ? "Look at a block first" : "Not in a world");
            return;
        }
        BlockPos origin = bridge.placements().stream().filter(LitematicaWorkspace.Placement::selected)
                .findFirst().orElseThrow().origin();
        CommandOutput.success("Origin set to " + origin.getX() + " " + origin.getY() + " " + origin.getZ());
    }

    private void showLayer() {
        if (!requireAvailable()) return;
        SchematicState state = SchematicState.INSTANCE;
        if (!state.hasSchematic()) {
            CommandOutput.error("Load a schematic first");
            return;
        }
        CommandOutput.send("Layer " + (state.layer() + 1) + " / " + state.layerCount());
    }

    private void applyLayer(CommandContext ctx) {
        if (!requireAvailable()) return;
        SchematicState state = SchematicState.INSTANCE;
        if (!state.hasSchematic()) {
            CommandOutput.error("Load a schematic first");
            return;
        }
        LayerTarget target = ctx.argument("target", LayerTarget.class);
        if (target.step() != 0) state.stepLayer(target.step());
        else state.setLayer(target.layer() - 1);
        CommandOutput.success("Layer " + (state.layer() + 1) + " / " + state.layerCount());
    }

    private void supply(CommandContext ctx) {
        if (!requireAvailable()) return;
        String action = ctx.string("action");
        if (action != null) {
            combatant.client.features.module.modules.player.schematic.SupplyPoint.INSTANCE.clear();
            CommandOutput.success("Supply chest cleared");
            return;
        }
        var res = combatant.client.features.module.modules.player.schematic.SupplyPoint.INSTANCE.markLooked();
        switch (res) {
            case SET -> {
                BlockPos p = combatant.client.features.module.modules.player.schematic.SupplyPoint.INSTANCE.pos();
                CommandOutput.success("Supply container set to " + p.getX() + " " + p.getY() + " " + p.getZ());
            }
            case NOT_LOOKING -> CommandOutput.error("Look at a chest, barrel or shulker box first");
            case NOT_CONTAINER -> CommandOutput.error("That block is not a storage container");
            case NO_WORLD -> CommandOutput.error("Not in a world");
        }
    }

    private void unload() {
        if (!requireAvailable()) return;
        SchematicActions.unload();
        CommandOutput.success("Schematic unloaded");
    }

    private void materials() {
        if (!requireAvailable()) return;
        SchematicState state = SchematicState.INSTANCE;
        Schematic schematic = state.schematic();
        LayerStats stats = state.stats();
        if (schematic == null || stats == null) {
            CommandOutput.error("Load a schematic first");
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        List<SchematicMaterials.Entry> total = SchematicMaterials.materials(schematic, stats.paletteTotals());
        CommandOutput.send(schematic.name() + ": " + schematic.totalBlocks() + " blocks, " + total.size() + " materials");
        for (int i = 0; i < Math.min(MATERIAL_LINES, total.size()); i++) {
            SchematicMaterials.Entry entry = total.get(i);
            int have = SchematicMaterials.countInInventory(mc.player, entry.item());
            String line = " " + new ItemStack(entry.item()).getHoverName().getString() + ": " + have + " / " + entry.count();
            if (have >= entry.count()) {
                CommandOutput.success(line);
            } else {
                CommandOutput.warning(line);
            }
        }
        if (total.size() > MATERIAL_LINES) {
            CommandOutput.send(" ... " + (total.size() - MATERIAL_LINES) + " more in @schematic menu");
        }
    }
}
