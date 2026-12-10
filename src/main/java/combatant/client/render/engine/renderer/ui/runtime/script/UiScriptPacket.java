/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

/** Full-context request with result acknowledgment, protocol 1. Packed little-endian values; all lengths are unsigned 32-bit on the wire. */
final class UiScriptPacket implements JavetScriptSession.NativeInput {
    static final int MAGIC = 0x31495543;
    static final int VERSION = 1;
    static final int CONTEXT_SCHEMA = 3; // context plus acknowledged result revision
    static final int HEADER_BYTES = 64;
    static final int MAX_BYTES = JavetScriptSession.MAX_NATIVE_INPUT_BYTES;
    static final int MAX_VALUES = 1_000_000;
    static final int MAX_DEPTH = 64;
    static final int MAX_BIGINT_BITS = 4096;
    static final int MAX_BIGINT_DECIMAL_CHARS = 1235; // includes a possible minus sign
    static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;

    static final int NULL = 0, UNDEFINED = 1, FALSE = 2, TRUE = 3,
            I8 = 4, I16 = 5, I32 = 6, I64 = 7, F32 = 8, F64 = 9,
            STRING = 10, ARRAY = 11, RECORD = 12, BIGINT = 13;
    enum Undefined { VALUE }

    private static final UiScriptRenderContext EMPTY = new UiScriptRenderContext(0, 0, 0, 0, 0, UiProps.EMPTY);
    private UiScriptRenderContext context;
    private Map<String, Object> props;
    private long generation, instance, baseRevision, revision;
    private int size, position, values, bound;
    // Only assigned during a synchronous write to V8-owned storage.
    private ByteBuffer output;

    static boolean safeInteger(long value) {
        return value >= -MAX_SAFE_INTEGER && value <= MAX_SAFE_INTEGER;
    }

    void prepare(UiScriptRenderContext input, long generation, long instance, long revision) {
        prepare(input, generation, instance, 0, revision);
    }

    void prepare(UiScriptRenderContext input, long generation, long instance, long baseRevision, long revision) {
        if (context != null) throw new IllegalStateException("UI packet already prepared");
        if (generation <= 0 || instance <= 0 || baseRevision < 0 || revision <= baseRevision) throw new IllegalArgumentException("Invalid UI packet identity");
        context = input != null ? input : EMPTY;
        this.generation = generation;
        this.instance = instance;
        this.baseRevision = baseRevision;
        this.revision = revision;
        try {
            props = context.props().isDetachedSnapshot() ? context.props().values()
                    : UiScriptSnapshot.capture(context.props().values());
            // Measure before acquiring the native buffer. No temporary encoded heap tree or byte array.
            position = HEADER_BYTES;
            values = 0;
            bound = MAX_BYTES;
            payload();
            size = position;
        } catch (RuntimeException | Error failure) {
            clear();
            throw failure;
        }
    }

    long generation() { return generation; }
    long instance() { return instance; }
    long revision() { return revision; }
    long baseRevision() { return baseRevision; }

    @Override public int size() {
        if (context == null) throw new IllegalStateException("UI packet is not prepared");
        return size;
    }

    @Override public void write(ByteBuffer bytes) {
        if (context == null || output != null) throw new IllegalStateException("Invalid UI packet write");
        if (!bytes.isDirect() || bytes.isReadOnly() || bytes.limit() < size) {
            throw new IllegalArgumentException("UI packet requires writable native storage");
        }
        output = bytes.order(ByteOrder.LITTLE_ENDIAN);
        position = 0;
        values = 0;
        bound = size;
        try {
            // magic:u32, protocol:u16, schema:u16, size:u32, opCount:u32;
            // generation:i64, instance:i64, baseRevision:i64, revision:i64;
            // payloadOffset:u32, payloadSize:u32, reserved:u64.
            i32(MAGIC); i16(VERSION); i16(CONTEXT_SCHEMA); i32(size); i32(1);
            i64(generation); i64(instance); i64(baseRevision); i64(revision);
            i32(HEADER_BYTES); i32(size - HEADER_BYTES); i64(0);
            payload();
            if (position != size) throw new IllegalStateException("UI packet size changed during write");
        } finally {
            output = null;
        }
    }

    void clear() {
        output = null;
        context = null;
        props = null;
        size = 0;
    }

    private void payload() {
        // Context payload fields: frame:i64, time:f64, delta:f64, width:f32, height:f32, props:record.
        i64(context.frame());
        i64(Double.doubleToRawLongBits(context.time()));
        i64(Double.doubleToRawLongBits(context.delta()));
        i32(Float.floatToRawIntBits(context.width()));
        i32(Float.floatToRawIntBits(context.height()));
        value(props, 0);
    }

    private void value(Object v, int depth) {
        if (depth > MAX_DEPTH || ++values > MAX_VALUES) throw new IllegalArgumentException("UI packet value limit exceeded");
        if (v == null) u8(NULL);
        else if (v == Undefined.VALUE) u8(UNDEFINED);
        else if (v instanceof Boolean n) u8(n ? TRUE : FALSE);
        else if (v instanceof Byte n) { u8(I8); u8(n); }
        else if (v instanceof Short n) { u8(I16); i16(n); }
        else if (v instanceof Integer n) { u8(I32); i32(n); }
        else if (v instanceof Long n) { u8(I64); i64(n); }
        else if (v instanceof Float n) { u8(F32); i32(Float.floatToRawIntBits(n)); }
        else if (v instanceof Double n) { u8(F64); i64(Double.doubleToRawLongBits(n)); }
        else if (v instanceof String s) { u8(STRING); string(s); }
        else if (v instanceof Character c) { u8(STRING); i32(1); i16(c); }
        else if (v instanceof BigInteger n) {
            if (n.bitLength() > MAX_BIGINT_BITS) throw new IllegalArgumentException("UI packet BigInt too large");
            u8(BIGINT); string(n.toString());
        } else if (v instanceof Enum<?> n) { u8(STRING); string(n.name()); }
        else if (v instanceof Map<?, ?> map) {
            u8(RECORD); i32(map.size());
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) throw new IllegalArgumentException("UI packet record key must be a string");
                string(key);
                value(entry.getValue(), depth + 1);
            }
        } else if (v instanceof List<?> list) {
            u8(ARRAY); i32(list.size());
            for (Object element : list) value(element, depth + 1);
        } else throw new IllegalArgumentException("Unsupported UI packet value: " + v.getClass().getName());
    }

    private int reserve(int bytes) {
        if (bytes < 0 || bytes > bound - position) throw new IllegalArgumentException("UI packet byte limit exceeded");
        int offset = position;
        position += bytes;
        return offset;
    }

    private void u8(int value) { int p = reserve(1); if (output != null) output.put(p, (byte) value); }
    private void i16(int value) { int p = reserve(2); if (output != null) output.putShort(p, (short) value); }
    private void i32(int value) { int p = reserve(4); if (output != null) output.putInt(p, value); }
    private void i64(long value) { int p = reserve(8); if (output != null) output.putLong(p, value); }

    private void string(String value) {
        int length = value.length();
        i32(length);
        if (length > (bound - position) / Character.BYTES) throw new IllegalArgumentException("UI packet string too large");
        int p = reserve(length * Character.BYTES);
        // UTF-16LE code units preserve even unpaired surrogates without a temporary UTF-8 byte array.
        if (output != null) for (int i = 0; i < length; i++) output.putChar(p + i * Character.BYTES, value.charAt(i));
    }

    // Capture the intrinsics before evaluating any resource module. The retained buffer must
    // never reach an author-replaceable constructor, getter or method.
    static final String INTRINSICS_SOURCE = """
            const NativeDataView = DataView, NativeArray = Array, NativeError = Error;
            const asNumber = Number, asBigInt = BigInt;
            const bindCall = fn => Function.prototype.call.bind(fn);
            const byteLength = bindCall(Object.getOwnPropertyDescriptor(DataView.prototype, 'byteLength').get);
            const getU8 = bindCall(DataView.prototype.getUint8), getI8 = bindCall(DataView.prototype.getInt8);
            const getU16 = bindCall(DataView.prototype.getUint16), getI16 = bindCall(DataView.prototype.getInt16);
            const getU32 = bindCall(DataView.prototype.getUint32), getI32 = bindCall(DataView.prototype.getInt32);
            const getI64 = bindCall(DataView.prototype.getBigInt64), getU64 = bindCall(DataView.prototype.getBigUint64);
            const getF32 = bindCall(DataView.prototype.getFloat32), getF64 = bindCall(DataView.prototype.getFloat64);
            const floor = Math.floor, min = Math.min, fromCharCode = String.fromCharCode, apply = Reflect.apply;
            const hasOwn = Object.hasOwn, define = Object.defineProperty, isArray = Array.isArray;
            """;

    /** Lexical decoder shared by the tracked and untracked wrappers of one prepared instance. */
    static final String DECODER_SOURCE = String.format(java.util.Locale.ROOT, """
            let packetRevision = 0n, acknowledgedResultRevision = 0n;
            function decodeContext(packet) {
              const view = new NativeDataView(packet);
              const capacity = byteLength(view);
              const fail = () => { throw new NativeError('Invalid UI context packet'); };
              if (capacity < %d || capacity > %d) fail();
              const total = getU32(view, 8, true);
              const revision = getI64(view, 40, true), ack = getI64(view, 32, true);
              if (getU32(view, 0, true) !== %d || getU16(view, 4, true) !== %d ||
                  getU16(view, 6, true) !== %d || total < %d || total > capacity ||
                  getU32(view, 12, true) !== 1 || getI64(view, 16, true) !== expectedGeneration ||
                  getI64(view, 24, true) !== expectedInstance || ack < 0n || ack >= revision || ack > packetRevision ||
                  revision <= packetRevision || getU32(view, 48, true) !== %d ||
                  getU32(view, 52, true) !== total - %d || getU64(view, 56, true) !== 0n) fail();
              let p = %d, values = 0;
              function take(n) { if (n < 0 || n > total - p) fail(); const start = p; p += n; return start; }
              function u32() { return getU32(view, take(4), true); }
              function i64() {
                const n = getI64(view, take(8), true);
                return n >= -9007199254740991n && n <= 9007199254740991n ? asNumber(n) : n;
              }
              function str() {
                const n = u32();
                if (n > floor((total - p) / 2)) fail();
                const start = take(n * 2);
                if (n === 0) return '';
                const chars = new NativeArray(min(n, 1024));
                let result = '';
                for (let i = 0; i < n;) {
                  const count = min(chars.length, n - i);
                  for (let j = 0; j < count; j++) chars[j] = getU16(view, start + (i + j) * 2, true);
                  chars.length = count;
                  result += apply(fromCharCode, undefined, chars);
                  i += count;
                }
                return result;
              }
              function read(depth) {
                if (depth > %d || ++values > %d) fail();
                switch (getU8(view, take(1))) {
                  case %d: return null;
                  case %d: return undefined;
                  case %d: return false;
                  case %d: return true;
                  case %d: return getI8(view, take(1));
                  case %d: return getI16(view, take(2), true);
                  case %d: return getI32(view, take(4), true);
                  case %d: return i64();
                  case %d: return getF32(view, take(4), true);
                  case %d: return getF64(view, take(8), true);
                  case %d: return str();
                  case %d: {
                    const count = u32();
                    if (count > total - p || count > %d - values) fail();
                    const result = new NativeArray(count);
                    for (let i = 0; i < count; i++) result[i] = read(depth + 1);
                    return result;
                  }
                  case %d: {
                    const count = u32();
                    if (count > floor((total - p) / 5) || count > %d - values) fail();
                    const result = {};
                    for (let i = 0; i < count; i++) {
                      const key = str();
                      if (hasOwn(result, key)) fail();
                      define(result, key, {value: read(depth + 1), writable: true,
                        enumerable: true, configurable: true});
                    }
                    return result;
                  }
                  case %d: {
                    const digits = str();
                    if (digits.length > %d) fail();
                    return asBigInt(digits);
                  }
                  default: return fail();
                }
              }
              const frame = i64(), time = getF64(view, take(8), true), delta = getF64(view, take(8), true);
              const width = getF32(view, take(4), true), height = getF32(view, take(4), true);
              const props = read(0);
              if (!props || typeof props !== 'object' || isArray(props) || p !== total) fail();
              packetRevision = revision;
              acknowledgedResultRevision = ack;
              return {frame, time, delta, width, height, props};
            }
            """, HEADER_BYTES, MAX_BYTES, MAGIC, VERSION, CONTEXT_SCHEMA, HEADER_BYTES,
            HEADER_BYTES, HEADER_BYTES, HEADER_BYTES, MAX_DEPTH, MAX_VALUES,
            NULL, UNDEFINED, FALSE, TRUE, I8, I16, I32, I64, F32, F64, STRING, ARRAY, MAX_VALUES,
            RECORD, MAX_VALUES, BIGINT, MAX_BIGINT_DECIMAL_CHARS);
}
