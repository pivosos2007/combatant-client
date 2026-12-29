/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.preview;

import combatant.client.input.InputKeys;
import combatant.client.input.minecraft.CombatantTextInputTarget;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisualPreviewScreenTest {
    private static final Unsafe UNSAFE;
    private static final Field MINECRAFT_INSTANCE;
    private static final Field MINECRAFT_GUI;
    private static final Field MINECRAFT_LEVEL;
    private static final Field MINECRAFT_PLAYER;
    private static final Field MINECRAFT_GAME_MODE;

    private Minecraft previousMinecraft;
    private Minecraft fakeMinecraft;
    private FakeGui fakeGui;

    static {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            UNSAFE = (Unsafe) unsafeField.get(null);
            MINECRAFT_INSTANCE = Minecraft.class.getDeclaredField("instance");
            MINECRAFT_INSTANCE.setAccessible(true);
            MINECRAFT_GUI = Minecraft.class.getDeclaredField("gui");
            MINECRAFT_GUI.setAccessible(true);
            MINECRAFT_LEVEL = Minecraft.class.getDeclaredField("level");
            MINECRAFT_LEVEL.setAccessible(true);
            MINECRAFT_PLAYER = Minecraft.class.getDeclaredField("player");
            MINECRAFT_PLAYER.setAccessible(true);
            MINECRAFT_GAME_MODE = Minecraft.class.getDeclaredField("gameMode");
            MINECRAFT_GAME_MODE.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final class FakeGui extends Gui {
        private Screen current;

        private FakeGui() {
            super(null, null, null);
        }

        @Override
        public Screen screen() {
            return current;
        }

        @Override
        public void setScreen(Screen screen) {
            Screen old = current;
            if (old != null) old.removed();
            current = screen;
            if (screen != null) screen.added();
        }
    }

    private static final class TestProvider implements VisualPreviewProvider {
        private final String id;
        private final boolean requiresWorld;
        private final VisualPreviewControlMode controlMode;
        private final boolean failOnClose;
        float initialZoom = 1.0f;
        int renders;
        int closes;

        TestProvider(String id, boolean requiresWorld, VisualPreviewControlMode controlMode) {
            this(id, requiresWorld, controlMode, false);
        }

        TestProvider(String id, boolean requiresWorld, VisualPreviewControlMode controlMode, boolean failOnClose) {
            this.id = id;
            this.requiresWorld = requiresWorld;
            this.controlMode = controlMode;
            this.failOnClose = failOnClose;
        }

        @Override public String id() { return id; }
        @Override public String title() { return "Preview"; }
        @Override public boolean requiresWorld() { return requiresWorld; }
        @Override public VisualPreviewControlMode controlMode() { return controlMode; }
        @Override public float initialZoom() { return initialZoom; }

        @Override
        public void renderSubject(VisualPreviewSceneContext context) {
            renders++;
        }

        @Override
        public void close() {
            closes++;
            if (failOnClose) throw new IllegalStateException("close failed");
        }
    }

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void installFakeMinecraft() throws Exception {
        previousMinecraft = (Minecraft) MINECRAFT_INSTANCE.get(null);
        fakeMinecraft = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
        fakeGui = (FakeGui) UNSAFE.allocateInstance(FakeGui.class);
        MINECRAFT_GUI.set(fakeMinecraft, fakeGui);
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
    void safePreviewOpensWithoutWorldWhileWorldRequiredPreviewNeedsAndReactsToWorld() throws Exception {
        setWorld(false);
        TestProvider safe = new TestProvider("item:minecraft:stone", false, VisualPreviewControlMode.OBJECT_ROTATE);
        VisualPreviewScreen.open(safe);
        Screen opened = fakeGui.screen();
        assertTrue(opened instanceof VisualPreviewScreen);
        VisualPreviewScreen safeScreen = (VisualPreviewScreen) opened;
        assertTrue(safeScreen.data().isActive());
        assertFalse(safeScreen.data().requiresWorld());
        assertTrue(VisualPreviewRuntime.isActive());
        assertSame(safeScreen, VisualPreviewRuntime.activeScreen());
        assertFalse(VisualPreviewData.isPreviewingModule("viewmodel"));
        safeScreen.tick();
        assertSame(safeScreen, fakeGui.screen(), "safe preview stays open without a world");
        assertEquals(0, safe.closes);

        safeScreen.onClose();
        assertEquals(1, safe.closes);
        assertNull(fakeGui.screen());
        assertFalse(VisualPreviewData.isRenderingSubject());
        assertFalse(VisualPreviewRuntime.isActive());
        safeScreen.onClose();
        assertEquals(1, safe.closes, "close is idempotent");
        assertFalse(safeScreen.data().isActive());

        TestProvider worldRequired = new TestProvider("hands:viewmodel", true, VisualPreviewControlMode.HAND_VIEW);
        VisualPreviewScreen.open(worldRequired);
        assertNull(fakeGui.screen(), "world-required preview cannot open without player/level/game mode");

        setWorld(true);
        VisualPreviewScreen.open(worldRequired);
        VisualPreviewScreen handScreen = (VisualPreviewScreen) fakeGui.screen();
        assertNotNull(handScreen);
        assertTrue(handScreen.data().isActive());
        assertTrue(handScreen.data().requiresWorld());
        assertTrue(VisualPreviewData.isPreviewingModule("viewmodel"));
        assertTrue(VisualPreviewRuntime.isPreviewingModule("viewmodel"));

        setWorld(false);
        handScreen.tick();
        assertEquals(1, worldRequired.closes);
        assertNull(fakeGui.screen());
        assertFalse(VisualPreviewData.isPreviewingModule("viewmodel"));
        assertFalse(VisualPreviewRuntime.isActive());
    }

    @Test
    void screenReplacementDeactivatesPreviewDataAndExceptionStillCleansData() throws Exception {
        setWorld(true);
        TestProvider first = new TestProvider("hands:viewmodel", true, VisualPreviewControlMode.HAND_VIEW);
        VisualPreviewScreen.open(first);
        VisualPreviewScreen firstScreen = (VisualPreviewScreen) fakeGui.screen();
        assertTrue(firstScreen.data().isActive());
        assertTrue(VisualPreviewRuntime.isActive());

        fakeGui.setScreen(new Screen(Component.literal("replacement")) {
        });
        assertFalse(firstScreen.data().isActive());
        assertFalse(VisualPreviewRuntime.isActive());
        assertFalse(VisualPreviewRuntime.isPreviewingModule("viewmodel"));

        fakeGui.setScreen(null);
        TestProvider failing = new TestProvider("hands:chams", true, VisualPreviewControlMode.HAND_VIEW, true);
        VisualPreviewScreen.open(failing);
        VisualPreviewScreen failingScreen = (VisualPreviewScreen) fakeGui.screen();
        assertTrue(failingScreen.data().isActive());
        assertThrows(IllegalStateException.class, failingScreen::onClose);
        assertEquals(1, failing.closes);
        assertFalse(failingScreen.data().isActive(), "data must be released before provider cleanup can fail");
        assertNull(VisualPreviewData.active());
        assertFalse(VisualPreviewData.isPreviewingModule("chams"));
    }

    @Test
    void initialPoseAndResetPreserveImmediateAndAnimatedBehavior() throws Exception {
        TestProvider object = new TestProvider("item:minecraft:stone", false, VisualPreviewControlMode.OBJECT_ROTATE);
        object.initialZoom = 0.72f;
        VisualPreviewScreen screen = new VisualPreviewScreen(null, object);
        assertEquals(-28.0f, screen.yaw(), 1e-4f);
        assertEquals(18.0f, screen.pitch(), 1e-4f);
        assertEquals(0.72f, screen.zoom(), 1e-4f);

        TestProvider hand = new TestProvider("hands:viewmodel", true, VisualPreviewControlMode.HAND_VIEW);
        VisualPreviewScreen handScreen = new VisualPreviewScreen(null, hand);
        assertEquals(0.0f, handScreen.yaw(), 1e-4f);
        assertEquals(0.0f, handScreen.pitch(), 1e-4f);
        assertEquals(0.0f, handScreen.cameraYaw(), 1e-4f);
        assertEquals(0.0f, handScreen.cameraPitch(), 1e-4f);

        Field yaw = VisualPreviewScreen.class.getDeclaredField("yaw");
        Field pitch = VisualPreviewScreen.class.getDeclaredField("pitch");
        Field targetYaw = VisualPreviewScreen.class.getDeclaredField("targetYaw");
        Field targetPitch = VisualPreviewScreen.class.getDeclaredField("targetPitch");
        yaw.setAccessible(true);
        pitch.setAccessible(true);
        targetYaw.setAccessible(true);
        targetPitch.setAccessible(true);
        yaw.setFloat(screen, 40.0f);
        targetYaw.setFloat(screen, 40.0f);
        pitch.setFloat(screen, -10.0f);
        targetPitch.setFloat(screen, -10.0f);
        Method reset = VisualPreviewScreen.class.getDeclaredMethod("resetTransform", boolean.class);
        reset.setAccessible(true);
        reset.invoke(screen, false);
        assertEquals(40.0f, screen.yaw(), 1e-5f, "animated reset keeps the visible pose until update");
        assertEquals(-10.0f, screen.pitch(), 1e-5f);
        screen.updateFrameState();
        assertTrue(screen.yaw() < 40.0f && screen.yaw() > -28.0f);
        assertTrue(screen.pitch() > -10.0f && screen.pitch() < 18.0f);
        reset.invoke(screen, true);
        assertEquals(-28.0f, screen.yaw(), 1e-5f, "immediate reset snaps to the initial pose");
        assertEquals(18.0f, screen.pitch(), 1e-5f);
    }
}
