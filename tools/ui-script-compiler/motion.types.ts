/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { motion } from '../../src/main/resources/assets/combatant/ui/api/motion.js';
import type { MotionAddress, MotionDefinition, MotionEasing } from '../../src/main/resources/assets/combatant/ui/api/motion.js';
import type { AnimationAddress } from '../../src/main/resources/assets/combatant/ui/api/animation.js';

const customBack: MotionEasing = {kind:'back',variant:'IN_OUT_BACK',overshoot:2};
const customElastic: MotionEasing = {kind:'elastic',direction:'out',amplitude:1.5,period:0.3};
motion.define({back:{kind:'tween',from:0,to:1,durationMs:100,easing:customBack},
    elastic:{kind:'keyframes',durationMs:100,keys:[{atMs:0,value:0,easing:customElastic},{atMs:100,value:1}]}});
// @ts-expect-error only native back variants are admitted
const badBack: MotionEasing = {kind:'back',variant:'LINEAR',overshoot:2};
// @ts-expect-error elastic requires a period
const badElastic: MotionEasing = {kind:'elastic',direction:'out',amplitude:1};
void badBack; void badElastic;

declare const address: AnimationAddress;
const catalog = motion.define({
    fade: {kind:'tween',durationMs:180,from:0,to:1,easing:'OUT_CUBIC'},
    position: {kind:'retarget-spring',to:20,frequencyHz:3,dampingRatio:0.85,positionTolerance:0.01,velocityTolerance:0.01},
    keys: {kind:'keyframes',durationMs:80,keys:[{atMs:0,value:0},{atMs:80,value:1}]},
});
const name: 'fade'|'position'|'keys' = catalog.names[0]!;
const animationExchange: (buffer:ArrayBuffer)=>void = motion.exchange(catalog,ctx=>{
    if (ctx.ready) {
        const request:bigint = ctx.playback([{name,address}]);
        void request;
        // @ts-expect-error unknown definition in this catalog
        ctx.playback([{name:'unknown',address}]);
        // @ts-expect-error requires a native address
        ctx.playback([{name:'fade'}]);
    } else {
        // @ts-expect-error no writer before admission
        ctx.control([]);
    }
});
// @ts-expect-error duration is a number of milliseconds
motion.define({bad:{kind:'tween',durationMs:10n,from:0,to:1}});
// @ts-expect-error timeline requires targets and root
const timeline: MotionDefinition = {kind:'timeline'};
// @ts-expect-error forged catalog has no brand
motion.exchange({names:['fade']},()=>{});
void animationExchange;
void timeline;

const sequenceCatalog = motion.define({
    fade:{kind:'tween',from:0,to:1,durationMs:100},
    sequence:{kind:'timeline',targets:['opacity'],root:{kind:'sequence',children:[
        {kind:'track',name:'fade',target:'opacity'}, {kind:'marker',id:1}
    ]}}
});
motion.exchange(sequenceCatalog, ctx=>{
    if (!ctx.ready) return;
    ctx.playback([{name:'sequence',address:{session:ctx.session,token:1n,revision:1n}}]);
    // @ts-expect-error unknown catalog name
    ctx.playback([{name:'missing',address:{session:ctx.session,token:1n,revision:1n}}]);
});
// @ts-expect-error timeline groups require explicit playback, not state transitions
motion.transition(sequenceCatalog,{open:'sequence'});
// @ts-expect-error timeline duration is derived from root
const badTimeline: MotionDefinition = {kind:'timeline',durationMs:100,targets:[],root:{kind:'wait',durationMs:100}};
void badTimeline;

motion.exchange(catalog, ctx=>{
    if (!ctx.ready) return;
    const target=ctx.bind(address);
    const projected: MotionAddress = {session:ctx.session, token:1, revision:1};
    ctx.bind(projected);
    ctx.playback([{name:'fade',address:projected}]);
    ctx.control([{kind:'collect',address:{session:1,token:2n,revision:3}}]);
    // @ts-expect-error native wire address is bigint-only
    const wire: AnimationAddress = {session:1,token:2,revision:3};
    void wire;
    // @ts-expect-error strings are not exact native integers
    ctx.bind({session:ctx.session,token:'1',revision:1});
    // @ts-expect-error missing revision
    ctx.bind({session:ctx.session,token:1});
    ctx.playback([{name:'fade',target}]);
    ctx.control([{kind:'collect',target}]);
    // @ts-expect-error exactly one destination
    ctx.playback([{name:'fade',target,address}]);
    // @ts-expect-error target requires the opaque brand
    ctx.control([{kind:'forget',target:{}}]);
    // @ts-expect-error no public native revision
    void target.revision;
});

const visibility=motion.transition(catalog,{visible:'fade',moving:'position'});
const visibilityState:'visible'|'moving'=visibility.states[0]!;
const emphasis=motion.transition(catalog,{focused:'keys',idle:'fade'});
// @ts-expect-error unknown catalog definition
motion.transition(catalog,{visible:'notPresent'});
motion.exchange(catalog,ctx=>{
    if (!ctx.ready) return;
    const target=ctx.bind(address);
    const second=ctx.bind({...address,token:2n});
    const request:bigint|null=ctx.transition([visibility.observe(target,visibilityState),emphasis.observe(second,'focused')]);
    // @ts-expect-error a request must come from a typed plan
    ctx.transition([{plan:visibility,target,state:'visible'}]);
    // @ts-expect-error plan states remain distinct in a heterogeneous batch
    ctx.transition([visibility.observe(target,visibilityState),emphasis.observe(second,'visible')]);
    void request;
    // @ts-expect-error unknown state
    ctx.transition([visibility.observe(target,'hidden')]);
    // @ts-expect-error raw address is not a managed target
    ctx.transition([visibility.observe(address,'visible')]);
    // @ts-expect-error unknown catalog
    ctx.transition([motion.transition(sequenceCatalog,{visible:'fade'}).observe(target,'visible')]);
});

const physicalCatalog=motion.define({
    move:{kind:'spring',from:0,to:1,frequencyHz:2,dampingRatio:.8,positionTolerance:.01,velocityTolerance:.01},
    retarget:{kind:'retarget-spring',to:1,frequencyHz:2,dampingRatio:.8,positionTolerance:.01,velocityTolerance:.01},
    smooth:{kind:'smoothing',from:0,to:1,rate:8,positionTolerance:.01,velocityTolerance:.01},
    smoothTo:{kind:'retarget-smoothing',to:1,rate:8,positionTolerance:.01,velocityTolerance:.01},
    timed:{kind:'tween',from:0,to:1,durationMs:100},
    decay:{kind:'decay',from:0,velocity:1,rate:8,positionTolerance:.01,velocityTolerance:.01},
});
const physical=motion.transition(physicalCatalog,{open:{play:'move',retarget:'retarget'}});
motion.transition(physicalCatalog,{open:{play:'smooth',retarget:'smoothTo'}});
// @ts-expect-error a spring cannot be paired with exponential retarget
motion.transition(physicalCatalog,{open:{play:'move',retarget:'smoothTo'}});
// @ts-expect-error a smoothing driver cannot be paired with spring retarget
motion.transition(physicalCatalog,{open:{play:'smooth',retarget:'retarget'}});
// @ts-expect-error a timed track cannot be used as initial physical playback
motion.transition(physicalCatalog,{open:{play:'timed',retarget:'retarget'}});
// @ts-expect-error a decay has no fixed destination for a transition pair
motion.transition(physicalCatalog,{open:{play:'decay',retarget:'smoothTo'}});
// @ts-expect-error retarget must actually name a retarget definition
motion.transition(physicalCatalog,{open:{play:'move',retarget:'move'}});
// @ts-expect-error unknown retarget definition
motion.transition(physicalCatalog,{open:{play:'move',retarget:'missing'}});
// @ts-expect-error both definitions are required for a physical pair
motion.transition(physicalCatalog,{open:{play:'move'}});
motion.exchange(physicalCatalog,ctx=>{
    if (!ctx.ready) return;
    const target=ctx.bind(address);
    const empty:bigint|null=ctx.transition([]);
    void empty;
    ctx.transition([physical.observe(target,'open')]);
    // @ts-expect-error pair states preserve literal names
    physical.observe(target,'closed');
});

const common=motion.transitionGroup(catalog,{
    opacity:motion.transition(catalog,{open:'fade',closed:'keys'}),
    offset:motion.transition(catalog,{closed:'fade',open:'keys'}),
});
const channel:'opacity'|'offset'=common.channels[0]!;
const state:'open'|'closed'=common.states[0]!;
void channel;
// @ts-expect-error a plan from an unrelated catalog is not assignable
motion.transitionGroup(catalog,{opacity:physical});
motion.exchange(catalog,ctx=>{
    if (!ctx.ready) return;
    const opacity=ctx.bind(address), offset=ctx.bind({...address,token:2n});
    ctx.transition(common.observe({opacity,offset},state));
    // @ts-expect-error all channels require an admitted target
    common.observe({opacity},state);
    // @ts-expect-error an undeclared channel cannot be supplied
    common.observe({opacity,offset,scale:opacity},state);
    // @ts-expect-error a raw native address is not a managed target
    common.observe({opacity:address,offset},state);
    // @ts-expect-error the group preserves literal state names
    common.observe({opacity,offset},'hidden');
});
const orderedTargets:readonly ['opacity']=motion.timelineTargets(sequenceCatalog,'sequence');
void orderedTargets;
// @ts-expect-error only timeline definitions have a group target manifest
motion.timelineTargets(sequenceCatalog,'fade');
// @ts-expect-error unknown timeline name
motion.timelineTargets(sequenceCatalog,'missing');
const numeric=motion.define({
    fade:{kind:'tween',from:0,to:1,durationMs:100},
    12:{kind:'timeline',targets:['offset','opacity'],root:{kind:'track',name:'fade',target:'opacity'}},
});
const numericTargets:readonly ['offset','opacity']=motion.timelineTargets(numeric,'12');

const builtTimeline = motion.timeline(['opacity', 'offset'], motion.sequence([
    motion.parallel([motion.track('fade', { target: 'opacity' }),
        motion.stagger(10, [motion.track('fade'), motion.at(5, motion.wait(10))])]),
    motion.marker(1), motion.rate(2, 1, motion.track('fade', { target: 'offset', mode: 'weighted', weight: .5 })),
]), { delayMs: 5, iterations: 2, direction: 'alternate', fill: 'forwards' });
const builtCatalog = motion.define({ fade: { kind: 'tween', from: 0, to: 1, durationMs: 100 }, show: builtTimeline });
const builtTargets: readonly ['opacity', 'offset'] = motion.timelineTargets(builtCatalog, 'show');
motion.exchange(builtCatalog, ctx => { if (ctx.ready) ctx.playback([{ name: 'show', address: { session: 1, token: 1, revision: 1 } }]); });
// @ts-expect-error track target is an opaque target name
motion.track('fade', { target: 1 });
// @ts-expect-error only native blend modes are admitted
motion.track('fade', { target: 'opacity', mode: 'multiply' });
// @ts-expect-error timeline duration derives from the root
motion.timeline(['opacity'], motion.wait(10), { durationMs: 10 });
// @ts-expect-error timeline spacing options use declared timing names
motion.timeline(['opacity'], motion.wait(10), { delay: 10 });
// @ts-expect-error children must use timeline constructors or matching nodes
motion.sequence([{ kind: 'unknown' }]);
// @ts-expect-error numeric durations use numbers
motion.wait('10');
// @ts-expect-error iteration count is numeric or infinite
motion.timeline(['opacity'], motion.wait(10), { iterations: 'forever' });
void [builtTargets, builtCatalog];
