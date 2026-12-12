/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/** One detached typed command returned by an explicit lane callback. The response
 * overwrites the private request buffer after decoding. The visual graph codec and
 * its acknowledgement base are unaffected. No borrowed view escapes this method. */
final class UiScriptEditCodec {
    static final int EDIT_MAGIC = 0x31444555; // UED1
    static final int EDIT_VERSION = 3;
    static final int EDIT_HEADER_BYTES = 72;
    // Private response-only tag, not a visual graph or request packet value tag.
    static final int BOOLEAN_GROUP = 0x80;
    private static final int MAX_GROUP_UNITS = UiSettingEditCommand.BooleanGroup.MAX_OPTIONS
            * (UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS + 2);
    private static final int MAX_PAYLOAD_UNITS = Math.max(UiSettingEditCommand.MAX_TEXT_UNITS, MAX_GROUP_UNITS);
    static final int MAX_RESPONSE_BYTES = EDIT_HEADER_BYTES + 2 * MAX_PAYLOAD_UNITS;
    private static final int NONE = 0, BEGIN = 1, PREVIEW = 2, COMMIT = 3, CANCEL = 4, APPLY = 5;

    private UiScriptEditCodec() { }

    static UiSettingEditCommand read(ByteBuffer storage, long generation, long instance, long revision) {
        if (storage == null || storage.limit() < EDIT_HEADER_BYTES || generation <= 0 || instance <= 0 || revision <= 0) {
            throw invalid();
        }
        ByteBuffer bytes = storage.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int total = bytes.getInt(8), units = bytes.getInt(12);
        if (bytes.getInt(0) != EDIT_MAGIC || Short.toUnsignedInt(bytes.getShort(4)) != EDIT_VERSION
                || units < 0 || units > MAX_PAYLOAD_UNITS
                || total != EDIT_HEADER_BYTES + units * 2 || total > bytes.limit()
                || bytes.getLong(16) != generation || bytes.getLong(24) != instance || bytes.getLong(32) != revision) {
            throw invalid();
        }
        int op = Byte.toUnsignedInt(bytes.get(6)), tag = Byte.toUnsignedInt(bytes.get(7));
        long binding = bytes.getLong(40), sequence = bytes.getLong(48), operand = bytes.getLong(56);
        long bits = bytes.getLong(64);
        if (op == NONE) {
            if (binding != 0 || sequence != 0 || operand != 0 || tag != NULL || bits != 0 || units != 0) throw invalid();
            return null;
        }
        if (binding <= 0 || sequence <= 0 || operand < 0 || op != BEGIN && op != APPLY && operand == 0) throw invalid();
        if (op != PREVIEW && op != APPLY && (tag != NULL || units != 0 || bits != 0)) throw invalid();
        return switch (op) {
            case BEGIN -> new UiSettingEditCommand.Begin(binding, sequence, operand);
            case PREVIEW -> new UiSettingEditCommand.Preview(binding, sequence, operand, value(bytes, tag, units, bits));
            case COMMIT -> new UiSettingEditCommand.Commit(binding, sequence, operand);
            case CANCEL -> new UiSettingEditCommand.Cancel(binding, sequence, operand);
            case APPLY -> new UiSettingEditCommand.Apply(binding, sequence, operand, value(bytes, tag, units, bits));
            default -> throw invalid();
        };
    }

    private static UiSettingEditCommand.Value value(ByteBuffer bytes, int tag, int units, long bits) {
        if (tag != STRING && tag != BOOLEAN_GROUP && units != 0) throw invalid();
        return switch (tag) {
            case NULL, FALSE, TRUE -> {
                if (bits != 0) throw invalid();
                yield tag == NULL ? null : new UiSettingEditCommand.Bool(tag == TRUE);
            }
            case I32 -> {
                if (bits >>> 32 != 0) throw invalid();
                yield new UiSettingEditCommand.Int32((int) bits);
            }
            case I64 -> new UiSettingEditCommand.Int64(bits);
            case F32 -> {
                if (bits >>> 32 != 0) throw invalid();
                yield new UiSettingEditCommand.Float32(Float.intBitsToFloat((int) bits));
            }
            case F64 -> new UiSettingEditCommand.Float64(Double.longBitsToDouble(bits));
            case BOOLEAN_GROUP -> group(bytes, units, bits);
            case STRING -> {
                if (bits != 0 || units > UiSettingEditCommand.MAX_TEXT_UNITS) throw invalid();
                char[] chars = new char[units];
                for (int i = 0; i < units; i++) chars[i] = bytes.getChar(EDIT_HEADER_BYTES + 2 * i);
                yield new UiSettingEditCommand.Text(new String(chars));
            }
            default -> throw invalid();
        };
    }

    /** Count lives in the header bits slot; each entry is u16 length, UTF-16 key, u16 boolean.
     * Malformed wire layout is a protocol failure. A structurally valid but blank/duplicate key
     * is an invalid proposal (null preview), which clears any previous draft. */
    private static UiSettingEditCommand.Value group(ByteBuffer bytes, int units, long count) {
        if (count < 0 || count > UiSettingEditCommand.BooleanGroup.MAX_OPTIONS
                || units > MAX_GROUP_UNITS || units < count * 3L) throw invalid();
        int cursor = EDIT_HEADER_BYTES, end = cursor + units * 2;
        var values = new LinkedHashMap<String, Boolean>((int) count);
        boolean valid = true;
        for (int i = 0; i < count; i++) {
            if (end - cursor < 4) throw invalid();
            int length = bytes.getChar(cursor);
            cursor += 2;
            if (length == 0 || length > UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS
                    || end - cursor < 2 * length + 2) throw invalid();
            char[] chars = new char[length];
            for (int j = 0; j < length; j++, cursor += 2) chars[j] = bytes.getChar(cursor);
            int bit = bytes.getChar(cursor);
            cursor += 2;
            if (bit > 1) throw invalid();
            String key = new String(chars);
            if (key.isBlank() || values.putIfAbsent(key, bit == 1) != null) valid = false;
        }
        if (cursor != end) throw invalid();
        return valid ? new UiSettingEditCommand.BooleanGroup(values) : null;
    }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid UI setting edit response"); }

    // Evaluated before authored modules. Each callback has a separate full-context decoder.
    // The author receives only decoded values, never the reusable ArrayBuffer.
    static final String BINDER_SOURCE = """
            const bindSettingEdit = (() => {
              const editU8 = bindCall(DataView.prototype.setUint8), editU16 = bindCall(DataView.prototype.setUint16);
              const editU32 = bindCall(DataView.prototype.setUint32), editI32 = bindCall(DataView.prototype.setInt32);
              const editI64 = bindCall(DataView.prototype.setBigInt64), editF32 = bindCall(DataView.prototype.setFloat32);
              const editF64 = bindCall(DataView.prototype.setFloat64);
              const editChar = bindCall(String.prototype.charCodeAt);
              const EditSet = Set, editHas = bindCall(Set.prototype.has), editAdd = bindCall(Set.prototype.add);
              const editPush = bindCall(Array.prototype.push);
              const safeInteger = Number.isSafeInteger, isInteger = Number.isInteger, EditPromise = Promise;
              const editMaxI64 = 9223372036854775807n, editMinI64 = -9223372036854775808n;
              function exactInteger(n) {
                if (typeof n === 'number' && safeInteger(n)) n = asBigInt(n);
                return typeof n === 'bigint' && n >= editMinI64 && n <= editMaxI64 ? n : null;
              }
              function identity(n, allowZero) {
                const exact = exactInteger(n);
                if (exact === null || exact < (allowZero ? 0n : 1n)) throw new NativeError('Invalid setting edit identity');
                return exact;
              }
              return function(handler, expectedGeneration, expectedInstance) {
            """ + UiScriptPacket.DECODER_SOURCE + String.format(java.util.Locale.ROOT, """
                return function(packet) {
                  const view = new NativeDataView(packet);
                  if (byteLength(view) < %d || getI64(view, 32, true) !== 0n || getI64(view, 56, true) !== 0n) {
                    throw new NativeError('Setting edit requires a full context');
                  }
                  let context;
                  try { context = decodeContext(packet); }
                  finally { inputBase = null; }
                  const revision = packetRevision;
                  const command = apply(handler, undefined, [context]);
                  if (command instanceof EditPromise) return command;
                  let op = 0, binding = 0n, sequence = 0n, operand = 0n;
                  let tag = %d, scalar = null, units = 0;
                  if (command !== null) {
                    if (!isArray(command) || !hasOwn(command, 0)) throw new NativeError('Invalid setting edit command');
                    switch (command[0]) {
                      case 'begin': op = 1; break;
                      case 'preview': op = 2; break;
                      case 'commit': op = 3; break;
                      case 'cancel': op = 4; break;
                      case 'apply': op = 5; break;
                      default: throw new NativeError('Unknown setting edit operation');
                    }
                    const proposal = op === 2 || op === 5;
                    const count = proposal ? 6 : 4;
                    if (command.length !== count) throw new NativeError('Invalid setting edit arity');
                    for (let i = 1; i < count; i++) if (!hasOwn(command, i)) throw new NativeError('Sparse setting edit command');
                    binding = identity(command[1], false);
                    sequence = identity(command[2], false);
                    operand = identity(command[3], op === 1 || op === 5);
                    if (proposal) {
                      const kind = command[4], value = command[5];
                      // A known kind with an invalid proposal becomes null: preview clears
                      // the draft, apply rejects without writing. Unknown kinds are protocol errors.
                      switch (kind) {
                        case 'boolean':
                          if (typeof value === 'boolean') tag = value ? %d : %d;
                          break;
                        case 'i32':
                          if (typeof value === 'number' && isInteger(value) && value >= -2147483648 && value <= 2147483647) {
                            tag = %d; scalar = value;
                          }
                          break;
                        case 'i64':
                          scalar = exactInteger(value);
                          if (scalar !== null) tag = %d;
                          break;
                        case 'f32':
                          if (typeof value === 'number') { tag = %d; scalar = value; }
                          break;
                        case 'f64':
                          if (typeof value === 'number') { tag = %d; scalar = value; }
                          break;
                        case 'text':
                          if (typeof value === 'string' && value.length <= %d) { tag = %d; scalar = value; units = value.length; }
                          break;
                        case 'boolean-group': {
                          // Dense ordered pairs only; never enumerate or serialize arbitrary objects.
                          // Capture each key/value exactly once before writing the private buffer.
                          if (!isArray(value)) break;
                          const count = value.length;
                          if (!isInteger(count) || count < 0 || count > %d) break;
                          const seen = new EditSet(), flat = [];
                          let size = 0, valid = true;
                          for (let i = 0; i < count; i++) {
                            if (!hasOwn(value, i)) { valid = false; break; }
                            const entry = value[i];
                            if (!isArray(entry) || entry.length !== 2 || !hasOwn(entry, 0) || !hasOwn(entry, 1)) {
                              valid = false; break;
                            }
                            const key = entry[0], enabled = entry[1];
                            if (typeof key !== 'string' || key.length === 0 || key.length > %d
                                || typeof enabled !== 'boolean' || editHas(seen, key)) { valid = false; break; }
                            editAdd(seen, key);
                            editPush(flat, key, enabled);
                            size += key.length + 2;
                          }
                          if (valid) { tag = %d; scalar = flat; units = size; }
                          break;
                        }
                        default: throw new NativeError('Unknown setting edit value kind');
                      }
                    }
                  }
                  const total = %d + 2 * units;
                  if (total > byteLength(view)) throw new NativeError('Setting edit response capacity');
                  editU16(view, 4, %d, true);
                  editU8(view, 6, op); editU8(view, 7, tag);
                  editU32(view, 8, total, true); editU32(view, 12, units, true);
                  editI64(view, 16, expectedGeneration, true); editI64(view, 24, expectedInstance, true);
                  editI64(view, 32, revision, true); editI64(view, 40, binding, true);
                  editI64(view, 48, sequence, true); editI64(view, 56, operand, true);
                  editI64(view, 64, 0n, true);
                  switch (tag) {
                    case %d: editI32(view, 64, scalar, true); break;
                    case %d: editI64(view, 64, scalar, true); break;
                    case %d: editF32(view, 64, scalar, true); break;
                    case %d: editF64(view, 64, scalar, true); break;
                    case %d:
                      for (let i = 0; i < units; i++) editU16(view, %d + 2 * i, editChar(scalar, i), true);
                      break;
                    case %d: {
                      editI64(view, 64, asBigInt(scalar.length / 2), true);
                      let offset = %d;
                      for (let i = 0; i < scalar.length; i += 2) {
                        const key = scalar[i];
                        editU16(view, offset, key.length, true); offset += 2;
                        for (let j = 0; j < key.length; j++, offset += 2) editU16(view, offset, editChar(key, j), true);
                        editU16(view, offset, scalar[i + 1] ? 1 : 0, true); offset += 2;
                      }
                      break;
                    }
                  }
                  editU32(view, 0, %d, true);
                  return null;
                };
              };
            })();
            """, MAX_RESPONSE_BYTES, NULL, TRUE, FALSE, I32, I64, F32, F64,
            UiSettingEditCommand.MAX_TEXT_UNITS, STRING,
            UiSettingEditCommand.BooleanGroup.MAX_OPTIONS, UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS, BOOLEAN_GROUP,
            EDIT_HEADER_BYTES, EDIT_VERSION,
            I32, I64, F32, F64, STRING, EDIT_HEADER_BYTES, BOOLEAN_GROUP, EDIT_HEADER_BYTES, EDIT_MAGIC);
}
