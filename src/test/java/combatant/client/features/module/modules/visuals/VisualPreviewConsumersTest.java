/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.features.gui.preview.VisualPreviewData;
import combatant.client.runtime.ClientRuntime;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisualPreviewConsumersTest {
    private static final Unsafe UNSAFE;
    private static final Field MINECRAFT_INSTANCE;
    private static final Field MINECRAFT_LEVEL;
    private static final Field MINECRAFT_PLAYER;
    private static final Field MINECRAFT_GAME_MODE;
    private static final Field MINECRAFT_GAME_THREAD;

    private Minecraft previousMinecraft;
    private Minecraft fakeMinecraft;

    static {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            UNSAFE = (Unsafe) unsafeField.get(null);
            MINECRAFT_INSTANCE = Minecraft.class.getDeclaredField("instance");
            MINECRAFT_INSTANCE.setAccessible(true);
            MINECRAFT_LEVEL = Minecraft.class.getDeclaredField("level");
            MINECRAFT_LEVEL.setAccessible(true);
            MINECRAFT_PLAYER = Minecraft.class.getDeclaredField("player");
            MINECRAFT_PLAYER.setAccessible(true);
            MINECRAFT_GAME_MODE = Minecraft.class.getDeclaredField("gameMode");
            MINECRAFT_GAME_MODE.setAccessible(true);
            MINECRAFT_GAME_THREAD = Minecraft.class.getDeclaredField("gameThread");
            MINECRAFT_GAME_THREAD.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void installFakeMinecraft() throws Exception {
        ClientRuntime.markActive("VisualPreviewConsumersTest");
        previousMinecraft = (Minecraft) MINECRAFT_INSTANCE.get(null);
        fakeMinecraft = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
        MINECRAFT_GAME_THREAD.set(fakeMinecraft, Thread.currentThread());
        MINECRAFT_INSTANCE.set(null, fakeMinecraft);
    }

    @AfterEach
    void restoreMinecraft() throws Exception {
        VisualPreviewData active = VisualPreviewData.active();
        if (active != null) active.deactivate();
        MINECRAFT_INSTANCE.set(null, previousMinecraft);
    }

    private void setWorld(boolean available) throws Exception {
        MINECRAFT_LEVEL.set(fakeMinecraft, available ? UNSAFE.allocateInstance(ClientLevel.class) : null);
        MINECRAFT_PLAYER.set(fakeMinecraft, available ? UNSAFE.allocateInstance(LocalPlayer.class) : null);
        MINECRAFT_GAME_MODE.set(fakeMinecraft, available ? UNSAFE.allocateInstance(MultiPlayerGameMode.class) : null);
    }

    @Test
    void viewModelAndChamsUsePreviewDataAndKeepWorldRequirement() throws Exception {
        ViewModel viewModel = new ViewModel();
        Chams chams = new Chams();
        Method chamsActive = Chams.class.getDeclaredMethod("isActiveForHandRender");
        chamsActive.setAccessible(true);
        try {
            setWorld(false);
            VisualPreviewData hand = new VisualPreviewData("hands:viewmodel", true);
            hand.activate();
            assertFalse(viewModel.isActiveForHandRender(), "world-required preview stays inactive without world");
            assertFalse((Boolean) chamsActive.invoke(chams));
            hand.deactivate();

            setWorld(true);
            assertFalse(viewModel.isActiveForHandRender(), "no open GUI and disabled module");
            assertFalse((Boolean) chamsActive.invoke(chams));

            VisualPreviewData safe = new VisualPreviewData("item:minecraft:stone", false);
            safe.activate();
            assertFalse(viewModel.isActiveForHandRender(), "safe preview does not activate a hand module");
            assertFalse((Boolean) chamsActive.invoke(chams));
            safe.deactivate();

            VisualPreviewData previewModel = new VisualPreviewData("hands:viewmodel", true);
            previewModel.activate();
            assertTrue(viewModel.isActiveForHandRender());
            assertFalse((Boolean) chamsActive.invoke(chams));
            previewModel.deactivate();

            VisualPreviewData previewChams = new VisualPreviewData("hands:chams", true);
            previewChams.activate();
            assertFalse(viewModel.isActiveForHandRender());
            assertTrue((Boolean) chamsActive.invoke(chams));
            previewChams.deactivate();

            assertTrue(viewModel.setEnabled(true).isApplied());
            assertTrue(viewModel.isActiveForHandRender(), "enabled module works without any open GUI");
            assertFalse((Boolean) chamsActive.invoke(chams));
            setWorld(false);
            assertFalse(viewModel.isActiveForHandRender());
            setWorld(true);
        } finally {
            viewModel.setEnabled(false);
            viewModel.toggleBind().detach();
            for (var bind : viewModel.getActionBinds()) bind.detach();
        }
    }

    @Test
    void previewDataDoesNotChangeViewModelSwingPoseWithOrWithoutAnimationProgress() {
        ViewModel viewModel = new ViewModel();
        try {
            for (String mode : new String[]{"Smooth", "SwipeBackDown"}) {
                for (float progress : new float[]{0.0f, 0.45f, 1.0f}) {
                    Matrix4f baseline = pose(viewModel, mode, progress);
                    VisualPreviewData active = new VisualPreviewData("hands:viewmodel", true);
                    active.activate();
                    Matrix4f preview = pose(viewModel, mode, progress);
                    active.deactivate();
                    Matrix4f after = pose(viewModel, mode, progress);
                    assertEquals(baseline, preview, "preview must not alter pose " + mode + "@" + progress);
                    assertEquals(baseline, after, "closing preview must not alter pose " + mode + "@" + progress);
                }
            }
        } finally {
            viewModel.toggleBind().detach();
            for (var bind : viewModel.getActionBinds()) bind.detach();
        }
    }

    private static Matrix4f pose(ViewModel viewModel, String mode, float progress) {
        PoseStack stack = new PoseStack();
        ViewModel.applySwingPose(mode, progress, 5.0f, false, "Y", 0.0f, stack, HumanoidArm.RIGHT);
        return stack.last().pose();
    }

    @Test
    void consumersHaveNoDirectVisualPreviewRuntimeReferences() throws Exception {
        for (Class<?> type : new Class<?>[]{ViewModel.class, Chams.class}) {
            Path source = Path.of("src/main/java")
                    .resolve(type.getName().replace('.', '/') + ".java");
            assertTrue(Files.isRegularFile(source), source.toString());
            String text = Files.readString(source, StandardCharsets.UTF_8);
            assertFalse(text.contains("VisualPreviewRuntime"), source + " still references runtime");
            String resource = type.getName().replace('.', '/') + ".class";
            byte[] bytes;
            try (InputStream stream = type.getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(stream, resource);
                bytes = stream.readAllBytes();
            }
            String constants = new String(bytes, StandardCharsets.ISO_8859_1);
            assertFalse(constants.contains("combatant/client/features/gui/preview/VisualPreviewRuntime"), resource);
            assertTrue(constants.contains("combatant/client/features/gui/preview/VisualPreviewData"), resource);
        }
    }
}
