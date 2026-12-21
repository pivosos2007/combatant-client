/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.food.FoodData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FoodSyncProtocolTest {
    @AfterEach
    void resetState() {
        FoodSyncClient.reset();
        FoodSyncServer.resetForTests();
    }

    @Test
    void payloadIdentifiersMatchAppleSkinProtocol() {
        assertEquals("appleskin:saturation", SaturationSyncPayload.ID.id().toString());
        assertEquals("appleskin:exhaustion", ExhaustionSyncPayload.ID.id().toString());
        assertEquals("appleskin:natural_regeneration", NaturalRegenerationSyncPayload.ID.id().toString());
        assertEquals(SaturationSyncPayload.ID, new SaturationSyncPayload(1f).type());
        assertEquals(ExhaustionSyncPayload.ID, new ExhaustionSyncPayload(1f).type());
        assertEquals(NaturalRegenerationSyncPayload.ID, new NaturalRegenerationSyncPayload(true).type());
    }

    @Test
    void saturationPayloadUsesReferenceFloatBytes() {
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new SaturationSyncPayload(12.5f).write(out);
            byte[] bytes = new byte[out.readableBytes()];
            out.getBytes(out.readerIndex(), bytes);
            assertArrayEquals(new byte[]{0x41, 0x48, 0x00, 0x00}, bytes);

            FriendlyByteBuf in = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
            try {
                assertEquals(12.5f, new SaturationSyncPayload(in).getSaturation(), 0f);
            } finally {
                in.release();
            }
        } finally {
            out.release();
        }
    }

    @Test
    void exhaustionPayloadUsesReferenceFloatBytes() {
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new ExhaustionSyncPayload(1.5f).write(out);
            byte[] bytes = new byte[out.readableBytes()];
            out.getBytes(out.readerIndex(), bytes);
            assertArrayEquals(new byte[]{0x3F, (byte) 0xC0, 0x00, 0x00}, bytes);

            FriendlyByteBuf in = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
            try {
                assertEquals(1.5f, new ExhaustionSyncPayload(in).getExhaustion(), 0f);
            } finally {
                in.release();
            }
        } finally {
            out.release();
        }
    }

    @Test
    void naturalRegenerationPayloadUsesReferenceBooleanByte() {
        for (boolean value : new boolean[]{false, true}) {
            FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
            try {
                new NaturalRegenerationSyncPayload(value).write(out);
                byte[] bytes = new byte[out.readableBytes()];
                out.getBytes(out.readerIndex(), bytes);
                assertArrayEquals(new byte[]{(byte) (value ? 1 : 0)}, bytes);
                FriendlyByteBuf in = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
                try {
                    assertEquals(value, new NaturalRegenerationSyncPayload(in).naturalRegeneration());
                } finally {
                    in.release();
                }
            } finally {
                out.release();
            }
        }
    }

    @Test
    void corruptPayloadValuesAreRejectedAndValidRangesAreBounded() {
        assertTrue(Float.isNaN(FoodSyncLogic.sanitizeSaturation(Float.NaN)));
        assertTrue(Float.isNaN(FoodSyncLogic.sanitizeSaturation(Float.POSITIVE_INFINITY)));
        assertTrue(Float.isNaN(FoodSyncLogic.sanitizeSaturation(-0.01f)));
        assertEquals(12.5f, FoodSyncLogic.sanitizeSaturation(12.5f), 0f);
        assertEquals(20f, FoodSyncLogic.sanitizeSaturation(99f), 0f);

        assertTrue(Float.isNaN(FoodSyncLogic.sanitizeExhaustion(Float.NaN)));
        assertTrue(Float.isNaN(FoodSyncLogic.sanitizeExhaustion(Float.NEGATIVE_INFINITY)));
        assertTrue(Float.isNaN(FoodSyncLogic.sanitizeExhaustion(-1f)));
        assertEquals(0.5f, FoodSyncLogic.sanitizeExhaustion(0.5f), 0f);
        assertEquals(40f, FoodSyncLogic.sanitizeExhaustion(1.0e30f), 0f);
    }

    @Test
    void clientStateResetsOnPlayerChangeAndDisconnect() {
        assertTrue(FoodSyncClient.naturalRegeneration());
        assertFalse(FoodSyncClient.saturationConfirmed());
        assertFalse(FoodSyncClient.exhaustionConfirmed());

        FoodSyncClient.applyNaturalRegeneration(false);
        assertFalse(FoodSyncClient.naturalRegeneration());
        assertTrue(FoodSyncClient.naturalRegenerationConfirmed());

        FoodSyncClient.reset();
        assertTrue(FoodSyncClient.naturalRegeneration());
        assertFalse(FoodSyncClient.naturalRegenerationConfirmed());
        assertFalse(FoodSyncClient.saturationConfirmed());
        assertFalse(FoodSyncClient.exhaustionConfirmed());

        Object firstPlayer = new Object();
        Object secondPlayer = new Object();
        FoodSyncClient.applyNaturalRegeneration(false);
        assertTrue(FoodSyncClient.observePlayer(firstPlayer));
        assertTrue(FoodSyncClient.naturalRegeneration(), "player change resets connection-scoped food state");
        assertFalse(FoodSyncClient.observePlayer(firstPlayer), "same player does not reset state");
        FoodSyncClient.applyNaturalRegeneration(false);
        assertTrue(FoodSyncClient.observePlayer(secondPlayer));
        assertTrue(FoodSyncClient.naturalRegeneration(), "new player resets connection-scoped food state");
    }

    @Test
    void saturationApplySanitizesAndMarksConfirmed() {
        FoodData data = new FoodData();
        assertTrue(FoodSyncClient.applySaturation(data, 12.5f));
        assertEquals(12.5f, data.getSaturationLevel(), 0f);
        assertTrue(FoodSyncClient.saturationConfirmed());

        FoodSyncClient.reset();
        assertFalse(FoodSyncClient.applySaturation(data, Float.NaN));
        assertEquals(12.5f, data.getSaturationLevel(), 0f);
        assertFalse(FoodSyncClient.applySaturation(data, -3f));
        assertEquals(12.5f, data.getSaturationLevel(), 0f);
        assertFalse(FoodSyncClient.saturationConfirmed());

        assertTrue(FoodSyncClient.applySaturation(data, 99f));
        assertEquals(20f, data.getSaturationLevel(), 0f);
    }

    @Test
    void exhaustionApplySanitizesAndMarksConfirmed() {
        final float[] value = new float[]{0f};
        FoodExhaustionAccess access = new FoodExhaustionAccess() {
            @Override
            public float combatant$getExhaustion() {
                return value[0];
            }

            @Override
            public void combatant$setExhaustion(float newValue) {
                value[0] = newValue;
            }
        };
        FoodSyncClient.reset();
        assertTrue(FoodSyncClient.applyExhaustion(access, 1.25f));
        assertEquals(1.25f, value[0], 0f);
        assertTrue(FoodSyncClient.exhaustionConfirmed());
        FoodSyncClient.reset();
        assertFalse(FoodSyncClient.applyExhaustion(access, Float.NaN));
        assertFalse(FoodSyncClient.applyExhaustion(access, Float.POSITIVE_INFINITY));
        assertFalse(FoodSyncClient.applyExhaustion(access, -0.5f));
        assertEquals(1.25f, value[0], 0f);
        assertFalse(FoodSyncClient.exhaustionConfirmed());
        assertTrue(FoodSyncClient.applyExhaustion(access, 1.0e30f));
        assertEquals(40f, value[0], 0f);
    }

    @Test
    void serverSendThresholdsMatchReferenceCadence() {
        assertTrue(FoodSyncLogic.shouldSendSaturation(null, 5f));
        assertFalse(FoodSyncLogic.shouldSendSaturation(5f, 5f));
        assertTrue(FoodSyncLogic.shouldSendSaturation(5f, 5.0001f));

        assertTrue(FoodSyncLogic.shouldSendExhaustion(null, 0f));
        assertFalse(FoodSyncLogic.shouldSendExhaustion(0f, 0.009f));
        assertTrue(FoodSyncLogic.shouldSendExhaustion(0f, 0.01f));
        assertTrue(FoodSyncLogic.shouldSendExhaustion(1f, 0.5f));
    }
}
