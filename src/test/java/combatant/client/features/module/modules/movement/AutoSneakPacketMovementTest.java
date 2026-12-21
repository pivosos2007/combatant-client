/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.mixins.LocalPlayerMixin;
import combatant.client.mixins.NoSlowInputMixin;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AutoSneakPacketMovementTest {
    private static final float SNEAK_SPEED = 0.3F;
    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final Input FORWARD = new Input(true, false, false, false, false, false, false);
    private static final Input FORWARD_SHIFT = new Input(true, false, false, false, false, true, false);
    private static final Vec2 STRAIGHT = new Vec2(0.0F, 1.0F);
    private static final Vec2 DIAGONAL = new Vec2(1.0F, 1.0F).normalized();

    @Test
    void packetAutoSneakMatchesDisabledMovementVectorStraightAndDiagonal() {
        for (Vec2 movement : List.of(STRAIGHT, DIAGONAL)) {
            Vec2 disabled = modifyInput(movement, false, 1.0F, false, SNEAK_SPEED);
            boolean sneakSlowdown = applySneakSlowdown(
                    AutoSneak.Mode.PACKET, true, true, FORWARD, true, false);
            Input effective = effectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD);

            assertTrue(effective.shift(), "PACKET must keep local crouch input for pose, camera and packet sync");
            assertTrue(AutoSneakState.addsSneak(FORWARD, effective));
            assertFalse(sneakSlowdown, "PACKET must not apply automatic sneak slowdown in open space");

            Vec2 packet = modifyInput(movement, false, 1.0F, sneakSlowdown, SNEAK_SPEED);
            assertVecEquals(disabled, packet);
        }
        assertEquals(0.98F, modifyInput(STRAIGHT, false, 1.0F, false, SNEAK_SPEED).length(), 1.0E-4F);
    }

    @Test
    void manualShiftAndInputModeKeepVanillaSneakSlowdown() {
        Vec2 disabledManual = modifyInput(
                STRAIGHT, false, 1.0F,
                applySneakSlowdown(AutoSneak.Mode.PACKET, false, true, FORWARD_SHIFT, true, false),
                SNEAK_SPEED);
        boolean packetManualSlowdown = applySneakSlowdown(
                AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT, true, false);
        Vec2 packetManual = modifyInput(STRAIGHT, false, 1.0F, packetManualSlowdown, SNEAK_SPEED);

        assertFalse(automaticOnlyShift(AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT));
        assertTrue(packetManualSlowdown);
        assertVecEquals(disabledManual, packetManual);
        assertEquals(0.294F, packetManual.length(), 1.0E-4F);

        assertTrue(AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, true, true));
        Input inputEffective = effectiveInput(AutoSneak.Mode.INPUT, true, true, FORWARD);
        assertTrue(inputEffective.shift());
        assertFalse(automaticOnlyShift(AutoSneak.Mode.INPUT, true, true, FORWARD));
        boolean inputSlowdown = applySneakSlowdown(
                AutoSneak.Mode.INPUT, true, true, FORWARD, true, false);
        assertTrue(inputSlowdown, "INPUT mode keeps vanilla sneak slowdown");
        Vec2 inputAuto = modifyInput(STRAIGHT, false, 1.0F, inputSlowdown, SNEAK_SPEED);
        assertVecEquals(disabledManual, inputAuto);

        Vec2 diagonalPacket = modifyInput(
                DIAGONAL, false, 1.0F,
                applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, true, false),
                SNEAK_SPEED);
        Vec2 diagonalManual = modifyInput(
                DIAGONAL, false, 1.0F,
                applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT, true, false),
                SNEAK_SPEED);
        assertVecEquals(modifyInput(DIAGONAL, false, 1.0F, false, SNEAK_SPEED), diagonalPacket);
        assertEquals(0.294F * (float) Math.sqrt(2.0), diagonalManual.length(), 1.0E-4F);
    }

    @Test
    void holdingAndReleasingPhysicalShiftInPacketModeTogglesOnlyAutomaticExemption() {
        assertTrue(automaticOnlyShift(AutoSneak.Mode.PACKET, true, true, FORWARD));
        assertFalse(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, true, false));

        assertFalse(automaticOnlyShift(AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT));
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT, true, false));
        assertTrue(effectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT).shift());

        assertTrue(automaticOnlyShift(AutoSneak.Mode.PACKET, true, true, FORWARD));
        assertFalse(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, true, false));
        assertTrue(effectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD).shift());
    }

    @Test
    void modeSwitchAndDisableUnderCeilingKeepCrouchPoseWithVanillaSlowdown() {
        assertTrue(effectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD).shift());
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, false, false));

        assertTrue(effectiveInput(AutoSneak.Mode.INPUT, true, true, FORWARD).shift());
        assertTrue(applySneakSlowdown(AutoSneak.Mode.INPUT, true, true, FORWARD, false, false));

        assertTrue(effectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD).shift());
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, false, false));

        Input disabled = effectiveInput(AutoSneak.Mode.PACKET, false, true, FORWARD);
        assertFalse(disabled.shift(), "Disabling releases only the synthetic shift");
        assertFalse(automaticOnlyShift(AutoSneak.Mode.PACKET, false, true, FORWARD));
        assertTrue(crouching(AutoSneak.Mode.PACKET, false, true, FORWARD, false),
                "Vanilla crouching remains while standing space is blocked");
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, false, true, FORWARD, false, false),
                "Environmental crouch slowdown stays after disable");

        assertFalse(crouching(AutoSneak.Mode.PACKET, false, true, FORWARD, true),
                "Player stands after leaving the low ceiling");
        assertFalse(applySneakSlowdown(AutoSneak.Mode.PACKET, false, true, FORWARD, true, false));

        assertTrue(effectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD).shift());
        assertFalse(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, true, false));
    }

    @Test
    void environmentalCrawlItemUseAndAttributeEffectsStayVanilla() {
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, false, false));
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, false, true));
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, FORWARD, true, true));

        float itemUseFactor = 0.2F;
        boolean packetAutoSlowdown = applySneakSlowdown(
                AutoSneak.Mode.PACKET, true, true, FORWARD, true, false);
        assertFalse(packetAutoSlowdown);
        Vec2 packetItemUse = modifyInput(DIAGONAL, true, itemUseFactor, packetAutoSlowdown, SNEAK_SPEED);
        Vec2 disabledItemUse = modifyInput(DIAGONAL, true, itemUseFactor, false, SNEAK_SPEED);
        assertVecEquals(disabledItemUse, packetItemUse);
        assertEquals(0.98F * itemUseFactor * (float) Math.sqrt(2.0), packetItemUse.length(), 1.0E-4F,
                "Item use multiplier must remain applied when automatic sneak slowdown is exempt");

        boolean manualSlowdown = applySneakSlowdown(
                AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT, true, false);
        assertTrue(manualSlowdown);
        Vec2 manualItemUse = modifyInput(DIAGONAL, true, itemUseFactor, manualSlowdown, SNEAK_SPEED);
        assertEquals(0.98F * itemUseFactor * SNEAK_SPEED * (float) Math.sqrt(2.0), manualItemUse.length(), 1.0E-4F,
                "Manual Shift combines vanilla sneak and item use multipliers");

        Vec2 swiftSneakManual = modifyInput(STRAIGHT, false, 1.0F, true, 0.6F);
        assertEquals(0.588F, swiftSneakManual.length(), 1.0E-4F,
                "Manual sneak uses the SNEAKING_SPEED attribute, not a constant");
    }

    @Test
    void idleEnableUnavailableStatesAndWorldExitLeaveNoStuckAutoSlowdown() {
        Input idleEffective = effectiveInput(AutoSneak.Mode.PACKET, true, true, IDLE);
        assertTrue(idleEffective.shift());
        assertTrue(AutoSneakState.addsSneak(IDLE, idleEffective));
        assertFalse(applySneakSlowdown(AutoSneak.Mode.PACKET, true, true, IDLE, true, false));

        assertSame(IDLE, effectiveInput(AutoSneak.Mode.PACKET, true, false, IDLE));
        assertSame(FORWARD, effectiveInput(AutoSneak.Mode.PACKET, true, false, FORWARD));
        assertFalse(automaticOnlyShift(AutoSneak.Mode.PACKET, true, false, FORWARD));
        assertFalse(applySneakSlowdown(AutoSneak.Mode.PACKET, true, false, FORWARD, true, false));
        assertTrue(applySneakSlowdown(AutoSneak.Mode.PACKET, true, false, FORWARD_SHIFT, true, false));

        assertFalse(AutoSneakState.canForceSneak(true, false, false, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, true, false, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, true, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, false, true, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, false, false, true, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, false, false, false, true));

        Field flag = assertDoesNotThrowField("combatant$autoSneakOnlyShift");
        assertTrue(Modifier.isPrivate(flag.getModifiers()));
        assertFalse(Modifier.isStatic(flag.getModifiers()),
                "Auto-sneak slowdown tracking must be per-player so a world change cannot leak it");
        assertEquals(boolean.class, flag.getType());
    }

    @Test
    void modifyInputHookTargetsOnlyAutomaticSlowdownAndItemUsePathRemainsIntact() throws IOException {
        ClassNode localPlayerMixin = readClass(LocalPlayerMixin.class);
        assertTrue(hasModifyExpressionValue(
                        localPlayerMixin,
                        "combatant$autoSneakSlowdown",
                        "modifyInput",
                        "Lnet/minecraft/client/player/LocalPlayer;isMovingSlowly()Z"),
                "LocalPlayerMixin must exempt only the isMovingSlowly slowdown branch");
        assertTrue(hasModifyExpressionValue(
                        localPlayerMixin,
                        "combatant$autoSneakCanStartSprinting",
                        "canStartSprinting",
                        "Lnet/minecraft/client/player/LocalPlayer;isMovingSlowly()Z"));
        FieldNode flag = findField(localPlayerMixin, "combatant$autoSneakOnlyShift");
        assertNotNull(flag);
        assertTrue((flag.access & org.objectweb.asm.Opcodes.ACC_STATIC) == 0);
        assertTrue((flag.access & org.objectweb.asm.Opcodes.ACC_PRIVATE) != 0);

        ClassNode noSlowInputMixin = readClass(NoSlowInputMixin.class);
        assertTrue(hasModifyExpressionValue(
                        noSlowInputMixin,
                        "combatant$noSlowNeutralize",
                        "modifyInput",
                        "Lnet/minecraft/client/player/LocalPlayer;itemUseSpeedMultiplier()F"),
                "NoSlow item-use multiplier hook must remain in modifyInput");
        assertTrue(hasInject(noSlowInputMixin, "combatant$noSlowApply", "modifyInput"),
                "NoSlow item-use vector hook must remain on modifyInput");
    }

    private static Input effectiveInput(
            AutoSneak.Mode mode, boolean enabled, boolean allowed, Input physical) {
        if (AutoSneak.eventRequestsSneak(mode, enabled, allowed)) {
            return AutoSneakState.withSneak(physical, true);
        }
        return AutoSneak.applyEffectiveInput(mode, enabled, allowed, physical);
    }

    private static boolean automaticOnlyShift(
            AutoSneak.Mode mode, boolean enabled, boolean allowed, Input physical) {
        if (!enabled || !allowed || mode != AutoSneak.Mode.PACKET) {
            return false;
        }
        Input beforeAutoSneak = physical;
        Input afterAutoSneak = AutoSneak.applyEffectiveInput(mode, true, true, beforeAutoSneak);
        return AutoSneakState.addsAutomaticSneak(physical, beforeAutoSneak, afterAutoSneak);
    }

    private static boolean crouching(
            AutoSneak.Mode mode,
            boolean enabled,
            boolean allowed,
            Input physical,
            boolean fitsStanding
    ) {
        return effectiveInput(mode, enabled, allowed, physical).shift() || !fitsStanding;
    }

    private static boolean applySneakSlowdown(
            AutoSneak.Mode mode,
            boolean enabled,
            boolean allowed,
            Input physical,
            boolean fitsStanding,
            boolean visuallyCrawling
    ) {
        boolean crouching = crouching(mode, enabled, allowed, physical, fitsStanding);
        boolean movingSlowly = crouching || visuallyCrawling;
        return AutoSneakState.shouldApplySneakSlowdown(
                movingSlowly,
                automaticOnlyShift(mode, enabled, allowed, physical),
                crouching,
                visuallyCrawling,
                fitsStanding
        );
    }

    private static Vec2 modifyInput(
            Vec2 input,
            boolean usingItem,
            float itemUseMultiplier,
            boolean applySneakSlowdown,
            float sneakSpeed
    ) {
        if (input.lengthSquared() == 0.0F) {
            return input;
        }
        Vec2 modified = input.scale(0.98F);
        if (usingItem) {
            modified = modified.scale(itemUseMultiplier);
        }
        if (applySneakSlowdown) {
            modified = modified.scale(sneakSpeed);
        }
        return modifyInputSpeedForSquareMovement(modified);
    }

    private static Vec2 modifyInputSpeedForSquareMovement(Vec2 input) {
        float length = input.length();
        if (length <= 0.0F) {
            return input;
        }
        Vec2 direction = input.scale(1.0F / length);
        float distanceToUnitSquare = distanceToUnitSquare(direction);
        float modifiedLength = Math.min(length * distanceToUnitSquare, 1.0F);
        return direction.scale(modifiedLength);
    }

    private static float distanceToUnitSquare(Vec2 direction) {
        float x = Math.abs(direction.x);
        float y = Math.abs(direction.y);
        float tan = y > x ? x / y : y / x;
        return (float) Math.sqrt(1.0F + tan * tan);
    }

    private static void assertVecEquals(Vec2 expected, Vec2 actual) {
        assertEquals(expected.x, actual.x, 1.0E-6F, "x component");
        assertEquals(expected.y, actual.y, 1.0E-6F, "y component");
    }

    private static Field assertDoesNotThrowField(String name) {
        try {
            return LocalPlayerMixin.class.getDeclaredField(name);
        } catch (NoSuchFieldException e) {
            throw new AssertionError("Missing LocalPlayerMixin field: " + name, e);
        }
    }

    private static ClassNode readClass(Class<?> type) throws IOException {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static FieldNode findField(ClassNode node, String name) {
        for (FieldNode field : node.fields) {
            if (name.equals(field.name)) {
                return field;
            }
        }
        return null;
    }

    private static boolean hasModifyExpressionValue(
            ClassNode node, String handlerName, String methodSelector, String target) {
        for (MethodNode method : node.methods) {
            if (!handlerName.equals(method.name)) continue;
            for (AnnotationNode annotation : annotations(method)) {
                if (!"Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;".equals(annotation.desc)) continue;
                if (!annotationMatches(annotationValue(annotation, "method"), methodSelector)) continue;
                for (AnnotationNode at : annotationNodes(annotationValue(annotation, "at"))) {
                    if ("INVOKE".equals(annotationValue(at, "value"))
                            && target.equals(annotationValue(at, "target"))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasInject(ClassNode node, String handlerName, String methodSelector) {
        for (MethodNode method : node.methods) {
            if (!handlerName.equals(method.name)) continue;
            for (AnnotationNode annotation : annotations(method)) {
                if ("Lorg/spongepowered/asm/mixin/injection/Inject;".equals(annotation.desc)
                        && annotationMatches(annotationValue(annotation, "method"), methodSelector)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean annotationMatches(Object value, String expected) {
        if (value instanceof String text) {
            return expected.equals(text);
        }
        if (value instanceof List<?> list) {
            return list.stream().anyMatch(item -> expected.equals(item));
        }
        return false;
    }

    private static List<AnnotationNode> annotationNodes(Object value) {
        List<AnnotationNode> out = new ArrayList<>();
        if (value instanceof AnnotationNode annotation) {
            out.add(annotation);
        } else if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof AnnotationNode annotation) {
                    out.add(annotation);
                }
            }
        }
        return out;
    }

    private static List<AnnotationNode> annotations(MethodNode method) {
        List<AnnotationNode> out = new ArrayList<>();
        if (method.visibleAnnotations != null) out.addAll(method.visibleAnnotations);
        if (method.invisibleAnnotations != null) out.addAll(method.invisibleAnnotations);
        return out;
    }

    private static Object annotationValue(AnnotationNode annotation, String key) {
        if (annotation.values == null) return null;
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (key.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        return null;
    }
}
