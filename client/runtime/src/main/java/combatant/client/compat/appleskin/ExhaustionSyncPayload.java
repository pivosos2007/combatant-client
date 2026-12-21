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

public record ExhaustionSyncPayload(float exhaustion) implements CustomPacketPayload {
    public static final StreamCodec<FriendlyByteBuf, ExhaustionSyncPayload> CODEC = CustomPacketPayload.codec(
            ExhaustionSyncPayload::write, ExhaustionSyncPayload::new);
    public static final Type<ExhaustionSyncPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("appleskin", "exhaustion"));

    public ExhaustionSyncPayload(FriendlyByteBuf buf) {
        this(buf.readFloat());
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeFloat(this.exhaustion);
    }

    public float getExhaustion() {
        return this.exhaustion;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
