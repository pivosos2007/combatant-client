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
import com.caoccao.javet.values.reference.V8Module;
import com.caoccao.javet.values.reference.V8ValueArrayBuffer;
import com.caoccao.javet.values.reference.V8ValueFunction;
import com.caoccao.javet.values.reference.V8ValueGlobalObject;
import com.caoccao.javet.values.reference.V8ValueTypedArray;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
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
    private final ArrayList<V8Module> modules = new ArrayList<>();
    private boolean closed;
    private boolean terminated;
    private Thread codecOwner;
    private boolean nativeCloseConfirmed;
    static final int MAX_NATIVE_INPUT_BYTES = 16 * 1024 * 1024;
    private V8ValueArrayBuffer nativeInput;
    private V8ValueArrayBuffer nativeMemoryControl;
    private final UiScriptV8BackingMemory backingMemory = new UiScriptV8BackingMemory();
    private int nativeInputCapacity;
    private InputState inputState = InputState.FREE;

    interface NativeInput {
        int size();
        void write(ByteBuffer target);
    }

    private enum InputState { FREE, WRITING, PUBLISHED, READING }

    private void ensureNativeInput(int size) throws JavetException {
        if (size <= 0 || size > MAX_NATIVE_INPUT_BYTES) throw new IllegalArgumentException("Native script input size out of bounds");
        // This buffer is only passed to the private decoder with captured intrinsics.
        // Never query an overridable JS byteLength getter on the retained buffer.
        if (nativeInput != null && nativeInputCapacity >= size) return;
        int capacity = Math.max(4096, Integer.highestOneBit(size - 1) << 1);
        V8ValueArrayBuffer replacement = allocateCodecBuffer(capacity, true);
        if (nativeInput != null) {
            try { nativeInput.close(); }
            catch (JavetException failure) {
                try { replacement.close(); } catch (JavetException cleanup) { failure.addSuppressed(cleanup); }
                terminated = true;
                throw failure;
            }
        }
        nativeInput = replacement;
        nativeInputCapacity = capacity;
        backingMemory.inputCapacity(capacity);
    }

    private V8ValueArrayBuffer allocateCodecBuffer(int capacity, boolean input) throws JavetException {
        backingMemory.reserveHost(capacity);
        V8ValueArrayBuffer replacement;
        try {
            replacement = runtime.createV8ValueArrayBuffer(capacity);
            if (replacement == null) throw new IllegalStateException("Cannot allocate V8 codec buffer");
        } catch (JavetException | RuntimeException | Error failure) {
            // Native creation was attempted; retain the charge until isolate destruction.
            backingMemory.hostAllocated(capacity, input, false);
            throw failure;
        }
        backingMemory.hostAllocated(capacity, input, true);
        try {
            ByteBuffer view = replacement.getByteBuffer();
            if (view == null || !view.isDirect() || view.isReadOnly() || view.limit() != capacity) {
                throw new IllegalStateException("V8 codec buffer has no writable direct view");
            }
            return replacement;
        } catch (RuntimeException | Error failure) {
            terminated = true;
            try { replacement.close(); } catch (JavetException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    UiScriptV8BackingMemory.Snapshot backingMemorySnapshot() { return backingMemory.snapshot(); }

    private Object convertResult(V8Value result) throws JavetException {
        if (result instanceof com.caoccao.javet.values.reference.V8ValuePromise promise) {
            promise.markAsHandled();
            throw new IllegalStateException("Asynchronous script results are not supported");
        }
        return runtime.toObject(result);
    }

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
        return !closed && !terminated && !backingMemory.poisoned() && !runtime.isClosed();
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

    V8Module compileModule(String resourceName, String source, byte[] cachedData) throws JavetException {
        requireUsable();
        V8Module module = runtime.getExecutor(source, cachedData).setResourceName(resourceName).compileV8Module();
        if (module == null) throw new IllegalStateException("Failed to compile module: " + resourceName);
        modules.add(module);
        return module;
    }

    void releaseModule(V8Module module) throws JavetException {
        if (closed) return;
        // Javet referrer wrappers can remove the name entry while the owned handle remains live.
        module.close(true);
        modules.remove(module);
    }

    Function retainFunction(V8Value value, String name) throws JavetException {
        requireUsable();
        if (!(value instanceof V8ValueFunction function)) {
            if (value != null) value.close();
            throw new IllegalStateException("Missing script function: " + name);
        }
        retained.add(function);
        return new Function(function);
    }

    public Function function(String name) throws JavetException {
        requireUsable();
        try (var guard = runtime.getGuard()) {
            return retainFunction(global.get(name), name);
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

    public final class Function implements AutoCloseable {
        private final V8ValueFunction handle;
        private boolean released;
        private V8ValueArrayBuffer animationBuffer;
        private int animationCapacity;
        private long animationSessionId;

        private Function(V8ValueFunction handle) {
            this.handle = handle;
        }

        public Object invoke(Object... arguments) throws JavetException {
            requireUsable();
            if (released) throw new IllegalStateException("Script function is released");
            try (var guard = runtime.getGuard();
                 V8Value result = handle.call(global, arguments)) {
                return convertResult(result);
            } catch (JavetTerminatedException failure) {
                terminated = true;
                throw failure;
            }
        }

        /** Invokes only the private bound edit callback. Its full-context request and
         * bounded response share the already admitted native input backing. */
        UiSettingEditCommand invokeSettingEdit(UiScriptPacket input) throws JavetException {
            requireUsable();
            if (released || inputState != InputState.FREE || input.baseRevision() != 0) {
                throw new IllegalStateException("Setting edit input is busy, retained or released");
            }
            if (codecOwner == null) codecOwner = Thread.currentThread();
            else if (codecOwner != Thread.currentThread()) throw new IllegalStateException("UI codec accessed outside its lane");
            inputState = InputState.WRITING;
            try (var guard = runtime.getGuard()) {
                int size = Math.max(input.size(), UiScriptEditCodec.MAX_RESPONSE_BYTES);
                ensureNativeInput(size);
                ByteBuffer bytes = nativeInput.getByteBuffer();
                if (bytes == null || !bytes.isDirect() || bytes.isReadOnly()
                        || bytes.limit() != nativeInputCapacity || bytes.limit() < size) {
                    throw new IllegalStateException("V8 native input has no writable direct view");
                }
                input.write(bytes);
                inputState = InputState.READING;
                try (V8Value result = handle.callExtended(global, true, nativeInput)) {
                    if (result instanceof com.caoccao.javet.values.reference.V8ValuePromise promise) {
                        promise.markAsHandled();
                        throw new IllegalStateException("Asynchronous setting edits are not supported");
                    }
                    return UiScriptEditCodec.read(bytes, input.generation(), input.instance(), input.revision());
                }
            } catch (JavetTerminatedException failure) {
                terminated = true;
                throw failure;
            } finally {
                inputState = InputState.FREE;
            }
        }

        /** Request, allocation control and result views are private to the codec and bound to this guard. */
        UiScriptRenderResult invokeNative(UiScriptPacket input, UiScriptResultPacket output,
                                          UiScriptResultPacket.Templates templates, boolean tracked)
                throws JavetException {
            requireUsable();
            if (released || inputState != InputState.FREE) throw new IllegalStateException("Native script input is busy or released");
            if (codecOwner == null) codecOwner = Thread.currentThread();
            else if (codecOwner != Thread.currentThread()) throw new IllegalStateException("UI codec accessed outside its lane");
            inputState = InputState.WRITING;
            try (var guard = runtime.getGuard()) {
                int size = input.size();
                ensureNativeInput(size);
                if (nativeMemoryControl == null) {
                    nativeMemoryControl = allocateCodecBuffer(UiScriptV8BackingMemory.CONTROL_BYTES, false);
                }
                ByteBuffer control = nativeMemoryControl.getByteBuffer();
                ByteBuffer bytes = nativeInput.getByteBuffer();
                if (bytes == null || !bytes.isDirect() || bytes.isReadOnly() || bytes.limit() != nativeInputCapacity || bytes.limit() < size) {
                    throw new IllegalStateException("V8 native input has no writable direct view");
                }
                input.write(bytes);
                inputState = InputState.PUBLISHED;
                inputState = InputState.READING;
                backingMemory.begin(control);
                try (V8Value result = handle.callExtended(global, true, nativeInput, nativeMemoryControl)) {
                    backingMemory.finish(control);
                    if (result instanceof com.caoccao.javet.values.reference.V8ValuePromise promise) {
                        promise.markAsHandled();
                        throw new IllegalStateException("Asynchronous script results are not supported");
                    }
                    if (!(result instanceof V8ValueArrayBuffer buffer)) {
                        throw new UiScriptResultPacket.DecodeFailure("Missing native UI result buffer");
                    }
                    ByteBuffer resultBytes = buffer.getByteBuffer();
                    if (resultBytes != null) backingMemory.verifyResultCapacity(resultBytes.limit());
                    return output.read(resultBytes, input.generation(), input.instance(), input.baseRevision(), input.revision(), templates, tracked);
                } catch (JavetException | RuntimeException | Error failure) {
                    if (failure instanceof JavetTerminatedException) terminated = true;
                    try { backingMemory.finish(control); }
                    catch (RuntimeException | Error settlementFailure) {
                        settlementFailure.addSuppressed(failure);
                        throw settlementFailure;
                    }
                    throw failure;
                }
            } catch (JavetTerminatedException failure) {
                terminated = true;
                throw failure;
            } finally {
                inputState = InputState.FREE;
            }
        }

        /** Dedicated, admitted backing for this prepared function; never expose the render codec. */
        void invokeAnimationExchange(UiScriptAnimationExchange exchange) throws JavetException {
            requireUsable();
            if (released || inputState != InputState.FREE)
                throw new IllegalStateException("Animation script exchange busy or released");
            if (codecOwner != Thread.currentThread()) throw new IllegalStateException("UI codec accessed outside its lane");
            inputState = InputState.READING;
            try (var guard = runtime.getGuard()) {
                int capacity = exchange.capacity();
                if (animationBuffer == null || animationCapacity != capacity) {
                    var replacement = allocateCodecBuffer(capacity, true);
                    if (animationBuffer != null) {
                        try { animationBuffer.close(); }
                        catch (JavetException failure) {
                            try { replacement.close(); } catch (JavetException cleanup) { failure.addSuppressed(cleanup); }
                            terminated = true;
                            throw failure;
                        }
                    }
                    animationBuffer = replacement;
                    animationCapacity = capacity;
                    animationSessionId = 0;
                }
                ByteBuffer bytes = animationBuffer.getByteBuffer();
                if (bytes == null || !bytes.isDirect() || bytes.isReadOnly() || bytes.limit() != capacity)
                    throw new IllegalStateException("Invalid animation ArrayBuffer backing");
                if (animationSessionId != exchange.sessionId()) {
                    int i = 0;
                    for (; i <= capacity - Long.BYTES; i += Long.BYTES) bytes.putLong(i, 0L);
                    for (; i < capacity; i++) bytes.put(i, (byte) 0);
                    animationSessionId = exchange.sessionId();
                }
                if (!exchange.prepare(bytes)) return;
                try (V8Value result = handle.callExtended(global, true, animationBuffer)) {
                    if (result instanceof com.caoccao.javet.values.reference.V8ValuePromise promise) {
                        promise.markAsHandled();
                        throw new IllegalStateException("Asynchronous animation exchange is not supported");
                    }
                    // Script may detach/resize the buffer. Do not use the pre-call borrowed view.
                    ByteBuffer after = animationBuffer.getByteBuffer();
                    if (after == null || !after.isDirect() || after.isReadOnly() || after.limit() != capacity)
                        throw new IllegalStateException("Animation ArrayBuffer was detached or resized");
                    exchange.finish(after);
                }
            } catch (JavetTerminatedException failure) {
                terminated = true;
                throw failure;
            } finally {
                inputState = InputState.FREE;
            }
        }

        @Override public void close() {
            if (released) return;
            released = true;
            retained.remove(handle);
            if (animationBuffer != null) {
                if (!closed) {
                    try { animationBuffer.close(); }
                    catch (JavetException failure) { DebugLog.warn("[Javet] Failed to release animation buffer: %s", failure); }
                }
                animationBuffer = null;
                animationCapacity = 0;
                animationSessionId = 0;
            }
            if (!closed) {
                try { handle.close(); }
                catch (JavetException failure) { DebugLog.warn("[Javet] Failed to release function: %s", failure); }
            }
        }
    }

    @Override
    public void close() {
        if (codecOwner != null && codecOwner != Thread.currentThread()) {
            throw new IllegalStateException("UI codec closed outside its lane");
        }
        if (closed) {
            finishIsolateClose();
            return;
        }
        if (inputState != InputState.FREE) throw new IllegalStateException("UI codec invocation is active");
        closed = true;
        try {
            if (nativeMemoryControl != null) {
                try { nativeMemoryControl.close(); }
                catch (Exception failure) { DebugLog.warn("[Javet] Failed to release codec control: %s", failure); }
                finally { nativeMemoryControl = null; }
            }
            if (nativeInput != null) {
                try { nativeInput.close(); }
                catch (Exception failure) { DebugLog.warn("[Javet] Failed to release native script input: %s", failure); }
                finally { nativeInput = null; nativeInputCapacity = 0; }
            }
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
            try {
                runtime.setV8ModuleResolver(null);
                for (int i = modules.size() - 1; i >= 0; i--) {
                    try {
                        modules.get(i).close(true);
                    } catch (Exception failure) {
                        DebugLog.warn("[Javet] Failed to release module: %s", failure);
                    }
                }
            } finally {
                modules.clear();
                finishIsolateClose();
            }
        }
    }

    private void finishIsolateClose() {
        if (!nativeCloseConfirmed && JavetRuntimeBootstrap.closeSession(owner, this, runtime)) {
            nativeCloseConfirmed = true;
            backingMemory.isolateClosed();
        }
    }
}
