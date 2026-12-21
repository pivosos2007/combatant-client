/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.values.SetValue;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandAction;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.relations.PlayerRelations;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

public abstract class RelationCommand implements ClientCommand {
    protected abstract SetValue model(PlayerRelations relations);

    private Set<String> entries(PlayerRelations relations) {
        return model(relations).get();
    }

    protected abstract boolean add(PlayerRelations relations, String name);

    protected abstract boolean remove(PlayerRelations relations, String name);

    protected abstract String singular();

    @Override
    public final LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("list"), this::list));
        root.then(executes(literal("clear"), this::clear));
        root.then(playerBranch("add", this::addPlayer));
        root.then(playerBranch("remove", this::removePlayer));
        root.then(playerBranch("delete", this::removePlayer));
        root.then(playerBranch("del", this::removePlayer));
        root.then(playerBranch("toggle", this::togglePlayer));
        return executes(root, this::list);
    }

    private LiteralArgumentBuilder<CommandContext> playerBranch(String name, CommandAction action) {
        return literal(name).then(executes(argument("player", CommandArguments.string(), this::suggestPlayers), action));
    }

    private List<String> suggestPlayers(CommandContext ctx, String token) {
        List<String> names = new ArrayList<>(CommandArguments.suggestPlayers(ctx.mc(), token));
        String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
        for (String entry : entries(PlayerRelations.get())) {
            if ((lower.isEmpty() || entry.toLowerCase(Locale.ROOT).startsWith(lower)) && !names.contains(entry)) {
                names.add(entry);
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private void list(CommandContext ctx) {
        Set<String> values = entries(PlayerRelations.get());
        if (values.isEmpty()) {
            CommandOutput.send("No " + singular() + " entries.");
            return;
        }
        List<String> sorted = values.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        CommandOutput.send(Character.toUpperCase(singular().charAt(0)) + singular().substring(1) + " (" + sorted.size() + "): "
                + String.join(", ", sorted));
    }

    private void clear(CommandContext ctx) {
        PlayerRelations relations = PlayerRelations.get();
        SetValue model = model(relations);
        int count = model.get().size();
        var clearResult = model.set(Set.of());
        if (clearResult.isRejected()) {
            CommandOutput.error("Could not clear " + singular() + " entries.");
            return;
        }
        if (clearResult.isApplied()) {
            save(relations);
            CommandOutput.success("Cleared " + count + ' ' + singular() + " entries.");
        } else {
            CommandOutput.warning("No " + singular() + " entries to clear.");
        }
    }

    private void addPlayer(CommandContext ctx) {
        String name = ctx.string("player");
        PlayerRelations relations = PlayerRelations.get();
        String stored = find(entries(relations), name);
        boolean changed = stored == null && add(relations, name);
        String result = changed ? "Added " + name + " as " + singular() + '.' : name + " is already listed.";
        report(changed, relations, result);
    }

    private void removePlayer(CommandContext ctx) {
        String name = ctx.string("player");
        PlayerRelations relations = PlayerRelations.get();
        String stored = find(entries(relations), name);
        boolean changed = stored != null && remove(relations, stored);
        String display = stored == null ? name : stored;
        String result = changed ? "Removed " + display + " from " + singular() + " list." : name + " is not listed.";
        report(changed, relations, result);
    }

    private void togglePlayer(CommandContext ctx) {
        String name = ctx.string("player");
        PlayerRelations relations = PlayerRelations.get();
        String stored = find(entries(relations), name);
        boolean changed = stored == null ? add(relations, name) : remove(relations, stored);
        String result = stored == null ? "Added " + name + " as " + singular() + '.' : "Removed " + stored + " from " + singular() + " list.";
        report(changed, relations, result);
    }

    private void report(boolean changed, PlayerRelations relations, String result) {
        if (changed) save(relations);
        if (changed) CommandOutput.success(result);
        else CommandOutput.warning(result);
    }

    private static String find(Set<String> entries, String query) {
        for (String entry : entries) {
            if (entry.equalsIgnoreCase(query)) return entry;
        }
        return null;
    }

    private static void save(PlayerRelations relations) {
        ConfigSerializer.save(relations);
    }

    @CommandInfo(
            id = "friend",
            aliases = {"friends", "f"},
            descriptionKey = "command.friend.description"
    )
    public static final class Friends extends RelationCommand {
        @Override protected SetValue model(PlayerRelations relations) { return relations.getFriendsValue(); }
        @Override protected boolean add(PlayerRelations relations, String name) { return relations.addFriend(name); }
        @Override protected boolean remove(PlayerRelations relations, String name) { return relations.removeFriend(name); }
        @Override protected String singular() { return "friend"; }
    }

    @CommandInfo(
            id = "enemy",
            aliases = {"enemies", "e"},
            descriptionKey = "command.enemy.description"
    )
    public static final class Enemies extends RelationCommand {
        @Override protected SetValue model(PlayerRelations relations) { return relations.getEnemiesValue(); }
        @Override protected boolean add(PlayerRelations relations, String name) { return relations.addEnemy(name); }
        @Override protected boolean remove(PlayerRelations relations, String name) { return relations.removeEnemy(name); }
        @Override protected String singular() { return "enemy"; }
    }

    @CommandInfo(
            id = "staff",
            aliases = {"staffs", "admin"},
            descriptionKey = "command.staff.description"
    )
    public static final class Staff extends RelationCommand {
        @Override protected SetValue model(PlayerRelations relations) { return relations.getStaffValue(); }
        @Override protected boolean add(PlayerRelations relations, String name) { return relations.addStaff(name); }
        @Override protected boolean remove(PlayerRelations relations, String name) { return relations.removeStaff(name); }
        @Override protected String singular() { return "staff"; }
    }
}
