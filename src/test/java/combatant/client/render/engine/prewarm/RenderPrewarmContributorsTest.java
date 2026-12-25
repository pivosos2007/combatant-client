/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.runtime.OwnerScope;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RenderPrewarmContributorsTest {
    private static OwnerScope owner() {
        return new OwnerScope(RenderPrewarmContributorsTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
    }

    @Test
    void engineHooksAreNeutralWithoutFrontendRegistrations() {
        assertEquals(RenderPrewarmContributors.CpuStats.ZERO,
                RenderPrewarmContributors.runCpuWarmups(null));
        assertDoesNotThrow(RenderPrewarmContributors::runUiWarmups);
        assertTrue(RenderPrewarmContributors.prepareCatalogWarmup());
        assertEquals(0, RenderPrewarmContributors.catalogCount());
        assertEquals(0, RenderPrewarmContributors.catalogItemLimit(0));
        assertEquals(List.of(), RenderPrewarmContributors.completedCatalogItems(0, 8));
        assertDoesNotThrow(RenderPrewarmContributors::invalidateCatalogWarmup);
    }

    @Test
    void gpuHandlersKeepOrderRejectDuplicatesIsolateFailuresAndCleanUpWithOwners() {
        CombatantRhi rhi = (CombatantRhi) Proxy.newProxyInstance(
                CombatantRhi.class.getClassLoader(), new Class<?>[]{CombatantRhi.class},
                (proxy, method, args) -> { throw new AssertionError(method.getName()); });
        List<String> calls = new ArrayList<>();
        AtomicInteger failures = new AtomicInteger();

        assertDoesNotThrow(() -> RenderPrewarmContributors.runGpuWarmups(null));

        try (OwnerScope first = owner()) {
            RenderPrewarmContributors.registerGpuWarmup(first, 200, backend -> calls.add("first"));
            try (OwnerScope second = owner()) {
                RenderPrewarmContributors.registerGpuWarmup(second, 100, backend -> {
                    if (failures.incrementAndGet() == 1) throw new IllegalStateException("transient gpu failure");
                    calls.add("second");
                });
                RenderPrewarmContributors.runGpuWarmups(rhi);
                assertEquals(List.of("first"), calls);
                RenderPrewarmContributors.runGpuWarmups(rhi);
                assertEquals(List.of("first", "second", "first"), calls);
                assertThrows(IllegalStateException.class, () ->
                        RenderPrewarmContributors.registerGpuWarmup(second, 0, backend -> { }));
            }
            calls.clear();
            RenderPrewarmContributors.runGpuWarmups(rhi);
            assertEquals(List.of("first"), calls);
            assertThrows(IllegalStateException.class, () ->
                    RenderPrewarmContributors.registerGpuWarmup(first, 0, backend -> { }));
        }
        calls.clear();
        RenderPrewarmContributors.runGpuWarmups(rhi);
        assertTrue(calls.isEmpty());
    }

    @Test
    void handlersKeepOrderRejectDuplicatesAndCleanUpWithTheirOwners() {
        List<String> cpu = new ArrayList<>();
        List<String> ui = new ArrayList<>();
        AtomicInteger prepareCalls = new AtomicInteger();
        AtomicInteger invalidateCalls = new AtomicInteger();
        AtomicInteger lastLimit = new AtomicInteger();

        try (OwnerScope click = owner(); OwnerScope dev = owner(); OwnerScope replacement = owner()) {
            RenderPrewarmContributors.registerCpuWarmup(dev, 100, resources -> {
                cpu.add("dev");
                return new RenderPrewarmContributors.CpuStats(1, 0, 0);
            });
            RenderPrewarmContributors.registerCpuWarmup(click, 200, resources -> {
                cpu.add("click");
                return new RenderPrewarmContributors.CpuStats(0, 2, 0);
            });
            RenderPrewarmContributors.registerUiWarmup(click, 200, () -> ui.add("click"));
            RenderPrewarmContributors.registerUiWarmup(dev, 100, () -> ui.add("dev"));

            RenderPrewarmContributors.CatalogWarmup catalog = new RenderPrewarmContributors.CatalogWarmup() {
                @Override
                public boolean prepare() {
                    prepareCalls.incrementAndGet();
                    return true;
                }

                @Override
                public int catalogCount() {
                    return 2;
                }

                @Override
                public int itemLimit(int index) {
                    return index == 0 ? 64 : 32;
                }

                @Override
                public List<ItemStack> completedItems(int index, int limit) {
                    lastLimit.set(limit);
                    return List.of();
                }

                @Override
                public void invalidate() {
                    invalidateCalls.incrementAndGet();
                }
            };
            RenderPrewarmContributors.registerCatalogWarmup(click, catalog);

            assertEquals(List.of("dev", "click"), runCpuAndCollect(cpu));
            RenderPrewarmContributors.runUiWarmups();
            assertEquals(List.of("dev", "click"), ui);

            assertThrows(IllegalStateException.class, () ->
                    RenderPrewarmContributors.registerCpuWarmup(dev, 0, resources -> RenderPrewarmContributors.CpuStats.ZERO));
            assertThrows(IllegalStateException.class, () ->
                    RenderPrewarmContributors.registerUiWarmup(dev, 0, () -> { }));
            assertThrows(IllegalStateException.class, () ->
                    RenderPrewarmContributors.registerCatalogWarmup(dev, catalog));

            assertTrue(RenderPrewarmContributors.prepareCatalogWarmup());
            assertEquals(1, prepareCalls.get());
            assertEquals(2, RenderPrewarmContributors.catalogCount());
            assertEquals(64, RenderPrewarmContributors.catalogItemLimit(0));
            assertEquals(32, RenderPrewarmContributors.catalogItemLimit(1));
            assertEquals(List.of(), RenderPrewarmContributors.completedCatalogItems(0, 5));
            assertEquals(5, lastLimit.get());
            RenderPrewarmContributors.invalidateCatalogWarmup();
            assertEquals(1, invalidateCalls.get());

            click.close();
            cpu.clear();
            ui.clear();
            assertEquals(new RenderPrewarmContributors.CpuStats(1, 0, 0),
                    RenderPrewarmContributors.runCpuWarmups(null));
            assertEquals(List.of("dev"), cpu);
            RenderPrewarmContributors.runUiWarmups();
            assertEquals(List.of("dev"), ui);
            assertEquals(0, RenderPrewarmContributors.catalogCount());
            assertEquals(0, RenderPrewarmContributors.catalogItemLimit(0));
            assertEquals(List.of(), RenderPrewarmContributors.completedCatalogItems(0, 5));

            assertThrows(IllegalStateException.class, () ->
                    RenderPrewarmContributors.registerCpuWarmup(click, 0, resources -> RenderPrewarmContributors.CpuStats.ZERO));

            RenderPrewarmContributors.registerCatalogWarmup(replacement, catalog);
            assertEquals(2, RenderPrewarmContributors.catalogCount());
            replacement.close();
            assertEquals(0, RenderPrewarmContributors.catalogCount());
        }

        assertEquals(RenderPrewarmContributors.CpuStats.ZERO,
                RenderPrewarmContributors.runCpuWarmups(null));
        assertTrue(RenderPrewarmContributors.prepareCatalogWarmup());
    }

    private static List<String> runCpuAndCollect(List<String> trace) {
        RenderPrewarmContributors.CpuStats stats = RenderPrewarmContributors.runCpuWarmups(null);
        assertEquals(new RenderPrewarmContributors.CpuStats(1, 2, 0), stats);
        return List.copyOf(trace);
    }

    @Test
    void cpuAndUiExceptionsAreIsolatedAndRetryable() {
        List<String> ui = new ArrayList<>();
        AtomicInteger failingCpuCalls = new AtomicInteger();
        AtomicInteger failingUiCalls = new AtomicInteger();
        AtomicInteger healthyCpuCalls = new AtomicInteger();
        AtomicInteger healthyUiCalls = new AtomicInteger();

        try (OwnerScope failing = owner(); OwnerScope healthy = owner()) {
            RenderPrewarmContributors.registerCpuWarmup(failing, 100, resources -> {
                if (failingCpuCalls.incrementAndGet() == 1) throw new IllegalStateException("transient cpu failure");
                return new RenderPrewarmContributors.CpuStats(1, 0, 0);
            });
            RenderPrewarmContributors.registerCpuWarmup(healthy, 200, resources -> {
                healthyCpuCalls.incrementAndGet();
                return new RenderPrewarmContributors.CpuStats(0, 3, 0);
            });
            RenderPrewarmContributors.registerUiWarmup(failing, 100, () -> {
                if (failingUiCalls.incrementAndGet() == 1) throw new IllegalStateException("transient ui failure");
                ui.add("failing");
            });
            RenderPrewarmContributors.registerUiWarmup(healthy, 200, () -> {
                healthyUiCalls.incrementAndGet();
                ui.add("healthy");
            });

            assertEquals(new RenderPrewarmContributors.CpuStats(0, 3, 0),
                    RenderPrewarmContributors.runCpuWarmups(null));
            assertEquals(1, failingCpuCalls.get());
            assertEquals(1, healthyCpuCalls.get());

            RenderPrewarmContributors.runUiWarmups();
            assertEquals(List.of("healthy"), ui);
            assertEquals(1, failingUiCalls.get());
            assertEquals(1, healthyUiCalls.get());

            assertEquals(new RenderPrewarmContributors.CpuStats(1, 3, 0),
                    RenderPrewarmContributors.runCpuWarmups(null));
            assertEquals(2, failingCpuCalls.get());
            assertEquals(2, healthyCpuCalls.get());

            RenderPrewarmContributors.runUiWarmups();
            assertEquals(List.of("healthy", "failing", "healthy"), ui);
            assertEquals(2, failingUiCalls.get());
            assertEquals(2, healthyUiCalls.get());

            assertThrows(IllegalStateException.class, () ->
                    RenderPrewarmContributors.registerCpuWarmup(failing, 0,
                            resources -> RenderPrewarmContributors.CpuStats.ZERO));
        }

        assertEquals(RenderPrewarmContributors.CpuStats.ZERO,
                RenderPrewarmContributors.runCpuWarmups(null));
    }

    @Test
    void catalogExceptionsAreIsolatedAndRetryable() {
        AtomicInteger prepare = new AtomicInteger();
        AtomicInteger count = new AtomicInteger();
        AtomicInteger limit = new AtomicInteger();
        AtomicInteger items = new AtomicInteger();
        AtomicInteger invalidate = new AtomicInteger();

        try (OwnerScope owner = owner()) {
            RenderPrewarmContributors.registerCatalogWarmup(owner, new RenderPrewarmContributors.CatalogWarmup() {
                @Override
                public boolean prepare() {
                    if (prepare.incrementAndGet() == 1) throw new IllegalStateException("prepare");
                    return prepare.get() >= 2;
                }

                @Override
                public int catalogCount() {
                    if (count.incrementAndGet() == 1) throw new IllegalStateException("count");
                    return 2;
                }

                @Override
                public int itemLimit(int index) {
                    if (limit.incrementAndGet() == 1) throw new IllegalStateException("limit");
                    return 64;
                }

                @Override
                public List<ItemStack> completedItems(int index, int max) {
                    if (items.incrementAndGet() == 1) throw new IllegalStateException("items");
                    return List.of();
                }

                @Override
                public void invalidate() {
                    if (invalidate.incrementAndGet() == 1) throw new IllegalStateException("invalidate");
                }
            });

            assertFalse(RenderPrewarmContributors.prepareCatalogWarmup());
            assertTrue(RenderPrewarmContributors.prepareCatalogWarmup());
            assertEquals(0, RenderPrewarmContributors.catalogCount());
            assertEquals(2, RenderPrewarmContributors.catalogCount());
            assertEquals(-1, RenderPrewarmContributors.catalogItemLimit(0));
            assertEquals(64, RenderPrewarmContributors.catalogItemLimit(0));
            assertNull(RenderPrewarmContributors.completedCatalogItems(0, 10));
            assertEquals(List.of(), RenderPrewarmContributors.completedCatalogItems(0, 10));
            assertDoesNotThrow(RenderPrewarmContributors::invalidateCatalogWarmup);
            assertDoesNotThrow(RenderPrewarmContributors::invalidateCatalogWarmup);

            assertEquals(2, prepare.get());
            assertEquals(2, count.get());
            assertEquals(2, limit.get());
            assertEquals(2, items.get());
            assertEquals(2, invalidate.get());
            assertEquals(2, RenderPrewarmContributors.catalogCount());
        }

        assertEquals(0, RenderPrewarmContributors.catalogCount());
    }
}
