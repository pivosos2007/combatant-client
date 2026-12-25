/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.depth;

import combatant.client.render.ViewObstructionFadeState;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.runtime.OwnerScope;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class SeeInvisiblesVisualDepthPolicyTest {
    private final AtomicBoolean active = new AtomicBoolean(true);
    private final AtomicReference<Float> alpha = new AtomicReference<>(0.5f);
    private final AtomicBoolean fail = new AtomicBoolean(false);

    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    @AfterEach
    void resetDepthState() {
        SeeInvisiblesVisualDepth.reset();
    }

    @Test
    void ownerDecisionSelectsPlayersAndAbsentOrDisabledModuleClearsSelection() throws Exception {
        assertEquals(WorldRenderContributions.InvisiblePlayerVisualState.NONE,
                WorldRenderContributions.invisiblePlayerVisualState());

        var visiblePlayer = new LivingEntityRenderState();
        visiblePlayer.entityType = EntityTypes.PLAYER;
        var fadingInvisiblePlayer = new FadingPlayerState();
        fadingInvisiblePlayer.entityType = EntityTypes.PLAYER;
        fadingInvisiblePlayer.isInvisible = true;
        var zombie = new LivingEntityRenderState();
        zombie.entityType = EntityTypes.ZOMBIE;

        var provider = new WorldRenderContributions.InvisiblePlayerVisualProvider() {
            @Override
            public float invisiblePlayerAlpha01() {
                if (fail.get()) throw new IllegalStateException("provider failure");
                return alpha.get();
            }

            @Override
            public int invisiblePlayerTintArgb() {
                return 0x80112233;
            }
        };

        try (OwnerScope owner = new OwnerScope(SeeInvisiblesVisualDepthPolicyTest.class,
                OwnerScope.Lifetime.FEATURE, active::get)) {
            WorldRenderContributions.register(owner, provider);
            WorldRenderContributions.InvisiblePlayerVisualState enabled =
                    WorldRenderContributions.invisiblePlayerVisualState();
            assertTrue(enabled.active());
            assertTrue(enabled.translucent());
            assertEquals(0.5f, enabled.alpha01());
            assertEquals(0x80112233, enabled.tintArgb());

            SeeInvisiblesVisualDepth.snapshot(List.of(visiblePlayer, fadingInvisiblePlayer, zombie));
            List<?> selected = snapshotField();
            assertEquals(2, selected.size());
            assertTrue(selected.contains(visiblePlayer));
            assertTrue(selected.contains(fadingInvisiblePlayer));
            assertFalse(selected.contains(zombie));

            // World change drops the old frame's selection until new states are snapshotted.
            SeeInvisiblesVisualDepth.reset();
            assertEquals(List.of(), snapshotField());

            alpha.set(0.0f);
            SeeInvisiblesVisualDepth.snapshot(List.of(visiblePlayer));
            assertEquals(List.of(), snapshotField());

            alpha.set(1.0f);
            active.set(false);
            assertEquals(WorldRenderContributions.InvisiblePlayerVisualState.NONE,
                    WorldRenderContributions.invisiblePlayerVisualState());
            SeeInvisiblesVisualDepth.snapshot(List.of(visiblePlayer));
            assertEquals(List.of(), snapshotField());

            active.set(true);
            fail.set(true);
            assertEquals(WorldRenderContributions.InvisiblePlayerVisualState.NONE,
                    WorldRenderContributions.invisiblePlayerVisualState());
            SeeInvisiblesVisualDepth.snapshot(List.of(visiblePlayer));
            assertEquals(List.of(), snapshotField());
        }
        assertEquals(WorldRenderContributions.InvisiblePlayerVisualState.NONE,
                WorldRenderContributions.invisiblePlayerVisualState());
    }

    @Test
    void renderDepthClassesDoNotReadModuleRegistryOrConcretePlayerRenderer() throws Exception {
        String depth = Files.readString(Path.of("src/main/java/combatant/client/render/engine/depth/SeeInvisiblesVisualDepth.java"),
                StandardCharsets.UTF_8);
        String vanilla = Files.readString(Path.of("src/main/java/combatant/client/render/engine/world/VanillaBeforeTranslucentPass.java"),
                StandardCharsets.UTF_8);
        String entityDepth = Files.readString(Path.of("src/main/java/combatant/client/render/engine/depth/EntityDepthLayer.java"),
                StandardCharsets.UTF_8);
        for (String source : List.of(depth, vanilla)) {
            assertFalse(source.contains("features.module.Modules"));
            assertFalse(source.contains("modules.visuals.SeeInvisibles"));
        }
        assertFalse(entityDepth.contains("PlayerModelGpuRenderer"));
        assertFalse(entityDepth.contains("features.module.Modules"));
        int begin = entityDepth.indexOf("WorldRenderContributions.beginEntityDepthCapture(destination)");
        int submit = entityDepth.indexOf("FEATURE.submitEntities(");
        int render = entityDepth.indexOf("FeatureTargetRenderer.render(");
        int endFrame = entityDepth.indexOf("FEATURE.endFrame();");
        int finish = entityDepth.indexOf("WorldRenderContributions.finishEntityDepthCapture(");
        int abort = entityDepth.indexOf("WorldRenderContributions.abortEntityDepthCapture();");
        assertTrue(begin >= 0 && begin < submit && submit < render && render < endFrame && endFrame < finish);
        assertTrue(abort > finish, "abort callback stays in the cleanup path");
        int finallyBlock = entityDepth.indexOf("} finally {", finish);
        assertTrue(finallyBlock > finish && abort > finallyBlock, "abort runs from finally after finish");

        assertTrue(depth.contains("PreTranslucentDepth.getCapturedDepthView()"));
        assertTrue(depth.contains("WorldRenderContributions.invisiblePlayerVisualState()"));
        assertTrue(vanilla.contains("WorldRenderContributions.invisiblePlayerVisualState().translucent()"));

        String gameRendererMixin = Files.readString(Path.of(
                "src/main/java/combatant/client/mixins/GameRendererMixin.java"),
                StandardCharsets.UTF_8);
        assertTrue(gameRendererMixin.contains("SeeInvisiblesVisualDepth.reset();"));
        assertTrue(gameRendererMixin.contains("VanillaBeforeTranslucentPass.reset();"));
        assertTrue(gameRendererMixin.contains("SeeInvisiblesVisualDepth.begin("));
        assertTrue(gameRendererMixin.contains("SeeInvisiblesVisualDepth.end();"));
    }

    @SuppressWarnings("unchecked")
    private static List<?> snapshotField() throws Exception {
        Field field = SeeInvisiblesVisualDepth.class.getDeclaredField("snapshot");
        field.setAccessible(true);
        return (List<?>) field.get(null);
    }

    private static final class FadingPlayerState extends LivingEntityRenderState
            implements ViewObstructionFadeState {
        @Override public boolean combatant$isViewObstructionFadeActive() { return false; }
        @Override public float combatant$getViewObstructionFadeAlpha() { return 1.0f; }
        @Override public void combatant$setViewObstructionFadeActive(boolean active) { }
        @Override public void combatant$setViewObstructionFadeAlpha(float value) { }
        @Override public boolean combatant$isSeeInvisibleFadeActive() { return true; }
        @Override public void combatant$setSeeInvisibleFadeActive(boolean active) { }
    }
}
