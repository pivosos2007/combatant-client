/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.ConfigValue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

/**
 * Semantic declaration for an ordered, possibly nested and heterogeneous
 * collection of ordinary settings. Members point at the normal {@link SettingDef}
 * declarations and their existing values; the group owns no duplicated state.
 * Conditions and validation remain typed Java code referring to the sibling
 * members directly.
 */
public final class SettingGroup {

    public sealed interface Member permits SettingMember, GroupMember {
        String id();
    }

    public record SettingMember(String id, SettingDef definition) implements Member {
        public SettingMember {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank group member id");
            Objects.requireNonNull(definition, "definition");
        }
    }

    public record GroupMember(String id, SettingGroup group) implements Member {
        public GroupMember {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank group member id");
            Objects.requireNonNull(group, "group");
        }
    }

    private final String id;
    private final List<Member> members;
    private final List<SettingDef> definitions;
    private final List<ConfigValue<?>> values;

    private SettingGroup(String id, List<Member> members) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank setting group id");
        this.id = id;
        this.members = List.copyOf(members);
        validateIds(this.members, new HashSet<>());
        List<SettingDef> defs = new ArrayList<>();
        List<ConfigValue<?>> vals = new ArrayList<>();
        collect(this, defs, vals);
        this.definitions = List.copyOf(defs);
        this.values = List.copyOf(vals);
    }

    public static SettingGroup of(String id, Member... members) {
        Objects.requireNonNull(members, "members");
        return new SettingGroup(id, List.of(members));
    }

    public static SettingGroup of(String id, List<? extends Member> members) {
        Objects.requireNonNull(members, "members");
        List<Member> copy = new ArrayList<>(members.size());
        for (Member member : members) {
            if (member == null) throw new IllegalArgumentException("Null group member");
            copy.add(member);
        }
        return new SettingGroup(id, copy);
    }

    public static SettingMember setting(SettingDef definition) {
        Objects.requireNonNull(definition, "definition");
        return new SettingMember(definition.id(), definition);
    }

    public static SettingMember setting(String id, SettingDef definition) {
        return new SettingMember(id, definition);
    }

    public static GroupMember group(String id, SettingGroup group) {
        return new GroupMember(id, group);
    }

    public String id() {
        return id;
    }

    public List<Member> members() {
        return members;
    }

    /** Ordinary child declarations in depth-first declaration order. */
    public List<SettingDef> definitions() {
        return definitions;
    }

    /** Ordinary child values in depth-first declaration order. */
    public List<ConfigValue<?>> values() {
        return values;
    }

    /** Binds the group's leaf values to one owner lifetime. */
    public void attachOwner(SettingOwner owner) {
        Objects.requireNonNull(owner, "owner");
        for (ConfigValue<?> value : values) value.attachOwner(owner);
    }

    /**
     * Publishes one group invalidation for each changed child. The listener
     * receives a monotonic group-local revision and reads current child state.
     */
    public AutoCloseable subscribe(LongConsumer listener) {
        Objects.requireNonNull(listener, "listener");
        AtomicLong revision = new AtomicLong();
        List<AutoCloseable> subscriptions = new ArrayList<>(values.size());
        try {
            for (ConfigValue<?> value : values) {
                subscriptions.add(value.subscribe(ignored -> listener.accept(revision.incrementAndGet())));
            }
        } catch (RuntimeException failure) {
            closeAll(subscriptions, failure);
            throw failure;
        }
        AtomicBoolean closed = new AtomicBoolean();
        return () -> {
            if (!closed.compareAndSet(false, true)) return;
            closeAll(subscriptions, null);
        };
    }

    private static void validateIds(List<Member> members, Set<String> seen) {
        for (Member member : members) {
            if (member == null) throw new IllegalArgumentException("Null group member");
            if (!seen.add(member.id())) {
                throw new IllegalArgumentException("Duplicate group member id: " + member.id());
            }
            if (member instanceof GroupMember nested) {
                validateIds(nested.group().members, seen);
            }
        }
    }

    private static void collect(SettingGroup group, List<SettingDef> definitions, List<ConfigValue<?>> values) {
        for (Member member : group.members) {
            if (member instanceof SettingMember setting) {
                definitions.add(setting.definition());
                ConfigValue<?> value = setting.definition().value();
                if (value != null) values.add(value);
            } else if (member instanceof GroupMember nested) {
                nested.group().definitions.forEach(definitions::add);
                values.addAll(nested.group().values);
            }
        }
    }

    private static void closeAll(List<AutoCloseable> subscriptions, RuntimeException primary) {
        for (int i = subscriptions.size() - 1; i >= 0; i--) {
            try {
                subscriptions.get(i).close();
            } catch (Exception closeFailure) {
                if (primary != null) primary.addSuppressed(closeFailure);
                else if (closeFailure instanceof RuntimeException runtime) throw runtime;
            }
        }
    }
}
