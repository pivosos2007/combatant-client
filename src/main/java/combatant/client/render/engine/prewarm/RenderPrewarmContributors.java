/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.resources.asset.AssetAutoLoader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;

/**
 * Owner-bound prewarm hooks and the render-engine asset collector.
 * Feature owners register their own CPU, UI and catalog work; this type only
 * tracks lifetimes, deterministic order and exception isolation.
 */
@ClientService
public final class RenderPrewarmContributors implements ClientServiceProvider {
    public record CpuStats(int changed, int cached, int errors) {
        public static final CpuStats ZERO = new CpuStats(0, 0, 0);

        CpuStats plus(CpuStats other) {
            return new CpuStats(
                    changed + other.changed,
                    cached + other.cached,
                    errors + other.errors
            );
        }
    }

    @FunctionalInterface
    public interface CpuWarmup {
        CpuStats prewarm(ResourceManager resources);
    }

    @FunctionalInterface
    public interface UiWarmup {
        void prewarm();
    }

    @FunctionalInterface
    public interface GpuWarmup {
        void prewarm(CombatantRhi rhi);
    }

    public interface CatalogWarmup {
        boolean prepare();
        int catalogCount();
        int itemLimit(int catalog);
        List<ItemStack> completedItems(int catalog, int limit);
        void invalidate();
    }

    private record OrderedEntry<T>(OwnerScope owner, int order, long sequence, T handler) { }

    private static final Object LOCK = new Object();
    private static final List<OrderedEntry<CpuWarmup>> CPU = new ArrayList<>();
    private static final List<OrderedEntry<UiWarmup>> UI = new ArrayList<>();
    private static final List<OrderedEntry<GpuWarmup>> GPU = new ArrayList<>();
    private static final Comparator<OrderedEntry<?>> ORDER =
            Comparator.comparingInt(OrderedEntry<?>::order).thenComparingLong(OrderedEntry::sequence);
    private static long sequence;
    private static volatile List<OrderedEntry<CpuWarmup>> cpuSnapshot = List.of();
    private static volatile List<OrderedEntry<UiWarmup>> uiSnapshot = List.of();
    private static volatile List<OrderedEntry<GpuWarmup>> gpuSnapshot = List.of();
    private static volatile OrderedEntry<CatalogWarmup> catalogEntry;

    public RenderPrewarmContributors() {
    }

    @Override
    public void start(OwnerScope owner) {
        EngineAssetCollector collector = new EngineAssetCollector();
        Events.BUS.register(owner, collector);
        owner.own(() -> Events.BUS.unregister(collector));
    }

    public static void registerCpuWarmup(OwnerScope owner, int order, CpuWarmup warmup) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(warmup, "warmup");
        owner.requireOpen();
        synchronized (LOCK) {
            requireUniqueOwner(CPU, owner, "CPU prewarm");
            OrderedEntry<CpuWarmup> entry = new OrderedEntry<>(owner, order, sequence++, warmup);
            owner.own(() -> unregisterCpu(entry));
            CPU.add(entry);
            CPU.sort(ORDER);
            cpuSnapshot = List.copyOf(CPU);
        }
    }

    public static void registerUiWarmup(OwnerScope owner, int order, UiWarmup warmup) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(warmup, "warmup");
        owner.requireOpen();
        synchronized (LOCK) {
            requireUniqueOwner(UI, owner, "UI prewarm");
            OrderedEntry<UiWarmup> entry = new OrderedEntry<>(owner, order, sequence++, warmup);
            owner.own(() -> unregisterUi(entry));
            UI.add(entry);
            UI.sort(ORDER);
            uiSnapshot = List.copyOf(UI);
        }
    }

    public static void registerGpuWarmup(OwnerScope owner, int order, GpuWarmup warmup) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(warmup, "warmup");
        owner.requireOpen();
        synchronized (LOCK) {
            requireUniqueOwner(GPU, owner, "GPU prewarm");
            OrderedEntry<GpuWarmup> entry = new OrderedEntry<>(owner, order, sequence++, warmup);
            owner.own(() -> unregisterGpu(entry));
            GPU.add(entry);
            GPU.sort(ORDER);
            gpuSnapshot = List.copyOf(GPU);
        }
    }

    public static void registerCatalogWarmup(OwnerScope owner, CatalogWarmup warmup) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(warmup, "warmup");
        owner.requireOpen();
        synchronized (LOCK) {
            OrderedEntry<CatalogWarmup> current = catalogEntry;
            if (current != null && current.owner() == owner) {
                throw duplicate("catalog prewarm", owner);
            }
            if (current != null) {
                throw new IllegalStateException("Catalog prewarm handler is already registered: "
                        + current.owner().type().getName());
            }
            OrderedEntry<CatalogWarmup> entry = new OrderedEntry<>(owner, 0, sequence++, warmup);
            owner.own(() -> unregisterCatalog(entry));
            catalogEntry = entry;
        }
    }

    private static <T> void requireUniqueOwner(List<OrderedEntry<T>> entries, OwnerScope owner, String kind) {
        for (OrderedEntry<T> entry : entries) {
            if (entry.owner() == owner) throw duplicate(kind, owner);
        }
    }

    private static IllegalStateException duplicate(String kind, OwnerScope owner) {
        return new IllegalStateException("Duplicate " + kind + " handler: " + owner.type().getName());
    }

    private static void unregisterCpu(OrderedEntry<CpuWarmup> entry) {
        synchronized (LOCK) {
            if (CPU.remove(entry)) cpuSnapshot = List.copyOf(CPU);
        }
    }

    private static void unregisterUi(OrderedEntry<UiWarmup> entry) {
        synchronized (LOCK) {
            if (UI.remove(entry)) uiSnapshot = List.copyOf(UI);
        }
    }

    private static void unregisterGpu(OrderedEntry<GpuWarmup> entry) {
        synchronized (LOCK) {
            if (GPU.remove(entry)) gpuSnapshot = List.copyOf(GPU);
        }
    }

    private static void unregisterCatalog(OrderedEntry<CatalogWarmup> entry) {
        synchronized (LOCK) {
            if (catalogEntry == entry) catalogEntry = null;
        }
    }

    static CpuStats runCpuWarmups(ResourceManager resources) {
        CpuStats total = CpuStats.ZERO;
        for (OrderedEntry<CpuWarmup> entry : cpuSnapshot) {
            if (!entry.owner().isActive()) continue;
            try {
                CpuStats stats = entry.handler().prewarm(resources);
                if (stats != null) total = total.plus(stats);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-cpu:" + entry.owner().type().getName(),
                        "Failed to prewarm CPU resources", failure);
            }
        }
        return total;
    }

    static void runUiWarmups() {
        for (OrderedEntry<UiWarmup> entry : uiSnapshot) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().prewarm();
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-ui:" + entry.owner().type().getName(),
                        "Failed to prewarm UI objects", failure);
            }
        }
    }

    public static void runGpuWarmups(CombatantRhi rhi) {
        if (rhi == null) return;
        for (OrderedEntry<GpuWarmup> entry : gpuSnapshot) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().prewarm(rhi);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-gpu:" + entry.owner().type().getName(),
                        "Failed to prewarm GPU resources", failure);
            }
        }
    }

    static boolean prepareCatalogWarmup() {
        OrderedEntry<CatalogWarmup> entry = catalogEntry;
        if (entry == null) return true;
        if (!entry.owner().isActive()) return true;
        try {
            return entry.handler().prepare();
        } catch (RuntimeException failure) {
            DebugLog.warnOnce("prewarm-catalog", "Failed to prepare deferred catalogs", failure);
            return false;
        }
    }

    static int catalogCount() {
        OrderedEntry<CatalogWarmup> entry = catalogEntry;
        if (entry == null || !entry.owner().isActive()) return 0;
        try {
            return Math.max(0, entry.handler().catalogCount());
        } catch (RuntimeException failure) {
            DebugLog.warnOnce("prewarm-catalog-size", "Failed to query deferred catalog count", failure);
            return 0;
        }
    }

    static int catalogItemLimit(int catalog) {
        OrderedEntry<CatalogWarmup> entry = catalogEntry;
        if (entry == null || !entry.owner().isActive()) return 0;
        try {
            return Math.max(0, entry.handler().itemLimit(catalog));
        } catch (RuntimeException failure) {
            DebugLog.warnOnce("prewarm-catalog-limit", "Failed to query deferred catalog budget", failure);
            return -1;
        }
    }

    static List<ItemStack> completedCatalogItems(int catalog, int limit) {
        OrderedEntry<CatalogWarmup> entry = catalogEntry;
        if (entry == null || !entry.owner().isActive()) return List.of();
        if (limit <= 0) return List.of();
        try {
            return entry.handler().completedItems(catalog, limit);
        } catch (RuntimeException failure) {
            DebugLog.warnOnce("prewarm-catalog-items", "Failed to read completed deferred catalog items", failure);
            return null;
        }
    }

    static void invalidateCatalogWarmup() {
        OrderedEntry<CatalogWarmup> entry = catalogEntry;
        if (entry == null || !entry.owner().isActive()) return;
        try {
            entry.handler().invalidate();
        } catch (RuntimeException failure) {
            DebugLog.warnOnce("prewarm-catalog-invalidate", "Failed to invalidate deferred catalogs", failure);
        }
    }

    private static final class EngineAssetCollector {
        @EventHandler(priority = 1002)
        private void onCollect(RenderPrewarmCollectEvent event) {
            for (AssetAutoLoader.FontDefinition font : AssetAutoLoader.fontAssets()) {
                if (font.prewarm()) event.fontAsset(font.declaration());
            }
        }
    }
}
