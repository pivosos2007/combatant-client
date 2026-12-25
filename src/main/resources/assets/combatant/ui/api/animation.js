/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// Wire IDs are stable, not enum ordinals. Sampling and semantic admission belong to Java.
const MAX_I64 = 0x7fffffffffffffffn;
const ANMX = 0x584d4e41, ADEF = 0x46454441, ANIM = 0x4d494e41;
export const Easing = Object.freeze({
    LINEAR: 1, SMOOTHSTEP: 2, SMOOTHERSTEP: 3,
    IN_SINE: 4, OUT_SINE: 5, IN_OUT_SINE: 6, IN_QUAD: 7, OUT_QUAD: 8, IN_OUT_QUAD: 9,
    IN_CUBIC: 10, OUT_CUBIC: 11, IN_OUT_CUBIC: 12, IN_QUART: 13, OUT_QUART: 14, IN_OUT_QUART: 15,
    IN_QUINT: 16, OUT_QUINT: 17, IN_OUT_QUINT: 18, IN_EXPO: 19, OUT_EXPO: 20, IN_OUT_EXPO: 21,
    IN_CIRC: 22, OUT_CIRC: 23, IN_OUT_CIRC: 24, IN_BACK: 25, OUT_BACK: 26, IN_OUT_BACK: 27,
    OUT_BOUNCE: 28, IN_BOUNCE: 29, IN_OUT_BOUNCE: 30, IN_ELASTIC: 31, OUT_ELASTIC: 32, IN_OUT_ELASTIC: 33
});
function integer(x, min, max) {
    if (!Number.isInteger(x) || x < min || x > max) throw new RangeError('Animation integer out of range');
    return x;
}
function long(x, min = 0n) {
    if (typeof x !== 'bigint' || x < min || x > MAX_I64) throw new RangeError('Animation bigint out of range');
    return x;
}
function finite(x) {
    if (typeof x !== 'number' || !Number.isFinite(x)) throw new RangeError('Non-finite animation number');
    return x;
}
function code(value, names) {
    const i = names.indexOf(value);
    if (i < 0) throw new RangeError('Unknown animation enum: ' + value);
    return i + 1;
}
function list(x, max, min = 0) {
    if (!Array.isArray(x) || x.length > max || x.length < min) throw new RangeError('Animation list out of bounds');
    return x;
}
class Writer {
    constructor(view, limit) { this.v = view; this.p = 64; this.end = 64 + limit; }
    take(n) { const p = this.p; if (n > this.end - p) throw new RangeError('Animation packet capacity'); this.p += n; return p; }
    u16(x) { this.v.setUint16(this.take(2), integer(x, 0, 65535), true); }
    i32(x) { this.v.setInt32(this.take(4), integer(x, -2147483648, 2147483647), true); }
    i64(x, min = 0n) { this.v.setBigInt64(this.take(8), long(x, min), true); }
    f32(x) { this.v.setFloat32(this.take(4), finite(Math.fround(finite(x))), true); }
    f64(x) { this.v.setFloat64(this.take(8), finite(x), true); }
    patch(p, x) { this.v.setInt32(p, x, true); }
}
function timing(w, t) {
    const delay = long(t.delayNanos ?? 0n), duration = long(t.durationNanos), iterations = long(t.iterations ?? 1n, -1n);
    if (iterations === 0n || (iterations === -1n ? duration === 0n : delay + duration * iterations > MAX_I64))
        throw new RangeError('Invalid playback interval');
    w.i64(delay); w.i64(duration); w.i64(iterations, -1n);
    w.i32(code(t.direction ?? 'normal', DIRECTIONS));
    w.i32(code(t.fill ?? 'both', FILLS));
}
function curves(w, definitions) {
    list(definitions, 65536);
    const start = w.p; w.i32(1); w.i32(definitions.length);
    for (const curve of definitions) {
        if (typeof curve === 'number') { w.i32(integer(curve, 1, 33)); w.i32(0); continue; }
        switch (curve.kind) {
            case 'back': w.i32(256); w.i32(2); w.i32(integer(curve.variant, 25, 27)); w.f32(curve.overshoot); break;
            case 'elastic': w.i32(257); w.i32(3); w.i32(code(curve.direction, ELASTIC_DIRECTIONS)); w.f32(curve.amplitude); w.f32(curve.period); break;
            case 'bezier': w.i32(258); w.i32(4); w.f32(curve.x1); w.f32(curve.y1); w.f32(curve.x2); w.f32(curve.y2); break;
            case 'steps': w.i32(259); w.i32(2); w.i32(integer(curve.count, 1, 2147483647)); w.i32(code(curve.position, STEP_POSITIONS)); break;
            case 'sampled': {
                const samples = list(curve.samples, 65537, 2);
                w.i32(260); w.i32(samples.length); for (const v of samples) w.f32(v); break;
            }
            default: throw new RangeError('Unknown animation easing');
        }
        if ((w.p - start) / 4 > 1048576) throw new RangeError('Easing word budget');
    }
    if ((w.p - start) / 4 > 1048576) throw new RangeError('Easing word budget');
    return (w.p - start) / 4;
}
const definitionKinds = ['tween', 'keyframes', 'spring', 'smoothing', 'decay', 'retarget-spring', 'retarget-smoothing', 'retarget-decay', 'timeline'];
const DIRECTIONS = ['normal', 'reverse', 'alternate', 'alternate-reverse'];
const FILLS = ['none', 'backwards', 'forwards', 'both'];
const ELASTIC_DIRECTIONS = ['in', 'out', 'in-out'];
const STEP_POSITIONS = ['jump-start', 'jump-end', 'jump-none', 'jump-both'];
const KEYFRAME_MODES = ['step', 'linear', 'hermite'];
const TIMELINE_NODE_KINDS = ['track', 'wait', 'marker', 'sequence', 'parallel', 'stagger'];
const BINDING_MODES = ['replace', 'additive', 'weighted'];
const PLAYBACK_COMMAND_KINDS = ['play', 'retarget', 'play-timeline'];
const CONTROL_COMMAND_KINDS = ['collect', 'cancel-keep', 'cancel-restore', 'forget'];
const RECEIPT_KINDS = ['ack', 'marker', 'completion'];
const RESPONSE_STATUSES = ['none', 'ok', 'invalid-packet', 'capacity', 'rejected'];
function writeDefinition(w, d, easingCount, budget) {
    switch (d.kind) {
        case 'tween': timing(w, d.timing); w.f32(d.from); w.f32(d.to); w.i32(integer(d.easing, 0, easingCount - 1)); break;
        case 'keyframes': {
            timing(w, d.timing); const keys = list(d.keys, budget.keys, 1); budget.keys -= keys.length;
            w.i32(keys.length); w.i32(0); let previous = -1n;
            for (let i = 0; i < keys.length; i++) {
                const k = keys[i], time = long(k.timeNanos);
                if (time <= previous || (i === 0 && time !== 0n) || (i === keys.length - 1 && time !== d.timing.durationNanos))
                    throw new RangeError('Invalid keyframe time');
                previous = time; w.i64(time); w.f32(k.value); w.f32(k.incoming ?? 0); w.f32(k.outgoing ?? 0);
                if (i === keys.length - 1) { w.i32(0); w.i32(-1); }
                else { w.i32(code(k.mode, KEYFRAME_MODES)); w.i32(integer(k.easing, 0, easingCount - 1)); }
                w.i32(0);
            }
            break;
        }
        case 'spring': w.f64(d.angularFrequency); w.f64(d.dampingRatio); w.f64(d.position); w.f64(d.target); w.f64(d.velocity); w.f64(d.positionTolerance); w.f64(d.velocityTolerance); break;
        case 'smoothing': w.f64(d.rate); w.f64(d.position); w.f64(d.target); w.f64(d.positionTolerance); w.f64(d.velocityTolerance); break;
        case 'decay': w.f64(d.rate); w.f64(d.position); w.f64(d.velocity); w.f64(d.positionTolerance); w.f64(d.velocityTolerance); break;
        case 'retarget-spring': w.f64(d.angularFrequency); w.f64(d.dampingRatio); w.f64(d.target); w.f64(d.positionTolerance); w.f64(d.velocityTolerance); break;
        case 'retarget-smoothing': w.f64(d.rate); w.f64(d.target); w.f64(d.positionTolerance); w.f64(d.velocityTolerance); break;
        case 'retarget-decay': w.f64(d.rate); w.f64(d.positionTolerance); w.f64(d.velocityTolerance); break;
        case 'timeline': {
            timing(w, d.timing); const count = w.p; w.i32(0);
            const targets = integer(d.targetCount, 0, budget.targets); budget.targets -= targets;
            const bindings = list(d.bindings, 65536); w.i32(targets); w.i32(bindings.length); w.i32(0);
            let nodes = 0, leaves = 0;
            function node(n, depth) {
                if (depth > 64 || ++nodes > budget.nodes) throw new RangeError('Timeline node budget');
                switch (n.kind) {
                    case 'track': w.i32(1); w.i32(0); w.i64(n.definition, 1n); leaves++; break;
                    case 'wait': w.i32(2); w.i32(0); w.i64(n.durationNanos); break;
                    case 'marker': w.i32(3); w.i32(integer(n.id, 0, 2147483647)); w.i64(0n); break;
                    case 'sequence': case 'parallel': case 'stagger': {
                        const children = list(n.children, budget.nodes - nodes);
                        w.i32(code(n.kind, TIMELINE_NODE_KINDS));
                        w.i32(children.length); w.i64(n.kind === 'stagger' ? n.intervalNanos : 0n);
                        for (const child of children) node(child, depth + 1); break;
                    }
                    case 'at': w.i32(7); w.i32(0); w.i64(n.offsetNanos); node(n.child, depth + 1); break;
                    case 'rate': w.i32(8); w.i32(integer(n.numerator, 1, 2147483647)); w.i64(BigInt(integer(n.denominator, 1, 2147483647))); node(n.child, depth + 1); break;
                    default: throw new RangeError('Unknown timeline node');
                }
            }
            node(d.root, 1); budget.nodes -= nodes; w.patch(count, nodes);
            if (bindings.length > leaves) throw new RangeError('Too many timeline bindings');
            for (const b of bindings) {
                w.i32(integer(b.leaf, 0, leaves - 1)); w.i32(integer(b.target, 0, targets - 1));
                w.i32(b.priority ?? 0); w.i32(code(b.mode ?? 'replace', BINDING_MODES)); w.f32(b.weight ?? 1);
            }
            break;
        }
        default: throw new RangeError('Unknown animation definition');
    }
}
function writeDefinitions(w, session, revision, easings, defs) {
    list(defs, 4096); w.i32(ADEF); w.u16(1); w.u16(0); w.i32(defs.length);
    const words = w.p; w.i32(0); w.i64(session, 1n); w.i64(revision, 1n);
    w.patch(words, curves(w, easings));
    let previous = 0n; const budget = {keys:65536, nodes:65536, targets:65536};
    for (const d of defs) {
        const id = long(d.id, 1n); if (id <= previous) throw new RangeError('Definition IDs must increase'); previous = id;
        w.i64(id, 1n); w.i32(code(d.kind, definitionKinds)); const length = w.p; w.i32(0);
        writeDefinition(w, d, easings.length, budget); w.patch(length, w.p - length - 4);
    }
}
function writeCommands(w, session, commands, playback, first) {
    list(commands, 4096, 1); long(first + BigInt(commands.length) - 1n, 1n);
    w.i32(ANIM); w.u16(1); w.u16(playback ? 3 : 1); w.i32(commands.length); w.i32(0); w.i64(session, 1n);
    const kinds = playback ? PLAYBACK_COMMAND_KINDS : CONTROL_COMMAND_KINDS;
    for (let i = 0; i < commands.length; i++) {
        const c = commands[i], a = c.address;
        if (a.session !== session) throw new RangeError('Stale animation address');
        w.i64(first + BigInt(i), 1n); w.i64(a.token, 1n); w.i64(a.revision, 1n);
        if (playback) { w.i64(c.definition, 1n); w.i64(c.tableRevision, 1n); }
        w.i32(code(c.kind, kinds)); w.i32(0);
    }
}
function receipts(v, bytes, session, pending) {
    if (bytes < 24 || v.getUint32(64,true) !== ANIM || v.getUint16(68,true) !== 1 || v.getUint16(70,true) !== 2
        || v.getInt32(76,true) !== 0 || v.getBigInt64(80,true) !== session) throw new Error('Invalid animation receipt header');
    const count = integer(v.getInt32(72,true), 0, 65536);
    if (bytes !== 24 + count * 56) throw new Error('Invalid animation receipt length');
    const result = [];
    const pendingCount = BigInt(pending.count);
    let acknowledgements = 0, collecting = false, completed = false;
    for (let i = 0, p = 88; i < count; i++, p += 56) {
        const request = v.getBigInt64(p,true), token = long(v.getBigInt64(p+8,true),1n), revision = long(v.getBigInt64(p+16,true),1n);
        const kind = integer(v.getInt32(p+24,true),1,3), status = v.getInt32(p+28,true);
        const a = v.getInt32(p+32,true), b = v.getInt32(p+36,true), c = v.getBigInt64(p+40,true), d = v.getBigInt64(p+48,true);
        const index = request - pending.first;
        if (index < 0n || index >= pendingCount) throw new Error('Unsolicited animation receipt');
        const [expectedToken, expectedRevision, opcode] = pending.addresses[Number(index)];
        if (token !== expectedToken || revision !== expectedRevision) throw new Error('Animation receipt address mismatch');
        if (kind === 1) {
            if (index !== BigInt(acknowledgements)) throw new Error('Unordered animation ACK');
            const playback = pending.kind === 2;
            integer(status,0,playback ? 7 : 4);
            // Native control dispatch reports ACTIVE only for FORGET; FORGET never reports INACTIVE.
            if (!playback && ((status === 4 && opcode !== 4) || (status === 2 && opcode === 4)))
                throw new Error('Invalid animation control ACK status');
            const advances = playback && status === 0 && (opcode === 1 || opcode === 3);
            const outputFull = !playback && opcode === 1 && status === 3;
            if (b !== 0 || d !== 0n || c !== (advances ? revision + 1n : 0n)
                || (advances && c > MAX_I64) || (outputFull ? a < 2 : a !== 0)
                || (!playback && status === 3 && !outputFull))
                throw new Error('Invalid animation ACK payload');
            acknowledgements++;
            collecting = !playback && opcode === 1 && status === 0;
            completed = false;
        } else {
            if (!collecting || completed || index !== BigInt(acknowledgements - 1))
                throw new Error('Unexpected animation event');
            if (kind === 2) {
                if (status !== 0 || a < 0 || b < 0 || c < 0n || d < 0n) throw new Error('Invalid marker');
            } else {
                integer(status,1,5); integer(a,0,2);
                if (b !== 0 || c !== 0n || d !== 0n) throw new Error('Invalid completion payload');
                completed = true;
            }
        }
        result.push({request, address:{session,token,revision}, kind: RECEIPT_KINDS[kind-1], code:status,a,b,c,d});
    }
    if (acknowledgements !== pending.count) throw new Error('Missing animation ACK');
    return result;
}

/** One per module instance. The synchronous handler receives detached receipts and a
 * callback-scoped writer. At most one packet may be sent; no implicit retries or JS clocks. */
export function createAnimationExchange(handler) {
    if (typeof handler !== 'function') throw new TypeError('Animation exchange handler required');
    let session = 0n, nextRequest = 1n, pending = null, lastTicket = 0n, definitionRevision = 0n, active = false;
    let inputCapacity = 0, outputCapacity = 0, capacity = null;
    return function animationExchange(buffer) {
        if (active) throw new Error('Reentrant animation exchange');
        let v = new DataView(buffer);
        if (v.byteLength < 64 || v.getUint32(0,true) !== ANMX || v.getInt32(4,true) !== 1 || v.getBigInt64(56,true) !== 0n
            || v.getInt32(48,true) !== 0 || v.getInt32(52,true) !== 0) throw new Error('Invalid animation exchange header');
        const id = long(v.getBigInt64(8,true),1n), ticket = long(v.getBigInt64(16,true)), revision = long(v.getBigInt64(24,true));
        const status = integer(v.getInt32(32,true),0,4), bytes = v.getInt32(36,true);
        const input = integer(v.getInt32(40,true),1,8*1024*1024), output = integer(v.getInt32(44,true),1,24+65536*56);
        if (v.byteLength !== 64 + Math.max(input,output) || bytes < 0 || bytes > output) throw new Error('Invalid animation exchange bounds');
        // The native receipt writer reserves an ACK slot for every command before dispatch.
        if (input !== inputCapacity || output !== outputCapacity) {
            const receiptsCapacity = Math.max(0, Math.floor((output - 24) / 56));
            capacity = Object.freeze({
                playback:Math.max(0, Math.min(4096, Math.floor((input - 24) / 48), receiptsCapacity)),
                control:Math.max(0, Math.min(4096, Math.floor((input - 24) / 32), receiptsCapacity)),
                receipts:receiptsCapacity});
            inputCapacity = input;
            outputCapacity = output;
        }
        const changed = id !== session;
        if (changed) { session = id; nextRequest = 1n; pending = null; lastTicket = 0n; definitionRevision = 0n; }
        let reply = null;
        if (status === 0) {
            if (ticket !== 0n || revision !== 0n || bytes !== 0 || pending !== null) throw new Error('Missing animation response');
        } else {
            if (pending === null || ticket <= lastTicket) throw new Error('Unexpected animation response');
            const installed = status === 1 && pending.kind === 1;
            // Match AnimationCommandMailbox.complete and installDefinitions: no revision
            // on failures or command replies; a table ACK identifies the exact submitted revision.
            if (revision !== (installed ? pending.definitionRevision : 0n))
                throw new Error('Invalid animation response definition revision');
            const records = status === 1 && pending.kind !== 1 ? receipts(v,bytes,session,pending) : [];
            if ((status !== 1 || pending.kind === 1) && bytes !== 0) throw new Error('Unexpected animation response payload');
            lastTicket = ticket;
            if (installed) definitionRevision = revision;
            reply = {ticket, status:RESPONSE_STATUSES[status], definitionRevision, records}; pending = null;
        }
        let sent = false; active = true;
        function send(kind, encode, count = 0, requestedRevision = 0n) {
            if (!active || v === null || sent) throw new Error('Animation writer unavailable');
            if (kind !== 1 && count > (kind === 2 ? capacity.playback : capacity.control))
                throw new RangeError('Animation batch exceeds mailbox command/ACK capacity');
            const first = nextRequest, w = new Writer(v,input);
            encode(w, first);
            const addresses = new Array(count);
            const stride = kind === 2 ? 48 : 32, opcodeOffset = kind === 2 ? 40 : 24;
            for (let i = 0, p = 88; i < count; i++, p += stride)
                addresses[i] = [v.getBigInt64(p+8,true), v.getBigInt64(p+16,true),
                    v.getInt32(p+opcodeOffset,true)];
            v.setInt32(48,kind,true); v.setInt32(52,w.p-64,true);
            sent = true; pending = {kind,first,count,addresses,definitionRevision:requestedRevision}; nextRequest += BigInt(count);
            return first;
        }
        try {
            const result = handler({session, changed, definitionRevision, reply, capacity,
                install: (revision,easings,definitions) => { if (long(revision,1n) <= definitionRevision) throw new RangeError('Stale definition revision'); send(1,w=>writeDefinitions(w,session,revision,easings,definitions),0,revision); },
                playback: commands => send(2,(w,first)=>writeCommands(w,session,commands,true,first),commands.length),
                control: commands => send(3,(w,first)=>writeCommands(w,session,commands,false,first),commands.length)});
            if (result !== undefined) throw new TypeError('Animation handler must return undefined synchronously');
        } finally { active = false; v = null; }
    };
}
