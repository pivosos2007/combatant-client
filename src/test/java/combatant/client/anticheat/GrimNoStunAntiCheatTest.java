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
import combatant.client.events.impl.EventSync;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.modules.movement.NoStun;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.player.inventory.PacketWindowTestSupport;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
        Input preserved = NoStun.sanitizeHurtStunInput(sprinting, false);
        assertTrue(preserved.forward());
        assertTrue(preserved.sprint());

        Input cleared = NoStun.sanitizeHurtStunInput(sprinting, true);
        assertTrue(cleared.forward());
        assertFalse(cleared.sprint(), "Sprint must be cleared on hurt-stun restore while using an item");
    }

    @Test
    void noSingleplayerServerHardGateExistsInNoStun() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/combatant/client/features/module/modules/movement/NoStun.java"));
        assertFalse(source.contains("hasSingleplayerServer"),
                "NoStun must operate identically in singleplayer and multiplayer");
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimEnablesEatSpeedForFoodAndDrinksOnlyWhileKeepingEnvAndDebuffOverridesDisabled() {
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

            // Mode.GRIM enables eatSpeed for food/drink, blocks it for shields/bows/empty
            assertEquals(0.8f, module.getEatSpeed01(true), 1.0e-5f);
            assertEquals(0.0f, module.getEatSpeed01(false), 1.0e-5f);
            assertEquals(0.0f, module.getEatSpeed01(), 1.0e-5f);

            // Non-Grim debuff settings must be hidden in Mode.GRIM; eatSpeed and envBlocks (for GrimWebBreak) stay visible
            assertFalse(debuffs.isVisible(), "Non-Grim debuff settings must not be exposed as active in Mode.GRIM");
            assertTrue(speed.isVisible());
            assertTrue(envBlocks.isVisible());

            // Toggling use_speed off disables eatSpeed even for food
            functions.set(NoStun.fnUseSpeed(), false);
            assertEquals(0.0f, module.getEatSpeed01(true), 1.0e-5f);
            functions.set(NoStun.fnUseSpeed(), true);
            assertEquals(0.8f, module.getEatSpeed01(true), 1.0e-5f);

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
            assertTrue(debuffs.isVisible());
            assertTrue(module.shouldCancelSlowMovement(Blocks.COBWEB.defaultBlockState()));
            assertEquals(1.0F, module.getVelocityMultiplierOverride(Blocks.HONEY_BLOCK, 0.4F), 1.0e-5f);
            assertEquals(1.0F, module.getSoulSandVelocityMultiplier(0.4F), 1.0e-5f);

            mode.set(NoStun.Mode.VULCAN_297);
            assertTrue(debuffs.isVisible());
            assertTrue(module.getSoulSandVelocityMultiplier(0.4F) > 0.4F);
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    @Test
    void grimOppositeHandSafetyFiltersBlocksWeaponsAndUsables() {
        assertEquals(InteractionHand.OFF_HAND, NoStun.oppositeHand(InteractionHand.MAIN_HAND));
        assertEquals(InteractionHand.MAIN_HAND, NoStun.oppositeHand(InteractionHand.OFF_HAND));

        // Empty and inert items are safe
        assertTrue(NoStun.isSafeOppositeHandStack(ItemStack.EMPTY));
        assertTrue(NoStun.isSafeOppositeHandStack(new ItemStack(Items.STICK)));
        assertTrue(NoStun.isSafeOppositeHandStack(new ItemStack(Items.DIAMOND_SWORD)));

        // Blocks, totems, shields, bows, consumables, and throwables must be rejected
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.COBBLESTONE)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.TOTEM_OF_UNDYING)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.SHIELD)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.BOW)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.CROSSBOW)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.TRIDENT)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.SPYGLASS)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.GOAT_HORN)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.APPLE)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.POTION)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.ENDER_PEARL)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.WIND_CHARGE)));
        assertFalse(NoStun.isSafeOppositeHandStack(new ItemStack(Items.ELYTRA)));
    }

    @Test
    void grimFoodProtocolGatesSprintInitialTickPostMoveAndPacketWindow() {
        // Sprint blocking only when enabled + Mode.GRIM + use_speed + eatSpeed > 0 + food + not passenger
        assertTrue(NoStun.shouldBlockGrimFoodSprint(true, NoStun.Mode.GRIM, true, 0.5F, true, false));
        assertFalse(NoStun.shouldBlockGrimFoodSprint(false, NoStun.Mode.GRIM, true, 0.5F, true, false));
        assertFalse(NoStun.shouldBlockGrimFoodSprint(true, NoStun.Mode.NORMAL, true, 0.5F, true, false));
        assertFalse(NoStun.shouldBlockGrimFoodSprint(true, NoStun.Mode.GRIM, false, 0.5F, true, false));
        assertFalse(NoStun.shouldBlockGrimFoodSprint(true, NoStun.Mode.GRIM, true, 0.0F, true, false));
        assertFalse(NoStun.shouldBlockGrimFoodSprint(true, NoStun.Mode.GRIM, true, 0.5F, false, false));
        assertFalse(NoStun.shouldBlockGrimFoodSprint(true, NoStun.Mode.GRIM, true, 0.5F, true, true));

        // Opposite-hand packet emission checks
        assertTrue(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                31, 32, true, false, true, false, false));
        // Initial start-use tick (useRemaining == maxDuration) skipped to avoid PacketOrder collision
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                32, 32, true, false, true, false, false));
        // External USE_ITEM already sent this tick -> skipped
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                31, 32, true, false, true, false, true));
        // Already sent this tick -> skipped
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                31, 32, true, false, true, true, false));
        // Post-movement -> skipped (never in POST_MOVE / GameTickEvent after move)
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                31, 32, true, true, true, false, false));
        // Denied item use and completed consumption both leave movement to vanilla.
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                31, 32, true, false, false, false, false));
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                0, 32, true, false, true, false, false));
        // Unsafe opposite hand or sprinting -> skipped
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, true,
                31, 32, true, false, true, false, false));
        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                true, NoStun.Mode.GRIM, true, 0.5F, true, false, false,
                31, 32, false, false, true, false, false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimFoodPreMoveOppositeHandUsePassesGrimAcProfileAndCleansUpState() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("GrimNoStunAntiCheatTest food protocol");
        NoStun module = new NoStun();
        Method onGameTick = PacketWindow.class.getDeclaredMethod("onGameTick", GameTickEvent.class);
        onGameTick.setAccessible(true);
        Method onPacketSend = PacketWindow.class.getDeclaredMethod("onPacketSend", PacketEvent.Send.class);
        onPacketSend.setAccessible(true);
        Method resetWindow = PacketWindow.class.getDeclaredMethod("reset");
        resetWindow.setAccessible(true);
        Method updateRotation = RotationManager.class.getDeclaredMethod("update", Rotation.class);
        updateRotation.setAccessible(true);
        Method onWorldChange = NoStun.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
        onWorldChange.setAccessible(true);

        try {
            resetWindow.invoke(PacketWindow.INSTANCE);
            RotationManager.INSTANCE.clear();
            EnumValue<NoStun.Mode> mode = findConfigValue(module, "noStunMode", EnumValue.class);
            NumberValue<Double> speed = findConfigValue(module, "noStunEatSpeed", NumberValue.class);
            mode.set(NoStun.Mode.GRIM);
            speed.set(1.0);
            module.setEnabled(true);

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                Object combatModule = new Object();
                for (int tick = 0; tick < 12; tick++) {
                    try {
                        onGameTick.invoke(PacketWindow.INSTANCE, new GameTickEvent());
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    assertFalse(PacketWindow.INSTANCE.isPostMovement());

                    boolean sprintAllowed = !NoStun.shouldBlockGrimFoodSprint(
                            module.isEnabled(),
                            mode.get(),
                            true,
                            module.getEatSpeed01(true),
                            true,
                            false);
                    assertFalse(sprintAllowed, "Sprint must be blocked while Grim food NoSlow is active");

                    if (tick == 0) {
                        // Start eating main-hand food on tick 0; opposite-hand packet is skipped (useRemaining == maxDuration)
                        session.state().setUsingItem(true);
                        ServerboundUseItemPacket startEat = new ServerboundUseItemPacket(
                                InteractionHand.MAIN_HAND, 1, 0.0f, 0.0f);
                        session.sendPacket(startEat);
                        try {
                            onPacketSend.invoke(PacketWindow.INSTANCE, new PacketEvent.Send(startEat));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        assertFalse(NoStun.shouldSendGrimFoodOppositeUse(
                                module.isEnabled(), mode.get(), true, module.getEatSpeed01(true),
                                true, false, false, 32, 32,
                                NoStun.isSafeOppositeHandStack(ItemStack.EMPTY),
                                PacketWindow.INSTANCE.isPostMovement(),
                                PacketWindowTestSupport.actionAllowed(InventoryActionKind.USE_ITEM, true),
                                false, true));

                        session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                        try {
                            onPacketSend.invoke(PacketWindow.INSTANCE,
                                    new PacketEvent.Send(new ServerboundMovePlayerPacket.StatusOnly(true, false)));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        session.advanceTick();
                        continue;
                    }

                    // Active rotation target on ticks 4..7 to exercise BadPacketsJ lock synchronization
                    if (tick >= 4 && tick <= 7) {
                        RotationManager.INSTANCE.setRotationTarget(
                                new RotationTarget(new Rotation(170.0f + tick * 5.0f, 12.0f), null, List.of(),
                                        2, 4.0f, false, MovementCorrection.SILENT, null),
                                60, combatModule);
                        try {
                            updateRotation.invoke(RotationManager.INSTANCE, new Rotation(0.0f, 0.0f, true));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    } else if (tick == 8) {
                        RotationManager.INSTANCE.clear(combatModule);
                        try {
                            updateRotation.invoke(RotationManager.INSTANCE, new Rotation(0.0f, 0.0f, true));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }

                    EventSync sync = new EventSync(0.0f, 0.0f);
                    RotationManager.INSTANCE.onSync(sync);

                    int remaining = 32 - tick;
                    assertTrue(NoStun.shouldSendGrimFoodOppositeUse(
                            module.isEnabled(), mode.get(), true, module.getEatSpeed01(true),
                            true, false, false, remaining, 32,
                            NoStun.isSafeOppositeHandStack(new ItemStack(Items.STICK)),
                            PacketWindow.INSTANCE.isPostMovement(),
                            PacketWindowTestSupport.actionAllowed(InventoryActionKind.USE_ITEM, true),
                            false, false));

                    float[] rot = NoStun.resolveSyncUseItemRotation(sync, null);
                    float yaw = rot[0];
                    float pitch = rot[1];
                    RotationManager.INSTANCE.recordUseItemRotationLock(this, tick, yaw, pitch);

                    // Emit sequenced opposite-hand packet strictly in PRE_MOVE
                    ServerboundUseItemPacket offhandUse = new ServerboundUseItemPacket(
                            InteractionHand.OFF_HAND, tick + 1, yaw, pitch);
                    session.sendPacket(offhandUse);
                    try {
                        onPacketSend.invoke(PacketWindow.INSTANCE, new PacketEvent.Send(offhandUse));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }

                    var step = session.stepVanillaMovement(1.0f, 0.0f, false, false, false, yaw, pitch);
                    RotationManager.INSTANCE.onPacketSend(new PacketEvent.Send(
                            new ServerboundMovePlayerPacket.PosRot(
                                    step.position().x, step.position().y, step.position().z,
                                    yaw, pitch, step.onGround(), false)));
                    RotationManager.INSTANCE.clearUseItemRotationLock();
                    session.advanceTick();
                }
            });
            assertTrue(report.passed(), () -> "Grim food NoSlow violated GrimAC:\n" + report.summary());

            // Negative controls: GrimAcProfile must catch Post and BadPacketsJ regressions
            AuditReport postRegression = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                session.sendMove(Vec3.ZERO, 0.0f, 0.0f, true);
                session.sendPacket(new ServerboundUseItemPacket(InteractionHand.OFF_HAND, 1, 0.0f, 0.0f));
            });
            assertTrue(postRegression.hasViolation(GrimAcProfile.NAME, "Post"), postRegression.summary());

            AuditReport badPacketsJ = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                session.sendPacket(new ServerboundUseItemPacket(InteractionHand.OFF_HAND, 1, 15.0f, 0.0f));
                session.sendMove(Vec3.ZERO, 0.0f, 0.0f, true);
            });
            assertTrue(badPacketsJ.hasViolation(GrimAcProfile.NAME, "BadPacketsJ"), badPacketsJ.summary());

            // Verify onDisable & WorldChangeEvent reset internal sync/packet tracking state cleanly
            Field lastSyncField = NoStun.class.getDeclaredField("lastGrimFoodSyncTick");
            lastSyncField.setAccessible(true);
            Field lastExtField = NoStun.class.getDeclaredField("lastExternalUseItemTick");
            lastExtField.setAccessible(true);
            lastSyncField.setInt(module, 42);
            lastExtField.setInt(module, 41);
            onWorldChange.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
            assertEquals(Integer.MIN_VALUE, lastSyncField.getInt(module));
            assertEquals(Integer.MIN_VALUE, lastExtField.getInt(module));

            lastSyncField.setInt(module, 99);
            lastExtField.setInt(module, 98);
            module.onDisable();
            assertEquals(Integer.MIN_VALUE, lastSyncField.getInt(module));
            assertEquals(Integer.MIN_VALUE, lastExtField.getInt(module));
        } finally {
            resetWindow.invoke(PacketWindow.INSTANCE);
            RotationManager.INSTANCE.clear();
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
