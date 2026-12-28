/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { Easing, createAnimationExchange } from './animation.js';

const CATALOGS = new WeakMap();
const TRANSITIONS = new WeakMap();
const MAX_I64 = 0x7fffffffffffffffn;
const TIMING_KEYS = ['durationMs', 'delayMs', 'iterations', 'direction', 'fill'];
const SETTLE_KEYS = ['positionTolerance', 'velocityTolerance'];
const ADDRESS_KEYS = ['session', 'token', 'revision'];
const TRANSITION_PAIR_KEYS = ['play', 'retarget'];
const TRANSITION_UPDATE_KEYS = ['plan', 'target', 'state'];
const PLAYBACK_COMMAND_KEYS = ['name', 'address', 'target'];
const CONTROL_COMMAND_KEYS = ['kind', 'address', 'target'];
const CONTROL_KIND_VALUES = ['collect', 'cancel-keep', 'cancel-restore', 'forget'];

function record(value, allowed, where) {
    if (value === null || typeof value !== 'object' || Array.isArray(value)
        || (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null))
        throw new TypeError(`${where}: expected a plain record`);
    const result = Object.create(null);
    for (const key of Reflect.ownKeys(value)) {
        const desc = Object.getOwnPropertyDescriptor(value, key);
        if (typeof key !== 'string' || !desc.enumerable || !Object.hasOwn(desc, 'value')
            || (allowed !== null && !allowed.includes(key)))
            throw new TypeError(`${where}: invalid field ${String(key)}`);
        result[key] = desc.value;
    }
    return result;
}
function number(value, where, min = -Infinity, max = Infinity) {
    if (typeof value !== 'number' || !Number.isFinite(value) || value < min || value > max)
        throw new RangeError(`${where}: number outside supported range`);
    return value;
}
function scalar(value, where) {
    const rounded = Math.fround(number(value, where));
    if (!Number.isFinite(rounded)) throw new RangeError(`${where}: scalar outside binary32 range`);
    return rounded;
}
function positive(value, where) {
    if (number(value, where) <= 0) throw new RangeError(`${where}: expected a positive number`);
    return value;
}
function integer(value, where, min, max) {
    if (!Number.isSafeInteger(number(value, where, min, max))) throw new RangeError(`${where}: expected a safe integer`);
    return value;
}
function choice(value, options, where) {
    if (!options.includes(value)) throw new RangeError(`${where}: unsupported value`);
    return value;
}
function optional(value, fallback) { return value === undefined ? fallback : value; }
function nanos(ms, where) {
    const n = Math.round(number(ms, where, 0) * 1_000_000);
    if (!Number.isSafeInteger(n) || (ms > 0 && n === 0)) throw new RangeError(`${where}: time outside supported precision`);
    return BigInt(n);
}
function timing(s, where, durationNanos = nanos(s.durationMs, `${where}.durationMs`)) {
    const delayNanos = nanos(optional(s.delayMs, 0), `${where}.delayMs`);
    const iterations = s.iterations === 'infinite' ? -1n
        : BigInt(integer(optional(s.iterations, 1), `${where}.iterations`, 1, Number.MAX_SAFE_INTEGER));
    if (iterations === -1n ? durationNanos === 0n : delayNanos + durationNanos * iterations > MAX_I64)
        throw new RangeError(`${where}: invalid playback interval`);
    return Object.freeze({durationNanos, delayNanos, iterations,
        direction: choice(optional(s.direction, 'normal'), ['normal', 'reverse', 'alternate', 'alternate-reverse'], `${where}.direction`),
        fill: choice(optional(s.fill, 'both'), ['none', 'backwards', 'forwards', 'both'], `${where}.fill`)});
}
function denseArray(value, min, max, where) {
    if (!Array.isArray(value) || value.length < min || value.length > max)
        throw new RangeError(`${where}: invalid array length`);
    const result = [];
    for (let i = 0; i < value.length; i++) {
        const desc = Object.getOwnPropertyDescriptor(value, String(i));
        if (!desc || !Object.hasOwn(desc, 'value')) throw new TypeError(`${where}: missing data at ${i}`);
        result.push(desc.value);
    }
    return result;
}
function curve(value, where) {
    if (typeof value === 'string') {
        if (!Object.hasOwn(Easing, value)) throw new RangeError(`${where}: unknown easing`);
        return Easing[value];
    }
    const c = record(value, null, where);
    switch (c.kind) {
        case 'back': {
            record(c, ['kind', 'variant', 'overshoot'], where);
            const variant = choice(c.variant, ['IN_BACK', 'OUT_BACK', 'IN_OUT_BACK'], `${where}.variant`);
            return Object.freeze({kind:c.kind, variant:Easing[variant],
                overshoot:scalar(number(c.overshoot, `${where}.overshoot`, 0), `${where}.overshoot`)});
        }
        case 'elastic': {
            record(c, ['kind', 'direction', 'amplitude', 'period'], where);
            const direction = choice(c.direction, ['in', 'out', 'in-out'], `${where}.direction`);
            return Object.freeze({kind:c.kind, direction,
                amplitude:scalar(number(c.amplitude, `${where}.amplitude`, 1, 3.4028234663852886e38 / 2), `${where}.amplitude`),
                period:scalar(number(c.period, `${where}.period`, 0.0001, 10000), `${where}.period`)});
        }
        case 'bezier': {
            record(c, ['kind', 'x1', 'y1', 'x2', 'y2'], where);
            return Object.freeze({kind:c.kind,
                x1:scalar(number(c.x1, `${where}.x1`, 0, 1), where), y1:scalar(c.y1, `${where}.y1`),
                x2:scalar(number(c.x2, `${where}.x2`, 0, 1), where), y2:scalar(c.y2, `${where}.y2`)});
        }
        case 'steps': {
            record(c, ['kind', 'count', 'position'], where);
            const position = choice(c.position, ['jump-start', 'jump-end', 'jump-none', 'jump-both'], `${where}.position`);
            return Object.freeze({kind:c.kind, position, count:integer(c.count, `${where}.count`, position === 'jump-none' ? 2 : 1, 2147483647)});
        }
        case 'sampled': {
            record(c, ['kind', 'samples'], where);
            const samples = denseArray(c.samples, 2, 65537, where).map((v,i) => scalar(v, `${where}[${i}]`));
            if (samples[0] !== 0 || samples[samples.length-1] !== 1) throw new RangeError(`${where}: sampled easing must start at 0 and end at 1`);
            return Object.freeze({kind:c.kind, samples:Object.freeze(samples)});
        }
        default: throw new RangeError(`${where}: unsupported easing kind`);
    }
}
function settle(s, where) {
    return {positionTolerance:positive(s.positionTolerance, `${where}.positionTolerance`),
        velocityTolerance:positive(s.velocityTolerance, `${where}.velocityTolerance`)};
}
function spring(s, where) {
    return {angularFrequency:number(number(s.frequencyHz, `${where}.frequencyHz`) * 2 * Math.PI, `${where}.angularFrequency`, 1e-6, 1e6),
        dampingRatio:number(s.dampingRatio, `${where}.dampingRatio`, 0, 1e6)};
}
function exponential(s, where) { return {rate:number(s.rate, `${where}.rate`, 1e-6, 1e6)}; }

// Match native initial-state admission; physical retarget state is only known to the owner.
function validatePhysicalStart(type, d, where) {
    if (type === 'decay') {
        scalar(d.position + d.velocity / d.rate, `${where}.asymptote`);
    } else if (type === 'spring') {
        const x = d.position - d.target, omega = d.angularFrequency, ratio = d.dampingRatio;
        if (ratio > 1) {
            const slowRoot = -omega / (ratio + Math.sqrt((ratio - 1) * (ratio + 1)));
            number(d.velocity - slowRoot * x, `${where}.initialCoefficient`);
        } else {
            const decay = omega * ratio;
            number(d.velocity + decay * x, `${where}.initialCoefficient`);
            number(decay * d.velocity + omega * omega * x, `${where}.initialAcceleration`);
        }
    }
}

function timeline(s, byName, budget, where) {
    record(s, ['kind', 'root', 'targets', 'delayMs', 'iterations', 'direction', 'fill'], where);
    // The UI owner admits 1..256 targets per group, independently of the table budget.
    if (!Array.isArray(s.targets) || s.targets.length < 1 || s.targets.length > 256)
        throw new RangeError(`${where}.targets: UI timeline requires 1..256 native targets`);
    if (s.targets.length > budget.targets)
        throw new RangeError(`${where}.targets: native definition table target budget exceeded`);
    const targets = denseArray(s.targets, 1, 256, `${where}.targets`);
    budget.targets -= targets.length;
    const targetIds = new Map();
    targets.forEach((name, i) => {
        if (typeof name !== 'string' || !name.trim() || targetIds.has(name))
            throw new TypeError(`${where}.targets[${i}]: invalid or duplicate target name`);
        targetIds.set(name, i);
    });
    const bindings = [], layers = new Map();
    let leaves = 0, nodes = 0;
    function bounded(span, at) {
        if (span > MAX_I64) throw new RangeError(`${at}: timeline duration overflow`);
        return span;
    }
    function walk(value, depth, at) {
        if (depth > 64 || budget.nodes === 0) throw new RangeError(`${at}: timeline structural budget exceeded`);
        budget.nodes--; nodes++;
        const n = record(value, null, at);
        let node, span;
        switch (n.kind) {
            case 'track': {
                record(n, ['kind', 'name', 'target', 'priority', 'mode', 'weight'], at);
                const d = byName.get(n.name);
                if (!d || (d.kind !== 'tween' && d.kind !== 'keyframes') || d.timing.iterations === -1n)
                    throw new RangeError(`${at}: track must name an earlier finite timed definition`);
                const leaf = leaves++;
                if (n.target !== undefined) {
                    const target = targetIds.get(n.target);
                    if (target === undefined) throw new RangeError(`${at}: unknown target`);
                    const priority = integer(optional(n.priority, 0), `${at}.priority`, -2147483648, 2147483647);
                    const mode = choice(optional(n.mode, 'replace'), ['replace', 'additive', 'weighted'], `${at}.mode`);
                    const weight = scalar(number(optional(n.weight, 1), `${at}.weight`, 0, 1), `${at}.weight`);
                    if (weight <= 0 || (mode !== 'weighted' && weight !== 1)) throw new RangeError(`${at}: invalid blend weight`);
                    if (mode !== 'additive') {
                        const key = `${target}:${priority}`, prior = layers.get(key);
                        if (prior !== undefined && prior !== mode) throw new RangeError(`${at}: mixed absolute blend modes in layer`);
                        layers.set(key, mode);
                    }
                    bindings.push(Object.freeze({leaf, target, priority, mode, weight}));
                } else if (n.priority !== undefined || n.mode !== undefined || n.weight !== undefined) {
                    throw new TypeError(`${at}: blend options require a target`);
                }
                node = {kind: 'track', definition: d.id};
                span = d.timing.delayNanos + d.timing.durationNanos * d.timing.iterations;
                break;
            }
            case 'wait':
                record(n, ['kind', 'durationMs'], at);
                span = nanos(n.durationMs, `${at}.durationMs`);
                node = {kind: 'wait', durationNanos: span};
                break;
            case 'marker':
                record(n, ['kind', 'id'], at);
                node = {kind: 'marker', id: integer(n.id, `${at}.id`, 0, 2147483647)};
                span = 0n;
                break;
            case 'sequence': case 'parallel': case 'stagger': {
                record(n, n.kind === 'stagger' ? ['kind', 'children', 'intervalMs'] : ['kind', 'children'], at);
                const interval = n.kind === 'stagger' ? nanos(n.intervalMs, `${at}.intervalMs`) : 0n;
                const children = denseArray(n.children, 0, budget.nodes, `${at}.children`);
                span = 0n;
                const compiled = children.map((child, i) => {
                    const offset = n.kind === 'sequence' ? span : interval * BigInt(i);
                    const c = walk(child, depth + 1, `${at}.children[${i}]`);
                    const end = bounded(offset + c.span, at);
                    if (end > span) span = end;
                    return c.node;
                });
                node = {kind: n.kind, children: Object.freeze(compiled)};
                if (n.kind === 'stagger') node.intervalNanos = interval;
                break;
            }
            case 'at': {
                record(n, ['kind', 'offsetMs', 'child'], at);
                const offsetNanos = nanos(n.offsetMs, `${at}.offsetMs`);
                const child = walk(n.child, depth + 1, `${at}.child`);
                span = offsetNanos + child.span;
                node = {kind: 'at', offsetNanos, child: child.node};
                break;
            }
            case 'rate': {
                record(n, ['kind', 'numerator', 'denominator', 'child'], at);
                const numerator = integer(n.numerator, `${at}.numerator`, 1, 2147483647);
                const denominator = integer(n.denominator, `${at}.denominator`, 1, 2147483647);
                const child = walk(n.child, depth + 1, `${at}.child`);
                const p = BigInt(numerator);
                span = (child.span * BigInt(denominator) + p - 1n) / p;
                node = {kind: 'rate', numerator, denominator, child: child.node};
                break;
            }
            default: throw new RangeError(`${at}: unsupported timeline node`);
        }
        return {node: Object.freeze(node), span: bounded(span, at)};
    }
    const root = walk(s.root, 1, `${where}.root`);
    return {definition: {timing: timing(s, where, root.span), root: root.node,
        targetCount: targets.length, bindings: Object.freeze(bindings)},
        payload: 48 + 16 * nodes + 20 * bindings.length, targetNames: Object.freeze(targets)};
}

function define(specs) {
    const table = record(specs, null, 'motion');
    const names = Object.keys(table);
    if (!names.length || names.length > 4096) throw new RangeError('motion: definition count outside [1, 4096]');
    const definitions = [], easings = [], byName = new Map(), builtins = new Map();
    const timelineNames = new Map();
    let words = 2, keyBudget = 65536, bytes = 32 + 8;
    const timelineBudget = {nodes: 65536, targets: 65536};
    function easing(value, where) {
        const c = curve(optional(value, 'LINEAR'), where);
        if (typeof c === 'number' && builtins.has(c)) return builtins.get(c);
        const size = 2 + (typeof c === 'number' ? 0 : c.kind === 'bezier' ? 4 :
            c.kind === 'elastic' ? 3 : c.kind === 'sampled' ? c.samples.length : 2);
        if (easings.length >= 65536 || words + size > 1048576) throw new RangeError(`${where}: easing budget exceeded`);
        words += size;
        bytes += size * 4;
        const index = easings.length;
        easings.push(c);
        if (typeof c === 'number') builtins.set(c, index);
        return index;
    }
    for (const name of names) {
        const where = `motion.${name}`;
        if (!name.trim()) throw new TypeError('motion: empty definition name');
        const s = record(table[name], null, where);
        const kind = s.kind;
        const id = BigInt(definitions.length + 1);
        let d, payload;
        switch (kind) {
            case 'tween':
                record(s, ['kind', 'from', 'to', 'easing', ...TIMING_KEYS], where);
                d = {timing:timing(s,where), from:scalar(s.from,`${where}.from`), to:scalar(s.to,`${where}.to`), easing:easing(s.easing,`${where}.easing`)};
                payload = 44;
                break;
            case 'keyframes': {
                record(s, ['kind', 'keys', ...TIMING_KEYS], where);
                const t = timing(s,where);
                const values = denseArray(s.keys, 1, keyBudget, `${where}.keys`);
                keyBudget -= values.length;
                let prev = -1n;
                const keys = values.map((value,i) => {
                    const at = `${where}.keys[${i}]`, last = i === values.length - 1;
                    const k = record(value, last ? ['atMs','value','incoming','outgoing'] : ['atMs','value','incoming','outgoing','mode','easing'], at);
                    const timeNanos = nanos(k.atMs, `${at}.atMs`);
                    if (timeNanos <= prev || (i === 0 && timeNanos !== 0n) || (last && timeNanos !== t.durationNanos))
                        throw new RangeError(`${at}: keys must increase from zero through durationMs`);
                    prev = timeNanos;
                    const key = {timeNanos, value:scalar(k.value,`${at}.value`), incoming:scalar(optional(k.incoming,0),`${at}.incoming`), outgoing:scalar(optional(k.outgoing,0),`${at}.outgoing`)};
                    if (!last) {
                        key.mode = choice(optional(k.mode,'linear'),['step','linear','hermite'],`${at}.mode`);
                        if (key.mode === 'step' && optional(k.easing,'LINEAR') !== 'LINEAR') throw new RangeError(`${at}: step segments cannot warp time`);
                        key.easing = easing(k.easing,`${at}.easing`);
                    }
                    return Object.freeze(key);
                });
                d = {timing:t, keys:Object.freeze(keys)};
                payload = 40 + 32 * keys.length;
                break;
            }
            case 'spring': case 'smoothing': case 'decay':
            case 'retarget-spring': case 'retarget-smoothing': case 'retarget-decay': {
                const retarget = kind.startsWith('retarget-'), type = retarget ? kind.slice(9) : kind;
                const allowed = ['kind', ...SETTLE_KEYS, ...(type === 'spring' ? ['frequencyHz','dampingRatio'] : ['rate'])];
                if (!retarget) allowed.push('from');
                if (type !== 'decay') allowed.push('to');
                if (!retarget && type !== 'smoothing') allowed.push('velocity');
                record(s, allowed, where);
                d = {...(type === 'spring' ? spring(s,where) : exponential(s,where)), ...settle(s,where)};
                if (!retarget) { scalar(s.from,`${where}.from`); d.position = s.from; }
                if (type !== 'decay') { scalar(s.to,`${where}.to`); d.target = s.to; }
                if (!retarget && type !== 'smoothing') d.velocity = number(optional(s.velocity,0),`${where}.velocity`);
                if (!retarget) validatePhysicalStart(type, d, where);
                payload = retarget ? (type === 'spring' ? 40 : type === 'smoothing' ? 32 : 24) : type === 'spring' ? 56 : 40;
                break;
            }
            case 'timeline': {
                const compiled = timeline(s, byName, timelineBudget, where);
                d = compiled.definition; payload = compiled.payload;
                timelineNames.set(name, compiled.targetNames);
                break;
            }
            default: throw new RangeError(`${where}: unsupported definition kind`);
        }
        bytes += 16 + payload;
        if (bytes > 8 * 1024 * 1024) throw new RangeError(`${where}: native definition table byte budget exceeded`);
        const definition = Object.freeze({id, kind, ...d});
        definitions.push(definition);
        byName.set(name, definition);
    }
    const catalog = Object.freeze({names:Object.freeze(names)});
    CATALOGS.set(catalog, {definitions:Object.freeze(definitions), easings:Object.freeze(easings), byName, timelineNames});
    return catalog;
}

function driverFamily(definition) {
    switch (definition.kind) {
        case 'spring': case 'retarget-spring': return 'spring';
        case 'smoothing': case 'decay': case 'retarget-smoothing': case 'retarget-decay': return 'exponential';
        default: return 'timed';
    }
}

/** Compile a state-to-definition selection against one cold catalog. */
function transition(catalog, states) {
    const table = CATALOGS.get(catalog);
    if (table === undefined) throw new TypeError('motion.transition requires a catalog');
    const source = record(states, null, 'motion.transition');
    const names = Object.keys(source);
    if (!names.length || names.length > 4096) throw new RangeError('motion.transition: state count outside [1, 4096]');
    const definitions = new Map();
    for (const state of names) {
        if (!state.trim()) throw new TypeError('motion.transition: blank state');
        const value = source[state], where = `motion.transition.${state}`;
        function named(name) {
            if (typeof name !== 'string' || !table.byName.has(name))
                throw new RangeError(`${where}: unknown definition`);
            return table.byName.get(name);
        }
        if (typeof value === 'string') {
            const play = named(value);
            if (play.kind === 'timeline') throw new RangeError(`${where}: timeline requires explicit playback on a fresh native target group`);
            definitions.set(state, {play});
        } else {
            const pair = record(value, TRANSITION_PAIR_KEYS, where);
            const play = named(pair.play), retarget = named(pair.retarget);
            // Both paths must describe the same destination and physical driver kind.
            if ((play.kind !== 'spring' && play.kind !== 'smoothing') ||
                retarget.kind !== `retarget-${play.kind}` || play.target !== retarget.target)
                throw new RangeError(`${where}: expected matching physical play and retarget destinations`);
            definitions.set(state, {play, retarget, family:driverFamily(play)});
        }
    }
    const plan = Object.freeze({states:Object.freeze(names), observe(target, state) {
        if (!definitions.has(state)) throw new RangeError(`motion.transition: unknown transition state '${String(state)}'`);
        return Object.freeze({plan, target, state});
    }});
    TRANSITIONS.set(plan, {table, definitions});
    return plan;
}

/**
 * Returns the immutable authored target order for a named timeline.
 * The names are declaration metadata, not owner-issued target handles or wire data.
 */
function timelineTargets(catalog, name) {
    const table = CATALOGS.get(catalog);
    if (table === undefined) throw new TypeError('motion.timelineTargets requires a catalog');
    const names = table.timelineNames.get(name);
    if (names === undefined) throw new RangeError('motion.timelineTargets requires a named timeline');
    return names;
}

/**
 * Compiles a multi-channel state transition from scalar plans of one catalog.
 * Every channel must expose the same state set; channel order is declaration
 * order. No native group, writer, clock or acknowledgment is acquired here.
 */
function transitionGroup(catalog, channels) {
    const table = CATALOGS.get(catalog);
    if (table === undefined) throw new TypeError('motion.transitionGroup requires a catalog');
    const source = record(channels, null, 'motion.transitionGroup');
    const names = Object.keys(source);
    if (names.length < 1 || names.length > 256)
        throw new RangeError('motion.transitionGroup: channel count outside [1, 256]');
    let states;
    for (const name of names) {
        if (!name.trim()) throw new TypeError('motion.transitionGroup: blank channel');
        const compiled = TRANSITIONS.get(source[name]);
        if (compiled === undefined || compiled.table !== table)
            throw new TypeError('motion.transitionGroup: foreign transition plan');
        if (states === undefined) states = source[name].states;
        else if (compiled.definitions.size !== states.length ||
                states.some(state => !compiled.definitions.has(state)))
            throw new RangeError('motion.transitionGroup: channels must declare the same states');
    }
    Object.freeze(names);
    const stateSet = new Set(states);
    return Object.freeze({channels:names, states, observe(targets, state) {
        if (!stateSet.has(state)) throw new RangeError('motion.transitionGroup: unknown state');
        const bound = record(targets, names, 'motion.transitionGroup.observe');
        for (let i = 0; i < names.length; i++) {
            if (!Object.hasOwn(bound, names[i]))
                throw new TypeError('motion.transitionGroup: missing channel target');
        }
        const seen = new Set();
        const observations = new Array(names.length);
        for (let i = 0; i < names.length; i++) {
            const name = names[i];
            const target = bound[name];
            if (target === null || typeof target !== 'object' || seen.has(target))
                throw new TypeError('motion.transitionGroup: invalid or duplicate channel target');
            seen.add(target);
            observations[i] = source[name].observe(target, state);
        }
        // The exchange still validates session, token, lifetime and each ACK;
        // a fitting prefix may be sent, so a group is not an atomic native batch.
        return Object.freeze(observations);
    }});
}

function nativeAddress(value, session, where) {
    const a = record(value, ADDRESS_KEYS, where);
    // UiScriptPacket projects safe i64 values as numbers, all others as bigint.
    // Normalize before identity lookup so mixed representations cannot alias a second target.
    for (let i = 0; i < ADDRESS_KEYS.length; i++) {
        const key = ADDRESS_KEYS[i];
        let n = a[key];
        if (typeof n === 'number' && Number.isSafeInteger(n)) n = BigInt(n);
        if (typeof n !== 'bigint' || n < 1n || n > MAX_I64)
            throw new RangeError(`${where}: invalid native ${key}`);
        a[key] = n;
    }
    if (a.session !== session) throw new RangeError(`${where}: Stale animation address`);
    return Object.freeze({session:a.session, token:a.token, revision:a.revision});
}

/** Install a cold catalog once per native session. No target is acquired by defining a motion. */
function exchange(catalog, handler) {
    const table = CATALOGS.get(catalog);
    if (table === undefined || typeof handler !== 'function') throw new TypeError('motion.exchange requires a catalog and handler');
    let expected = 0n, installed = false, awaiting = false, pending = null;
    const targets = new Map(), handles = new WeakMap();
    function retire(entry) {
        handles.delete(entry.handle);
        targets.delete(entry.address.token);
    }
    function resetTargets() {
        for (const entry of targets.values()) handles.delete(entry.handle);
        targets.clear();
        pending = null;
    }
    function accept(reply) {
        const batch = pending;
        pending = null;
        if (batch === null) return;
        if (reply?.status !== 'ok') {
            // No authoritative per-command revision was delivered.
            for (const item of batch.items) if (item.entry !== undefined) retire(item.entry);
            return;
        }
        for (const receipt of reply.records) {
            const item = batch.items[Number(receipt.request - batch.first)];
            if (item?.entry === undefined) continue;
            const entry = item.entry;
            if (receipt.kind === 'completion') {
                entry.scalarReceipt = undefined;
                entry.scalarFamily = undefined;
                // Finished and reduced-motion completion retain the admitted destination.
                if (receipt.code !== 1 && receipt.code !== 4) entry.transition = undefined;
                continue;
            }
            if (receipt.kind !== 'ack') continue;
            if (receipt.code === 1 || (receipt.code === 0 && item.command.kind === 'forget')) retire(entry);
            else if (receipt.code === 0 || receipt.code === 2) {
                const kind = item.command.kind;
                if ((kind === 'cancel-keep' || kind === 'cancel-restore') && entry.scalarReceipt !== undefined) {
                    // INACTIVE can still mean an uncollected terminal receipt.
                    entry.scalarReceipt = 'drain';
                }
                if (receipt.code === 2 && kind === 'retarget' && entry.scalarReceipt === 'occupied') {
                    // Native observation may have settled any managed driver before retarget.
                    // Its terminal receipt must be drained before a new declarative playback.
                    entry.scalarReceipt = 'drain';
                }
                if (receipt.code !== 0) continue;
                if (receipt.c !== 0n) entry.address = Object.freeze({...entry.address, revision:receipt.c});
                if (kind === 'play-timeline') entry.route = 'timeline';
                else if (kind === 'play' || kind === 'retarget') entry.route = 'scalar';
                if (kind === 'play') {
                    entry.scalarReceipt = 'occupied';
                    entry.scalarFamily = item.family;
                }
                if (kind !== 'collect') entry.transition = item.transition;
            }
        }
    }
    return createAnimationExchange(x => {
        if (x.changed) {
            resetTargets();
            installed = false;
            awaiting = false;
            expected = x.definitionRevision + 1n;
            x.install(expected, table.easings, table.definitions);
            awaiting = true;
            return;
        }
        if (awaiting) {
            awaiting = false;
            installed = x.reply?.status === 'ok';
        }
        if (installed && x.definitionRevision !== expected) installed = false;
        if (!installed) {
            resetTargets();
            return handler(Object.freeze({ready:false, session:x.session, reply:x.reply}));
        }
        accept(x.reply);
        let active = true, sent = false;
        function requireActive() {
            if (!active) throw new Error('Animation writer unavailable');
        }
        function bind(address) {
            requireActive();
            if (sent) throw new Error('motion.bind: bind before submitting a batch');
            const a = nativeAddress(address, x.session, 'motion.bind');
            const old = targets.get(a.token);
            if (old !== undefined) {
                if (old.address.revision !== a.revision) throw new RangeError('motion.bind: conflicting native revision');
                return old.handle;
            }
            if (targets.size >= 4096) throw new RangeError('motion.bind: target capacity exceeded');
            const handle = Object.freeze(Object.create(null));
            const entry = {handle, address:a};
            targets.set(a.token, entry);
            handles.set(handle, entry);
            return handle;
        }
        function target(c, where, seen) {
            if (Object.hasOwn(c, 'target') === Object.hasOwn(c, 'address'))
                throw new TypeError(`${where}: specify exactly one target or address`);
            if (Object.hasOwn(c, 'target')) {
                const entry = handles.get(c.target);
                if (entry === undefined) throw new TypeError(`${where}: stale or foreign motion target`);
                const address = entry.address;
                if (seen.has(address.token)) throw new TypeError(`${where}: duplicate managed target in batch`);
                seen.add(address.token);
                return {entry, address};
            }
            const address = nativeAddress(c.address, x.session, where);
            if (targets.has(address.token)) throw new TypeError(`${where}: use the bound motion target`);
            // A revision is a receipt, not a second destination. Do not send speculative
            // sequential operations against the same owner token in one authoring batch.
            if (seen.has(address.token)) throw new TypeError(`${where}: duplicate native target in batch`);
            seen.add(address.token);
            return {address};
        }
        function requireWriter() {
            requireActive();
            if (sent) throw new Error('Animation writer unavailable');
        }
        function playbackCommand(definition, address) {
            return {kind:definition.kind === 'timeline' ? 'play-timeline' : definition.kind.startsWith('retarget-') ? 'retarget' : 'play',
                address, definition:definition.id, tableRevision:expected};
        }
        function sendBatch(method, batch) {
            const commands = new Array(batch.length);
            for (let i = 0; i < batch.length; i++) commands[i] = batch[i].command;
            const first = x[method](commands);
            sent = true;
            pending = {first, items:batch};
            return first;
        }
        function submit(commands, playback) {
            requireWriter();
            const method = playback ? 'playback' : 'control', seen = new Set();
            const keys = playback ? PLAYBACK_COMMAND_KEYS : CONTROL_COMMAND_KEYS;
            const sourceCommands = denseArray(commands, 1, 4096, `motion.${method}`);
            const batch = new Array(sourceCommands.length);
            for (let i = 0; i < sourceCommands.length; i++) {
                const where = `motion.${method}[${i}]`;
                const c = record(sourceCommands[i], keys, where);
                const {entry, address} = target(c, where, seen);
                let command, family;
                if (playback) {
                    const definition = table.byName.get(c.name);
                    if (!definition) throw new RangeError(`Unknown motion definition '${String(c.name)}'`);
                    command = playbackCommand(definition, address);
                    if (entry?.route === 'timeline')
                        throw new RangeError(`${where}: timeline target group was consumed; collect or forget its control route`);
                    if (entry?.route === 'scalar' && command.kind === 'play-timeline')
                        throw new RangeError(`${where}: timeline playback requires a native target group`);
                    if (command.kind === 'play') family = driverFamily(definition);
                } else {
                    command = {kind:choice(c.kind, CONTROL_KIND_VALUES, `${where}.kind`), address};
                }
                batch[i] = {entry, command, family};
            }
            return sendBatch(method, batch);
        }
        function observe(updates) {
            requireWriter();
            const seen = new Set(), list = denseArray(updates, 0, 4096, 'motion.transition');
            let batch = null, controls = null;
            for (let i = 0; i < list.length; i++) {
                const where = `motion.transition[${i}]`;
                const c = record(list[i], TRANSITION_UPDATE_KEYS, where);
                const plan = c.plan, compiled = TRANSITIONS.get(plan);
                if (compiled === undefined || compiled.table !== table)
                    throw new TypeError(`${where}: foreign transition plan`);
                // Duplicate targets are invalid even if the earlier observation is unchanged.
                const entry = handles.get(c.target);
                if (entry === undefined) throw new TypeError(`${where}: stale or foreign motion target`);
                const address = entry.address;
                if (seen.has(address.token)) throw new TypeError(`${where}: duplicate managed target in batch`);
                seen.add(address.token);
                if (entry.route === 'timeline') throw new RangeError(`${where}: timeline control route cannot accept scalar transitions`);
                const selection = compiled.definitions.get(c.state);
                if (selection === undefined) throw new RangeError(`${where}: unknown transition state`);
                if (entry.scalarReceipt === 'drain') {
                    if (controls === null) controls = [];
                    controls.push({entry, command:{kind:'collect', address}});
                    continue;
                }
                if (entry.transition?.plan === plan && entry.transition.state === c.state) continue;
                const pairedRetarget = selection.retarget !== undefined && entry.scalarReceipt === 'occupied' &&
                    entry.scalarFamily === selection.family;
                const definition = pairedRetarget ? selection.retarget : selection.play;
                const command = playbackCommand(definition, address);
                if (entry.scalarReceipt === 'occupied' && command.kind === 'play') {
                    if (controls === null) controls = [];
                    controls.push({entry, command:{kind:'cancel-keep', address}});
                } else {
                    if (batch === null) batch = [];
                    batch.push({entry, command, family:command.kind === 'play' ? driverFamily(definition) : undefined,
                        transition:{plan, state:c.state}});
                }
            }
            // Native exchange admits a single packet kind. Reobserve authoritative state
            // on the next callback; never queue or acknowledge deferred playback here.
            if (controls !== null) {
                // Do not cancel a scalar if this mailbox cannot ever drain its receipt.
                if (x.capacity.receipts < 2) throw new RangeError('motion.transition: mailbox cannot fit required scalar control receipts');
                // A managed scalar COLLECT may emit one terminal receipt in addition to
                // its ACK. Reserve both slots; a full ACK-only batch cannot drain it.
                let count = 0, remaining = x.capacity.receipts;
                for (let i = 0; i < controls.length; i++) {
                    const cost = controls[i].command.kind === 'collect' ? 2 : 1;
                    if (count === x.capacity.control || remaining < cost) break;
                    remaining -= cost;
                    count++;
                }
                if (count === 0) throw new RangeError('motion.transition: mailbox cannot fit required scalar control receipts');
                return sendBatch('control', count === controls.length ? controls : controls.slice(0,count));
            }
            if (batch === null) return null;
            const count = Math.min(batch.length, x.capacity.playback);
            if (count === 0) throw new RangeError('motion.transition: mailbox cannot fit a playback command and ACK');
            return sendBatch('playback', count === batch.length ? batch : batch.slice(0,count));
        }
        try {
            return handler(Object.freeze({ready:true, session:x.session, reply:x.reply, capacity:x.capacity, bind,
                playback:commands => submit(commands, true), control:commands => submit(commands, false), transition:observe}));
        } finally { active = false; }
    });
}

function timelineChild(value, where) {
    if (value === null || typeof value !== 'object' || Array.isArray(value)) {
        throw new TypeError(`${where}: expected a timeline node`);
    }
    return Object.freeze({...record(value, null, where)});
}

function timelineChildren(value, where) {
    if (!Array.isArray(value) || Reflect.ownKeys(value).length !== value.length + 1) {
        throw new TypeError(`${where}: expected a dense child list`);
    }
    return Object.freeze(denseArray(value, 0, 65536, where).map((child, i) => timelineChild(child, `${where}[${i}]`)));
}

/** Cold timeline-node constructors lower to the same native wire records as raw definitions. */
function timelineTrack(name, options = {}) {
    if (typeof name !== 'string' || !name.trim()) throw new TypeError('motion.track: invalid track name');
    const o = record(options, ['target', 'priority', 'mode', 'weight'], 'motion.track');
    const node = {kind: 'track', name};
    if (o.target !== undefined) {
        if (typeof o.target !== 'string' || !o.target.trim()) throw new TypeError('motion.track: invalid target name');
        node.target = o.target;
        node.priority = integer(optional(o.priority, 0), 'motion.track.priority', -2147483648, 2147483647);
        node.mode = choice(optional(o.mode, 'replace'), ['replace', 'additive', 'weighted'], 'motion.track.mode');
        node.weight = scalar(optional(o.weight, 1), 'motion.track.weight');
        if (node.weight <= 0 || (node.mode !== 'weighted' && node.weight !== 1)) {
            throw new RangeError('motion.track: invalid blend weight');
        }
    } else if (o.priority !== undefined || o.mode !== undefined || o.weight !== undefined) {
        throw new TypeError('motion.track: blend options require a target');
    }
    return Object.freeze(node);
}

function timelineWait(durationMs) {
    nanos(durationMs, 'motion.wait.durationMs');
    return Object.freeze({kind: 'wait', durationMs});
}

function timelineMarker(id) {
    return Object.freeze({kind: 'marker', id: integer(id, 'motion.marker.id', 0, 2147483647)});
}

function timelineSequence(children) {
    return Object.freeze({kind: 'sequence', children: timelineChildren(children, 'motion.sequence.children')});
}

function timelineParallel(children) {
    return Object.freeze({kind: 'parallel', children: timelineChildren(children, 'motion.parallel.children')});
}

function timelineStagger(intervalMs, children) {
    nanos(intervalMs, 'motion.stagger.intervalMs');
    return Object.freeze({kind: 'stagger', intervalMs,
        children: timelineChildren(children, 'motion.stagger.children')});
}

function timelineAt(offsetMs, child) {
    nanos(offsetMs, 'motion.at.offsetMs');
    return Object.freeze({kind: 'at', offsetMs, child: timelineChild(child, 'motion.at.child')});
}

function timelineRate(numerator, denominator, child) {
    return Object.freeze({kind: 'rate',
        numerator: integer(numerator, 'motion.rate.numerator', 1, 2147483647),
        denominator: integer(denominator, 'motion.rate.denominator', 1, 2147483647),
        child: timelineChild(child, 'motion.rate.child')});
}

function timelineDefinition(targets, root, options = {}) {
    const names = denseArray(targets, 1, 256, 'motion.timeline.targets');
    const seen = new Set();
    names.forEach((name, i) => {
        if (typeof name !== 'string' || !name.trim() || seen.has(name)) {
            throw new TypeError(`motion.timeline.targets[${i}]: invalid or duplicate target name`);
        }
        seen.add(name);
    });
    const o = record(options, ['delayMs', 'iterations', 'direction', 'fill'], 'motion.timeline');
    if (o.delayMs !== undefined) nanos(o.delayMs, 'motion.timeline.delayMs');
    if (o.iterations !== undefined && o.iterations !== 'infinite') {
        integer(o.iterations, 'motion.timeline.iterations', 1, Number.MAX_SAFE_INTEGER);
    }
    if (o.direction !== undefined) {
        choice(o.direction, ['normal', 'reverse', 'alternate', 'alternate-reverse'], 'motion.timeline.direction');
    }
    if (o.fill !== undefined) choice(o.fill, ['none', 'backwards', 'forwards', 'both'], 'motion.timeline.fill');
    return Object.freeze({kind: 'timeline', targets: Object.freeze(names), root: timelineChild(root, 'motion.timeline.root'), ...o});
}

export const motion = Object.freeze({define, transition, transitionGroup, timelineTargets, exchange,
    track: timelineTrack, wait: timelineWait, marker: timelineMarker,
    sequence: timelineSequence, parallel: timelineParallel, stagger: timelineStagger,
    at: timelineAt, rate: timelineRate, timeline: timelineDefinition});
