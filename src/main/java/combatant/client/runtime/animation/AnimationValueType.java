/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation;

/** Logical value layout for common animation definitions; enum ordinals are not wire identifiers. */
public enum AnimationValueType {
    FLOAT(1, Storage.FLOAT32, 1),
    DOUBLE(2, Storage.FLOAT64, 1),
    VECTOR2(3, Storage.FLOAT32, 2),
    VECTOR3(4, Storage.FLOAT32, 3),
    VECTOR4(5, Storage.FLOAT32, 4),
    ANGLE_RADIANS(6, Storage.FLOAT64, 1),
    ARGB8(7, Storage.INT32, 1),
    QUATERNION(8, Storage.FLOAT32, 4);

    public enum Storage { FLOAT32, FLOAT64, INT32 }

    private static final AnimationValueType[] BY_ID = new AnimationValueType[9];

    static {
        for (AnimationValueType type : values()) {
            if (BY_ID[type.id] != null) throw new ExceptionInInitializerError("Duplicate value type id");
            BY_ID[type.id] = type;
        }
    }

    private final int id;
    private final Storage storage;
    private final int lanes;

    AnimationValueType(int id, Storage storage, int lanes) {
        this.id = id;
        this.storage = storage;
        this.lanes = lanes;
    }

    public int id() { return id; }

    public static AnimationValueType fromId(int id) {
        if (id <= 0 || id >= BY_ID.length || BY_ID[id] == null) {
            throw new IllegalArgumentException("Unknown animation value type: " + id);
        }
        return BY_ID[id];
    }

    public Storage storage() { return storage; }
    public int lanes() { return lanes; }
}
