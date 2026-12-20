/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import combatant.client.compat.xaero.XaeroWaypointStore;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;
import net.fabricmc.loader.api.FabricLoader;

import java.util.List;
import java.util.Locale;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "xaero",
        aliases = {"xmark", "xwp", "marker"},
        descriptionKey = "command.xaero.description"
)
public final class XaeroWaypointCommand implements ClientCommand {
    private static final String CURRENT_COORDINATE = "~";
    private static final List<String> CURRENT_KEYWORDS = List.of("here", "current", "position", "pos");

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        for (String keyword : CURRENT_KEYWORDS) {
            root.then(currentBranch(keyword));
        }
        for (String name : List.of("add", "mark", "set")) {
            LiteralArgumentBuilder<CommandContext> add = literal(name);
            for (String keyword : CURRENT_KEYWORDS) {
                add.then(currentBranch(keyword));
            }
            add.then(coordinateChain());
            root.then(add);
        }
        root.then(coordinateChain());
        for (String name : List.of("remove", "delete", "rm", "clear")) {
            LiteralArgumentBuilder<CommandContext> remove = executes(literal(name), ctx -> remove(ctx, null));
            remove.then(executes(argument("selector", CommandArguments.greedyString(),
                    suggestionsForRemoveSelector()), ctx -> remove(ctx, ctx.string("selector"))));
            root.then(remove);
        }
        root.then(executes(literal("list"), ctx -> listMarkers()));
        return root;
    }

    private LiteralArgumentBuilder<CommandContext> currentBranch(String literalName) {
        LiteralArgumentBuilder<CommandContext> branch = executes(literal(literalName), ctx -> addAtCurrentPosition(ctx, null));
        branch.then(executes(argument("name", CommandArguments.greedyString()),
                ctx -> addAtCurrentPosition(ctx, ctx.string("name"))));
        return branch;
    }

    private RequiredArgumentBuilder<CommandContext, CommandArguments.XaeroCoordinate> coordinateChain() {
        RequiredArgumentBuilder<CommandContext, String> name = argument("name", CommandArguments.greedyString());
        name = executes(name, this::addMarkerAtCoordinates);
        RequiredArgumentBuilder<CommandContext, CommandArguments.XaeroCoordinate> z =
                argument("z", CommandArguments.xaeroCoordinate(), CommandSuggestions.of(CURRENT_COORDINATE));
        z = executes(z, this::addMarkerAtCoordinates);
        z.then(name);
        RequiredArgumentBuilder<CommandContext, CommandArguments.XaeroCoordinate> y =
                argument("y", CommandArguments.xaeroCoordinate(), CommandSuggestions.of(CURRENT_COORDINATE)).then(z);
        return argument("x", CommandArguments.xaeroCoordinate(), CommandSuggestions.of(CURRENT_COORDINATE)).then(y);
    }

    private CommandSuggestions suggestionsForRemoveSelector() {
        return (ctx, token) -> {
            if (ctx.args().size() > 1) return List.of();
            List<String> values = new java.util.ArrayList<>();
            values.add("all");
            int count = XaeroWaypointStore.markers().size();
            for (int i = 1; i <= count; i++) values.add(Integer.toString(i));
            return CommandSuggestions.matching(token, values);
        };
    }

    private boolean requireXaero() {
        if (isXaeroInstalled()) return true;
        CommandOutput.error("Xaero's Minimap / World Map is not installed.");
        return false;
    }

    private void remove(CommandContext ctx, String selector) {
        if (!requireXaero()) return;
        XaeroWaypointStore.RemoveResult result = XaeroWaypointStore.remove(selector);
        if (result.success()) CommandOutput.success(result.message());
        else CommandOutput.error(result.message());
    }

    private void addAtCurrentPosition(CommandContext ctx, String name) {
        if (!requireXaero()) return;
        if (ctx.mc() == null || ctx.mc().player == null) {
            CommandOutput.error("Current player position is unavailable.");
            return;
        }
        addMarker(ctx.mc().player.getBlockX(), ctx.mc().player.getBlockY(), ctx.mc().player.getBlockZ(), name);
    }

    private void addMarkerAtCoordinates(CommandContext ctx) {
        if (!requireXaero()) return;
        CommandArguments.XaeroCoordinate x = ctx.argument("x", CommandArguments.XaeroCoordinate.class);
        CommandArguments.XaeroCoordinate y = ctx.argument("y", CommandArguments.XaeroCoordinate.class);
        CommandArguments.XaeroCoordinate z = ctx.argument("z", CommandArguments.XaeroCoordinate.class);
        boolean needsCurrent = x.current() || y.current() || z.current();
        if (needsCurrent && (ctx.mc() == null || ctx.mc().player == null)) {
            CommandOutput.error("Current player position is unavailable.");
            return;
        }
        int currentX = needsCurrent ? ctx.mc().player.getBlockX() : 0;
        int currentY = needsCurrent ? ctx.mc().player.getBlockY() : 0;
        int currentZ = needsCurrent ? ctx.mc().player.getBlockZ() : 0;
        addMarker(x.resolve(currentX), y.resolve(currentY), z.resolve(currentZ), ctx.string("name"));
    }

    private static void addMarker(int x, int y, int z, String name) {
        XaeroWaypointStore.AddResult result = XaeroWaypointStore.addFromCurrentDimension(x, y, z, name, true);
        if (result.success()) CommandOutput.success(result.message());
        else CommandOutput.error(result.message());
    }

    private static void listMarkers() {
        if (!requireXaeroStatic()) return;
        List<XaeroWaypointStore.Marker> markers = XaeroWaypointStore.markers();
        if (markers.isEmpty()) {
            CommandOutput.send("No Combatant Xaero markers.");
            return;
        }
        CommandOutput.send("Combatant Xaero markers: " + markers.size());
        int index = 1;
        for (XaeroWaypointStore.Marker marker : markers) {
            CommandOutput.send(index++ + ". " + marker.name() + " "
                    + marker.dimensionId() + " "
                    + marker.x() + " " + marker.y() + " " + marker.z());
        }
    }

    private static boolean requireXaeroStatic() {
        if (isXaeroInstalled()) return true;
        CommandOutput.error("Xaero's Minimap / World Map is not installed.");
        return false;
    }

    private static boolean isXaeroInstalled() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("xaerominimap") || loader.isModLoaded("xaeroworldmap");
    }
}
