/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.session;

import combatant.client.runtime.OwnerScope;
import combatant.client.util.session.microsoft.MicrosoftAuthService;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

final class MicrosoftAuthServiceLifecycleTest {

    private static OwnerScope owner() {
        return new OwnerScope(MicrosoftAuthServiceLifecycleTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
    }

    @Test
    void serviceIsActiveOnlyWhileItsOwnerScopeIsOpen() {
        OwnerScope owner = owner();
        MicrosoftAuthService service = new MicrosoftAuthService();
        service.start(owner);
        assertSame(service, MicrosoftAuthService.get());
        owner.close();
        assertThrows(IllegalStateException.class, MicrosoftAuthService::get);
    }

    @Test
    void rejectsDuplicateRegistrationAndRestartsAfterStop() {
        OwnerScope firstOwner = owner();
        MicrosoftAuthService first = new MicrosoftAuthService();
        first.start(firstOwner);
        OwnerScope secondOwner = owner();
        try {
            assertThrows(IllegalStateException.class, () -> new MicrosoftAuthService().start(secondOwner));
            assertSame(first, MicrosoftAuthService.get());
        } finally {
            secondOwner.close();
            firstOwner.close();
        }

        OwnerScope nextOwner = owner();
        MicrosoftAuthService next = new MicrosoftAuthService();
        next.start(nextOwner);
        try {
            assertSame(next, MicrosoftAuthService.get());
            assertNotSame(first, next);
        } finally {
            nextOwner.close();
        }
        assertThrows(IllegalStateException.class, MicrosoftAuthService::get);
    }

    @Test
    void invalidInputFailsWithoutLeavingPendingWorkAfterStop() throws Exception {
        OwnerScope owner = owner();
        MicrosoftAuthService service = new MicrosoftAuthService();
        service.start(owner);
        try {
            var invalid = service.loginWithRefreshToken(" ");
            ExecutionException failure = assertThrows(ExecutionException.class,
                    () -> invalid.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        } finally {
            owner.close();
        }
        assertThrows(IllegalStateException.class, MicrosoftAuthService::get);
    }
}
