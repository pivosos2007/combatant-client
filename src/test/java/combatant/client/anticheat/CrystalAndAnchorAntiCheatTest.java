/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.anticheat.profiles.VulcanProfile;
import combatant.client.features.module.modules.combat.anchormacro.AnchorMacroPlanner;
import combatant.client.features.module.modules.combat.anchormacro.AnchorSafety;
import combatant.client.features.module.modules.combat.anchormacro.AnchorSlotPicker;
import combatant.client.features.module.modules.combat.anchormacro.DoubleAnchorLayout;
import combatant.client.features.module.modules.combat.autoanchor.AutoAnchorInteractionUtil;
import combatant.client.features.module.modules.combat.autocrystal.AutoCrystalInteractionUtil;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless multi-anticheat integration tests exercising Combatant's real Crystal & Anchor
 * interaction utilities, planners, and protocol invariants across all 8 anticheat profiles.
 */
class CrystalAndAnchorAntiCheatTest {

    private static float quantize(float from, float to, double gcd) {
        return from + (float) (Math.round((to - from) / gcd) * gcd);
    }

    private static Rotation aimAt(HeadlessSession session, Rotation current, Vec3 target) {
        float[] raw = RotationUtil.getRotations(session.state().eyePosition(), target);
        double gcd = session.state().gcdStep();
        float yaw = quantize(current.yaw(), raw[0], gcd);
        float pitch = (float) Math.max(-90.0, Math.min(90.0, quantize(current.pitch(), raw[1], gcd)));
        return new Rotation(yaw, pitch).normalize();
    }

    @Test
    void autoCrystalPlaceAndBreakCyclePassesAllEightProfiles() {
        BlockPos base = new BlockPos(0, 64, 2);
        Vec3 topCenter = new Vec3(0.5, 65.0, 2.5);
        AABB crystalBox = AutoCrystalInteractionUtil.predictedCrystalBox(base);
        Vec3 crystalCenter = AutoCrystalInteractionUtil.crystalVec(base);

        // Pure helper sanity & NaN/Inf guards
        assertTrue(AutoCrystalInteractionUtil.isValidHitVecOnFace(base, Direction.UP, topCenter));
        assertFalse(AutoCrystalInteractionUtil.isValidHitVecOnFace(base, Direction.UP, new Vec3(0.5, 64.5, 2.5)));
        assertFalse(AutoCrystalInteractionUtil.isValidHitVecOnFace(base, Direction.UP, new Vec3(Double.NaN, 65.0, 2.5)));
        assertFalse(AutoCrystalInteractionUtil.rayEntersFace(new Vec3(Double.NaN, 65.62, 0.0), new Vec3(0, 0, 1), base, Direction.UP, 4.5));
        assertFalse(AutoCrystalInteractionUtil.rayHitsBox(new Vec3(0, 65.62, 0), new Vec3(0, 0, Double.POSITIVE_INFINITY), crystalBox, 4.5));
        assertFalse(AutoCrystalInteractionUtil.rayHitsBox(new Vec3(0, 65.62, 0), new Vec3(0, 0, 1), crystalBox, -1.0));
        assertTrue(AutoCrystalInteractionUtil.distanceSqToBox(new Vec3(0, 65.62, 0), crystalBox) < 9.0);

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            Rotation current = new Rotation(0.0f, 0.0f);
            session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID, crystalBox);

            // Tick 0: align GCD rotation to base top face (PRE_MOVE)
            current = aimAt(session, current, topCenter);
            assertTrue(AutoCrystalInteractionUtil.rayEntersFace(
                    session.state().eyePosition(), current.directionVector(), base, Direction.UP, 4.5));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 1: select crystal slot + place crystal on UP face (1 action/tick, PRE_MOVE)
            session.sendSlot(4);
            BlockHitResult placeHit = new BlockHitResult(topCenter, Direction.UP, base, false);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, placeHit, 1));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 2: aim at predicted crystal box
            current = aimAt(session, current, crystalCenter);
            assertTrue(AutoCrystalInteractionUtil.rayHitsBox(
                    session.state().eyePosition(), current.directionVector(), crystalBox, 4.5));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 3: break crystal with swing (PRE_MOVE, separate tick from placement)
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();
        });

        assertTrue(report.passed(), () -> "AutoCrystal place/break cycle violated anticheat:\n" + report.summary());
    }

    @Test
    void autoHitCrystalCycleNeverEmitsSlotSwitchAfterAttack() {
        BlockPos support = new BlockPos(0, 64, 3);
        BlockPos obsidian = new BlockPos(0, 64, 2);
        Vec3 supportNorth = new Vec3(0.5, 64.5, 3.0);
        Vec3 obsidianTop = new Vec3(0.5, 65.0, 2.5);
        AABB crystalBox = AutoCrystalInteractionUtil.predictedCrystalBox(obsidian);

        AuditReport clean = AntiCheatSuite.allProfiles().run(session -> {
            Rotation current = new Rotation(0.0f, 0.0f);
            session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID, crystalBox);

            // Tick 0: aim at support north face before placing obsidian
            current = aimAt(session, current, supportNorth);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 1: select obsidian (slot 2) and place on support
            session.sendSlot(2);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(supportNorth, Direction.NORTH, support, false), 1));
            current = aimAt(session, current, obsidianTop);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 2: select crystal (slot 3) and place on obsidian
            session.sendSlot(3);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(obsidianTop, Direction.UP, obsidian, false), 2));
            current = aimAt(session, current, crystalBox.getCenter());
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 3: restore original slot (slot 0) BEFORE attack tick (AutoHitCrystal Fix 2)
            session.sendSlot(0);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 4: attack crystal + swing; originalSlot already cleared -> NO post-attack slot switch
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();
        });
        assertTrue(clean.passed(), () -> "AutoHitCrystal clean cycle violated anticheat:\n" + clean.summary());

        // Negative regression: emitting a slot switch AFTER attack in the same tick flags Vulcan BadPackets
        AuditReport postAttackSwap = AntiCheatSuite.of(new VulcanProfile()).run(session -> {
            session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID, crystalBox);
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
            session.sendSlot(0);
            session.advanceTick();
        });
        assertTrue(postAttackSwap.hasViolation(VulcanProfile.NAME, "BadPackets"), postAttackSwap.summary());
    }

    @Test
    void autoAnchorPreMoveCycleAndUsingItemGatePassAllEightProfiles() {
        BlockPos support = new BlockPos(0, 64, 2);
        BlockPos anchorPos = new BlockPos(0, 65, 2);
        Vec3 supportTop = new Vec3(0.5, 65.0, 2.5);
        Vec3 anchorNorth = new Vec3(0.5, 65.5, 2.0);

        assertTrue(AutoAnchorInteractionUtil.isValidHitVecOnFace(support, Direction.UP, supportTop));
        assertTrue(AutoAnchorInteractionUtil.isValidHitVecOnFace(anchorPos, Direction.NORTH, anchorNorth));
        assertFalse(AutoAnchorInteractionUtil.isValidHitVecOnFace(anchorPos, Direction.NORTH, new Vec3(0.5, 65.5, 3.0)));
        assertFalse(AutoAnchorInteractionUtil.isValidHitVecOnFace(anchorPos, Direction.UP, new Vec3(0.5, Double.POSITIVE_INFINITY, 2.5)));

        // Clean PRE_MOVE place -> charge -> detonate cycle passes all 8 profiles
        AuditReport clean = AntiCheatSuite.allProfiles().run(session -> {
            Rotation current = new Rotation(0.0f, 0.0f);

            // Tick 0: aim at support top face
            current = aimAt(session, current, supportTop);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 1: place anchor (slot 5) in PRE_MOVE
            session.sendSlot(5);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(supportTop, Direction.UP, support, false), 1));
            current = aimAt(session, current, anchorNorth);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 2: charge anchor with glowstone (slot 6) in PRE_MOVE
            session.sendSlot(6);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(anchorNorth, Direction.NORTH, anchorPos, false), 2));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();

            // Tick 3: detonate with totem/sword (slot 0) in PRE_MOVE
            session.sendSlot(0);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(anchorNorth, Direction.NORTH, anchorPos, false), 3));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
            session.advanceTick();
        });
        assertTrue(clean.passed(), () -> "AutoAnchor PRE_MOVE cycle violated anticheat:\n" + clean.summary());

        // Negative: POST_MOVE ServerboundUseItemOnPacket flags GrimAC Post
        AuditReport postPlace = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(supportTop, Direction.UP, support, false), 1));
        });
        assertTrue(postPlace.hasViolation(GrimAcProfile.NAME, "Post"), postPlace.summary());

        // Negative: placing while using item (shield/food/bow) flags GrimAC MultiActions
        AuditReport multiActions = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.state().setUsingItem(true);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(supportTop, Direction.UP, support, false), 1));
        });
        assertTrue(multiActions.hasViolation(GrimAcProfile.NAME, "MultiActions"), multiActions.summary());

        // Negative: out-of-bounds hitVec flags GrimAC FabricatedPlace & Vulcan BadPackets5
        AuditReport fabricated = AntiCheatSuite.of(new GrimAcProfile(), new VulcanProfile()).run(session -> {
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(0.5, 66.2, 2.5), Direction.UP, support, false), 1));
        });
        assertTrue(fabricated.hasViolation(GrimAcProfile.NAME, "FabricatedPlace"), fabricated.summary());
        assertTrue(fabricated.hasViolation(VulcanProfile.NAME, "BadPackets5"), fabricated.summary());
    }

    @Test
    void anchorMacroAndDoubleAnchorPlannersPassAllEightProfiles() {
        AnchorSlotPicker.ItemKind[] hotbar = {
                AnchorSlotPicker.ItemKind.SWORD,
                AnchorSlotPicker.ItemKind.TOTEM,
                AnchorSlotPicker.ItemKind.ANCHOR,
                AnchorSlotPicker.ItemKind.GLOWSTONE,
                AnchorSlotPicker.ItemKind.EMPTY,
                AnchorSlotPicker.ItemKind.EMPTY,
                AnchorSlotPicker.ItemKind.EMPTY,
                AnchorSlotPicker.ItemKind.EMPTY,
                AnchorSlotPicker.ItemKind.EMPTY
        };

        int anchorSlot = AnchorSlotPicker.pick(hotbar, 0, AnchorSlotPicker.ItemKind.ANCHOR);
        int glowSlot = AnchorSlotPicker.pick(hotbar, anchorSlot, AnchorSlotPicker.ItemKind.GLOWSTONE);
        int detSlot = AnchorSlotPicker.pickDetonator(hotbar, glowSlot, AnchorSlotPicker.DetonatorPreference.TOTEM);
        assertEquals(2, anchorSlot);
        assertEquals(3, glowSlot);
        assertEquals(1, detSlot);

        // Safety gate checks
        assertTrue(AnchorSafety.detonationAllowed(6.0f, 8.0f, 20.0f, false, false));
        assertFalse(AnchorSafety.detonationAllowed(10.0f, 8.0f, 20.0f, true, true));
        assertFalse(AnchorSafety.detonationAllowed(7.8f, 8.0f, 8.0f, false, false));
        assertTrue(AnchorSafety.detonationAllowed(7.8f, 8.0f, 8.0f, true, true));

        // DoubleAnchor layout selection (feet level y=64 -> anchor at y=65 and stacked y=66)
        BlockPos first = new BlockPos(0, 65, 2);
        BlockPos second = DoubleAnchorLayout.chooseSecond(first, DoubleAnchorLayout.Layout.STACKED, pos -> true);
        assertNotNull(second);
        assertEquals(first.above(), second);

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            Rotation current = new Rotation(0.0f, 0.0f);
            int seq = 1;
            int selected = 0;

            for (BlockPos anchorPos : new BlockPos[]{first, second}) {
                BlockPos below = anchorPos.below();
                Vec3 placeVec = new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5);
                Vec3 faceVec = new Vec3(anchorPos.getX() + 0.5, anchorPos.getY() + 0.5, anchorPos.getZ());

                // Step 1: PLACE
                AnchorMacroPlanner.Decision d1 = AnchorMacroPlanner.next(
                        new AnchorMacroPlanner.State(false, 0, 1, true, true, true, false));
                assertEquals(AnchorMacroPlanner.Step.PLACE, d1.step());
                if (selected != anchorSlot) {
                    session.sendSlot(anchorSlot);
                    selected = anchorSlot;
                }
                session.sendPacket(new ServerboundUseItemOnPacket(
                        InteractionHand.MAIN_HAND, new BlockHitResult(placeVec, Direction.UP, below, false), seq++));
                current = aimAt(session, current, placeVec);
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
                session.advanceTick();

                // Step 2: CHARGE
                AnchorMacroPlanner.Decision d2 = AnchorMacroPlanner.next(
                        new AnchorMacroPlanner.State(true, 0, 1, true, true, true, false));
                assertEquals(AnchorMacroPlanner.Step.CHARGE, d2.step());
                if (selected != glowSlot) {
                    session.sendSlot(glowSlot);
                    selected = glowSlot;
                }
                session.sendPacket(new ServerboundUseItemOnPacket(
                        InteractionHand.MAIN_HAND, new BlockHitResult(faceVec, Direction.NORTH, anchorPos, false), seq++));
                current = aimAt(session, current, faceVec);
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
                session.advanceTick();

                // Step 3: DETONATE
                AnchorMacroPlanner.Decision d3 = AnchorMacroPlanner.next(
                        new AnchorMacroPlanner.State(true, 1, 1, true, true, true, false));
                assertEquals(AnchorMacroPlanner.Step.DETONATE, d3.step());
                if (selected != detSlot) {
                    session.sendSlot(detSlot);
                    selected = detSlot;
                }
                session.sendPacket(new ServerboundUseItemOnPacket(
                        InteractionHand.MAIN_HAND, new BlockHitResult(faceVec, Direction.NORTH, anchorPos, false), seq++));
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
                session.advanceTick();
            }
        });

        assertTrue(report.passed(), () -> "AnchorMacro/DoubleAnchor planner sequence violated anticheat:\n" + report.summary());
    }

    @Test
    void autoPlaceObsidianWithUnwrappedUseItemMatchesMoveAndPassesGrimBadPacketsJ() {
        BlockPos support = new BlockPos(0, 64, 3);
        Vec3 supportNorth = new Vec3(0.5, 64.5, 3.0);

        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            // Start with unwrapped yaw > 180 (e.g. 200f) matching continuous server yaw
            float unwrappedYaw = 200.0f;
            float pitch = 15.0f;
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, unwrappedYaw, pitch);
            session.advanceTick();

            // Select obsidian slot, place on support face, and emit USE_ITEM with exact matching unwrapped yaw
            session.sendSlot(2);
            session.sendPacket(new ServerboundUseItemOnPacket(
                    InteractionHand.MAIN_HAND, new BlockHitResult(supportNorth, Direction.NORTH, support, false), 1));
            session.sendPacket(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(
                    InteractionHand.MAIN_HAND, 2, unwrappedYaw, pitch));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, unwrappedYaw, pitch);
            session.advanceTick();
        });

        assertTrue(report.passed(), () -> "Obsidian autoplace + unwrapped USE_ITEM violated GrimAC:\n" + report.summary());
    }
}
