/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.anticheat.profiles.VulcanProfile;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.SharedConstants;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ContainerInput;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless anticheat verification of realistic inventory revamp flows (ClickPearl hotbar + inventory,
 * AutoArmor, ChestStealer) against both {@link GrimAcProfile} and {@link VulcanProfile}.
 */
class InventoryAntiCheatHeadlessTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ServerboundContainerClickPacket containerClick(
            int containerId, int stateId, int slot, int button, ContainerInput input) {
        return new ServerboundContainerClickPacket(
                containerId, stateId, (short) slot, (byte) button, input,
                Int2ObjectMaps.emptyMap(), HashedStack.EMPTY);
    }

    private static AntiCheatSuite grimAndVulcan() {
        return AntiCheatSuite.of(new GrimAcProfile(), new VulcanProfile());
    }

    @Test
    void grimProfileFlagsContainerClickWhileMovingSprintingSneakingOrUsingItem() {
        // Negative self-test: verify GrimAcProfile's InventoryClickWhileMovingCheck catches moving clicks.
        AuditReport movingReport = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendPacket(new ServerboundPlayerInputPacket(
                    new Input(true, false, false, false, false, false, false)));
            session.sendPacket(containerClick(0, 1, 12, 0, ContainerInput.SWAP));
            session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();
        });
        assertFalse(movingReport.passed(), "Expected GrimAC Inventory check to flag click while moving");
        assertTrue(movingReport.violations().stream().anyMatch(v -> v.check().equals("Inventory")));

        AuditReport usingReport = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.state().setUsingItem(true);
            session.sendPacket(containerClick(0, 1, 12, 0, ContainerInput.QUICK_MOVE));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();
        });
        assertFalse(usingReport.passed(), "Expected GrimAC Inventory check to flag click while using item");
        assertTrue(usingReport.violations().stream().anyMatch(v -> v.check().equals("Inventory")));
    }

    @Test
    void clickPearlHotbarAndInventoryFlowsPassGrimAndVulcan() {
        AuditReport report = grimAndVulcan().run(session -> {
            // Tick 0: stationary baseline on slot 0.
            session.sendSlot(0);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            // Tick 1 (Hotbar ClickPearl): atomic one-shot select slot 4 -> useItem PRE_MOVE; restore deferred to tick 2.
            session.sendSlot(4);
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0.0f, 0.0f));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            // Tick 2: deferred restore back to slot 0 at tick start (PRE_MOVE, >=50ms after prev movement).
            session.sendSlot(0);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            // Tick 3 (Inventory ClickPearl): stationary 1-click SWAP (slot 12 <-> hotbar 0), useItem, swap back, close(0).
            session.sendPacket(containerClick(0, 1, 12, 0, ContainerInput.SWAP));
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 2, 0.0f, 0.0f));
            session.sendPacket(containerClick(0, 2, 12, 0, ContainerInput.SWAP));
            session.sendPacket(new ServerboundContainerClosePacket(0));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();
        });

        assertTrue(report.passed(), () -> "ClickPearl flow violated anticheat:\n" + report.summary());
    }

    @Test
    void autoArmorAndChestStealerFlowsPassGrimAndVulcan() {
        AuditReport report = grimAndVulcan().run(session -> {
            // Tick 0: stop sprinting & moving before AutoArmor synthetic inventory clicks.
            session.sendSprint(true);
            session.stepVanillaMovement(1.0f, 0.0f, false, false, true, 0.0f, 0.0f);
            session.advanceTick();

            // Tick 1: movement lock stops sprint and brings player stationary.
            session.sendSprint(false);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            // Tick 2: AutoArmor equips armor via QUICK_MOVE + 1-click SWAP, then emits ServerboundContainerClosePacket(0).
            session.sendPacket(containerClick(0, 1, 18, 0, ContainerInput.QUICK_MOVE));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            session.sendPacket(containerClick(0, 2, 6, 3, ContainerInput.SWAP));
            session.sendPacket(new ServerboundContainerClosePacket(0));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            // Tick 4-6: ChestStealer loots containerId=3 via QUICK_MOVE (1 click/tick) and closes containerId=3.
            session.sendPacket(containerClick(3, 1, 0, 0, ContainerInput.QUICK_MOVE));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            session.sendPacket(containerClick(3, 2, 1, 0, ContainerInput.QUICK_MOVE));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();

            session.sendPacket(new ServerboundContainerClosePacket(3));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();
        });

        assertTrue(report.passed(), () -> "AutoArmor/ChestStealer flow violated anticheat:\n" + report.summary());
    }
}
