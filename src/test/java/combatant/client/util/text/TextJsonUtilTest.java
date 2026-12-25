/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import org.junit.jupiter.api.Test;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

final class TextJsonUtilTest {
    @Test
    void cachesByProviderIdentityAndUsesPlainOpsWithoutProvider() {
        var first = HolderLookup.Provider.create(Stream.empty());
        var second = HolderLookup.Provider.create(Stream.empty());
        assertNotSame(first, second);
        var firstOps = TextJsonUtil.ops(first);
        assertSame(firstOps, TextJsonUtil.ops(first));
        assertSame(JsonOps.INSTANCE, TextJsonUtil.ops(null));
        assertSame(firstOps, TextJsonUtil.ops(first));
        var secondOps = TextJsonUtil.ops(second);
        assertNotSame(firstOps, secondOps);
        assertSame(secondOps, TextJsonUtil.ops(second));
        assertNotSame(secondOps, TextJsonUtil.ops(first));
    }
}
