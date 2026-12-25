/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import combatant.client.runtime.OwnerScope;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

final class WorldRenderContributionsEntityDepthTest {
    private static final Unsafe UNSAFE;

    static {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            UNSAFE = (Unsafe) field.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @Test
    void entityDepthParticipantsAreLifecycleAndFailureIsolated() throws Exception {
        RenderTarget target = (RenderTarget) UNSAFE.allocateInstance(TextureTarget.class);
        var events = new ArrayList<String>();
        var active = new AtomicBoolean(true);
        var participant = new WorldRenderContributions.EntityDepthCaptureParticipant() {
            @Override
            public void beginEntityDepthCapture(RenderTarget destination) {
                events.add("begin");
            }

            @Override
            public void finishEntityDepthCapture(RenderTarget destination, Matrix4f view, Matrix4f projection) {
                events.add("finish");
            }

            @Override
            public void abortEntityDepthCapture() {
                events.add("abort");
            }
        };
        try (OwnerScope owner = new OwnerScope(WorldRenderContributionsEntityDepthTest.class,
                OwnerScope.Lifetime.FEATURE, active::get)) {
            WorldRenderContributions.register(owner, participant);
            WorldRenderContributions.beginEntityDepthCapture(target);
            WorldRenderContributions.finishEntityDepthCapture(target, new Matrix4f(), new Matrix4f());
            WorldRenderContributions.abortEntityDepthCapture();
            assertEquals(List.of("begin", "finish", "abort"), events);

            events.clear();
            active.set(false);
            WorldRenderContributions.beginEntityDepthCapture(target);
            WorldRenderContributions.finishEntityDepthCapture(target, new Matrix4f(), new Matrix4f());
            WorldRenderContributions.abortEntityDepthCapture();
            assertEquals(List.of(), events);
        }
        WorldRenderContributions.beginEntityDepthCapture(target);
        WorldRenderContributions.finishEntityDepthCapture(target, new Matrix4f(), new Matrix4f());
        WorldRenderContributions.abortEntityDepthCapture();
        assertEquals(List.of(), events);
    }

    @Test
    void failingBeginQuarantinesOnlyFailingParticipant() throws Exception {
        RenderTarget target = (RenderTarget) UNSAFE.allocateInstance(TextureTarget.class);
        var events = new ArrayList<String>();
        var first = new WorldRenderContributions.EntityDepthCaptureParticipant() {
            @Override public void beginEntityDepthCapture(RenderTarget destination) {
                events.add("first-begin");
                throw new IllegalStateException("isolated begin failure");
            }
            @Override public void finishEntityDepthCapture(RenderTarget destination, Matrix4f view, Matrix4f projection) {
                events.add("first-finish");
            }
            @Override public void abortEntityDepthCapture() {
                events.add("first-abort");
            }
        };
        var second = new WorldRenderContributions.EntityDepthCaptureParticipant() {
            @Override public void beginEntityDepthCapture(RenderTarget destination) { events.add("second-begin"); }
            @Override public void finishEntityDepthCapture(RenderTarget destination, Matrix4f view, Matrix4f projection) { events.add("second-finish"); }
            @Override public void abortEntityDepthCapture() { events.add("second-abort"); }
        };
        try (OwnerScope firstOwner = new OwnerScope(WorldRenderContributionsEntityDepthTest.class,
                OwnerScope.Lifetime.FEATURE, () -> true);
             OwnerScope secondOwner = new OwnerScope(String.class,
                     OwnerScope.Lifetime.FEATURE, () -> true)) {
            WorldRenderContributions.register(firstOwner, first);
            WorldRenderContributions.register(secondOwner, second);
            WorldRenderContributions.beginEntityDepthCapture(target);
            WorldRenderContributions.finishEntityDepthCapture(target, new Matrix4f(), new Matrix4f());
            WorldRenderContributions.abortEntityDepthCapture();
            assertEquals(List.of("first-begin", "second-begin", "second-finish", "second-abort"), events);
        }
    }

    @Test
    void failingFinishAndAbortContinueRemainingParticipants() throws Exception {
        RenderTarget target = (RenderTarget) UNSAFE.allocateInstance(TextureTarget.class);
        var events = new ArrayList<String>();
        var first = new WorldRenderContributions.EntityDepthCaptureParticipant() {
            @Override public void beginEntityDepthCapture(RenderTarget destination) { events.add("first-begin"); }
            @Override public void finishEntityDepthCapture(RenderTarget destination, Matrix4f view, Matrix4f projection) {
                events.add("first-finish");
                throw new IllegalStateException("isolated finish failure");
            }
            @Override public void abortEntityDepthCapture() { events.add("first-abort"); }
        };
        var second = new WorldRenderContributions.EntityDepthCaptureParticipant() {
            @Override public void beginEntityDepthCapture(RenderTarget destination) { events.add("second-begin"); }
            @Override public void finishEntityDepthCapture(RenderTarget destination, Matrix4f view, Matrix4f projection) {
                events.add("second-finish");
            }
            @Override public void abortEntityDepthCapture() {
                events.add("second-abort");
                throw new IllegalStateException("isolated abort failure");
            }
        };
        var third = new WorldRenderContributions.EntityDepthCaptureParticipant() {
            @Override public void beginEntityDepthCapture(RenderTarget destination) { events.add("third-begin"); }
            @Override public void finishEntityDepthCapture(RenderTarget destination, Matrix4f view, Matrix4f projection) {
                events.add("third-finish");
            }
            @Override public void abortEntityDepthCapture() { events.add("third-abort"); }
        };
        try (OwnerScope firstOwner = new OwnerScope(WorldRenderContributionsEntityDepthTest.class,
                OwnerScope.Lifetime.FEATURE, () -> true);
             OwnerScope secondOwner = new OwnerScope(Integer.class,
                     OwnerScope.Lifetime.FEATURE, () -> true);
             OwnerScope thirdOwner = new OwnerScope(Long.class,
                     OwnerScope.Lifetime.FEATURE, () -> true)) {
            WorldRenderContributions.register(firstOwner, first);
            WorldRenderContributions.register(secondOwner, second);
            WorldRenderContributions.register(thirdOwner, third);
            WorldRenderContributions.beginEntityDepthCapture(target);
            WorldRenderContributions.finishEntityDepthCapture(target, new Matrix4f(), new Matrix4f());
            WorldRenderContributions.abortEntityDepthCapture();
            assertEquals(List.of("first-begin", "second-begin", "third-begin",
                    "first-finish", "second-finish", "third-finish",
                    "second-abort", "third-abort"), events);
        }
    }
}
