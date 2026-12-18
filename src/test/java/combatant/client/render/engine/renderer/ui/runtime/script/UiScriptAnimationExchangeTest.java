/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.animation.transport.AnimationDefinitionTable;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptAnimationExchangeTest {
    private static final UiScriptRenderResult.Publication PUBLICATION = new UiScriptRenderResult.Publication(1, 2, 0, 3);

    @Test void responseIsDeliveredOnceAndNoCallbackWhileRequestIsPending() {
        var runtime = new UiRuntime();
        try (var session = new UiScriptAnimationSession(runtime, PUBLICATION, () -> true,
                Thread.currentThread(), 2, 2, 1, 128, 256)) {
            var exchange = new UiScriptAnimationExchange(session.endpoint());
            var bytes = ByteBuffer.allocate(exchange.capacity()).order(ByteOrder.LITTLE_ENDIAN);
            assertTrue(exchange.prepare(bytes));
            assertEquals(0, bytes.getInt(32));
            bytes.putInt(48, 1).putInt(52, 40);
            bytes.slice(64, 40).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(AnimationDefinitionTable.MAGIC).putShort((short) 1).putShort((short) 0)
                    .putInt(0).putInt(2).putLong(exchange.sessionId()).putLong(1).putInt(1).putInt(0);
            exchange.finish(bytes);
            assertFalse(exchange.prepare(bytes));
            assertEquals(1, session.pump(10));
            assertTrue(exchange.prepare(bytes));
            assertEquals(1, bytes.getLong(16));
            assertEquals(1, bytes.getLong(24));
            assertEquals(1, bytes.getInt(32));
            exchange.finish(bytes);
            assertTrue(exchange.prepare(bytes));
            assertEquals(0, bytes.getLong(16));
            assertEquals(0, bytes.getInt(32));
            exchange.finish(bytes);
        } finally { runtime.releaseDocument(); }
    }

    @Test void malformedEnvelopeCannotQueueAndFailedEndpointRetires() {
        var runtime = new UiRuntime();
        try (var session = new UiScriptAnimationSession(runtime, PUBLICATION, () -> true,
                Thread.currentThread(), 1, 1, 1, 128, 256)) {
            var endpoint = session.endpoint();
            var exchange = new UiScriptAnimationExchange(endpoint);
            var bytes = ByteBuffer.allocate(exchange.capacity()).order(ByteOrder.LITTLE_ENDIAN);
            assertTrue(exchange.prepare(bytes));
            bytes.putInt(48, 1).putInt(52, 129);
            assertThrows(IllegalArgumentException.class, () -> exchange.finish(bytes));
            assertEquals(0, session.pump(0));
            endpoint.fail();
            assertFalse(exchange.prepare(bytes));
            assertEquals(0, session.pump(1));
            assertTrue(endpoint.isClosed());
        } finally { runtime.releaseDocument(); }
    }

    @Test void boundV8ExportUsesExactAcknowledgementAndNativeBinaryRoundTrip() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/animation-exchange.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                let calls = 0;
                export function render(ctx) { return {type:'text', key:'label', text:'stable'}; }
                export function animationExchange(buffer) {
                  const v = new DataView(buffer);
                  if (v.getUint32(0, true) !== 0x584d4e41) throw Error('magic');
                  if (++calls === 1) {
                    v.setUint32(48, 1, true); v.setUint32(52, 40, true);
                    v.setUint32(64, 0x46454441, true); v.setUint16(68, 1, true); v.setUint16(70, 0, true);
                    v.setUint32(72, 0, true); v.setUint32(76, 2, true);
                    v.setBigUint64(80, v.getBigUint64(8, true), true); v.setBigUint64(88, 1n, true);
                    v.setUint32(96, 1, true); v.setUint32(100, 0, true);
                  } else if (calls === 2) {
                    if (v.getBigUint64(16,true)!==1n || v.getBigUint64(24,true)!==1n || v.getUint32(32,true)!==1)
                      throw Error('reply identity');
                  } else throw Error('unexpected callback');
                }
                """)), id);
        var context = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, context, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 2, 2, 1, 128, 256)) {
                var endpoint = session.endpoint();
                assertThrows(IllegalStateException.class, () -> instance.exchangeAnimations(module, result.publication(), endpoint));
                assertTrue(instance.completeOwnerRender(result, true));
                var unrelated = UiScriptModuleId.of("combatant:test/unrelated_animation.js");
                var fresh = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                        id, module.source(), unrelated, "export const value = 2;")), id);
                assertTrue(module.refreshIfUnchanged(fresh));
                var linked = result.publication();
                assertNotEquals(linked.generation(), module.sources().generation());
                var wrong = new UiScriptRenderResult.Publication(module.sources().generation(),
                        linked.instance(), linked.baseRevision(), linked.revision());
                assertThrows(IllegalStateException.class, () -> instance.exchangeAnimations(module, wrong, endpoint));
                assertThrows(IllegalStateException.class, () -> instance.exchangeAnimations(fresh, linked, endpoint));
                instance.exchangeAnimations(module, linked, endpoint);
                instance.exchangeAnimations(module, result.publication(), endpoint); // pending: no JS call
                assertEquals(1, session.pump(10));
                instance.exchangeAnimations(module, result.publication(), endpoint);
                assertEquals(0, session.pump(11));
            }
        } finally { runtime.releaseDocument(); }
    }
}
