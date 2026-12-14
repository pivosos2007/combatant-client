/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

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

class UiScriptAnimationAuthoringTest {
    private static UiScriptModule module(String body) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/animation-authoring.js");
        var api = UiScriptModuleId.of("combatant:api/animation.js");
        try (var stream = Objects.requireNonNull(UiScriptAnimationAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/api/animation.js"))) {
            return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api,
                    new String(stream.readAllBytes(), StandardCharsets.UTF_8), entry, """
                    import {createAnimationExchange, Easing} from '../api/animation.js';
                    export function render(ctx) { return {type:'text', key:'label', text:'stable'}; }
                    """ + body)), entry);
        }
    }

    private static final UiScriptRenderContext CONTEXT = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);

    @Test void definitionsPlaybackAndControlRoundTripThroughRealOwnerCodec() throws Exception {
        var module = module("""
                const id = 9007199254740993n, revision = id + 20n;
                const timing = {durationNanos:1000000000n};
                const settle = {positionTolerance:.001, velocityTolerance:.001};
                const spring = {angularFrequency:12, dampingRatio:.8, ...settle};
                const exp = {rate:12, ...settle};
                const defs = [
                  {id,kind:'tween',timing,from:0,to:1,easing:0},
                  {id:id+1n,kind:'keyframes',timing,keys:[{timeNanos:0n,value:0,mode:'linear',easing:1},{timeNanos:timing.durationNanos,value:1}]},
                  {id:id+2n,kind:'spring',position:0,target:1,velocity:0,...spring},
                  {id:id+3n,kind:'smoothing',position:0,target:1,...exp},
                  {id:id+4n,kind:'decay',position:0,velocity:1,...exp},
                  {id:id+5n,kind:'retarget-spring',target:2,...spring},
                  {id:id+6n,kind:'retarget-smoothing',target:2,...exp},
                  {id:id+7n,kind:'retarget-decay',...exp},
                  {id:id+8n,kind:'timeline',timing,targetCount:1,bindings:[{leaf:0,target:0}],
                    root:{kind:'sequence',children:[{kind:'track',definition:id},{kind:'marker',id:7}]}}
                ];
                const curves = [Easing.LINEAR,{kind:'bezier',x1:.25,y1:.1,x2:.25,y2:1},
                  {kind:'back',variant:Easing.OUT_BACK,overshoot:1.2},
                  {kind:'elastic',direction:'out',amplitude:1,period:.3},
                  {kind:'steps',count:4,position:'jump-end'},{kind:'sampled',samples:[0,.5,1]}];
                let phase=0, address;
                const check=(condition,message)=>{if(!condition)throw Error(message);};
                export const animationExchange = createAnimationExchange(x=>{
                  switch (++phase) {
                    case 1:
                      check(x.changed && x.reply===null,'first');
                      address={session:x.session,token:1n,revision:1n};
                      x.install(revision,curves,defs); break;
                    case 2:
                      check(x.reply.status==='ok' && x.definitionRevision===revision,'definition reply');
                      check(x.playback([{kind:'play',address,definition:id,tableRevision:revision}])===1n,'request ID'); break;
                    case 3: {
                      const a=x.reply.records[0];
                      check(a.kind==='ack' && a.code===0 && a.request===1n && a.c===2n,'play ACK');
                      address={...a.address,revision:a.c};
                      check(x.control([{kind:'cancel-keep',address}])===2n,'cancel request'); break;
                    }
                    case 4:
                      check(x.reply.records[0].code===0,'cancel ACK');
                      x.control([{kind:'collect',address}]); break;
                    case 5: {
                      const r=x.reply.records;
                      check(r.length===2 && r[0].kind==='ack' && r[1].kind==='completion' && r[1].code===2,'completion');
                      x.control([{kind:'collect',address:{...address,token:id}}]); break;
                    }
                    case 6:
                      check(x.reply.records[0].code===1 && x.reply.records[0].address.token===id,'bigint stale address'); break;
                    default: throw Error('unexpected callback');
                  }
                });
                """);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, CONTEXT, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                    UiStyle.DEFAULT, "", List.of()));
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 2, 4, 1, 4096, 1024)) {
                var target = session.registerScalarTarget(runtime.root(), "opacity", 0);
                assertEquals(1L, target.token());
                assertEquals(1L, target.revision());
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
                            } finally {
                                runtime.root().state().endMotionFrame();
                            }
                        }
                    }
                }
            }
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidWriterDoesNotPublishAndRetainedWriterCannotSend() throws Exception {
        var module = module("""
                let old, phase=0;
                function rejects(fn){let failed=false;try{fn();}catch(e){failed=true;}if(!failed)throw Error('expected rejection');}
                export const animationExchange=createAnimationExchange(x=>{
                  if(++phase===1){
                    old=x;
                    rejects(()=>x.install(1n,[{kind:'sampled',samples:Array(100).fill(0)}],[]));
                    rejects(()=>x.install(1n,[],[{id:1,kind:'tween'}]));
                    x.install(1n,[],[]);
                    rejects(()=>x.install(2n,[],[]));
                  }else if(phase===2){
                    if(x.reply.status!=='ok'||x.definitionRevision!==1n)throw Error('partial write');
                    rejects(()=>old.install(2n,[],[]));
                    rejects(()=>x.install(1n,[],[]));
                  }else throw Error('unexpected callback');
                });
                """);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderForOwner(module, CONTEXT, false);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(instance.completeOwnerRender(result, true));
            try (var session = new UiScriptAnimationSession(runtime, result.publication(), () -> true,
                    Thread.currentThread(), 1, 1, 1, 128, 256)) {
                var endpoint = session.endpoint();
                instance.exchangeAnimations(module, result.publication(), endpoint);
                assertEquals(1, session.pump(0));
                instance.exchangeAnimations(module, result.publication(), endpoint);
                assertEquals(0, session.pump(1));
            }
        } finally { runtime.releaseDocument(); }
    }
}
