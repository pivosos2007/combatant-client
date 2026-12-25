/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;

/** Declares one client command as a Brigadier tree rooted at the command's metadata id. */
public interface ClientCommand {
    default CommandMetadata metadata() {
        return CommandMetadata.from(this);
    }

    default boolean isAvailable() {
        return true;
    }

    LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root);
}
