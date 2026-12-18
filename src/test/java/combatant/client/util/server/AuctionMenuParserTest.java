/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.server;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AuctionMenuParserTest {

    @Test
    void rejectsOverflowBeforeAndAfterSuffixScaling() {
        String tooLarge = "1" + "0".repeat(309);
        String large = "1" + "0".repeat(308);
        assertEquals(-1.0, AuctionMenuParser.parseMoney(tooLarge));
        assertEquals(-1.0, AuctionMenuParser.parseMoney(large + "t"));
        assertEquals(1e308, AuctionMenuParser.parseMoney(large));
        assertEquals(1500.0, AuctionMenuParser.parseMoney("$1.5K"));
        assertEquals(0.0, AuctionMenuParser.parseMoney("0"));
    }

    @Test
    void rejectsOverflowingListingsIncludingDerivedTotals() {
        String tooLarge = "1" + "0".repeat(309);
        String large = "1" + "0".repeat(308);
        assertNull(AuctionMenuParser.parseLines(List.of("Price: $" + tooLarge), 1));
        assertNull(AuctionMenuParser.parseLines(List.of("Price each: $" + large), 64));
        var valid = AuctionMenuParser.parseLines(List.of("Price: $" + tooLarge, "Price: $64"), 4);
        assertNotNull(valid);
        assertEquals(64.0, valid.totalPrice());
        assertEquals(16.0, valid.unitPrice());
    }

    @Test
    void retainsTextNormalizationAndBigDecimalBalanceSemantics() {
        assertEquals("auction - test", AuctionMenuParser.normalize("§aᴀᴜᴄᴛɪᴏɴ\t →\nTEST "));
        assertEquals(new AuctionMenuParser.Amount(new BigDecimal("1450000"), false),
                AuctionMenuParser.parseBalance("Balance: $1.5M"));
        String large = "1" + "0".repeat(309);
        assertEquals(new AuctionMenuParser.Amount(new BigDecimal(large + ".00"), true),
                AuctionMenuParser.parseBalance("Balance: $" + large));
    }
}
