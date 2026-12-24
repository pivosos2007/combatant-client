/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.modules.movement.NoStun;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RotationManager;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GrimNoStunAntiCheatTest {

    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Headless tests skip the resource reload that binds vanilla item components.
        var lookup = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        for (var pending : net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup)) {
            pending.apply();
        }
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void noStunDeclaresNoWebAliasAndGrimDisablesGeneralOverrides() {
        ModuleInfo info = NoStun.class.getAnnotation(ModuleInfo.class);
        assertTrue(java.util.Arrays.asList(info.aliases()).contains("NoWeb"),
                "NoStun must expose the NoWeb alias");
        assertFalse(NoStun.allowsClientMovementOverride(NoStun.Mode.GRIM));
        assertTrue(NoStun.allowsClientMovementOverride(NoStun.Mode.NORMAL));
        assertTrue(NoStun.allowsClientMovementOverride(NoStun.Mode.VULCAN_297));
    }

    @Test
    @SuppressWarnings("unchecked")
    void switchingToGrimKeepsHurtStunEnabledWhileSuppressingSlowdownOverrides() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("GrimNoStunAntiCheatTest");
        NoStun module = new NoStun();
        try {
            assertTrue(module.getAliases().contains("NoWeb"),
                    "NoStun runtime aliases must include NoWeb");
            var mode = (EnumValue<NoStun.Mode>) module.getConfigValues().stream()
                    .filter(v -> v.getName().equals("noStunMode")).findFirst().orElseThrow();
            var speed = (NumberValue<Double>) module.getConfigValues().stream()
                    .filter(v -> v.getName().equals("noStunEatSpeed")).findFirst().orElseThrow();
            speed.set(0.75);
            mode.set(NoStun.Mode.GRIM);
            module.setEnabled(true);

            assertEquals(0.0f, module.getEatSpeed01());
            assertTrue(module.isFunctionEnabled(NoStun.fnNoHurtStun()),
                    "fnNoHurtStun must remain enabled in Mode.GRIM");
            assertFalse(module.isFunctionEnabled(NoStun.fnUseSpeed()));
            assertFalse(module.isFunctionEnabled(NoStun.fnDebuffs()));
            assertFalse(module.isFunctionEnabled(NoStun.fnEnvBlocks()));
            assertFalse(module.isEnvBlockEnabled(NoStun.envWeb()));
            assertFalse(module.isEnvBlockEnabled(NoStun.envHoney()));
            assertFalse(module.isEnvBlockEnabled(NoStun.envSoulSand()));
            assertFalse(module.isEnvBlockEnabled(NoStun.envBerry()));

            // Vanilla cobweb slowdown physics must remain intact in Mode.GRIM for Grim Simulation
            assertFalse(module.shouldCancelSlowMovement(Blocks.COBWEB.defaultBlockState()));
            assertNull(module.getSlowMovementOverride(Blocks.COBWEB.defaultBlockState(), new Vec3(0.25, 0.05, 0.25)));

            mode.set(NoStun.Mode.NORMAL);
            assertEquals(0.75f, module.getEatSpeed01());
            assertTrue(module.isFunctionEnabled(NoStun.fnNoHurtStun()));
            assertTrue(module.isEnvBlockEnabled(NoStun.envWeb()));
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    @Test
    void grimVanillaMovementStreamWithNoStunPassesSimulationCheck() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("GrimNoStunAntiCheatTest simulation");
        NoStun module = new NoStun();
        try {
            @SuppressWarnings("unchecked")
            var mode = (EnumValue<NoStun.Mode>) module.getConfigValues().stream()
                    .filter(v -> v.getName().equals("noStunMode")).findFirst().orElseThrow();
            mode.set(NoStun.Mode.GRIM);
            module.setEnabled(true);

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                for (int tick = 0; tick < 20; tick++) {
                    assertFalse(module.shouldCancelSlowMovement(Blocks.COBWEB.defaultBlockState()));
                    assertNull(module.getSlowMovementOverride(Blocks.COBWEB.defaultBlockState(), new Vec3(0.25, 0.05, 0.25)));
                    session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                    session.advanceTick();
                }
            });
            assertTrue(report.passed(), () -> "Grim NoStun/NoWeb simulation violated GrimAC:\n" + report.summary());
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    @Test
    void sanitizeHurtStunInputClearsSprintOnlyWhenUsingItem() {
        Input sprinting = new Input(true, false, false, false, false, false, true);
        Input preserved = NoStun.sanitizeHurtStunInput(sprinting, sprinting, false);
        assertTrue(preserved.forward());
        assertTrue(preserved.sprint());

        Input cleared = NoStun.sanitizeHurtStunInput(sprinting, sprinting, true);
        assertTrue(cleared.forward());
        assertFalse(cleared.sprint(), "Sprint must be cleared on hurt-stun restore while using an item");
    }

    @Test
    void noSingleplayerServerHardGateExistsInNoStun() throws Exception {
        String source = Files.readString(Path.of(
                "src/modules/client/src/main/java/combatant/client/features/module/modules/movement/NoStun.java"));
        assertFalse(source.contains("hasSingleplayerServer"),
                "NoStun must operate identically in singleplayer and multiplayer");
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimKeepsVanillaItemSpeedAndRestoresConfiguredSpeedOnModeChange() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("GrimNoStunAntiCheatTest food/drink");
        NoStun module = new NoStun();
        try {
            EnumValue<NoStun.Mode> mode = findConfigValue(module, "noStunMode", EnumValue.class);
            BooleanGroupValue functions = findConfigValue(module, "noStunFunctions", BooleanGroupValue.class);
            BooleanGroupValue debuffs = findConfigValue(module, "noStunDebuffs", BooleanGroupValue.class);
            BooleanGroupValue envBlocks = findConfigValue(module, "noStunEnvBlocks", BooleanGroupValue.class);
            NumberValue<Double> speed = findConfigValue(module, "noStunEatSpeed", NumberValue.class);

            // Foods and drinks qualify
            assertTrue(NoStun.isFoodOrConsumable(new ItemStack(Items.APPLE)));
            assertTrue(NoStun.isFoodOrConsumable(new ItemStack(Items.GOLDEN_APPLE)));
            assertTrue(NoStun.isFoodOrConsumable(new ItemStack(Items.COOKED_BEEF)));
            assertTrue(NoStun.isFoodOrConsumable(new ItemStack(Items.POTION)));
            assertTrue(NoStun.isFoodOrConsumable(new ItemStack(Items.MILK_BUCKET)));
            assertTrue(NoStun.isFoodOrConsumable(new ItemStack(Items.HONEY_BOTTLE)));
            ItemStack customConsumable = new ItemStack(Items.STICK);
            customConsumable.set(DataComponents.CONSUMABLE, Consumable.builder().build());
            assertTrue(NoStun.isFoodOrConsumable(customConsumable));

            // Non-food/non-drink usable items MUST be rejected
            assertFalse(NoStun.isFoodOrConsumable(null));
            assertFalse(NoStun.isFoodOrConsumable(ItemStack.EMPTY));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.SHIELD)));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.BOW)));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.CROSSBOW)));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.TRIDENT)));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.SPYGLASS)));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.GOAT_HORN)));
            assertFalse(NoStun.isFoodOrConsumable(new ItemStack(Items.ENDER_PEARL)));

            speed.set(0.8);
            mode.set(NoStun.Mode.GRIM);
            module.setEnabled(true);

            assertFalse(module.isUseSpeedActive(null));
            assertFalse(NoStun.isFoodOrConsumableUse(null));
            assertFalse(module.isFunctionEnabled(NoStun.fnUseSpeed()));
            assertEquals(0.0f, module.getEatSpeed01());
            assertFalse(debuffs.isVisible());
            assertFalse(speed.isVisible());
            assertTrue(envBlocks.isVisible());

            // Cobweb, honey, slime, soul sand overrides remain disabled in Mode.GRIM
            assertFalse(module.shouldCancelSlowMovement(Blocks.COBWEB.defaultBlockState()));
            assertNull(module.getSlowMovementOverride(Blocks.COBWEB.defaultBlockState(), new Vec3(0.25, 0.05, 0.25)));
            assertNull(module.getSlipperinessOverride(Blocks.SLIME_BLOCK, 0.8F));
            assertNull(module.getSlipperinessOverride(Blocks.HONEY_BLOCK, 0.8F));
            assertNull(module.getVelocityMultiplierOverride(Blocks.HONEY_BLOCK, 0.4F));
            assertNull(module.getVelocityMultiplierOverride(Blocks.SOUL_SAND, 0.4F));
            assertEquals(0.4F, module.getSoulSandVelocityMultiplier(0.4F), 1.0e-5f);

            // Switching to NORMAL/VULCAN_297 restores debuff visibility and environment overrides
            mode.set(NoStun.Mode.NORMAL);
            assertTrue(speed.isVisible());
            assertEquals(0.8f, module.getEatSpeed01());
            functions.set(NoStun.fnUseSpeed(), false);
            assertEquals(0.0f, module.getEatSpeed01());
            functions.set(NoStun.fnUseSpeed(), true);
            assertTrue(debuffs.isVisible());
            assertTrue(module.shouldCancelSlowMovement(Blocks.COBWEB.defaultBlockState()));
            assertEquals(1.0F, module.getVelocityMultiplierOverride(Blocks.HONEY_BLOCK, 0.4F), 1.0e-5f);
            assertEquals(1.0F, module.getSoulSandVelocityMultiplier(0.4F), 1.0e-5f);

            mode.set(NoStun.Mode.VULCAN_297);
            assertEquals(0.8f, module.getEatSpeed01());
            assertTrue(debuffs.isVisible());
            assertTrue(module.getSoulSandVelocityMultiplier(0.4F) > 0.4F);
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    @Test
    void vanillaUseInEitherHandPassesPacketOrderModel() {
        // The local profile checks ordering and rotation. It has no item-use prediction check.
        for (InteractionHand hand : InteractionHand.values()) {
            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                session.sendSlot(2);
                session.state().setUsingItem(true);
                session.sendPacket(new ServerboundUseItemPacket(hand, 1, 15.0f, 5.0f));
                for (int tick = 0; tick < 4; tick++) {
                    session.stepVanillaMovement(0.2f, 0.0f, false, false, false, 15.0f, 5.0f);
                    session.advanceTick();
                }
                session.state().setUsingItem(false);
                session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 15.0f, 5.0f);
            });
            assertTrue(report.passed(), report::summary);
        }
    }

    @Test
    void grimProfileDetectsSlotAndUseOrderingRegressions() {
        AuditReport duplicate = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendSlot(2);
            session.sendSlot(2);
        });
        assertTrue(duplicate.hasViolation(GrimAcProfile.NAME, "BadPacketsA"), duplicate.summary());
        AuditReport post = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(Vec3.ZERO, 0.0f, 0.0f, true);
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.OFF_HAND, 1, 0.0f, 0.0f));
        });
        assertTrue(post.hasViolation(GrimAcProfile.NAME, "Post"), post.summary());
        AuditReport rotation = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 15.0f, 0.0f));
            session.sendMove(Vec3.ZERO, 0.0f, 0.0f, true);
        });
        assertTrue(rotation.hasViolation(GrimAcProfile.NAME, "BadPacketsJ"), rotation.summary());
    }

    @Test
    void grimNoSlowAlternatingTickCadenceAvoidsConsecutiveFlagsAndMatchesFlipItemPrediction() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("GrimNoStunAntiCheatTest grim noslow cadence");
        NoStun module = new NoStun();
        try {
            var shouldBoost = NoStun.class.getDeclaredMethod("shouldBoostGrimNoSlowTick", int.class);
            shouldBoost.setAccessible(true);

            // Model GrimAC 2.3.74 NoSlow.onPredictionComplete + PredictionEngine isFlipItem branch:
            // - Multiplier must be strictly 0.2f (slowed) or 1.0f (isFlipItem) for 0.0 Simulation offset
            // - NoSlow flags only when offset > 0.001 on two consecutive ticks (flaggedLastTick == true)
            boolean grimFlaggedLastTick = false;
            int noSlowFlags = 0;
            int simulationFlags = 0;
            double multiplierSum = 0.0;
            int boostedTicks = 0;

            for (int tick = 10; tick < 42; tick++) {
                boolean boost = (boolean) shouldBoost.invoke(module, tick);
                // Same-tick re-entry must be idempotent
                assertEquals(boost, shouldBoost.invoke(module, tick));

                float mult = boost ? 1.0F : 0.2F;
                multiplierSum += mult;
                if (boost) boostedTicks++;

                // PredictionEngine branches {0.2f, 1.0f} -> both have 0.0 Simulation offset
                boolean matchesVanillaOrFlip = Math.abs(mult - 0.2F) < 1e-6F || Math.abs(mult - 1.0F) < 1e-6F;
                if (!matchesVanillaOrFlip) {
                    simulationFlags++;
                }

                // NoSlow only inspects non-flip vectors (0.2f)
                boolean exceedsNoSlowOffset = Math.abs(mult - 0.2F) > 0.001F;
                if (exceedsNoSlowOffset) {
                    if (grimFlaggedLastTick) {
                        noSlowFlags++;
                    }
                    grimFlaggedLastTick = true;
                } else {
                    grimFlaggedLastTick = false;
                }
            }

            assertEquals(0, simulationFlags, "Grim NoSlow must stay on exact 0.2f/1.0f branches");
            assertEquals(0, noSlowFlags, "Grim NoSlow must never boost two consecutive ticks");
            assertEquals(16, boostedTicks, "Half of all eating ticks should run at full 1.0f speed");
            assertEquals(0.60, multiplierSum / 32.0, 1e-6, "Average eating speed should be 3x vanilla (0.60 vs 0.20)");

            // Tick gap or disable must reset to a safe vanilla tick first
            assertFalse((boolean) shouldBoost.invoke(module, 100));
            assertTrue((boolean) shouldBoost.invoke(module, 101));
            module.onDisable();
            assertFalse((boolean) shouldBoost.invoke(module, 102));
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends ConfigValue<?>> T findConfigValue(NoStun module, String name, Class<T> type) {
        for (ConfigValue<?> value : module.getConfigValues()) {
            if (name.equals(value.getName())) {
                return (T) value;
            }
        }
        throw new AssertionError("Missing config value: " + name);
    }
}
