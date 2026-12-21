/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

public record NaturalRegenerationSyncPayload(boolean naturalRegeneration) implements CustomPacketPayload {
    public static final StreamCodec<FriendlyByteBuf, NaturalRegenerationSyncPayload> CODEC = CustomPacketPayload.codec(
            NaturalRegenerationSyncPayload::write, NaturalRegenerationSyncPayload::new);
    public static final Type<NaturalRegenerationSyncPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("appleskin", "natural_regeneration"));

    public NaturalRegenerationSyncPayload(FriendlyByteBuf buf) {
        this(buf.readBoolean());
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(this.naturalRegeneration);
    }

    public boolean naturalRegeneration() {
        return this.naturalRegeneration;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
