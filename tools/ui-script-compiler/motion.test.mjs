/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { motion } from '../../src/main/resources/assets/combatant/ui/api/motion.js';

const SESSION = 9007199254740993n, TOKEN = SESSION + 1n, REVISION = SESSION + 2n;
const CAPACITY = 8192;
const address = {session:SESSION, token:TOKEN, revision:REVISION};
const tween = {kind:'tween', durationMs:125.5, delayMs:20, from:0, to:1, iterations:2, direction:'alternate', fill:'forwards', easing:'OUT_CUBIC'};
const settle = {positionTolerance:0.01, velocityTolerance:0.02};
const spring = {frequencyHz:2, dampingRatio:0.8, ...settle};
const exponential = {rate:8, ...settle};

function packet({session=SESSION, ticket=0n, revision=0n, status=ticket===0n?0:1, records=[], input=CAPACITY, output=CAPACITY}={}) {
    const buffer = new ArrayBuffer(64+Math.max(input,output)), v = new DataView(buffer);
    v.setUint32(0,0x584d4e41,true); v.setInt32(4,1,true);
    v.setBigInt64(8,session,true); v.setBigInt64(16,ticket,true);
    v.setBigInt64(24,records.length || status !== 1 ? 0n : revision,true);
    v.setInt32(32,status,true); v.setInt32(40,input,true); v.setInt32(44,output,true);
    if (records.length) {
        v.setInt32(36,24+56*records.length,true);
        v.setUint32(64,0x4d494e41,true); v.setUint16(68,1,true); v.setUint16(70,2,true);
        v.setInt32(72,records.length,true); v.setBigInt64(80,session,true);
        records.forEach((r,i) => {
            const p=88+56*i;
            v.setBigInt64(p,r.request,true); v.setBigInt64(p+8,r.token??TOKEN,true); v.setBigInt64(p+16,r.revision??REVISION,true);
            v.setInt32(p+24,r.kind??1,true); v.setInt32(p+28,r.code??0,true);
            v.setInt32(p+32,r.a??0,true);
            v.setBigInt64(p+40,r.c??0n,true);
        });
    }
    return buffer;
}
function records(buffer) {
    const v=new DataView(buffer);
    assert.equal(v.getInt32(48,true),1);
    assert.equal(v.getUint32(64,true),0x46454441);
    let p=96+4*v.getInt32(76,true);
    const result=[];
    for (let i=0;i<v.getInt32(72,true);i++) {
        const id=v.getBigInt64(p,true), kind=v.getInt32(p+8,true), bytes=v.getInt32(p+12,true);
        result.push({id,kind,bytes,payload:new DataView(buffer,p+16,bytes)});
        p+=16+bytes;
    }
    assert.equal(p,64+v.getInt32(52,true));
    return result;
}

test('cold catalog snapshots and lowers all supported native definition kinds', () => {
    const spec = {fade:{...tween}, keys:{kind:'keyframes',durationMs:100,keys:[{atMs:0,value:0,mode:'hermite',outgoing:2},{atMs:100,value:1,incoming:3}]},
        spring:{kind:'spring',from:0,to:10,velocity:2,...spring}, smoothing:{kind:'smoothing',from:0,to:1,...exponential},
        decay:{kind:'decay',from:0,velocity:4,...exponential}, retarget:{kind:'retarget-spring',to:3,...spring},
        smoothTo:{kind:'retarget-smoothing',to:2,...exponential}, brake:{kind:'retarget-decay',...exponential}};
    const catalog=motion.define(spec);
    assert.deepEqual(catalog.names,Object.keys(spec));
    assert(Object.isFrozen(catalog)); assert(Object.isFrozen(catalog.names));
    spec.fade.to=8; spec.keys.keys[0].value=5;
    const x=motion.exchange(catalog,()=>assert.fail('install must precede callback'));
    const initial=packet(); x(initial);
    const table=records(initial);
    assert.deepEqual(table.map(r=>r.kind),[1,2,3,4,5,6,7,8]);
    assert.deepEqual(table.map(r=>r.bytes),[44,104,56,40,40,40,32,24]);
    assert.deepEqual(table.map(r=>r.id),[1n,2n,3n,4n,5n,6n,7n,8n]);
    const t=table[0].payload;
    assert.equal(t.getBigInt64(0,true),20_000_000n);
    assert.equal(t.getBigInt64(8,true),125_500_000n);
    assert.equal(t.getBigInt64(16,true),2n);
    assert.equal(t.getInt32(24,true),3); assert.equal(t.getInt32(28,true),3);
    assert.equal(t.getFloat32(36,true),1);
    assert.equal(table[1].payload.getFloat32(48,true),0);
    assert.equal(table[2].payload.getFloat64(0,true),4*Math.PI);
});

test('curve samples are detached and only builtin easing indices are reused', () => {
    const samples=[0,0.2,1];
    const catalog=motion.define({a:{...tween,easing:{kind:'sampled',samples}},b:tween,c:tween});
    samples[1]=0.9;
    const x=motion.exchange(catalog,()=>{}), initial=packet(); x(initial);
    const v=new DataView(initial), table=records(initial);
    assert.equal(v.getInt32(100,true),2);
    assert.equal(v.getInt32(104,true),260); assert.equal(v.getInt32(108,true),3);
    assert.equal(v.getFloat32(116,true),Math.fround(0.2));
    assert.deepEqual(table.map(r=>r.payload.getInt32(40,true)),[0,1,1]);
});

test('parameterized back and elastic use native curve words for tween and keyframe tracks', () => {
    const back={kind:'back',variant:'OUT_BACK',overshoot:2.5};
    const elastic={kind:'elastic',direction:'in-out',amplitude:1.75,period:0.45};
    const catalog=motion.define({a:{...tween,easing:back},b:{kind:'keyframes',durationMs:100,
        keys:[{atMs:0,value:0,easing:elastic},{atMs:100,value:1}]}});
    back.overshoot=9; elastic.period=0.8;
    const initial=packet(); motion.exchange(catalog,()=>{})(initial);
    const v=new DataView(initial), table=records(initial);
    assert.equal(v.getInt32(76,true),11);
    assert.equal(v.getInt32(100,true),2);
    assert.deepEqual([104,108,112].map(p=>v.getInt32(p,true)),[256,2,26]);
    assert.equal(v.getFloat32(116,true),2.5);
    assert.deepEqual([120,124,128].map(p=>v.getInt32(p,true)),[257,3,3]);
    assert.equal(v.getFloat32(132,true),1.75);
    assert.equal(v.getFloat32(136,true),Math.fround(0.45));
    assert.equal(table[0].payload.getInt32(40,true),0);
    assert.equal(table[1].payload.getInt32(64,true),1);
});

test('parameterized easing rejects coefficients and directions outside native admission', () => {
    const back={kind:'back',variant:'IN_BACK',overshoot:0};
    const elastic={kind:'elastic',direction:'out',amplitude:1,period:0.0001};
    for (const easing of [{...back,variant:'LINEAR'},{...back,overshoot:-1},
        {...back,overshoot:Infinity},{...back,overshoot:1e40},{...back,overshoot:'2'},
        {...back,extra:true},{...elastic,direction:'reverse'},{...elastic,amplitude:0.99},
        {...elastic,amplitude:2e38},{...elastic,period:0},{...elastic,period:0.00009},
        {...elastic,period:10001},{...elastic,period:NaN}]) {
        assert.throws(()=>motion.define({bad:{...tween,easing}}));
    }
    const catalog=motion.define({a:{...tween,easing:back},b:{...tween,easing:elastic},
        c:{...tween,easing:{...elastic,amplitude:3.4028234663852886e38/2,period:10000}}});
    const initial=packet(); motion.exchange(catalog,()=>{})(initial);
    assert.equal(records(initial).length,3);
});

test('admitted table ACK gates named playback, retarget and native control', () => {
    let calls=0;
    const catalog=motion.define({fade:tween, move:{kind:'retarget-spring',to:3,...spring}});
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        ++calls;
        if (calls===1) {
            assert.equal(ctx.reply.status,'ok');
            assert.equal(ctx.playback([{name:'fade',address},{name:'move',address:{...address,token:TOKEN+1n}}]),1n);
        } else if (calls===2) {
            assert.equal(ctx.reply.records[0].c,REVISION+1n);
            assert.equal(ctx.reply.records[1].c,0n);
            assert.equal(ctx.control([{kind:'collect',address:{...address,revision:ctx.reply.records[0].c}}]),3n);
        } else assert.equal(ctx.reply.records[0].request,3n);
    });
    x(packet()); assert.equal(calls,0);
    const accepted=packet({ticket:1n,revision:1n}); x(accepted);
    const v=new DataView(accepted);
    assert.equal(v.getInt32(48,true),2);
    assert.equal(v.getBigInt64(112,true),1n); assert.equal(v.getBigInt64(120,true),1n); assert.equal(v.getInt32(128,true),1);
    assert.equal(v.getBigInt64(160,true),2n); assert.equal(v.getInt32(176,true),2);
    const played=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n},{request:2n,token:TOKEN+1n}]}); x(played);
    assert.equal(new DataView(played).getInt32(48,true),3);
    x(packet({ticket:3n,revision:1n,records:[{request:3n,revision:REVISION+1n}]}));
    assert.equal(calls,3);
});

test('rejected definition table does not expose a playback writer',()=>{
    let calls=0;
    const x=motion.exchange(motion.define({fade:tween}),ctx=>{
        ++calls;
        assert.equal(ctx.ready,false); assert.equal(ctx.playback,undefined); assert.equal(ctx.control,undefined);
    });
    x(packet()); const response=packet({ticket:1n,status:4,revision:0n}); x(response);
    assert.equal(calls,1);
    assert.equal(new DataView(response).getInt32(48,true),0);
});

test('wrong table ACK revision fails before exposing the motion context',()=>{
    const x=motion.exchange(motion.define({fade:tween}),()=>assert.fail('malformed reply reached handler'));
    x(packet());
    const response=packet({ticket:1n,status:1,revision:2n});
    assert.throws(()=>x(response),/definition revision/);
    assert.equal(new DataView(response).getInt32(48,true),0);
});

test('new native session installs afresh without reusing the old writer',()=>{
    let previous, calls=0;
    const x=motion.exchange(motion.define({fade:tween}),ctx=>{
        assert(ctx.ready); calls++;
        if (previous) assert.throws(()=>previous.playback([{name:'fade',address}]),/writer unavailable|Stale animation address/);
        previous=ctx;
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const reload=packet({session:SESSION+10n}); x(reload);
    assert.equal(new DataView(reload).getInt32(48,true),1);
    assert.equal(calls,1);
    x(packet({session:SESSION+10n,ticket:1n,revision:1n})); assert.equal(calls,2);
});

test('unknown definition and foreign catalog are rejected',()=>{
    assert.throws(()=>motion.exchange({names:['fade']},()=>{}),/requires a catalog/);
    const x=motion.exchange(motion.define({fade:tween}),ctx=>{
        assert.throws(()=>ctx.playback([{name:'missing',address}]),/Unknown motion definition/);
        assert.throws(()=>ctx.playback([{name:'fade',address:{...address,session:1n}}]),/Stale animation address/);
    });
    x(packet()); const accepted=packet({ticket:1n,revision:1n}); x(accepted);
    assert.equal(new DataView(accepted).getInt32(48,true),0);
});

for (const [name,spec] of [
    ['coercion',{...tween,durationMs:'10'}], ['overflow',{...tween,durationMs:1e12}], ['sub-nanosecond',{...tween,durationMs:1e-8}],
    ['zero infinite',{...tween,durationMs:0,iterations:'infinite'}], ['interval overflow',{...tween,durationMs:1e9,iterations:100000}],
    ['unknown option',{...tween,duratonMs:1}], ['unknown easing',{...tween,easing:'missing'}], ['invalid bezier',{...tween,easing:{kind:'bezier',x1:-1,y1:0,x2:1,y2:1}}],
    ['invalid steps',{...tween,easing:{kind:'steps',count:1,position:'jump-none'}}], ['invalid samples',{...tween,easing:{kind:'sampled',samples:[0,0.5]}}],
    ['binary32 overflow',{...tween,to:1e100}], ['wrong key duration',{kind:'keyframes',durationMs:1,keys:[{atMs:0,value:0}]}],
    ['duplicate key times',{kind:'keyframes',durationMs:1,keys:[{atMs:0,value:0},{atMs:0,value:1},{atMs:1,value:2}]}],
    ['step with warp',{kind:'keyframes',durationMs:1,keys:[{atMs:0,value:0,mode:'step',easing:'IN_QUAD'},{atMs:1,value:1}]}],
    ['invalid driver',{kind:'spring',from:0,to:1,...spring,frequencyHz:0}], ['invalid tolerance',{kind:'retarget-decay',...exponential,velocityTolerance:0}],
    ['unsupported timeline',{kind:'timeline'}], ['unknown physical timing',{kind:'decay',from:0,...exponential,durationMs:10}],
]) test(`reject ${name}`,()=>assert.throws(()=>motion.define({invalid:spec})));

test('physical definitions reject derived native overflow before table installation',()=>{
    const decay={kind:'decay',from:0,...exponential};
    const physical={kind:'spring',from:0,to:1,...spring};
    assert.throws(()=>motion.define({bad:{...decay,velocity:1e40}}),/motion\.bad\.asymptote/);
    assert.throws(()=>motion.define({bad:{...decay,from:-3e38,velocity:-8e38}}),/motion\.bad\.asymptote/);
    assert.throws(()=>motion.define({bad:{...decay,rate:1e-6,velocity:Number.MAX_VALUE}}),/motion\.bad\.asymptote/);
    assert.throws(()=>motion.define({bad:{...physical,velocity:Number.MAX_VALUE}}),/motion\.bad\.initialAcceleration/);
    // Native stores physical initial conditions as doubles; only endpoints must fit float.
    const catalog=motion.define({valid:{...decay,velocity:8e38},
        damped:{...physical,dampingRatio:2,velocity:Number.MAX_VALUE},
        brake:{kind:'retarget-decay',...exponential}});
    const x=motion.exchange(catalog,()=>assert.fail('install must precede callback'));
    const initial=packet(); x(initial);
    const definitions=records(initial);
    assert.equal(definitions[0].kind,5);
    assert.equal(definitions[1].kind,3);
    assert.equal(definitions[2].kind,8);
});

test('sparse key array and accessor properties are rejected',()=>{
    assert.throws(()=>motion.define({keys:{kind:'keyframes',durationMs:1,keys:new Array(2)}}),/missing data/);
    assert.throws(()=>motion.define({get fade(){assert.fail('accessor executed');}}),/invalid field/);
});

test('timeline lowers named tracks, offsets, markers, rate and local target routes',()=>{
    const timed = {kind:'tween',from:0,to:1,durationMs:100};
    const root = {kind:'sequence',children:[
        {kind:'parallel',children:[{kind:'track',name:'fade',target:'alpha'},
            {kind:'at',offsetMs:25,child:{kind:'track',name:'fade',target:'x',mode:'weighted',weight:.5}}]},
        {kind:'marker',id:7},
        {kind:'stagger',intervalMs:20,children:[{kind:'wait',durationMs:10},
            {kind:'rate',numerator:2,denominator:1,child:{kind:'track',name:'fade',target:'alpha',mode:'additive'}}]}
    ]};
    const catalog=motion.define({fade:timed,combo:{kind:'timeline',targets:['alpha','x'],root}});
    const x=motion.exchange(catalog,ctx=>{ctx.playback([{name:'combo',address}]);});
    root.children.length=0;
    const initial=packet(); x(initial);
    const t=records(initial)[1];
    assert.equal(t.kind,9);
    assert.equal(t.payload.getBigInt64(8,true),195_000_000n);
    assert.equal(t.payload.getInt32(32,true),10);
    assert.equal(t.payload.getInt32(36,true),2);
    assert.equal(t.payload.getInt32(40,true),3);
    const bindings=48+10*16;
    assert.equal(t.payload.getInt32(bindings+4,true),0);
    assert.equal(t.payload.getInt32(bindings+20+4,true),1);
    assert.equal(t.payload.getFloat32(bindings+20+16,true),.5);
    assert.equal(t.payload.getInt32(bindings+40+12,true),2);
    const accepted=packet({ticket:1n,revision:1n}); x(accepted);
    assert.equal(new DataView(accepted).getInt32(128,true),3);
});

test('timeline rejects unknown/forward/infinite track references and invalid blend layers',()=>{
    const finite={kind:'tween',from:0,to:1,durationMs:100};
    const track={kind:'track',name:'fade',target:'x'};
    const timeline=root=>({kind:'timeline',targets:['x'],root});
    const define=root=>motion.define({fade:finite,combo:timeline(root)});
    assert.throws(()=>motion.define({combo:timeline(track),fade:finite}),/earlier finite/);
    assert.throws(()=>motion.define({fade:{...finite,iterations:'infinite'},combo:timeline(track)}),/earlier finite/);
    assert.throws(()=>define({...track,target:'missing'}),/unknown target/);
    assert.throws(()=>define({...track,mode:'replace',weight:.5}),/blend weight/);
    assert.throws(()=>define({kind:'parallel',children:[track,{...track,mode:'weighted'}]}),/mixed absolute/);
    assert.throws(()=>motion.define({fade:finite,combo:{...timeline(track),targets:['x','x']}}),/duplicate target/);
    assert.throws(()=>define({kind:'track',name:'fade',mode:'additive'}),/require a target/);
    let nested=track; for(let i=0;i<64;i++) nested={kind:'at',offsetMs:0,child:nested};
    assert.throws(()=>define(nested),/structural budget/);
    assert.throws(()=>motion.define({fade:{...finite,durationMs:1e9,iterations:9000},combo:timeline({kind:'rate',numerator:1,denominator:2,child:track})}),/duration overflow/);
});

for (const method of ['playback','control']) test(`projected i64 addresses normalize exactly for ${method}`,()=>{
    const catalog=motion.define({fade:tween});
    const small={session:1,token:2,revision:3};
    const large={session:1n,token:9007199254740993n,revision:9223372036854775807n};
    let calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        if (++calls===2) {
            assert.deepEqual(ctx.reply.records.map(r=>r.address),[
                {session:1n,token:2n,revision:3n},large]);
            return;
        }
        const target=ctx.bind(small);
        assert.equal(ctx.bind({session:1n,token:2n,revision:3n}),target);
        assert.throws(()=>ctx.bind({...small,revision:4}),/conflicting native revision/);
        const cmd=method==='playback'?{name:'fade'}:{kind:'collect'};
        const direct=a=>({...cmd,address:a});
        assert.throws(()=>ctx[method]([direct({session:1n,token:2n,revision:3n})]),/use the bound motion target/);
        const other={session:1,token:Number.MAX_SAFE_INTEGER,revision:1};
        assert.throws(()=>ctx[method]([direct(other),direct({...other,token:BigInt(other.token)})]),/duplicate native target/);
        for (const key of ['session','token','revision']) {
            for (const invalid of [0,-0,-1,1.5,NaN,Infinity,Number.MAX_SAFE_INTEGER+1,'1',true,0n,1n<<63n]) {
                assert.throws(()=>ctx.bind({...small,[key]:invalid}),/invalid native/);
                assert.throws(()=>ctx[method]([direct({...small,[key]:invalid})]),/invalid native/);
            }
        }
        assert.throws(()=>ctx.bind({...small,session:2}),/Stale animation address/);
        assert.throws(()=>ctx[method]([direct({...large,session:2n})]),/Stale animation address/);
        assert.throws(()=>ctx.bind({...small,get token(){assert.fail('address getter ran');}}),TypeError);
        assert.equal(ctx[method]([{...cmd,target},direct(large)]),1n);
    });
    x(packet({session:1n}));
    const request=packet({session:1n,ticket:1n,revision:1n}); x(request);
    const v=new DataView(request), stride=method==='playback'?48:32;
    assert.equal(v.getBigInt64(96,true),2n); assert.equal(v.getBigInt64(104,true),3n);
    assert.equal(v.getBigInt64(96+stride,true),large.token);
    assert.equal(v.getBigInt64(104+stride,true),large.revision);
    const secondCode=method==='playback'?1:0; // A maximum revision cannot advance on play.
    x(packet({session:1n,ticket:2n,records:[{request:1n,token:2n,revision:3n,c:method==='playback'?4n:0n},
        {request:2n,token:large.token,revision:large.revision,code:secondCode}]}));
    assert.equal(calls,2);
});

test('managed targets advance only from native play ACK and retire after forget',()=>{
    const catalog=motion.define({fade:tween, move:{kind:'retarget-spring',to:3,...spring}});
    let target, calls=0, prior;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        if (++calls===1) {
            target=ctx.bind(address);
            assert.equal(ctx.bind({...address}),target);
            assert(Object.isFrozen(target)); assert.deepEqual(Reflect.ownKeys(target),[]);
            assert.throws(()=>ctx.playback([{name:'fade',address}]),/use the bound motion target/);
            assert.throws(()=>ctx.playback([{name:'fade',target,address}]),/exactly one/);
            assert.throws(()=>ctx.playback([{name:'fade',target},{name:'fade',target}]),/duplicate managed/);
            assert.throws(()=>ctx.control([{kind:'collect',target:{}}]),/stale or foreign/);
            ctx.playback([{name:'fade',target}]);
            assert.throws(()=>ctx.bind({...address,token:TOKEN+1n}),/bind before/);
            prior=ctx;
        } else if (calls===2) {
            assert.throws(()=>prior.bind(address),/writer unavailable/);
            assert.throws(()=>ctx.bind(address),/conflicting native revision/);
            assert.equal(ctx.bind({...address,revision:REVISION+1n}),target);
            ctx.playback([{name:'move',target}]);
        } else if (calls===3) {
            ctx.control([{kind:'forget',target}]);
        } else {
            assert.throws(()=>ctx.control([{kind:'collect',target}]),/stale or foreign/);
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const played=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}); x(played);
    assert.equal(new DataView(played).getBigInt64(104,true),REVISION+1n);
    const retargeted=packet({ticket:3n,revision:1n,records:[{request:2n,revision:REVISION+1n}]}); x(retargeted);
    assert.equal(new DataView(retargeted).getBigInt64(104,true),REVISION+1n);
    x(packet({ticket:4n,revision:1n,records:[{request:3n,revision:REVISION+1n}]}));
    assert.equal(calls,4);
});

for (const mode of ['stale','packet rejected','session changed','conflict']) test(`managed target lifecycle: ${mode}`,()=>{
    let target, calls=0;
    const x=motion.exchange(motion.define({fade:tween}),ctx=>{
        assert(ctx.ready);
        if (++calls===1) { target=ctx.bind(address); ctx.playback([{name:'fade',target}]); }
        else if (mode==='conflict') {
            assert.equal(ctx.bind(address),target);
            ctx.control([{kind:'collect',target}]);
        } else assert.throws(()=>ctx.control([{kind:'collect',target}]),/stale or foreign/);
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    if (mode==='session changed') {
        x(packet({session:SESSION+10n})); x(packet({session:SESSION+10n,ticket:1n,revision:1n}));
    } else if (mode==='packet rejected') x(packet({ticket:2n,revision:1n,status:4}));
    else x(packet({ticket:2n,revision:1n,records:[{request:1n,code:mode==='stale'?1:6}]}));
    assert.equal(calls,2);
});

test('handles cannot cross exchange instances even in the same native session',()=>{
    let target;
    const catalog=motion.define({fade:tween});
    const first=motion.exchange(catalog,ctx=>{target=ctx.bind(address);});
    first(packet()); first(packet({ticket:1n,revision:1n}));
    const second=motion.exchange(catalog,ctx=>{
        assert.throws(()=>ctx.playback([{name:'fade',target}]),/stale or foreign/);
        assert.notEqual(ctx.bind(address),target);
    });
    second(packet()); second(packet({ticket:1n,revision:1n}));
});

for (const method of ['playback','control']) test(`explicit ${method} batches reject repeated native tokens before sending`,()=>{
    const catalog=motion.define({fade:tween});
    const direct={...address,token:TOKEN+1n};
    const other={...address,token:TOKEN+2n};
    let calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        if (++calls!==1) {
            assert.equal(ctx.reply.records.length,3);
            assert.deepEqual(ctx.reply.records.map(r=>r.request),[1n,2n,3n]);
            return;
        }
        const target=ctx.bind(address);
        const command=method==='playback'?{name:'fade'}:{kind:'cancel-keep'};
        const byAddress=a=>({...command,address:a});
        const managed={...command,target};
        assert.throws(()=>ctx[method]([byAddress(direct),byAddress({...direct})]),/duplicate native target/);
        assert.throws(()=>ctx[method]([byAddress(direct),byAddress({...direct,revision:REVISION+1n})]),/duplicate native target/);
        assert.throws(()=>ctx[method]([managed,byAddress(direct),byAddress(direct)]),/duplicate native target/);
        assert.throws(()=>ctx[method]([byAddress(direct),managed,managed]),/duplicate managed target/);
        assert.throws(()=>ctx[method]([managed,byAddress(address)]),/use the bound motion target/);
        assert.throws(()=>ctx[method]([byAddress(address),managed]),/use the bound motion target/);
        // Rejected batches neither consume the callback writer nor allocate request IDs.
        assert.equal(ctx[method]([byAddress(direct),managed,byAddress(other)]),1n);
    });
    x(packet());
    const request=packet({ticket:1n,revision:1n}); x(request);
    const v=new DataView(request), stride=method==='playback'?48:32;
    assert.equal(v.getInt32(48,true),method==='playback'?2:3);
    assert.equal(v.getInt32(72,true),3);
    assert.deepEqual([0,1,2].map(i=>v.getBigInt64(96+i*stride,true)),[TOKEN+1n,TOKEN,TOKEN+2n]);
    assert.deepEqual([0,1,2].map(i=>v.getBigInt64(88+i*stride,true)),[1n,2n,3n]);
    const c=method==='playback'?REVISION+1n:0n;
    x(packet({ticket:2n,records:[{request:1n,token:TOKEN+1n,c},{request:2n,c},{request:3n,token:TOKEN+2n,c}]}));
    assert.equal(calls,2);
});

test('transition snapshots mappings and replaces scalar playback only after terminal receipt',()=>{
    const catalog=motion.define({show:tween,hide:{...tween,from:1,to:0}});
    const mapping={open:'show',closed:'hide'};
    const plan=motion.transition(catalog,mapping);
    mapping.open='hide';
    assert.deepEqual(plan.states,['open','closed']);
    assert(Object.isFrozen(plan)&&Object.isFrozen(plan.states));
    let target, calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        switch (++calls) {
            case 1:
                target=ctx.bind(address);
                assert.throws(()=>ctx.transition([plan.observe(target,'open'),{plan,target,state:'missing'}]),/duplicate managed/);
                assert.throws(()=>ctx.transition([{plan,target,state:'missing'}]),/unknown transition state/);
                assert.equal(ctx.transition([plan.observe(target,'open')]),1n); break;
            case 2: // Conflict does not acknowledge the state.
                assert.equal(ctx.transition([plan.observe(target,'open')]),2n); break;
            case 3:
                assert.equal(ctx.transition([plan.observe(target,'open')]),null);
                assert.equal(ctx.transition([plan.observe(target,'closed')]),3n); break;
            case 4: // Cancellation ACK: still need the terminal receipt.
                assert.equal(ctx.transition([plan.observe(target,'closed')]),4n); break;
            case 5: // Latest requested state wins; the earlier closed observation was not queued.
                assert.equal(ctx.transition([plan.observe(target,'open')]),5n); break;
            case 6:
                assert.equal(ctx.transition([plan.observe(target,'open')]),null); break;
        }
    });
    x(packet()); const first=packet({ticket:1n,revision:1n}); x(first);
    assert.equal(new DataView(first).getBigInt64(112,true),1n);
    x(packet({ticket:2n,revision:1n,records:[{request:1n,code:6}]}));
    const opened=packet({ticket:3n,revision:1n,records:[{request:2n,c:REVISION+1n}]}); x(opened);
    assert.equal(new DataView(opened).getInt32(48,true),3);
    assert.equal(new DataView(opened).getInt32(112,true),2); // cancel-keep
    const cancelled=packet({ticket:4n,revision:1n,records:[{request:3n,revision:REVISION+1n}]}); x(cancelled);
    assert.equal(new DataView(cancelled).getInt32(112,true),1); // collect
    const collected=packet({ticket:5n,revision:1n,records:[{request:4n,revision:REVISION+1n},{request:4n,revision:REVISION+1n,kind:3,code:2}]}); x(collected);
    assert.equal(new DataView(collected).getInt32(48,true),2);
    assert.equal(new DataView(collected).getBigInt64(112,true),1n);
    const done=packet({ticket:6n,revision:1n,records:[{request:5n,revision:REVISION+1n,c:REVISION+2n}]}); x(done);
    assert.equal(new DataView(done).getInt32(48,true),0); assert.equal(calls,6);
});

test('transition batch filters equal states but validates every target before sending',()=>{
    const catalog=motion.define({show:tween});
    const plan=motion.transition(catalog,{on:'show'});
    const foreign=motion.transition(motion.define({show:tween}),{on:'show'});
    const b={...address,token:TOKEN+1n};
    let aTarget,bTarget,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) {
            aTarget=ctx.bind(address); bTarget=ctx.bind(b);
            assert.throws(()=>ctx.transition([foreign.observe(aTarget,'on')]),/foreign transition plan/);
            assert.equal(ctx.transition([plan.observe(aTarget,'on')]),1n);
        } else {
            assert.throws(()=>ctx.transition([plan.observe(aTarget,'on'),plan.observe(aTarget,'on')]),/duplicate managed/);
            assert.throws(()=>ctx.transition([plan.observe(aTarget,'on'),{plan,target:bTarget,state:'unknown'}]),/unknown transition state/);
            assert.equal(ctx.transition([plan.observe(aTarget,'on'),plan.observe(bTarget,'on')]),2n);
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const next=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}); x(next);
    const v=new DataView(next); assert.equal(v.getInt32(72,true),1); assert.equal(v.getBigInt64(96,true),TOKEN+1n);
});

test('transition drains an explicitly cancelled scalar and invalidates failed completion',()=>{
    const catalog=motion.define({show:tween});
    const plan=motion.transition(catalog,{on:'show'});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        switch (++calls) {
            case 1: target=ctx.bind(address); ctx.transition([plan.observe(target,'on')]); break;
            case 2: assert.equal(ctx.transition([plan.observe(target,'on')]),null); ctx.control([{target,kind:'cancel-keep'}]); break;
            case 3: assert.equal(ctx.transition([plan.observe(target,'on')]),3n); break;
            case 4: assert.equal(ctx.transition([plan.observe(target,'on')]),4n); break;
            case 5: ctx.control([{target,kind:'collect'}]); break;
            case 6: assert.equal(ctx.transition([plan.observe(target,'on')]),6n); break;
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    x(packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}));
    const drain=packet({ticket:3n,revision:1n,records:[{request:2n,revision:REVISION+1n}]}); x(drain);
    assert.equal(new DataView(drain).getInt32(112,true),1);
    x(packet({ticket:4n,revision:1n,records:[{request:3n,revision:REVISION+1n},{request:3n,revision:REVISION+1n,kind:3,code:2}]}));
    x(packet({ticket:5n,revision:1n,records:[{request:4n,revision:REVISION+1n,c:REVISION+2n}]}));
    const failed=packet({ticket:6n,revision:1n,records:[{request:5n,revision:REVISION+2n},{request:5n,revision:REVISION+2n,kind:3,code:5,a:2}]}); x(failed);
    assert.equal(new DataView(failed).getInt32(48,true),2);
    assert.equal(calls,6);
});

test('transition plan rejects invalid or accessor-backed mappings',()=>{
    const catalog=motion.define({show:tween});
    for (const map of [{},{' ':'show'},{on:'unknown'},{on:1},{get on(){assert.fail('accessor executed');}}])
        assert.throws(()=>motion.transition(catalog,map));
});


test('heterogeneous transition batch preserves per-target ACK state and compact request order',()=>{
    const catalog=motion.define({show:tween,hide:{...tween,from:1,to:0}});
    const visibility=motion.transition(catalog,{visible:'show'});
    const expansion=motion.transition(catalog,{expanded:'hide'});
    const replacement=motion.transition(catalog,{visible:'hide'});
    const foreign=motion.transition(motion.define({show:tween}),{visible:'show'});
    const b={...address,token:TOKEN+1n};
    let aTarget,bTarget,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        switch (++calls) {
            case 1: {
                aTarget=ctx.bind(address); bTarget=ctx.bind(b);
                const a=visibility.observe(aTarget,'visible'), other=expansion.observe(bTarget,'expanded');
                assert(Object.isFrozen(a));
                assert.throws(()=>visibility.observe(aTarget,'expanded'),/unknown transition state/);
                assert.throws(()=>ctx.transition([a,expansion.observe(aTarget,'expanded')]),/duplicate managed/);
                assert.throws(()=>ctx.transition([a,foreign.observe(bTarget,'visible')]),/foreign transition plan/);
                assert.throws(()=>ctx.transition([a,{plan:expansion,target:{},state:'expanded'}]),/stale or foreign/);
                assert.equal(ctx.transition([a,other]),1n); break;
            }
            case 2: // Only the second command conflicted; the first is already admitted.
                assert.throws(()=>ctx.transition([visibility.observe(aTarget,'visible'),replacement.observe(aTarget,'visible')]),/duplicate managed/);
                assert.equal(ctx.transition([visibility.observe(aTarget,'visible'),expansion.observe(bTarget,'expanded')]),3n); break;
            case 3:
                assert.equal(ctx.transition([expansion.observe(bTarget,'expanded'),visibility.observe(aTarget,'visible')]),null);
                // Equal state text from a different plan is not the same observation.
                assert.equal(ctx.transition([replacement.observe(aTarget,'visible')]),4n); break;
            case 4: case 5: case 6:
                assert.equal(ctx.transition([expansion.observe(bTarget,'expanded'),replacement.observe(aTarget,'visible')]),BigInt(calls+1));
                break;
            case 7:
                assert.equal(ctx.transition([expansion.observe(bTarget,'expanded'),replacement.observe(aTarget,'visible')]),null);
                break;
        }
    });
    x(packet()); const first=packet({ticket:1n,revision:1n}); x(first);
    const a=new DataView(first);
    assert.equal(a.getInt32(72,true),2);
    assert.equal(a.getBigInt64(96,true),TOKEN); assert.equal(a.getBigInt64(112,true),1n);
    assert.equal(a.getBigInt64(144,true),TOKEN+1n); assert.equal(a.getBigInt64(160,true),2n);
    const retry=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n},{request:2n,token:TOKEN+1n,code:6}]}); x(retry);
    const v=new DataView(retry);
    assert.equal(v.getInt32(72,true),1); assert.equal(v.getBigInt64(96,true),TOKEN+1n);
    assert.equal(v.getBigInt64(112,true),2n);
    const replace=packet({ticket:3n,revision:1n,records:[{request:3n,token:TOKEN+1n,c:REVISION+1n}]}); x(replace);
    const w=new DataView(replace);
    assert.equal(w.getInt32(72,true),1); assert.equal(w.getBigInt64(96,true),TOKEN);
    assert.equal(w.getBigInt64(104,true),REVISION+1n); assert.equal(w.getInt32(112,true),2);
    const inactive=packet({ticket:4n,revision:1n,records:[{request:4n,revision:REVISION+1n,code:2}]}); x(inactive);
    assert.equal(new DataView(inactive).getInt32(112,true),1);
    const full=packet({ticket:5n,revision:1n,records:[{request:5n,revision:REVISION+1n,code:3,a:2}]}); x(full);
    assert.equal(new DataView(full).getInt32(112,true),1);
    const collected=packet({ticket:6n,revision:1n,records:[{request:6n,revision:REVISION+1n},{request:6n,revision:REVISION+1n,kind:3,code:1}]}); x(collected);
    assert.equal(new DataView(collected).getInt32(48,true),2);
    assert.equal(new DataView(collected).getBigInt64(112,true),2n);
    const done=packet({ticket:7n,revision:1n,records:[{request:7n,revision:REVISION+1n,c:REVISION+2n}]}); x(done);
    assert.equal(new DataView(done).getInt32(48,true),0); assert.equal(calls,7);
});


test('scalar replacement defers fresh targets but preserves explicit physical retarget',()=>{
    const catalog=motion.define({show:tween, hide:{...tween,from:1,to:0},
        physical:{kind:'spring',from:0,to:1,...spring}, adjust:{kind:'retarget-spring',to:3,...spring}});
    const plan=motion.transition(catalog,{on:'show',off:'hide',start:'physical',adjusted:'adjust'});
    const b={...address,token:TOKEN+1n}, c={...address,token:TOKEN+2n};
    let aTarget,bTarget,cTarget,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        switch (++calls) {
            case 1:
                aTarget=ctx.bind(address); bTarget=ctx.bind(b); cTarget=ctx.bind(c);
                ctx.transition([plan.observe(aTarget,'on'),plan.observe(bTarget,'start')]); break;
            case 2: case 3: case 4:
                ctx.transition([plan.observe(aTarget,'off'),plan.observe(bTarget,'adjusted'),plan.observe(cTarget,'on')]); break;
            case 5:
                assert.equal(ctx.transition([plan.observe(aTarget,'off'),plan.observe(bTarget,'adjusted'),plan.observe(cTarget,'on')]),null); break;
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const cancel=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n},{request:2n,token:b.token,c:REVISION+1n}]}); x(cancel);
    assert.equal(new DataView(cancel).getInt32(48,true),3);
    assert.equal(new DataView(cancel).getInt32(72,true),1);
    const drain=packet({ticket:3n,revision:1n,records:[{request:3n,revision:REVISION+1n}]}); x(drain);
    assert.equal(new DataView(drain).getInt32(112,true),1);
    const play=packet({ticket:4n,revision:1n,records:[{request:4n,revision:REVISION+1n},{request:4n,revision:REVISION+1n,kind:3,code:2}]}); x(play);
    const v=new DataView(play);
    assert.equal(v.getInt32(48,true),2); assert.equal(v.getInt32(72,true),3);
    assert.equal(v.getInt32(128,true),1); assert.equal(v.getInt32(176,true),2); assert.equal(v.getInt32(224,true),1);
    x(packet({ticket:5n,revision:1n,records:[{request:5n,revision:REVISION+1n,c:REVISION+2n},
        {request:6n,token:b.token,revision:REVISION+1n},{request:7n,token:c.token,c:REVISION+1n}]}));
    assert.equal(calls,5);
});


test('transition never cancels an unacknowledged scalar route on ACTIVE',()=>{
    const catalog=motion.define({show:tween,hide:{...tween,from:1,to:0}});
    const plan=motion.transition(catalog,{on:'show',off:'hide'});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) target=ctx.bind(address);
        ctx.transition([plan.observe(target,calls===1?'on':'off')]);
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const active=packet({ticket:2n,revision:1n,records:[{request:1n,code:4}]}); x(active);
    assert.equal(new DataView(active).getInt32(48,true),2);
    assert.equal(new DataView(active).getBigInt64(112,true),2n);
    assert.equal(calls,2);
});

test('paired physical states use retarget while occupied and replay only after inactive receipt drain',()=>{
    const catalog=motion.define({
        rise:{kind:'spring',from:0,to:1,...spring}, riseAgain:{kind:'retarget-spring',to:1,...spring},
        fall:{kind:'spring',from:1,to:0,...spring}, fallAgain:{kind:'retarget-spring',to:0,...spring}
    });
    const mapping={up:{play:'rise',retarget:'riseAgain'},down:{play:'fall',retarget:'fallAgain'}};
    const plan=motion.transition(catalog,mapping);
    mapping.down.play='rise'; // The cold pair must not retain this mutable record.
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        switch (++calls) {
            case 1: target=ctx.bind(address); ctx.transition([plan.observe(target,'up')]); break;
            case 2: case 3: ctx.transition([plan.observe(target,'down')]); break;
            case 4:
                assert.equal(ctx.transition([plan.observe(target,'down')]),null);
                ctx.transition([plan.observe(target,'up')]); break;
            case 5: case 6: case 7: ctx.transition([plan.observe(target,'up')]); break;
            case 8: assert.equal(ctx.transition([plan.observe(target,'up')]),null); break;
        }
    });
    const checkPlayback=(buffer,definition,opcode,revision)=>{
        const v=new DataView(buffer);
        assert.equal(v.getInt32(48,true),2);
        assert.equal(v.getBigInt64(104,true),revision);
        assert.equal(v.getBigInt64(112,true),definition);
        assert.equal(v.getInt32(128,true),opcode);
    };
    const checkCollect=buffer=>{
        const v=new DataView(buffer);
        assert.equal(v.getInt32(48,true),3);
        assert.equal(v.getInt32(112,true),1);
    };
    x(packet()); const first=packet({ticket:1n,revision:1n}); x(first);
    checkPlayback(first,1n,1,REVISION);
    const live=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}); x(live);
    checkPlayback(live,4n,2,REVISION+1n);
    const conflict=packet({ticket:3n,revision:1n,records:[{request:2n,revision:REVISION+1n,code:6}]}); x(conflict);
    checkPlayback(conflict,4n,2,REVISION+1n); // Never cancel or fall back on conflict.
    const retargeted=packet({ticket:4n,revision:1n,records:[{request:3n,revision:REVISION+1n}]}); x(retargeted);
    checkPlayback(retargeted,2n,2,REVISION+1n);
    const inactive=packet({ticket:5n,revision:1n,records:[{request:4n,revision:REVISION+1n,code:2}]}); x(inactive);
    checkCollect(inactive);
    const full=packet({ticket:6n,revision:1n,records:[{request:5n,revision:REVISION+1n,code:3,a:2}]}); x(full);
    checkCollect(full);
    const finished=packet({ticket:7n,revision:1n,records:[{request:6n,revision:REVISION+1n},
        {request:6n,revision:REVISION+1n,kind:3,code:1}]}); x(finished);
    checkPlayback(finished,1n,1,REVISION+1n);
    x(packet({ticket:8n,revision:1n,records:[{request:7n,revision:REVISION+1n,c:REVISION+2n}]}));
    assert.equal(calls,8);
});

test('physical pairs reject mismatched driver or destination and never read accessors',()=>{
    const catalog=motion.define({timed:tween,up:{kind:'spring',from:0,to:1,...spring},
        next:{kind:'retarget-spring',to:1,...spring}, wrong:{kind:'retarget-spring',to:0,...spring},
        smooth:{kind:'retarget-smoothing',to:1,...exponential}});
    for (const pair of [{play:'timed',retarget:'next'}, {play:'up',retarget:'wrong'},
        {play:'up',retarget:'smooth'}, {play:'up',retarget:'missing'}, {play:'up'},
        {play:'up',retarget:'next',extra:true}]) {
        assert.throws(()=>motion.transition(catalog,{on:pair}));
    }
    let accessed=false;
    assert.throws(()=>motion.transition(catalog,{on:{play:'up',get retarget(){accessed=true;return 'next';}}}),/invalid field/);
    assert.equal(accessed,false);
});

test('physical pair drains a different admitted driver instead of sending incompatible retarget',()=>{
    const catalog=motion.define({timed:tween,up:{kind:'smoothing',from:0,to:1,...exponential},
        next:{kind:'retarget-smoothing',to:1,...exponential}});
    const plan=motion.transition(catalog,{on:{play:'up',retarget:'next'}});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) {target=ctx.bind(address);ctx.playback([{target,name:'timed'}]);}
        else ctx.transition([plan.observe(target,'on')]);
    });
    x(packet());x(packet({ticket:1n,revision:1n}));
    const cancel=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]});x(cancel);
    assert.equal(new DataView(cancel).getInt32(48,true),3);
    assert.equal(new DataView(cancel).getInt32(112,true),2);
});


test('empty conditional observations send no packet and do not consume the writer',()=>{
    const catalog=motion.define({show:tween});
    const plan=motion.transition(catalog,{on:'show'});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        assert.equal(ctx.transition([]),null);
        switch (++calls) {
            case 1: break; // No mounted component is observed yet.
            case 2:
                target=ctx.bind(address);
                assert.throws(()=>ctx.transition(new Array(1)),/missing data/);
                assert.equal(ctx.transition([plan.observe(target,'on')]),1n);
                break;
            case 3:
                assert.equal(ctx.transition([plan.observe(target,'on')]),null);
                break;
        }
    });
    x(packet()); const empty=packet({ticket:1n,revision:1n}); x(empty);
    assert.equal(new DataView(empty).getInt32(48,true),0);
    const play=packet(); x(play);
    assert.equal(new DataView(play).getInt32(48,true),2);
    assert.equal(new DataView(play).getBigInt64(88,true),1n);
    const done=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}); x(done);
    assert.equal(new DataView(done).getInt32(48,true),0);
    assert.equal(calls,3);
});


test('timeline admission consumes the group but retains its control route through collection',()=>{
    const catalog=motion.define({fade:tween,combo:{kind:'timeline',targets:['alpha'],root:{kind:'track',name:'fade',target:'alpha'}}});
    assert.throws(()=>motion.transition(catalog,{on:'combo'}),/timeline requires explicit playback/);
    const plan=motion.transition(catalog,{on:'fade'});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        switch (++calls) {
            case 1: target=ctx.bind(address); ctx.playback([{name:'combo',target}]); break;
            case 2: // Rejected admission leaves the group available for retry.
                ctx.playback([{name:'combo',target}]); break;
            case 3:
                assert.throws(()=>ctx.playback([{name:'combo',target}]),/group was consumed/);
                assert.throws(()=>ctx.playback([{name:'fade',target}]),/group was consumed/);
                assert.throws(()=>ctx.transition([plan.observe(target,'on')]),/cannot accept scalar transitions/);
                assert.equal(ctx.control([{kind:'collect',target}]),3n); break;
            case 4:
                assert.throws(()=>ctx.playback([{name:'combo',target}]),/group was consumed/);
                assert.equal(ctx.control([{kind:'forget',target}]),4n); break;
            case 5: assert.throws(()=>ctx.control([{kind:'collect',target}]),/stale or foreign/); break;
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    x(packet({ticket:2n,revision:1n,records:[{request:1n,code:6}]}));
    const played=packet({ticket:3n,revision:1n,records:[{request:2n,c:REVISION+1n}]}); x(played);
    assert.equal(new DataView(played).getInt32(48,true),3);
    assert.equal(new DataView(played).getBigInt64(104,true),REVISION+1n);
    x(packet({ticket:4n,revision:1n,records:[{request:3n,revision:REVISION+1n},{request:3n,revision:REVISION+1n,kind:3,code:1}]}));
    x(packet({ticket:5n,revision:1n,records:[{request:4n,revision:REVISION+1n}]}));
    assert.equal(calls,5);
});

test('known scalar routes reject timeline playback without consuming the writer',()=>{
    const catalog=motion.define({fade:tween,combo:{kind:'timeline',targets:['alpha'],root:{kind:'track',name:'fade',target:'alpha'}}});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) {target=ctx.bind(address); ctx.playback([{name:'fade',target}]);}
        else {
            assert.throws(()=>ctx.playback([{name:'combo',target}]),/requires a native target group/);
            assert.equal(ctx.control([{kind:'collect',target}]),2n);
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    x(packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}));
    assert.equal(calls,2);
});


test('timeline target capacity matches the native UI group independently of the table budget',()=>{
    const names=Array.from({length:256},(_,i)=>`target${i}`);
    const definition=targets=>({kind:'timeline',targets,root:{kind:'wait',durationMs:10}});
    for (const targets of [[], [...names,'overflow']])
        assert.throws(()=>motion.define({group:definition(targets)}),/motion\.group\.targets: UI timeline requires 1\.\.256/);
    const catalog=motion.define({small:definition(['alpha']),large:definition(names)});
    const initial=packet(); motion.exchange(catalog,()=>{})(initial);
    assert.deepEqual(records(initial).map(r=>r.payload.getInt32(36,true)),[1,256]);
    const full=Object.fromEntries(Array.from({length:256},(_,i)=>[`group${i}`,definition(names)]));
    assert.equal(motion.define(full).names.length,256);
    assert.throws(()=>motion.define({...full,overflow:definition(['alpha'])}),/motion\.overflow\.targets: native definition table target budget exceeded/);
});


for (const explicit of [true,false]) test(`inactive ${explicit?'explicit':'unpaired declarative'} retarget drains the acknowledged scalar receipt`,()=>{
    const catalog=motion.define({rise:{kind:'spring',from:0,to:1,...spring},
        adjust:{kind:'retarget-spring',to:0,...spring}});
    const plan=motion.transition(catalog,{on:'rise',adjusted:'adjust'});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        switch (++calls) {
            case 1: target=ctx.bind(address); ctx.transition([plan.observe(target,'on')]); break;
            case 2:
                if (explicit) ctx.playback([{target,name:'adjust'}]);
                else ctx.transition([plan.observe(target,'adjusted')]);
                break;
            case 3: case 4: ctx.transition([plan.observe(target,'on')]); break;
            case 5: assert.equal(ctx.transition([plan.observe(target,'on')]),null); break;
        }
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const live=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]}); x(live);
    assert.equal(new DataView(live).getInt32(128,true),2);
    const inactive=packet({ticket:3n,revision:1n,records:[{request:2n,revision:REVISION+1n,code:2}]}); x(inactive);
    assert.equal(new DataView(inactive).getInt32(48,true),3);
    assert.equal(new DataView(inactive).getInt32(112,true),1);
    const full=packet({ticket:4n,revision:1n,records:[{request:3n,revision:REVISION+1n,code:3,a:2}]}); x(full);
    assert.equal(new DataView(full).getInt32(48,true),3);
    assert.equal(new DataView(full).getInt32(112,true),1);
    const finished=packet({ticket:5n,revision:1n,records:[{request:4n,revision:REVISION+1n},
        {request:4n,revision:REVISION+1n,kind:3,code:1}]}); x(finished);
    assert.equal(new DataView(finished).getInt32(48,true),0); // Last accepted state is still current.
    assert.equal(calls,5);
});

test('inactive retarget without an acknowledged scalar playback does not claim a receipt',()=>{
    const catalog=motion.define({rise:{kind:'spring',from:0,to:1,...spring}, adjust:{kind:'retarget-spring',to:0,...spring}});
    const plan=motion.transition(catalog,{on:'rise'});
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) { target=ctx.bind(address); ctx.playback([{target,name:'adjust'}]); }
        else ctx.transition([plan.observe(target,'on')]);
    });
    x(packet()); x(packet({ticket:1n,revision:1n}));
    const inactive=packet({ticket:2n,revision:1n,records:[{request:1n,code:2}]}); x(inactive);
    assert.equal(new DataView(inactive).getInt32(48,true),2);
    assert.equal(new DataView(inactive).getInt32(128,true),1);
});


test('motion submits only the wire-capacity prefix and does not acknowledge the unsent suffix',()=>{
    const catalog=motion.define({show:tween}), plan=motion.transition(catalog,{on:'show'});
    const limits={input:256,output:136}; // 2 receipt slots, 4 playback command slots.
    let targets,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        assert.deepEqual(ctx.capacity,{playback:2,control:2,receipts:2});
        if (++calls===1) {
            targets=[0n,1n,2n].map(i=>ctx.bind({...address,token:TOKEN+i}));
            assert.throws(()=>ctx.playback(targets.map(target=>({target,name:'show'}))),/mailbox command\/ACK capacity/);
            assert.throws(()=>ctx.control(targets.map(target=>({target,kind:'collect'}))),/mailbox command\/ACK capacity/);
        }
        const request=ctx.transition(targets.map(target=>plan.observe(target,'on')));
        assert.equal(request,calls===1?1n:calls===2?3n:null);
    });
    x(packet(limits));
    const first=packet({...limits,ticket:1n,revision:1n}); x(first);
    assert.equal(new DataView(first).getInt32(72,true),2);
    const second=packet({...limits,ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n},{request:2n,token:TOKEN+1n,c:REVISION+1n}]}); x(second);
    const v=new DataView(second);
    assert.equal(v.getInt32(72,true),1); assert.equal(v.getBigInt64(96,true),TOKEN+2n);
    const done=packet({...limits,ticket:3n,revision:1n,records:[{request:3n,token:TOKEN+2n,c:REVISION+1n}]}); x(done);
    assert.equal(new DataView(done).getInt32(48,true),0);
});

test('two pending scalar completions drain through a two-slot receipt mailbox',()=>{
    const catalog=motion.define({show:tween,hide:{...tween,from:1,to:0}});
    const plan=motion.transition(catalog,{on:'show',off:'hide'});
    const limits={input:256,output:136};
    const b={...address,token:TOKEN+1n};
    let targets,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) targets=[ctx.bind(address),ctx.bind(b)];
        ctx.transition(targets.map(target=>plan.observe(target,calls===1?'on':'off')));
    });
    x(packet(limits));
    const play=packet({...limits,ticket:1n,revision:1n});x(play);
    assert.equal(new DataView(play).getInt32(72,true),2);
    const cancel=packet({...limits,ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n},{request:2n,token:b.token,c:REVISION+1n}]});x(cancel);
    assert.equal(new DataView(cancel).getInt32(72,true),2);assert.equal(new DataView(cancel).getInt32(112,true),2);
    const collectA=packet({...limits,ticket:3n,revision:1n,records:[{request:3n,revision:REVISION+1n},{request:4n,token:b.token,revision:REVISION+1n}]});x(collectA);
    assert.equal(new DataView(collectA).getInt32(72,true),1);assert.equal(new DataView(collectA).getInt32(112,true),1);
    const collectB=packet({...limits,ticket:4n,revision:1n,records:[{request:5n,revision:REVISION+1n},{request:5n,revision:REVISION+1n,kind:3,code:2}]});x(collectB);
    assert.equal(new DataView(collectB).getInt32(72,true),1);assert.equal(new DataView(collectB).getBigInt64(96,true),b.token);
    const replacement=packet({...limits,ticket:5n,revision:1n,records:[{request:6n,token:b.token,revision:REVISION+1n},{request:6n,token:b.token,revision:REVISION+1n,kind:3,code:2}]});x(replacement);
    assert.equal(new DataView(replacement).getInt32(48,true),2);assert.equal(new DataView(replacement).getInt32(72,true),2);
    const done=packet({...limits,ticket:6n,revision:1n,records:[{request:7n,revision:REVISION+1n,c:REVISION+2n},{request:8n,token:b.token,revision:REVISION+1n,c:REVISION+2n}]});x(done);
    assert.equal(new DataView(done).getInt32(48,true),0);
});

test('mailbox with only one receipt slot rejects automatic scalar cancellation before publishing',()=>{
    const catalog=motion.define({show:tween,hide:{...tween,from:1,to:0}}),plan=motion.transition(catalog,{on:'show',off:'hide'});
    const limits={input:256,output:80};
    let target,calls=0;
    const x=motion.exchange(catalog,ctx=>{
        if (++calls===1) target=ctx.bind(address);
        const updates=[plan.observe(target,calls===1?'on':'off')];
        if (calls===2) assert.throws(()=>ctx.transition(updates),/cannot fit required scalar control receipts/);
        else ctx.transition(updates);
    });
    x(packet(limits));x(packet({...limits,ticket:1n,revision:1n}));
    const blocked=packet({...limits,ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n}]});x(blocked);
    assert.equal(new DataView(blocked).getInt32(48,true),0);
});

test('common-state transition group validates exact channels and preserves per-target ACK',()=>{
    const catalog=motion.define({show:tween,hide:{...tween,from:1,to:0}});
    const opacity=motion.transition(catalog,{open:'show',closed:'hide'});
    const offset=motion.transition(catalog,{closed:'show',open:'hide'});
    const channels={opacity,offset};
    const group=motion.transitionGroup(catalog,channels);
    channels.opacity=offset;
    assert.deepEqual(group.channels,['opacity','offset']);
    assert.deepEqual(group.states,['open','closed']);
    assert(Object.isFrozen(group)); assert(Object.isFrozen(group.channels));
    assert(Object.isFrozen(group.states));
    assert.throws(()=>motion.transitionGroup(catalog,{}),/channel count/);
    assert.throws(()=>motion.transitionGroup(catalog,{' ':opacity}),/blank channel/);
    assert.throws(()=>motion.transitionGroup(catalog,{opacity,offset:motion.transition(catalog,{open:'hide'})}),/same states/);
    const foreign=motion.transition(motion.define({show:tween,hide:tween}),{open:'show',closed:'hide'});
    assert.throws(()=>motion.transitionGroup(catalog,{opacity,offset:foreign}),/foreign transition plan/);
    let getter=false;
    assert.throws(()=>motion.transitionGroup(catalog,{get opacity(){getter=true;return opacity;}}),/invalid field/);
    assert.equal(getter,false);

    const b={...address,token:TOKEN+1n};
    let targets,calls=0;
    const exchange=motion.exchange(catalog,ctx=>{
        assert(ctx.ready);
        if (++calls===1) {
            targets={opacity:ctx.bind(address),offset:ctx.bind(b)};
            assert.throws(()=>group.observe({opacity:targets.opacity},'open'),/missing channel/);
            assert.throws(()=>group.observe({...targets,extra:targets.opacity},'open'),/invalid field/);
            assert.throws(()=>group.observe({opacity:targets.opacity,offset:targets.opacity},'open'),/duplicate channel/);
            assert.throws(()=>group.observe(targets,'missing'),/unknown state/);
            assert.throws(()=>group.observe({opacity:targets.opacity,get offset(){getter=true;return targets.offset;}},'open'),/invalid field/);
            assert.equal(getter,false);
            assert.throws(()=>ctx.transition(group.observe({...targets,offset:{}},'open')),/stale or foreign/);
        }
        // Target-record insertion order is deliberately reversed; plan order wins.
        const observations=group.observe({offset:targets.offset,opacity:targets.opacity},'open');
        assert(Object.isFrozen(observations));
        assert(observations.every(Object.isFrozen));
        assert.equal(ctx.transition(observations),calls===1?1n:calls===2?3n:null);
    });
    exchange(packet());
    const first=packet({ticket:1n,revision:1n}); exchange(first);
    const a=new DataView(first);
    assert.equal(a.getInt32(72,true),2);
    assert.equal(a.getBigInt64(96,true),TOKEN);
    assert.equal(a.getBigInt64(112,true),1n);
    assert.equal(a.getBigInt64(144,true),b.token);
    assert.equal(a.getBigInt64(160,true),2n);
    // A group is not atomic. Retry only the channel without an OK receipt.
    const retry=packet({ticket:2n,revision:1n,records:[{request:1n,c:REVISION+1n},{request:2n,token:b.token,code:6}]});
    exchange(retry);
    const r=new DataView(retry);
    assert.equal(r.getInt32(72,true),1);
    assert.equal(r.getBigInt64(96,true),b.token);
    assert.equal(r.getBigInt64(112,true),2n);
    const done=packet({ticket:3n,revision:1n,records:[{request:3n,token:b.token,c:REVISION+1n}]});
    exchange(done);
    assert.equal(new DataView(done).getInt32(48,true),0);
    assert.equal(calls,3);
});

test('timeline target manifest retains exact authored order outside the wire definition',()=>{
    const names=['offset','opacity'];
    const catalog=motion.define({fade:tween,combo:{kind:'timeline',targets:names,
        root:{kind:'parallel',children:[
            {kind:'track',name:'fade',target:'opacity'},
            {kind:'track',name:'fade',target:'offset'}
        ]}}});
    names.reverse();
    const targets=motion.timelineTargets(catalog,'combo');
    assert.deepEqual(targets,['offset','opacity']);
    assert(Object.isFrozen(targets));
    assert.equal(motion.timelineTargets(catalog,'combo'),targets);
    assert.throws(()=>motion.timelineTargets(catalog,'fade'),/named timeline/);
    assert.throws(()=>motion.timelineTargets(catalog,'missing'),/named timeline/);
    assert.throws(()=>motion.timelineTargets({},'combo'),/requires a catalog/);
    const exchange=motion.exchange(catalog,()=>assert.fail('install must precede callback'));
    const initial=packet(); exchange(initial);
    const table=records(initial);
    assert.equal(table.length,2);
    assert.equal(table[1].kind,9);
});

test('cold timeline builders emit the same native definition table as raw records',()=>{
    const rawRoot = {kind:'sequence',children:[
        {kind:'parallel',children:[
            {kind:'track',name:'fade',target:'opacity'},
            {kind:'sequence',children:[
                {kind:'wait',durationMs:25},{kind:'marker',id:7},
                {kind:'at',offsetMs:5,child:{kind:'rate',numerator:2,denominator:1,
                    child:{kind:'track',name:'fade',target:'offset',mode:'additive'}}},
            ]},
        ]},
        {kind:'stagger',intervalMs:10,children:[
            {kind:'track',name:'fade',target:'opacity',mode:'weighted',weight:.5,priority:2},
            {kind:'track',name:'fade'},
        ]},
    ]};
    const targets=['opacity','offset'];
    const root = motion.sequence([
        motion.parallel([
            motion.track('fade',{target:'opacity'}),
            motion.sequence([
                motion.wait(25),motion.marker(7),
                motion.at(5,motion.rate(2,1,motion.track('fade',{target:'offset',mode:'additive'}))),
            ]),
        ]),
        motion.stagger(10,[
            motion.track('fade',{target:'opacity',mode:'weighted',weight:.5,priority:2}),
            motion.track('fade'),
        ]),
    ]);
    const timing={delayMs:5,iterations:2,direction:'alternate',fill:'forwards'};
    const builtTimeline=motion.timeline(targets,root,timing);
    assert.deepEqual(builtTimeline,{kind:'timeline',targets,root,...timing});
    assert(Object.isFrozen(builtTimeline)); assert(Object.isFrozen(builtTimeline.targets));
    assert(Object.isFrozen(builtTimeline.root)); assert(Object.isFrozen(builtTimeline.root.children));
    targets.reverse(); timing.delayMs=999;
    assert.deepEqual(builtTimeline.targets,['opacity','offset']);
    assert.equal(builtTimeline.delayMs,5);
    for (const node of [root,root.children[0],root.children[1],root.children[0].children[1],
        root.children[0].children[1].children[2],motion.wait(0),motion.marker(0),
        motion.track('fade')]) assert(Object.isFrozen(node));
    const rawTimeline={kind:'timeline',targets:['opacity','offset'],...timing,delayMs:5,
        root:{kind:'sequence',children:[rawRoot.children[0],rawRoot.children[1]]}};
    rawTimeline.targets=['opacity','offset']; rawTimeline.delayMs=5;
    const built=motion.define({fade:tween,combo:builtTimeline});
    const raw=motion.define({fade:tween,combo:rawTimeline});
    assert.deepEqual(motion.timelineTargets(built,'combo'),['opacity','offset']);
    assert.deepEqual(motion.timelineTargets(raw,'combo'),['opacity','offset']);
    const a=packet(),b=packet();
    motion.exchange(built,()=>{})(a); motion.exchange(raw,()=>{})(b);
    assert.deepEqual(new Uint8Array(a),new Uint8Array(b));

    // Builder-local diagnostics fail before a catalog or native exchange is created.
    assert.throws(()=>motion.track(''),TypeError);
    assert.throws(()=>motion.track('fade',{target:'opacity',mode:'replace',weight:.5}),RangeError);
    assert.throws(()=>motion.track('fade',{target:'opacity',mode:'replace',weight:2}),RangeError);
    assert.throws(()=>motion.track('fade',{target:'opacity',weight:0}),RangeError);
    assert.throws(()=>motion.track('fade',{mode:'replace'}),TypeError);
    assert.throws(()=>motion.track('fade',{target:''}),TypeError);
    assert.throws(()=>motion.track('fade',{target:'opacity',mode:'bad'}),RangeError);
    assert.throws(()=>motion.track('fade',{target:'opacity',priority:2147483648}),RangeError);
    assert.throws(()=>motion.track('fade',{unknown:true}),TypeError);
    for (const value of [-1,NaN,Infinity,'1']) {
        assert.throws(()=>motion.wait(value),RangeError);
        assert.throws(()=>motion.at(value,motion.marker(1)),RangeError);
        assert.throws(()=>motion.stagger(value,[motion.marker(1)]),RangeError);
    }
    for (const value of [-1,2147483648,1.5,NaN]) assert.throws(()=>motion.marker(value),RangeError);
    for (const value of [null,{},'children',clonedArrayWithExtra([motion.marker(1)])]) {
        assert.throws(()=>motion.sequence(value),TypeError);
    }
    const sparse = new Array(1);
    assert.throws(()=>motion.sequence(sparse),TypeError);
    let touched = 0;
    assert.throws(()=>motion.sequence([{get kind(){touched++;return 'wait';}}]),TypeError);
    assert.equal(touched,0);
    assert.throws(()=>motion.at(1,null),TypeError);
    assert.throws(()=>motion.rate(0,1,motion.marker(1)),RangeError);
    assert.throws(()=>motion.rate(1,0,motion.marker(1)),RangeError);
    assert.throws(()=>motion.rate(1.5,1,motion.marker(1)),RangeError);
    assert.throws(()=>motion.timeline([],motion.marker(1)),RangeError);
    assert.throws(()=>motion.timeline(['a','a'],motion.marker(1)),TypeError);
    assert.throws(()=>motion.timeline(['a'],null),TypeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{durationMs:10}),TypeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{iterations:0}),RangeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{iterations:1.5}),RangeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{direction:'sideways'}),RangeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{fill:'partial'}),RangeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{delayMs:NaN}),RangeError);
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{extra:true}),TypeError);
    let optionGetter = false;
    assert.throws(()=>motion.timeline(['a'],motion.marker(1),{get delayMs(){optionGetter=true;return 1;}}),TypeError);
    assert.equal(optionGetter,false);
    const list = ['a'];
    const opts = {delayMs:1};
    const copied = motion.timeline(list,motion.marker(1),opts);
    list[0]='b'; opts.delayMs=2;
    assert.deepEqual(copied.targets,['a']); assert.equal(copied.delayMs,1);
});
function clonedArrayWithExtra(value) {
    const result = value.slice();
    result.extra = true;
    return result;
}
