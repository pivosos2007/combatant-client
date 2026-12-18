/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptMotionAuthoringTest {
    private static String api(String name) throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptMotionAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/api/" + name))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void namedMotionReachesRetainedNativeTargetAndCollectsCompletion() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/motion-authoring.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                UiScriptModuleId.of("combatant:api/animation.js"), api("animation.js"),
                UiScriptModuleId.of("combatant:api/motion.js"), api("motion.js"), entry, """
                import {motion} from '../api/motion.js';
                const decayParams={rate:8,positionTolerance:.01,velocityTolerance:.01};
                let rejected=false;
                try { motion.define({overflow:{kind:'decay',from:0,velocity:1e40,...decayParams}}); }
                catch (e) { rejected=e instanceof RangeError && e.message.includes('motion.overflow.asymptote'); }
                if (!rejected) throw Error('invalid decay admitted to authoring catalog');
                const catalog = motion.define({
                  decay:{kind:'decay',from:0,velocity:8e38,...decayParams},
                  fade:{kind:'tween',from:0,to:1,durationMs:1000,easing:'LINEAR'},
                  dim:{kind:'tween',from:1,to:0,durationMs:1000,easing:'LINEAR'},
                  spring:{kind:'retarget-spring',to:1,frequencyHz:2,dampingRatio:.8,positionTolerance:.001,velocityTolerance:.001},
                  keys:{kind:'keyframes',durationMs:120,keys:[{atMs:0,value:0,mode:'hermite',outgoing:1},{atMs:120,value:1,incoming:1}]}
                });
                const visibility=motion.transition(catalog,{visible:'fade',hidden:'dim'});
                const emphasis=motion.transition(catalog,{muted:'dim'});
                const check=(condition,message)=>{if(!condition)throw Error(message);};
                let phase=0, target, second, projected;
                export function render(ctx) {
                  // Capture detached host longs; the render transport yields safe numbers.
                  const {firstToken, secondToken, revision}=ctx.props;
                  check(typeof firstToken==='number'&&typeof secondToken==='number'&&typeof revision==='number','i64 projection');
                  projected={firstToken,secondToken,revision};
                  return {type:'text',key:'label',text:'stable'};
                }
                const observations=(state='visible')=>[visibility.observe(target,state),emphasis.observe(second,'muted')];
                export const animationExchange = motion.exchange(catalog,ctx=>{
                  check(ctx.ready,'motion table not admitted: '+JSON.stringify(ctx.reply,(_,v)=>typeof v==='bigint'?String(v):v));
                  switch (++phase) {
                    case 1:
                      check(ctx.transition([])===null,'empty observations consumed writer');
                      // The fixture registers and verifies this target before starting the exchange.
                      target=ctx.bind({session:ctx.session,token:projected.firstToken,revision:projected.revision});
                      second=ctx.bind({session:ctx.session,token:projected.secondToken,revision:projected.revision});
                      check(ctx.transition(observations())===1n,'play request'); break;
                    case 2: {
                      const [a,b]=ctx.reply.records;
                      check(a.kind==='ack'&&a.code===0&&a.c===2n,'play ACK');
                      check(b.kind==='ack'&&b.code===0&&b.c===2n,'second play ACK');
                      check(ctx.transition(observations())===null,'equal observation restarted playback');
                      check(ctx.transition(observations('hidden'))===3n,'replace cancels previous playback'); break;
                    }
                    case 3:
                      check(ctx.reply.records[0].code===0,'cancel ACK');
                      check(ctx.transition(observations('hidden'))===4n,'replacement collects terminal receipt'); break;
                    case 4: {
                      const r=ctx.reply.records;
                      check(r.length===2&&r[0].kind==='ack'&&r[1].kind==='completion'&&r[1].code===2,'completion');
                      check(ctx.transition(observations('hidden'))===5n,'replacement plays only after terminal receipt'); break;
                    }
                    case 5:
                      check(ctx.reply.records.length===1&&ctx.reply.records[0].code===0&&ctx.reply.records[0].c===3n,'only cancelled target replayed');
                      check(ctx.transition(observations('hidden'))===null,'replacement state admitted'); break;
                    default: throw Error('unexpected callback');
                  }
                });
                """)), entry);
        var runtime = new UiRuntime();
        var context = new UiScriptRenderContext(1, 0, 0, 100, 100,
                UiProps.fromDetachedSnapshot(Map.of("firstToken", 1L, "secondToken", 2L, "revision", 1L)));
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, context, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                    UiStyle.DEFAULT, "", List.of(new UiNodeSpec("second", UiNodeType.PANEL,
                            new UiProps(Map.of("opacity", 1f)), UiStyle.DEFAULT, "", List.of()))));
            var child = runtime.root().children().getFirst();
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 2, 4, 1, 4096, 1024)) {
                var target = session.registerScalarTarget(runtime.root(), "opacity", 0);
                assertEquals(1L, target.token());
                assertEquals(1L, target.revision());
                var second = session.registerScalarTarget(child, "opacity", 0);
                assertEquals(2L, second.token());
                assertEquals(1L, second.revision());
                var endpoint = session.endpoint();
                for (int i = 0; i < 6; i++) {
                    instance.exchangeAnimations(module, result.publication(), endpoint);
                    long now = (i < 2 ? i : 500L + i) * 1_000_000L;
                    assertEquals(i < 5 ? 1 : 0, session.pump(now));
                    if (i == 1) {
                        for (int elapsed : new int[]{250, 500}) {
                            runtime.root().state().beginMotionFrame(now + elapsed * 1_000_000L);
                            try {
                                assertEquals(elapsed / 1000f, runtime.root().props().number("opacity", -1), 0.0001f);
                                assertEquals(1f - elapsed / 1000f, child.props().number("opacity", -1), 0.0001f);
                            } finally {
                                runtime.root().state().endMotionFrame();
                            }
                        }
                    } else if (i == 5) {
                        long sample = now + 249_000_000L;
                        runtime.root().state().beginMotionFrame(sample);
                        try {
                            assertEquals(0.75f, runtime.root().props().number("opacity", -1), 0.0001f);
                            assertEquals(0.247f, child.props().number("opacity", -1), 0.0001f);
                        } finally {
                            runtime.root().state().endMotionFrame();
                        }
                    }
                }
            }
        } finally { runtime.releaseDocument(); }
    }

    @Test void pairedSmoothingRetargetsThenRestartsAfterNativeSettlement() throws Exception {
        verifySmoothingRestart(false);
    }

    @Test void explicitRetargetDrainsNativeSettlementBeforeDeclarativeRestart() throws Exception {
        verifySmoothingRestart(true);
    }

    private void verifySmoothingRestart(boolean explicit) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/physical-motion-authoring.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                UiScriptModuleId.of("combatant:api/animation.js"), api("animation.js"),
                UiScriptModuleId.of("combatant:api/motion.js"), api("motion.js"), entry, """
                import {motion} from '../api/motion.js';
                const params={rate:8,positionTolerance:.001,velocityTolerance:.001};
                const catalog=motion.define({
                  rise:{kind:'smoothing',from:0,to:1,...params}, up:{kind:'retarget-smoothing',to:1,...params},
                  fall:{kind:'smoothing',from:1,to:0,...params}, down:{kind:'retarget-smoothing',to:0,...params}
                });
                const plan=motion.transition(catalog,{on:{play:'rise',retarget:'up'},off:{play:'fall',retarget:'down'}});
                export function render(ctx) { return {type:'text',key:'label',text:'stable'}; }
                const check=(condition,message)=>{if(!condition)throw Error(message);};
                let phase=0,target;
                const observe=(ctx,state)=>ctx.transition([plan.observe(target,state)]);
                export const animationExchange=motion.exchange(catalog,ctx=>{
                  check(ctx.ready,'motion table not admitted: '+JSON.stringify(ctx.reply,(_,v)=>typeof v==='bigint'?String(v):v));
                  const records=ctx.reply?.records;
                  const ack=(code,revision)=>check(records[0].kind==='ack'&&records[0].code===code&&records[0].c===revision,'unexpected ACK');
                  switch (++phase) {
                    case 1: target=ctx.bind({session:ctx.session,token:1n,revision:1n});
                      check(observe(ctx,'on')===1n,'initial playback'); break;
                    case 2: ack(0,2n); check(observe(ctx,'off')===2n,'retarget'); break;
                    case 3: ack(0,0n); check(observe(ctx,'off')===null,'retarget state not admitted');
                      check((%s ? ctx.playback([{target,name:'up'}]) : observe(ctx,'on'))===3n,'try retarget after settlement'); break;
                    case 4: ack(2,0n); check(observe(ctx,'on')===4n,'collect settled receipt'); break;
                    case 5: ack(0,0n);
                      check(records.length===2&&records[1].kind==='completion'&&records[1].code===1,'native finished receipt');
                      check(observe(ctx,'on')===5n,'paired playback after settlement'); break;
                    case 6: ack(0,3n); check(observe(ctx,'on')===null,'restarted state not admitted'); break;
                    default: throw Error('unexpected callback');
                  }
                });
                """.formatted(explicit))), entry);
        var runtime = new UiRuntime();
        var context = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, context, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                    UiStyle.DEFAULT, "", List.of()));
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 1, 4, 1, 4096, 1024)) {
                var target = session.registerScalarTarget(runtime.root(), "opacity", 0);
                assertEquals(1L, target.token());
                assertEquals(1L, target.revision());
                var endpoint = session.endpoint();
                long[] millis = {0, 1, 101, 10000, 10001, 10002, 10003};
                for (int i = 0; i < millis.length; i++) {
                    instance.exchangeAnimations(module, result.publication(), endpoint);
                    assertEquals(i < 6 ? 1 : 0, session.pump(millis[i] * 1_000_000L));
                    if (i == 2) {
                        // A physical retarget must not reset the authored initial position to 1.
                        runtime.root().state().beginMotionFrame(millis[i] * 1_000_000L);
                        try {
                            float value = runtime.root().props().number("opacity", -1);
                            assertTrue(value > 0.1f && value < 0.9f, () -> "Retarget jumped: " + value);
                        } finally { runtime.root().state().endMotionFrame(); }
                    } else if (i == 6) {
                        runtime.root().state().beginMotionFrame(10252 * 1_000_000L);
                        try {
                            assertTrue(runtime.root().props().number("opacity", -1) > 0.5f);
                        } finally { runtime.root().state().endMotionFrame(); }
                    }
                }
            }
        } finally { runtime.releaseDocument(); }
    }

    @Test void timelineGroupRemainsControlOnlyAfterSuccessfulNativePlayback() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/timeline-motion-authoring.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                UiScriptModuleId.of("combatant:api/animation.js"), api("animation.js"),
                UiScriptModuleId.of("combatant:api/motion.js"), api("motion.js"), entry, """
                import {motion} from '../api/motion.js';
                for (const targets of [[],Array.from({length:257},(_,i)=>`target${i}`)]) {
                  let rejected=false;
                  try { motion.define({invalid:{kind:'timeline',targets,root:{kind:'wait',durationMs:1}}}); }
                  catch(e) { rejected=e instanceof RangeError&&e.message.includes('1..256 native targets'); }
                  if (!rejected) throw Error('unadmittable timeline group');
                }
                const catalog=motion.define({fade:{kind:'tween',from:0,to:1,durationMs:1000},
                  timeline:{kind:'timeline',targets:['alpha'],root:{kind:'track',name:'fade',target:'alpha'}}});
                const plan=motion.transition(catalog,{on:'fade'});
                export function render(ctx) { return {type:'text',key:'label',text:'stable'}; }
                const check=(condition,message)=>{if(!condition)throw Error(message);};
                function reject(action, expected) {
                  try { action(); } catch(e) { check(e instanceof RangeError&&e.message.includes(expected),'wrong rejection'); return; }
                  throw Error('unexpected admission');
                }
                let phase=0,target;
                export const animationExchange=motion.exchange(catalog,ctx=>{
                  check(ctx.ready,'motion table not admitted: '+JSON.stringify(ctx.reply,(_,v)=>typeof v==='bigint'?String(v):v));
                  const records=ctx.reply?.records;
                  switch (++phase) {
                    case 1:
                      target=ctx.bind({session:ctx.session,token:1n,revision:1n});
                      check(ctx.playback([{name:'timeline',target}])===1n,'initial playback'); break;
                    case 2:
                      check(records[0].code===0&&records[0].c===2n,'timeline ACK');
                      reject(()=>ctx.playback([{name:'timeline',target}]),'group was consumed');
                      reject(()=>ctx.transition([plan.observe(target,'on')]),'cannot accept scalar transitions');
                      check(ctx.control([{kind:'cancel-keep',target}])===2n,'cancel control'); break;
                    case 3:
                      check(records[0].code===0,'cancel ACK');
                      check(ctx.control([{kind:'collect',target}])===3n,'collect control'); break;
                    case 4:
                      check(records.length===2&&records[1].kind==='completion'&&records[1].code===2,'cancelled receipt');
                      reject(()=>ctx.playback([{name:'timeline',target}]),'group was consumed');
                      check(ctx.control([{kind:'forget',target}])===4n,'forget control'); break;
                    case 5:
                      check(records[0].code===0,'forget ACK');
                      try { ctx.control([{kind:'collect',target}]); }
                      catch(e) { check(e instanceof TypeError&&e.message.includes('stale or foreign'),'wrong retire error'); return; }
                      throw Error('forgotten target admitted');
                    default: throw Error('unexpected callback');
                  }
                });
                """)), entry);
        var runtime = new UiRuntime();
        var context = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, context, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                    UiStyle.DEFAULT, "", List.of()));
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 1, 4, 1, 4096, 1024)) {
                var property = new UiFloatTimeline.Target(runtime.root(), "opacity");
                assertThrows(IllegalArgumentException.class, () -> session.registerTimelineTargets(List.of(), 0));
                assertThrows(IllegalArgumentException.class, () -> session.registerTimelineTargets(
                        java.util.Collections.nCopies(257, property), 0));
                var group = session.registerTimelineTargets(List.of(property), 0);
                assertEquals(1L, group.token());
                assertEquals(1L, group.revision());
                var endpoint = session.endpoint();
                for (int i = 0; i < 6; i++) {
                    instance.exchangeAnimations(module, result.publication(), endpoint);
                    assertEquals(i < 5 ? 1 : 0, session.pump(i * 10_000_000L));
                }
            }
        } finally { runtime.releaseDocument(); }
    }

    @Test void boundedMailboxDrainsTwoScalarCompletionsBeforeReplay() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/motion-mailbox-capacity.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                UiScriptModuleId.of("combatant:api/animation.js"), api("animation.js"),
                UiScriptModuleId.of("combatant:api/motion.js"), api("motion.js"), entry, """
                import {motion} from '../api/motion.js';
                const catalog=motion.define({show:{kind:'tween',from:0,to:1,durationMs:1000},
                  hide:{kind:'tween',from:1,to:0,durationMs:1000}});
                const plan=motion.transition(catalog,{on:'show',off:'hide'});
                export function render(ctx) { return {type:'text',key:'label',text:'stable'}; }
                const check=(condition,message)=>{if(!condition)throw Error(message);};
                let phase=0,targets;
                export const animationExchange=motion.exchange(catalog,ctx=>{
                  check(ctx.ready,'motion table not admitted: '+JSON.stringify(ctx.reply,(_,v)=>typeof v==='bigint'?String(v):v));
                  check(ctx.capacity.receipts===2&&ctx.capacity.playback===2&&ctx.capacity.control===2,'capacity');
                  const records=ctx.reply?.records;
                  switch (++phase) {
                    case 1:
                      targets=[1n,2n].map(token=>ctx.bind({session:ctx.session,token,revision:1n}));
                      break;
                    case 2: case 3:
                      check(records.length===2&&records.every(r=>r.kind==='ack'&&r.code===0),'pair ACK');
                      break;
                    case 4: case 5:
                      check(records.length===2&&records[0].kind==='ack'&&records[0].code===0&&
                        records[1].kind==='completion'&&records[1].code===2&&
                        records[1].address.token===BigInt(phase-3),'individual completion');
                      break;
                    case 6:
                      check(records.length===2&&records.every(r=>r.kind==='ack'&&r.code===0&&r.c===3n),'replay ACK');
                      break;
                    default: throw Error('unexpected callback');
                  }
                  const request=ctx.transition(targets.map(target=>plan.observe(target,phase===1?'on':'off')));
                  check(request===[1n,3n,5n,6n,7n,null][phase-1],'request order');
                });
                """)), entry);
        var runtime = new UiRuntime();
        var context = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, context, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                    UiStyle.DEFAULT, "", List.of(new UiNodeSpec("second", UiNodeType.PANEL,
                            new UiProps(Map.of("opacity", 0f)), UiStyle.DEFAULT, "", List.of()))));
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 2, 4, 1, 4096, 136)) {
                assertEquals(1L, session.registerScalarTarget(runtime.root(), "opacity", 0).token());
                assertEquals(2L, session.registerScalarTarget(runtime.root().children().getFirst(), "opacity", 0).token());
                var endpoint = session.endpoint();
                for (int i = 0; i < 7; i++) {
                    instance.exchangeAnimations(module, result.publication(), endpoint);
                    assertEquals(i < 6 ? 1 : 0, session.pump(i * 10_000_000L));
                }
            }
        } finally { runtime.releaseDocument(); }
    }

}
