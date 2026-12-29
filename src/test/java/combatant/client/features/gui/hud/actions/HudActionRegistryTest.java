/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.actions;

import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HudActionRegistryTest {

    @ModuleInfo(id = "test_hud_probe_alpha", displayName = "HUD Probe Alpha", category = ModuleCategory.MISC)
    private static final class ProbeAlpha extends Module {
        @SettingId("alpha_second") @BindSetting private final ActionBind second = new ActionBind(
                new KeyBindValue("alpha_second", "ALT+A"), BindMode.PRESS);
        @SettingId("alpha_first") @BindSetting private final ActionBind first = new ActionBind(
                new KeyBindValue("alpha_first", "ALT+B"), BindMode.PRESS);
    }

    @ModuleInfo(id = "test_hud_probe_beta", displayName = "HUD Probe Beta", category = ModuleCategory.MISC)
    private static final class ProbeBeta extends Module {
        @SettingId("beta_only") @BindSetting private final ActionBind only = new ActionBind(
                new KeyBindValue("beta_only", "ALT+C"), BindMode.PRESS);
    }

    private ProbeAlpha alpha;
    private ProbeBeta beta;

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("HudActionRegistryTest");
        FailureIsolation.clearSession();
        alpha = new ProbeAlpha();
        beta = new ProbeBeta();
        ModuleManager.register(alpha);
        ModuleManager.register(beta);
    }

    @AfterEach
    void tearDown() {
        alpha.toggleBind().detach();
        for (ActionBind bind : alpha.getActionBinds()) bind.detach();
        beta.toggleBind().detach();
        for (ActionBind bind : beta.getActionBinds()) bind.detach();
        FailureIsolation.clearSession();
        ClientRuntime.markActive("HudActionRegistryTest cleanup");
    }

    private static HudActionRegistry.Definition definition(String moduleId, String actionId, String label,
                                                            java.util.function.Function<Module, HudActionRegistry.State> state) {
        return new HudActionRegistry.Definition(moduleId, actionId, label, "desc", "icon", state);
    }

    private static HudActionRegistry.State state(String label) {
        return new HudActionRegistry.State(ItemStack.EMPTY, true, false, false, 0.0f);
    }

    @Test
    void registersEachActionOnceInOrderAndUnregistersWithOwner() {
        OwnerScope owner = new OwnerScope(HudActionRegistryTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
        String alphaId = alpha.name();
        String betaId = beta.name();
        HudActionRegistry.Definition a2 = definition(alphaId, "alpha_second", "A2", m -> state("A2"));
        HudActionRegistry.Definition b1 = definition(betaId, "beta_only", "B1", m -> state("B1"));
        HudActionRegistry.Definition a1 = definition(alphaId, "alpha_first", "A1", m -> state("A1"));
        try {
            HudActionRegistry.register(owner, a2);
            HudActionRegistry.register(owner, b1);
            HudActionRegistry.register(owner, a1);

            assertEquals(List.of(alphaId + ":alpha_second", betaId + ":beta_only", alphaId + ":alpha_first"),
                    HudActionRegistry.actionIds());
            List<HudActionRegistry.Snapshot> snapshots = HudActionRegistry.snapshots();
            assertEquals(List.of(alphaId + ":alpha_first", alphaId + ":alpha_second", betaId + ":beta_only"),
                    snapshots.stream().map(HudActionRegistry.Snapshot::id).toList());
            assertEquals("A1", snapshots.get(0).label());
            assertEquals("A2", snapshots.get(1).label());
            assertEquals("B1", snapshots.get(2).label());
            assertNotNull(snapshots.get(0).bind());

            assertThrows(IllegalStateException.class,
                    () -> HudActionRegistry.register(owner, definition(alphaId, "alpha_first", "dup", m -> state("dup"))));

            owner.close();
            assertTrue(HudActionRegistry.actionIds().isEmpty());
            assertTrue(HudActionRegistry.snapshots().isEmpty());
            // Re-entry after the owner released its registrations is accepted again.
            OwnerScope second = new OwnerScope(HudActionRegistryTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
            try {
                HudActionRegistry.register(second, a1);
                assertEquals(List.of(alphaId + ":alpha_first"), HudActionRegistry.actionIds());
            } finally {
                second.close();
            }
            assertTrue(HudActionRegistry.actionIds().isEmpty());
        } finally {
            owner.close();
        }
    }

    @Test
    void disabledHudOwnerDoesNotRegisterAndMissingModulesOrBindsAreSkipped() {
        OwnerScope inactive = new OwnerScope(HudActionRegistryTest.class, OwnerScope.Lifetime.CLIENT, () -> false);
        HudActionRegistry.register(inactive, definition(alpha.name(), "alpha_first", "A1", m -> state("A1")));
        assertTrue(HudActionRegistry.actionIds().isEmpty());
        inactive.close();

        OwnerScope active = new OwnerScope(HudActionRegistryTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
        try {
            HudActionRegistry.register(active, definition("missing_hud_module", "x", "X", m -> state("X")));
            HudActionRegistry.register(active, definition(alpha.name(), "missing_action", "M", m -> state("M")));
            HudActionRegistry.register(active, definition(alpha.name(), "alpha_first", "A1", m -> state("A1")));
            assertEquals(List.of(alpha.name() + ":alpha_first"), HudActionRegistry.actionIds());
            assertEquals(1, HudActionRegistry.snapshots().size());
        } finally {
            active.close();
        }
    }

    @Test
    void failingHandlerDoesNotBreakOthersAndCanRecoverOnNextSnapshot() {
        OwnerScope owner = new OwnerScope(HudActionRegistryTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean throwOnce = new AtomicBoolean(true);
        AtomicInteger actionIdCalls = new AtomicInteger();
        try {
            HudActionRegistry.register(owner, definition(alpha.name(), "alpha_first", "A1", m -> {
                calls.incrementAndGet();
                if (throwOnce.getAndSet(false)) throw new IllegalStateException("probe failure");
                return state("A1");
            }));
            HudActionRegistry.register(owner, definition(alpha.name(), "alpha_second", "A2", m -> state("A2")));
            HudActionRegistry.register(owner, definition(beta.name(), "beta_only", "B1", m -> {
                actionIdCalls.incrementAndGet();
                return state("B1");
            }));

            List<HudActionRegistry.Snapshot> first = HudActionRegistry.snapshots();
            assertEquals(List.of(alpha.name() + ":alpha_second", beta.name() + ":beta_only"),
                    first.stream().map(HudActionRegistry.Snapshot::id).toList());
            assertEquals(1, calls.get());

            List<HudActionRegistry.Snapshot> second = HudActionRegistry.snapshots();
            assertEquals(List.of(alpha.name() + ":alpha_first", alpha.name() + ":alpha_second",
                            beta.name() + ":beta_only"),
                    second.stream().map(HudActionRegistry.Snapshot::id).toList());
            assertEquals(2, calls.get());

            int stateCallsBeforeIds = actionIdCalls.get();
            assertEquals(List.of(alpha.name() + ":alpha_first", alpha.name() + ":alpha_second",
                            beta.name() + ":beta_only"),
                    HudActionRegistry.actionIds());
            assertEquals(stateCallsBeforeIds, actionIdCalls.get(), "actionIds must not evaluate state handlers");
        } finally {
            owner.close();
        }
    }

    @Test
    void definitionsStayInHudOwnerAndConsumersHaveNoDirectUiRegistration() throws Exception {
        List<HudActionRegistry.Definition> definitions = HudActionCatalog.definitions();
        assertEquals(List.of("elytrahelper:swap_elytra", "elytrahelper:use_firework",
                        "windjump:windjump", "windjump:windthrow", "clickpearl:clickpearl", "offhand:consume"),
                definitions.stream().map(def -> def.moduleId() + ":" + def.actionId()).toList());
        assertEquals(List.of("Elytra", "Firework", "Wind Jump", "Wind Throw", "Pearl", "Consume"),
                definitions.stream().map(HudActionRegistry.Definition::label).toList());

        for (Path source : List.of(
                Path.of("src/main/java/combatant/client/features/module/modules/player/offhand/OffhandConsumer.java"),
                Path.of("src/main/java/combatant/client/features/module/modules/player/Offhand.java"),
                Path.of("src/main/java/combatant/client/features/module/modules/movement/ElytraHelper.java"),
                Path.of("src/main/java/combatant/client/features/module/modules/movement/WindJump.java"),
                Path.of("src/main/java/combatant/client/features/module/modules/player/ClickPearl.java"))) {
            String text = Files.readString(source, StandardCharsets.UTF_8);
            assertFalse(text.contains("HudActionRegistry"), source + " retains HUD registry UI");
            assertFalse(text.contains("@HudAction"), source + " retains HUD action registration");
            assertFalse(text.contains("Itemizer"), source + " retains Itemizer hint call");
        }
        for (Class<?> type : List.of(combatant.client.features.module.modules.player.offhand.OffhandConsumer.class,
                combatant.client.features.module.modules.player.Offhand.class)) {
            String resource = type.getName().replace('.', '/') + ".class";
            byte[] bytes;
            try (InputStream stream = type.getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(stream, resource);
                bytes = stream.readAllBytes();
            }
            String constants = new String(bytes, StandardCharsets.ISO_8859_1);
            assertFalse(constants.contains("combatant/client/features/gui/hud/actions/HudActionRegistry"), resource);
            assertFalse(constants.contains("combatant/client/features/gui/hud/draggable/impl/Itemizer"), resource);
        }
        String registrySource = Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/actions/HudActionRegistry.java"));
        assertFalse(registrySource.contains("getModules()"), "registry must not scan modules reflectively");
        assertFalse(registrySource.contains("HudAction.class"), "registry must not discover annotations");
        assertTrue(Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/actions/HudActionCatalog.java"))
                .contains("@ClientService"));
    }
}
