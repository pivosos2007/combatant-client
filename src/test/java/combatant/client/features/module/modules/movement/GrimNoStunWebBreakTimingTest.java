/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.anticheat.AntiCheatCheck;
import combatant.client.anticheat.AntiCheatProfile;
import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.HeadlessSession;
import combatant.client.anticheat.RecordedPacket;
import combatant.client.anticheat.Violation;
import combatant.client.config.values.EnumValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Replays NoStun GRIM cobweb breaks as a deterministic packet/tick stream against a
 * GrimAC FastBreak model (2.3.74 / 2.0 head): START delay buffer, predicted vs real
 * break duration from the held tool, and NoSwingBreak.
 */
final class GrimNoStunWebBreakTimingTest {
    private static final int SWORD_SLOT = 3;
    private static final String GRIM = "GrimAC";

    private static float webHardness;
    private static float emptyHandSpeed;
    private static float swordSpeed;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        for (var pending : net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup)) {
            pending.apply();
        }
        BlockState web = Blocks.COBWEB.defaultBlockState();
        webHardness = web.getDestroySpeed(null, BlockPos.ZERO);
        emptyHandSpeed = ItemStack.EMPTY.getDestroySpeed(web);
        swordSpeed = new ItemStack(Items.DIAMOND_SWORD).getDestroySpeed(web);
        assertTrue(webHardness > 0.0F, "cobweb must have positive hardness");
        assertTrue(swordSpeed > emptyHandSpeed, "a sword must mine cobwebs faster than a bare hand");
    }

    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("GrimNoStunWebBreakTimingTest");
    }

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    @SuppressWarnings("unchecked")
    void consecutiveWebBreaksWithoutVanillaPostBreakDelayFlagGrimFastBreakStart() {
        // Old pipeline called startDestroyBlock directly on the next tick and ignored vanilla's
        // five-tick destroyDelay. Grim FastBreak expects ~300 ms between FINISH and the next START.
        Scenario scenario = new Scenario(null, 6, false, false, false, false);
        AuditReport report = AntiCheatSuite.of(scenario.profile).run(scenario::run);

        assertTrue(report.hasViolation(GRIM, "FastBreak"), () -> "Expected Grim FastBreak START violation:\n" + report.summary());
        assertTrue(report.violations().stream().anyMatch(v -> v.detail().startsWith("START")),
                () -> "Expected the START delay buffer to be the failing branch:\n" + report.summary());
        assertEquals(6, scenario.profile.server.broken, "Old packet sequence still lets the server break the webs");
    }

    @Test
    void noDelayDefaultFastBreakOnWebFlagsEarlyFinishWithoutGuard() {
        // NoDelay defaults: Fast Break on, mode NORMAL, progress 0.5. It STOPs+ABORTs at 50% progress.
        Scenario scenario = new Scenario(null, 5, true, false, true, false);
        AuditReport report = AntiCheatSuite.of(scenario.profile).run(scenario::run);

        assertTrue(report.hasViolation(GRIM, "FastBreak"), () -> "Expected Grim FastBreak FINISH violation:\n" + report.summary());
        assertTrue(report.violations().stream().anyMatch(v -> v.detail().startsWith("FINISH")),
                () -> "Expected the premature finish branch to flag:\n" + report.summary());
        assertTrue(scenario.profile.server.broken < 5,
                "Premature STOP+ABORT leaves webs unbroken on the server, matching the reported failure");
    }

    @Test
    void noDelayBreakCooldownZeroingFlagsConsecutiveWebStartsWithoutGuard() {
        // NoDelay's default Break CoolDown type sets destroyDelay to 0 every tick.
        Scenario scenario = new Scenario(null, 6, false, true, true, false);
        AuditReport report = AntiCheatSuite.of(scenario.profile).run(scenario::run);

        assertTrue(report.hasViolation(GRIM, "FastBreak"), () -> "Expected Grim FastBreak START violation:\n" + report.summary());
        assertTrue(report.violations().stream().anyMatch(v -> v.detail().startsWith("START")),
                () -> "Expected START delay branch to flag:\n" + report.summary());
        assertEquals(6, scenario.profile.server.broken, "Full-duration breaks still complete on the server");
    }

    @Test
    void grimWebBreaksAreLegitimateAndCompletelyUnflaggedWithNoDelayEnabled() throws Exception {
        NoStun module = newGrimNoStun();
        try {
            Scenario scenario = new Scenario(module, 6, true, true, true, true);
            AuditReport report = AntiCheatSuite.of(scenario.profile).run(scenario::run);

            assertTrue(report.passed(), () -> "Grim NoStun web break violated Grim checks:\n" + report.summary());
            assertEquals(6, scenario.profile.server.broken, "Every web must be broken on the server");
            assertTrue(scenario.serverWebs.isEmpty(), "Server world must have all webs removed");
            assertEquals(6, scenario.profile.server.startTimes.size());
            assertEquals(6, scenario.profile.server.finishTimes.size());
            assertEquals(0, scenario.profile.server.rejectedStops, "No premature STOP may be sent");
            assertEquals(0, scenario.profile.server.abortCount, "No ABORT may be sent for a legitimate web break");

            double expectedDamage = damagePerTick(new ItemStack(Items.DIAMOND_SWORD), true);
            int expectedTicks = ticksToBreak((float) expectedDamage);
            long expectedDurationMs = expectedTicks * 50L;
            assertTrue(expectedTicks >= 2, "Sword web break should take multiple ticks");

            for (int i = 0; i < 6; i++) {
                assertEquals(SWORD_SLOT, scenario.profile.server.startSlots.get(i),
                        "autoTool slot packet must precede START_DESTROY_BLOCK");
                assertEquals(expectedDamage, scenario.profile.fastBreak.startDamages.get(i), 1.0e-6,
                        "Grim must evaluate START with the same sword damage the client uses");
                assertEquals(expectedDurationMs,
                        scenario.profile.server.finishTimes.get(i) - scenario.profile.server.startTimes.get(i),
                        "Client and server/Grim must agree on the full legitimate break duration");
                if (i > 0) {
                    long gap = scenario.profile.server.startTimes.get(i) - scenario.profile.server.finishTimes.get(i - 1);
                    assertTrue(gap >= 6L * 50L - 1L,
                            "Next START must wait out vanilla's five-tick destroyDelay (gap=" + gap + "ms)");
                }
            }
            assertTrue(scenario.profile.server.startTimes.get(1) - scenario.profile.server.finishTimes.get(0) >= 300L,
                    "NoDelay guard must preserve the ~300 ms FINISH -> START gap for Grim FastBreak");
        } finally {
            closeModule(module);
        }
    }

    @Test
    void grimWebBreaksStayLegitimateWithoutNoDelay() throws Exception {
        NoStun module = newGrimNoStun();
        try {
            Scenario scenario = new Scenario(module, 4, false, false, true, true);
            AuditReport report = AntiCheatSuite.of(scenario.profile).run(scenario::run);

            assertTrue(report.passed(), () -> "Grim NoStun web break without NoDelay violated Grim checks:\n" + report.summary());
            assertEquals(4, scenario.profile.server.broken);
            for (int i = 1; i < 4; i++) {
                long gap = scenario.profile.server.startTimes.get(i) - scenario.profile.server.finishTimes.get(i - 1);
                assertTrue(gap >= 300L, "Vanilla post-break delay must hold between webs, gap=" + gap);
            }
        } finally {
            closeModule(module);
        }
    }

    @Test
    void autoToolLeaseOrderPutsHeldSlotBeforeDigStart() throws Exception {
        NoStun module = newGrimNoStun();
        try {
            Scenario scenario = new Scenario(module, 3, false, false, true, true);
            AuditReport report = AntiCheatSuite.of(scenario.profile).run(scenario::run);
            assertTrue(report.passed(), report::summary);

            List<RecordedPacket> history = scenario.history();
            int lastSlotPacketIndex = -1;
            int slotSeen = 0;
            int starts = 0;
            for (int i = 0; i < history.size(); i++) {
                Packet<?> packet = history.get(i).packet();
                if (packet instanceof ServerboundSetCarriedItemPacket slot) {
                    lastSlotPacketIndex = i;
                    slotSeen = slot.getSlot();
                } else if (packet instanceof ServerboundPlayerActionPacket action
                        && action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
                    assertEquals(SWORD_SLOT, slotSeen, "START_DESTROY_BLOCK must follow the slot lease");
                    assertTrue(lastSlotPacketIndex >= 0 && lastSlotPacketIndex < i,
                            "HELD_ITEM_CHANGE must be sent before START_DESTROY_BLOCK");
                    starts++;
                }
            }
            assertEquals(3, starts);
        } finally {
            closeModule(module);
        }
    }

    private static NoStun newGrimNoStun() {
        NoStun module = new NoStun();
        @SuppressWarnings("unchecked")
        EnumValue<NoStun.Mode> mode = (EnumValue<NoStun.Mode>) module.getConfigValues().stream()
                .filter(v -> v.getName().equals("noStunMode")).findFirst().orElseThrow();
        mode.set(NoStun.Mode.GRIM);
        module.setEnabled(true);
        return module;
    }

    private static void closeModule(NoStun module) {
        if (module == null) return;
        module.setEnabled(false);
        module.toggleBind().detach();
    }

    private static void setField(Object target, Class<?> owner, String name, Object value) {
        if (target == null) return;
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot set " + name, e);
        }
    }

    private static double damagePerTick(ItemStack stack, boolean onGround) {
        BlockState web = Blocks.COBWEB.defaultBlockState();
        float speed = stack.getDestroySpeed(web);
        if (speed > 1.0F) {
            // Test hotbar has no Efficiency enchantment and the player has no effects/attributes.
        }
        if (!onGround) speed /= 5.0F;
        boolean canHarvest = !web.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(web);
        return speed / webHardness / (canHarvest ? 30.0F : 100.0F);
    }

    private static int ticksToBreak(float damagePerTick) {
        float progress = 0.0F;
        int ticks = 0;
        while (progress < 1.0F && ticks < 10_000) {
            progress += damagePerTick;
            ticks++;
        }
        return ticks;
    }

    private static final class Hotbar {
        private final ItemStack[] slots;

        Hotbar(ItemStack[] slots) {
            this.slots = slots;
        }

        ItemStack get(int slot) {
            return slot >= 0 && slot < slots.length ? slots[slot] : ItemStack.EMPTY;
        }

        double damage(int slot, boolean onGround) {
            return damagePerTick(get(slot), onGround);
        }

        int bestSlot(boolean onGround) {
            int best = -1;
            double bestDamage = 0.0;
            for (int slot = 0; slot < 9; slot++) {
                double damage = damage(slot, onGround);
                if (damage > bestDamage) {
                    bestDamage = damage;
                    best = slot;
                }
            }
            return best;
        }
    }

    private static final class Scenario {
        final NoStun module;
        final int webCount;
        final boolean noDelayFastBreak;
        final boolean noDelayBreakCooldown;
        final boolean usePostBreakCooldown;
        final boolean guardsActive;
        final Hotbar hotbar;
        final Set<BlockPos> serverWebs = new LinkedHashSet<>();
        final Set<BlockPos> clientWebs = new LinkedHashSet<>();
        final GrimProfile profile;
        final List<BlockPos> webOrder = new ArrayList<>();

        Scenario(NoStun module, int webCount, boolean noDelayFastBreak, boolean noDelayBreakCooldown,
                 boolean usePostBreakCooldown, boolean guardsActive) {
            this.module = module;
            this.webCount = webCount;
            this.noDelayFastBreak = noDelayFastBreak;
            this.noDelayBreakCooldown = noDelayBreakCooldown;
            this.usePostBreakCooldown = usePostBreakCooldown;
            this.guardsActive = guardsActive;
            ItemStack[] slots = new ItemStack[9];
            Arrays.fill(slots, ItemStack.EMPTY);
            slots[SWORD_SLOT] = new ItemStack(Items.DIAMOND_SWORD);
            this.hotbar = new Hotbar(slots);
            for (int i = 0; i < webCount; i++) {
                BlockPos pos = new BlockPos(0, 64 + i * 2, 0);
                webOrder.add(pos);
                serverWebs.add(pos);
                clientWebs.add(pos);
            }
            this.profile = new GrimProfile(serverWebs, hotbar);
            setField(module, NoStun.class, "grimWebTarget", null);
            setField(module, NoStun.class, "grimWebBreakFinishedTick", Integer.MIN_VALUE);
        }

        List<RecordedPacket> history() {
            return profile.history;
        }

        void run(HeadlessSession session) {
            int tick = 0;
            int cooldown = 0;
            int selectedSlot = 0;
            boolean breaking = false;
            float progress = 0.0F;
            double activeDamage = 0.0;
            BlockPos target = null;
            BlockPos currentBreakingPos = null;
            BlockPos lastBoosted = null;
            int lastFinishedTick = Integer.MIN_VALUE;
            int maxTicks = webCount * 80 + 200;

            while (tick < maxTicks && (!clientWebs.isEmpty() || breaking)) {
                boolean oldStillWeb = target != null && clientWebs.contains(target);
                lastFinishedTick = NoStun.grimWebBreakFinishedTickAfterTarget(
                        lastFinishedTick, target != null, oldStillWeb, tick);
                setField(module, NoStun.class, "grimWebBreakFinishedTick", lastFinishedTick);

                if (!breaking) {
                    if (oldStillWeb && target != null) {
                        // Keep the current web target.
                    } else if (!clientWebs.isEmpty()) {
                        target = clientWebs.iterator().next();
                    } else {
                        target = null;
                    }
                }
                setField(module, NoStun.class, "grimWebTarget", target);

                if (!breaking && target != null) {
                    if (usePostBreakCooldown && BlockInteractionPipeline.breakStartBlockedByCooldown(cooldown)) {
                        cooldown = BlockInteractionPipeline.advanceBreakStartCooldown(cooldown);
                        session.sendPacket(ServerboundPunchPacket.INSTANCE);
                    } else {
                        // AutoTool lease: the slot change must leave before START_DESTROY_BLOCK.
                        int wantedSlot = hotbar.bestSlot(true);
                        if (wantedSlot >= 0 && wantedSlot != selectedSlot) {
                            session.sendPacket(new ServerboundSetCarriedItemPacket(wantedSlot));
                            selectedSlot = wantedSlot;
                        }
                        currentBreakingPos = target;
                        session.sendPacket(new ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, target, Direction.UP));
                        session.sendPacket(ServerboundPunchPacket.INSTANCE);
                        activeDamage = hotbar.damage(selectedSlot, true);
                        breaking = true;
                        progress = 0.0F;
                    }
                } else if (breaking) {
                    progress += (float) activeDamage;
                    if (progress >= 1.0F) {
                        session.sendPacket(new ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, target, Direction.UP));
                        session.sendPacket(ServerboundPunchPacket.INSTANCE);
                        breaking = false;
                        cooldown = 5; // vanilla continueDestroyBlock sets destroyDelay = 5 on finish
                        clientWebs.remove(target);
                    } else {
                        session.sendPacket(ServerboundPunchPacket.INSTANCE);
                    }
                }

                session.sendMove(session.state().position(), 0.0F, 0.0F, true);

                if (breaking) {
                    if (noDelayFastBreak && progress >= 0.5F && !target.equals(lastBoosted)) {
                        boolean suppressed = guardsActive && module != null
                                && module.ownsGrimWebBreak(currentBreakingPos);
                        if (!suppressed) {
                            session.sendPacket(new ServerboundPlayerActionPacket(
                                    ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, currentBreakingPos, Direction.UP));
                            session.sendPacket(new ServerboundPlayerActionPacket(
                                    ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, currentBreakingPos, Direction.UP));
                            lastBoosted = target;
                        }
                    }
                } else {
                    lastBoosted = null;
                }
                if (noDelayBreakCooldown && cooldown > 0) {
                    boolean protectedTiming = guardsActive && module != null
                            && module.shouldKeepGrimWebBreakTiming(currentBreakingPos, tick + 1);
                    if (!protectedTiming) {
                        cooldown = 0;
                    }
                }
                session.sendPacket(ServerboundClientTickEndPacket.INSTANCE);
                session.advanceTick();
                tick++;
            }
            assertTrue(!breaking || tick < maxTicks, "Scenario stalled while breaking a web");
        }
    }

    private static final class GrimProfile implements AntiCheatProfile {
        private final FastBreakCheck fastBreak;
        private final NoSwingBreakCheck noSwing;
        private final ServerBreakSimCheck server;
        private final List<RecordedPacket> history = new ArrayList<>();

        private GrimProfile(Set<BlockPos> serverWebs, Hotbar hotbar) {
            this.fastBreak = new FastBreakCheck(serverWebs, hotbar);
            this.noSwing = new NoSwingBreakCheck();
            this.server = new ServerBreakSimCheck(serverWebs);
        }

        @Override
        public String name() {
            return GRIM;
        }

        @Override
        public List<AntiCheatCheck> checks() {
            return List.of(fastBreak, noSwing, server);
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket packet, List<Violation> violations) {
            history.add(packet);
            AntiCheatProfile.super.onPacket(session, packet, violations);
        }
    }

    /**
     * Mirrors GrimAC FastBreak (2.3.74 / 2.0 head): START delay buffer around vanilla's
     * destroyDelay, and FINISH duration from the maximum observed held-tool block damage.
     */
    private static final class FastBreakCheck implements AntiCheatCheck {
        private final Set<BlockPos> serverWebs;
        private final Hotbar hotbar;
        private BlockPos targetBlockPosition;
        private double maximumBlockDamage;
        private long lastFinishBreak;
        private long startBreak;
        private double blockBreakBalance;
        private double blockDelayBalance;
        final List<Double> startDamages = new ArrayList<>();

        FastBreakCheck(Set<BlockPos> serverWebs, Hotbar hotbar) {
            this.serverWebs = serverWebs;
            this.hotbar = hotbar;
        }

        @Override
        public String name() {
            return "FastBreak";
        }

        private double damageAt(BlockPos pos, HeadlessSession session) {
            if (pos == null || !serverWebs.contains(pos)) return 0.0;
            return hotbar.damage(session.state().selectedSlot(), session.state().onGround());
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) return;
            Packet<?> packet = recorded.packet();
            if (packet instanceof ServerboundPlayerActionPacket action) {
                if (action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
                    long now = recorded.timeMs();
                    startBreak = now - (targetBlockPosition == null ? 50 : 0);
                    targetBlockPosition = action.getPos();
                    maximumBlockDamage = damageAt(action.getPos(), session);
                    startDamages.add(maximumBlockDamage);
                    long breakDelay = now - lastFinishBreak;
                    if (breakDelay >= 275) {
                        blockDelayBalance *= 0.9;
                    } else {
                        blockDelayBalance += 300 - breakDelay;
                    }
                    if (blockDelayBalance > 1000) {
                        violations.add(new Violation(GRIM, name(), Violation.Severity.FLAG,
                                recorded.tick(), now, "START delay=" + breakDelay + " balance=" + blockDelayBalance));
                    }
                    clampBalance();
                } else if (action.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK
                        && targetBlockPosition != null) {
                    long now = recorded.timeMs();
                    double predictedTime = maximumBlockDamage <= 0.0 ? 0.0
                            : Math.ceil(1.0 / maximumBlockDamage) * 50.0;
                    double realTime = now - startBreak;
                    double diff = predictedTime - realTime;
                    clampBalance();
                    if (diff < 25) {
                        blockBreakBalance *= 0.9;
                    } else {
                        blockBreakBalance += diff;
                    }
                    if (blockBreakBalance > 1000) {
                        violations.add(new Violation(GRIM, name(), Violation.Severity.FLAG,
                                recorded.tick(), now, "FINISH diff=" + diff + " balance=" + blockBreakBalance));
                    }
                    lastFinishBreak = startBreak = now;
                }
                return;
            }
            if (packet instanceof ServerboundMovePlayerPacket || packet instanceof ServerboundPunchPacket) {
                if (targetBlockPosition != null) {
                    maximumBlockDamage = Math.max(maximumBlockDamage, damageAt(targetBlockPosition, session));
                }
            }
        }

        private void clampBalance() {
            double limit = 1000.0;
            blockBreakBalance = Math.max(-limit, Math.min(limit, blockBreakBalance));
            blockDelayBalance = Math.max(-limit, Math.min(limit, blockDelayBalance));
        }

        @Override
        public void reset() {
            targetBlockPosition = null;
            maximumBlockDamage = 0.0;
            lastFinishBreak = 0L;
            startBreak = 0L;
            blockBreakBalance = 0.0;
            blockDelayBalance = 0.0;
            startDamages.clear();
        }
    }

    /** Mirrors GrimAC NoSwingBreak: any non-cancel break action needs an animation in the tick. */
    private static final class NoSwingBreakCheck implements AntiCheatCheck {
        private boolean sentAnimation;
        private boolean sentBreak;

        @Override
        public String name() {
            return "NoSwingBreak";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) return;
            Packet<?> packet = recorded.packet();
            if (packet instanceof ServerboundPunchPacket) {
                sentAnimation = true;
            }
            if (packet instanceof ServerboundPlayerActionPacket action) {
                if (action.getAction() != ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK) {
                    sentBreak = true;
                }
            } else if (packet instanceof ServerboundClientTickEndPacket) {
                if (sentBreak && !sentAnimation) {
                    violations.add(new Violation(GRIM, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "break action without swing"));
                }
                sentAnimation = false;
                sentBreak = false;
            }
        }

        @Override
        public void reset() {
            sentAnimation = false;
            sentBreak = false;
        }
    }

    /**
     * Models the vanilla server break handshake: START opens a target, STOP is accepted only when
     * enough ticks elapsed with the held tool (f = damage * (ticks + 1) >= 0.7), ABORT cancels it.
     */
    private static final class ServerBreakSimCheck implements AntiCheatCheck {
        private final Set<BlockPos> serverWebs;
        final List<Long> startTimes = new ArrayList<>();
        final List<Long> finishTimes = new ArrayList<>();
        final List<Integer> startSlots = new ArrayList<>();
        int broken;
        int rejectedStops;
        int abortCount;
        private BlockPos activeTarget;
        private double activeDamage;
        private long activeStartMs;

        ServerBreakSimCheck(Set<BlockPos> serverWebs) {
            this.serverWebs = serverWebs;
        }

        @Override
        public String name() {
            return "ServerBreakSim";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) return;
            if (!(recorded.packet() instanceof ServerboundPlayerActionPacket action)) return;
            long now = recorded.timeMs();
            switch (action.getAction()) {
                case START_DESTROY_BLOCK -> {
                    activeTarget = action.getPos();
                    activeStartMs = now;
                    int slot = session.state().selectedSlot();
                    activeDamage = damageForSlot(session, slot);
                    startTimes.add(now);
                    startSlots.add(slot);
                }
                case STOP_DESTROY_BLOCK -> {
                    if (activeTarget != null && action.getPos().equals(activeTarget)
                            && serverWebs.contains(action.getPos())) {
                        long elapsedTicks = Math.round((now - activeStartMs) / 50.0);
                        boolean valid = activeDamage * (elapsedTicks + 1L) >= 0.7 - 1.0e-9;
                        if (valid) {
                            serverWebs.remove(action.getPos());
                            broken++;
                            finishTimes.add(now);
                            activeTarget = null;
                        } else {
                            rejectedStops++;
                        }
                    }
                }
                case ABORT_DESTROY_BLOCK -> {
                    abortCount++;
                    if (activeTarget != null && action.getPos().equals(activeTarget)) {
                        activeTarget = null;
                    }
                }
                default -> {
                }
            }
        }

        private static double damageForSlot(HeadlessSession session, int slot) {
            ItemStack stack = ItemStack.EMPTY;
            if (slot == SWORD_SLOT) {
                stack = new ItemStack(Items.DIAMOND_SWORD);
            }
            return damagePerTick(stack, session.state().onGround());
        }

        @Override
        public void reset() {
            startTimes.clear();
            finishTimes.clear();
            startSlots.clear();
            broken = 0;
            rejectedStops = 0;
            abortCount = 0;
            activeTarget = null;
            activeDamage = 0.0;
            activeStartMs = 0L;
        }
    }
}
