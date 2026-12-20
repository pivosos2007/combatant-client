/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.util.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Locale;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "waypoint",
        aliases = {"wp", "waypoints"},
        descriptionKey = "command.waypoint.description"
)
public final class WaypointCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(addBranch("add"));
        root.then(addBranch("set"));

        for (String alias : List.of("remove", "delete", "rm")) {
            root.then(literal(alias).then(executes(argument("name", CommandArguments.string()), this::remove)));
        }
        root.then(executes(literal("list"), this::list));
        root.then(executes(literal("clear"), this::clear));
        return root;
    }

    private LiteralArgumentBuilder<CommandContext> addBranch(String literalName) {
        RequiredArgumentBuilder<CommandContext, CommandArguments.WaypointCoordinate> z =
                executes(argument("z", CommandArguments.waypointCoordinate()), this::addAtCoordinates);
        RequiredArgumentBuilder<CommandContext, CommandArguments.WaypointCoordinate> y =
                argument("y", CommandArguments.waypointCoordinate()).then(z);
        RequiredArgumentBuilder<CommandContext, CommandArguments.WaypointCoordinate> x =
                argument("x", CommandArguments.waypointCoordinate()).then(y);
        RequiredArgumentBuilder<CommandContext, String> name =
                executes(argument("name", CommandArguments.string()), this::addHere);
        name.then(x);
        return literal(literalName).then(name);
    }

    private boolean requireWorld(CommandContext ctx) {
        Minecraft mc = ctx.mc();
        if (mc == null || mc.level == null || mc.player == null) {
            CommandOutput.error("Join a world first.");
            return false;
        }
        return true;
    }

    private void addHere(CommandContext ctx) {
        if (!requireWorld(ctx)) return;
        addAtPosition(ctx, ctx.mc().player.getX(), ctx.mc().player.getY(), ctx.mc().player.getZ());
    }

    private void addAtCoordinates(CommandContext ctx) {
        if (!requireWorld(ctx)) return;
        CommandArguments.WaypointCoordinate xCoord = ctx.argument("x", CommandArguments.WaypointCoordinate.class);
        CommandArguments.WaypointCoordinate yCoord = ctx.argument("y", CommandArguments.WaypointCoordinate.class);
        CommandArguments.WaypointCoordinate zCoord = ctx.argument("z", CommandArguments.WaypointCoordinate.class);
        addAtPosition(ctx,
                xCoord.resolve(ctx.mc().player.getX()),
                yCoord.resolve(ctx.mc().player.getY()),
                zCoord.resolve(ctx.mc().player.getZ()));
    }

    private void addAtPosition(CommandContext ctx, double x, double y, double z) {
        String name = ctx.string("name");
        Minecraft mc = ctx.mc();
        WaypointStore store = WaypointStore.get();
        WaypointStore.Waypoint waypoint = new WaypointStore.Waypoint(
                name, x, y, z, mc.level.dimension().identifier().toString(),
                WaypointStore.DEFAULT_COLOR, System.currentTimeMillis());
        if (store.add(mc, waypoint)) {
            CommandOutput.success(String.format(Locale.ROOT, "Saved waypoint '%s' at %d %d %d.",
                    name, (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)));
        } else {
            CommandOutput.error("Could not save waypoint (limit reached).");
        }
    }

    private void remove(CommandContext ctx) {
        if (!requireWorld(ctx)) return;
        String name = ctx.string("name");
        WaypointStore store = WaypointStore.get();
        if (store.remove(ctx.mc(), name)) {
            CommandOutput.success("Removed waypoint '" + name + "'.");
        } else {
            CommandOutput.error("No waypoint named '" + name + "'.");
        }
    }

    private void list(CommandContext ctx) {
        if (!requireWorld(ctx)) return;
        WaypointStore store = WaypointStore.get();
        List<WaypointStore.Waypoint> all = store.list(ctx.mc());
        if (all.isEmpty()) {
            CommandOutput.send("No waypoints.");
            return;
        }
        CommandOutput.send("Waypoints (" + all.size() + "):");
        for (WaypointStore.Waypoint w : all) {
            CommandOutput.send(String.format(Locale.ROOT, "%s: %d %d %d (%s)",
                    w.name(), (int) Math.floor(w.x()), (int) Math.floor(w.y()), (int) Math.floor(w.z()),
                    w.dimension()));
        }
    }

    private void clear(CommandContext ctx) {
        if (!requireWorld(ctx)) return;
        WaypointStore store = WaypointStore.get();
        CommandOutput.success("Removed " + store.clear(ctx.mc()) + " waypoint(s).");
    }
}
