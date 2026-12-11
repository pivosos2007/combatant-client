/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import java.util.List;

/**
 * Client-side chat command contract. Implementations declare static metadata via {@link CommandInfo}.
 */
public interface ClientCommand {
    default CommandMetadata metadata() {
        return CommandMetadata.from(this);
    }

    default boolean isAvailable() {
        return true;
    }

    default List<String> suggest(CommandContext ctx, int argIndex, String token) {
        return List.of();
    }

    boolean execute(CommandContext ctx);
}
