/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable CPU/GPU struct layout in declaration order, using GLSL std430 byte offsets.
 * A fixed-size layout includes trailing alignment padding; a runtime-sized layout ends
 * at the offset of its unsized final array until an element count is supplied.
 * The builder rejects sizes and offsets that cannot be represented as nonnegative ints.
 */
public final class Std430StructLayout {
    /**
     * Describes one field relative to the containing struct. The builder computes valid
     * byte geometry; callers constructing a member directly must supply consistent offsets,
     * lengths and strides. The record constructor checks only the choice of type.
     *
     * @param name field name
     * @param type primitive, vector or matrix type, or null for a nested struct
     * @param offset byte offset from the start of the containing struct
     * @param arrayLength element count; zero denotes a runtime-sized array, one for a nonarray
     * @param arrayStride byte distance between consecutive elements, including alignment padding
     * @param occupiedBytes byte extent of the field, zero for an unsized array
     * @param array whether the declaration is an array, even if its length is one
     * @param structLayout nested struct layout, or null for a non-struct type
     */
    public record Member(String name,
                         Std430Type type,
                         int offset,
                         int arrayLength,
                         int arrayStride,
                         int occupiedBytes,
                         boolean array,
                         Std430StructLayout structLayout) {
        /** Creates a non-struct member, inferring the array flag from a length greater than one. */
        public Member(String name, Std430Type type, int offset, int arrayLength, int arrayStride, int occupiedBytes) {
            this(name, type, offset, arrayLength, arrayStride, occupiedBytes, arrayLength > 1, null);
        }

        public Member {
            if (type == null && structLayout == null) throw new IllegalArgumentException("Missing std430 member type");
            if (type != null && structLayout != null) throw new IllegalArgumentException("Ambiguous std430 member type");
        }

        /**
         * Resolves a fixed-size member's element offset relative to its containing struct.
         *
         * @param index zero-based element index; only zero is valid for a nonarray
         * @return byte offset of the element
         * @throws IllegalStateException if the member has runtime size
         * @throws IndexOutOfBoundsException if the index is outside the declared length
         * @throws ArithmeticException if the byte offset cannot fit in an int
         */
        public int elementOffset(int index) {
            if (arrayLength == 0) throw new IllegalStateException(name + " requires a runtime array length");
            return checkedElementOffset(index, arrayLength);
        }

        /**
         * Resolves an unsized array element using a caller-supplied length.
         *
         * @param index zero-based element index
         * @param runtimeArrayLength actual number of elements, not a byte count
         * @return byte offset relative to the containing struct
         * @throws IllegalStateException if the member has a fixed length
         * @throws IllegalArgumentException if the supplied length is negative
         * @throws IndexOutOfBoundsException if the index is outside the supplied length
         * @throws ArithmeticException if the byte offset cannot fit in an int
         */
        public int elementOffset(int index, int runtimeArrayLength) {
            if (arrayLength != 0) throw new IllegalStateException(name + " is not a runtime array");
            if (runtimeArrayLength < 0) throw new IllegalArgumentException("runtimeArrayLength");
            return checkedElementOffset(index, runtimeArrayLength);
        }

        private int checkedElementOffset(int index, int length) {
            if (index < 0 || index >= length)
                throw new IndexOutOfBoundsException(name + "[" + index + "] length=" + length);
            return Math.addExact(offset, Math.multiplyExact(index, arrayStride));
        }
    }

    private final List<Member> members;
    private final Map<String, Member> byName;
    private final int alignment;
    private final int size;

    private Std430StructLayout(List<Member> members, int alignment, int size) {
        this.members = List.copyOf(members);
        LinkedHashMap<String, Member> index = new LinkedHashMap<>();
        for (Member member : members) index.put(member.name(), member);
        this.byName = Map.copyOf(index);
        this.alignment = alignment;
        this.size = size;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Returns the immutable list of members in declaration order. */
    public List<Member> members() {
        return members;
    }

    /**
     * Finds a member by its exact, case-sensitive name.
     *
     * @param name declared member name
     * @return the immutable member descriptor
     * @throws IllegalArgumentException if the name is not declared
     * @throws NullPointerException if the name is null
     */
    public Member member(String name) {
        Member member = byName.get(name);
        if (member == null) throw new IllegalArgumentException("Unknown std430 member: " + name);
        return member;
    }

    /** Returns the required base alignment of the struct in bytes. */
    public int alignment() {
        return alignment;
    }

    /** Returns the padded fixed size in bytes, or the offset of the unsized final array. */
    public int size() {
        return size;
    }

    /** Returns whether the last member is an unsized array. */
    public boolean runtimeSized() {
        return !members.isEmpty() && members.getLast().arrayLength() == 0;
    }

    /**
     * Computes the byte extent including the runtime array without extra trailing struct padding.
     *
     * @param runtimeArrayLength nonnegative number of elements
     * @return total byte extent
     * @throws IllegalStateException if the layout has fixed size
     * @throws IllegalArgumentException if the length is negative
     * @throws ArithmeticException if the byte extent exceeds the signed int range
     */
    public int size(int runtimeArrayLength) {
        if (!runtimeSized()) throw new IllegalStateException("Layout has no runtime array");
        if (runtimeArrayLength < 0) throw new IllegalArgumentException("runtimeArrayLength");
        Member tail = members.getLast();
        return Math.addExact(tail.offset(), Math.multiplyExact(tail.arrayStride(), runtimeArrayLength));
    }

    /**
     * Returns the byte stride of a fixed-size struct in an array.
     *
     * @return the already padded fixed size
     * @throws IllegalStateException if the layout has a runtime-sized member
     */
    public int arrayStride() {
        if (runtimeSized()) throw new IllegalStateException("Runtime-sized blocks cannot be array elements");
        return size;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof Std430StructLayout layout
                && alignment == layout.alignment && size == layout.size && members.equals(layout.members);
    }

    @Override
    public int hashCode() {
        int hash = 31 + members.hashCode();
        hash = 31 * hash + alignment;
        return 31 * hash + size;
    }

    /**
     * Accumulates uniquely named fields in declaration order. An unsized array must be
     * the final field, and a nested struct must have fixed size. Not thread-safe.
     * Building takes a snapshot; subsequent additions do not mutate earlier layouts.
     */
    public static final class Builder {
        private final LinkedHashMap<String, MemberSpec> specs = new LinkedHashMap<>();

        /** Adds a single nonarray value; the name must be nonblank and unique. */
        public Builder member(String name, Std430Type type) {
            return add(name, type, null, 1, false);
        }

        /** Adds a fixed-length array with at least one element. */
        public Builder array(String name, Std430Type type, int length) {
            if (length < 1) throw new IllegalArgumentException("length");
            return add(name, type, null, length, true);
        }

        /** Adds an unsized array as the final field. Further additions are rejected. */
        public Builder runtimeArray(String name, Std430Type type) {
            return add(name, type, null, 0, true);
        }

        /** Adds an unsized final array of fixed-size structs. */
        public Builder runtimeStructArray(String name, Std430StructLayout layout) {
            return add(name, null, layout, 0, true);
        }

        /** Adds one nested fixed-size struct, including its trailing padding. */
        public Builder struct(String name, Std430StructLayout layout) {
            return add(name, null, layout, 1, false);
        }

        /** Adds a fixed-length array of fixed-size structs with at least one element. */
        public Builder structArray(String name, Std430StructLayout layout, int length) {
            if (length < 1) throw new IllegalArgumentException("length");
            return add(name, null, layout, length, true);
        }

        private Builder add(String name, Std430Type type, Std430StructLayout nested, int length, boolean array) {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("name");
            if (type == null && nested == null) throw new IllegalArgumentException("type");
            if (nested != null && nested.runtimeSized()) throw new IllegalArgumentException("Nested runtime array");
            if (!specs.isEmpty() && specs.lastEntry().getValue().length == 0)
                throw new IllegalArgumentException("Runtime array must be the last member");
            if (specs.putIfAbsent(name, new MemberSpec(type, nested, length, array)) != null)
                throw new IllegalArgumentException("Duplicate std430 member: " + name);
            return this;
        }

        /**
         * Computes offsets and padding for the current ordered fields without allocating GPU memory.
         *
         * @return an immutable layout snapshot; an empty layout has size zero and alignment one
         * @throws ArithmeticException if a field offset, extent or padded size exceeds the int range
         */
        public Std430StructLayout build() {
            if (specs.isEmpty()) return new Std430StructLayout(List.of(), 1, 0);
            ArrayList<Member> members = new ArrayList<>(specs.size());
            int cursor = 0;
            int structAlignment = 1;
            for (var entry : specs.entrySet()) {
                MemberSpec spec = entry.getValue();
                int alignment = spec.type != null ? spec.type.alignment() : spec.nested.alignment();
                int occupiedSize = spec.type != null ? spec.type.size() : spec.nested.size();
                int stride = Std430Type.align(occupiedSize, alignment);
                int occupied = spec.array ? Math.multiplyExact(stride, spec.length) : occupiedSize;
                cursor = Std430Type.align(cursor, alignment);
                members.add(new Member(entry.getKey(), spec.type, cursor, spec.length, stride, occupied, spec.array, spec.nested));
                cursor = Math.addExact(cursor, occupied);
                structAlignment = Math.max(structAlignment, alignment);
            }
            return new Std430StructLayout(members, structAlignment,
                    specs.lastEntry().getValue().length == 0 ? cursor : Std430Type.align(cursor, structAlignment));
        }

        private record MemberSpec(Std430Type type, Std430StructLayout nested, int length, boolean array) { }
    }
}
