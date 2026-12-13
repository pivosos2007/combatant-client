/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.enums.V8ValueType;
import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.exceptions.JavetTerminatedException;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.interop.converters.JavetObjectConverter;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.V8ValueArrayBuffer;
import com.caoccao.javet.values.reference.V8ValueFunction;
import com.caoccao.javet.values.reference.V8ValueGlobalObject;
import com.caoccao.javet.values.reference.V8ValueTypedArray;
import combatant.client.util.logging.DebugLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * One isolate generation. Calls and disposal must be serialized by the owning lane or runtime.
 * Bound function handles and native buffer views become invalid when this generation closes.
 */
public final class JavetScriptSession implements AutoCloseable {
    private final AutoCloseable owner;
    private final V8Runtime runtime;
    private final V8ValueGlobalObject global;
    private final ArrayList<V8Value> retained = new ArrayList<>();
    private boolean closed;
    private boolean terminated;

    JavetScriptSession(AutoCloseable owner, V8Runtime runtime) throws JavetException {
        this.owner = owner;
        this.runtime = runtime;
        runtime.setConverter(new JavetObjectConverter());
        runtime.setMemorySaverModeEnabled(false);
        runtime.setBatterySaverModeEnabled(false);
        global = runtime.getGlobalObject();
        if (global == null) throw new IllegalStateException("V8 global object unavailable");
    }

    V8Runtime runtime() {
        requireUsable();
        return runtime;
    }

    public boolean isUsable() {
        return !closed && !terminated && !runtime.isClosed();
    }

    boolean globalBoolean(String name) throws JavetException {
        requireUsable();
        try (var guard = runtime.getGuard()) {
            return Boolean.TRUE.equals(global.getBoolean(name));
        } catch (JavetTerminatedException failure) {
            terminated = true;
            throw failure;
        }
    }

    private void requireUsable() {
        if (!isUsable()) throw new IllegalStateException("Script isolate generation is unavailable");
    }

    public void execute(String resourceName, String source) throws JavetException {
        requireUsable();
        try (var guard = runtime.getGuard()) {
            runtime.getExecutor(source).setResourceName(resourceName).executeVoid();
        } catch (JavetTerminatedException failure) {
            terminated = true;
            throw failure;
        }
    }

    public record Source(String resourceName, String code) { }

    public record SourceVersion(long a, long b, long c, long d) { }

    public static SourceVersion sourceVersion(List<Source> sources) {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
        for (Source source : sources) {
            digestString(digest, source.resourceName());
            digestString(digest, source.code());
        }
        ByteBuffer bytes = ByteBuffer.wrap(digest.digest());
        return new SourceVersion(bytes.getLong(), bytes.getLong(), bytes.getLong(), bytes.getLong());
    }

    private static void digestString(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        int length = bytes.length;
        digest.update((byte) (length >>> 24));
        digest.update((byte) (length >>> 16));
        digest.update((byte) (length >>> 8));
        digest.update((byte) length);
        digest.update(bytes);
    }

    public void execute(List<Source> sources) throws JavetException {
        for (Source source : sources) execute(source.resourceName(), source.code());
    }

    public Function function(String name) throws JavetException {
        requireUsable();
        try (var guard = runtime.getGuard()) {
            V8Value value = global.get(name);
            if (!(value instanceof V8ValueFunction function)) {
                if (value != null) value.close();
                throw new IllegalStateException("Missing script function: " + name);
            }
            retained.add(function);
            return new Function(function);
        } catch (JavetTerminatedException failure) {
            terminated = true;
            throw failure;
        }
    }

    /**
     * Returns a bounded view of V8-owned Float64 storage, or null if direct access is unsupported.
     * The script protocol must not transfer, detach or resize the backing buffer while Java uses it.
     */
    public ByteBuffer bindFloat64(String name, int count, boolean writable) throws JavetException {
        requireUsable();
        if (count < 0) throw new IllegalArgumentException("Negative Float64 count");
        int length = Math.multiplyExact(count, Double.BYTES);
        V8ValueArrayBuffer backing = null;
        try (var guard = runtime.getGuard(); V8Value value = global.get(name)) {
            if (!(value instanceof V8ValueTypedArray array)
                    || array.getType() != V8ValueType.Float64Array
                    || array.getLength() != count || array.getByteLength() != length) return null;
            int offset = array.getByteOffset();
            backing = array.getBuffer();
            if (backing == null) return null;
            ByteBuffer bytes = backing.getByteBuffer();
            if (bytes == null || !bytes.isDirect() || (writable && bytes.isReadOnly())
                    || offset < 0 || offset > bytes.limit() - length
                    || bytes.alignmentOffset(offset, Double.BYTES) != 0) return null;
            ByteBuffer view = bytes.slice(offset, length).order(ByteOrder.nativeOrder());
            if (!writable) view = view.asReadOnlyBuffer().order(ByteOrder.nativeOrder());
            retained.add(backing);
            backing = null;
            return view;
        } catch (JavetTerminatedException failure) {
            terminated = true;
            throw failure;
        } catch (JavetException | UnsupportedOperationException failure) {
            DebugLog.warnOnce("javet-native-buffer-" + name,
                    "[Javet] Direct Float64 buffer %s unavailable: %s", name, failure);
            return null;
        } finally {
            if (backing != null) backing.close();
        }
    }

    public final class Function {
        private final V8ValueFunction handle;

        private Function(V8ValueFunction handle) {
            this.handle = handle;
        }

        public Object invoke(Object... arguments) throws JavetException {
            requireUsable();
            try (var guard = runtime.getGuard();
                 V8Value result = handle.call(global, arguments)) {
                return runtime.toObject(result);
            } catch (JavetTerminatedException failure) {
                terminated = true;
                throw failure;
            }
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            for (int i = retained.size() - 1; i >= 0; i--) {
                try {
                    retained.get(i).close();
                } catch (Exception failure) {
                    DebugLog.warn("[Javet] Failed to release script handle: %s", failure);
                }
            }
            if (global != null) {
                try {
                    global.close();
                } catch (Exception failure) {
                    DebugLog.warn("[Javet] Failed to release V8 global object: %s", failure);
                }
            }
        } finally {
            retained.clear();
            JavetRuntimeBootstrap.closeSession(owner, this, runtime);
        }
    }
}
