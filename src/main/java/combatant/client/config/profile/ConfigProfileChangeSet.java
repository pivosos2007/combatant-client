/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Applies runtime edits to a stored profile without discarding entries or values unavailable in this session. */
final class ConfigProfileChangeSet {
    private ConfigProfileChangeSet() {
    }

    static boolean hasChanges(List<ConfigProfileEntry> baseline, List<ConfigProfileEntry> current) {
        return hasChanges(byOwner(baseline), current);
    }

    static boolean hasChanges(Map<String, ConfigProfileEntry> before, List<ConfigProfileEntry> current) {
        for (ConfigProfileEntry entry : current) {
            ConfigProfileEntry old = before.get(entry.ownerId());
            if (old == null) return true;
            for (Map.Entry<String, Object> value : entry.values().entrySet()) {
                if (!old.values().containsKey(value.getKey())
                        || !valuesEqual(old.values().get(value.getKey()), value.getValue())) return true;
            }
        }
        if (!hasThemeOwner(before)) return false;
        Map<String, ConfigProfileEntry> after = byOwner(current);
        for (String owner : before.keySet()) {
            if (owner.startsWith("theme:") && !after.containsKey(owner)) return true;
        }
        return false;
    }

    static List<ConfigProfileEntry> merge(List<ConfigProfileEntry> stored,
                                          List<ConfigProfileEntry> baseline,
                                          List<ConfigProfileEntry> current) {
        return merge(stored, byOwner(baseline), current);
    }

    static List<ConfigProfileEntry> merge(List<ConfigProfileEntry> stored,
                                          Map<String, ConfigProfileEntry> before,
                                          List<ConfigProfileEntry> current) {
        Map<String, ConfigProfileEntry> updated = byOwner(stored);
        for (ConfigProfileEntry entry : current) {
            ConfigProfileEntry old = before.get(entry.ownerId());
            if (old == null) {
                ConfigProfileEntry saved = updated.get(entry.ownerId());
                if (saved == null) {
                    updated.put(entry.ownerId(), entry);
                } else {
                    Map<String, Object> values = new LinkedHashMap<>(saved.values());
                    values.putAll(entry.values());
                    updated.put(entry.ownerId(), new ConfigProfileEntry(
                            entry.ownerId(), entry.displayName(), values));
                }
                continue;
            }
            Map<String, Object> values = null;
            for (Map.Entry<String, Object> value : entry.values().entrySet()) {
                if (!old.values().containsKey(value.getKey())
                        || !valuesEqual(old.values().get(value.getKey()), value.getValue())) {
                    if (values == null) {
                        ConfigProfileEntry saved = updated.get(entry.ownerId());
                        values = new LinkedHashMap<>(saved == null ? entry.values() : saved.values());
                    }
                    values.put(value.getKey(), value.getValue());
                }
            }
            if (values != null) updated.put(entry.ownerId(), new ConfigProfileEntry(
                    entry.ownerId(), entry.displayName(), values));
        }
        if (hasThemeOwner(before)) {
            Map<String, ConfigProfileEntry> after = byOwner(current);
            for (String owner : before.keySet()) {
                if (owner.startsWith("theme:") && !after.containsKey(owner)) updated.remove(owner);
            }
        }
        return new ArrayList<>(updated.values());
    }

    private static boolean hasThemeOwner(Map<String, ConfigProfileEntry> before) {
        for (String owner : before.keySet()) {
            if (owner.startsWith("theme:")) return true;
        }
        return false;
    }

    static Map<String, ConfigProfileEntry> byOwner(List<ConfigProfileEntry> entries) {
        Map<String, ConfigProfileEntry> map = new LinkedHashMap<>();
        for (ConfigProfileEntry entry : entries) map.put(entry.ownerId(), entry);
        return map;
    }

    static boolean valuesEqual(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof Number na && b instanceof Number nb) {
            return numbersEqual(na, nb);
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            if (la.size() != lb.size()) return false;
            for (int i = 0; i < la.size(); i++) {
                if (!valuesEqual(la.get(i), lb.get(i))) return false;
            }
            return true;
        }
        if (a instanceof Map<?, ?> ma && b instanceof Map<?, ?> mb) {
            if (ma.size() != mb.size()) return false;
            for (Map.Entry<?, ?> entry : ma.entrySet()) {
                Object key = entry.getKey();
                if (!mb.containsKey(key) || !valuesEqual(entry.getValue(), mb.get(key))) {
                    return false;
                }
            }
            return true;
        }
        return Objects.equals(a, b);
    }

    private static boolean numbersEqual(Number a, Number b) {
        if (isIntegral(a) && isIntegral(b)) {
            if (!(a instanceof BigInteger) && !(b instanceof BigInteger)) return a.longValue() == b.longValue();
            return toBigInteger(a).equals(toBigInteger(b));
        }
        // Within a single floating-point type, only NaN needs special handling.
        // Mixed types still use their decimal representations (e.g. 0.1f and 0.1d).
        if (a instanceof Float x && b instanceof Float y) {
            return x.floatValue() == y.floatValue() || (x.isNaN() && y.isNaN());
        }
        if (a instanceof Double x && b instanceof Double y) {
            return x.doubleValue() == y.doubleValue() || (x.isNaN() && y.isNaN());
        }
        boolean aNan = isNaN(a);
        boolean bNan = isNaN(b);
        if (aNan || bNan) return aNan && bNan;
        if (isInfinite(a) || isInfinite(b)) {
            return Double.compare(a.doubleValue(), b.doubleValue()) == 0;
        }
        BigDecimal da = toFiniteBigDecimal(a);
        BigDecimal db = toFiniteBigDecimal(b);
        if (da != null && db != null) {
            return da.compareTo(db) == 0;
        }
        return a.doubleValue() == b.doubleValue();
    }

    private static boolean isIntegral(Number n) {
        return n instanceof Byte || n instanceof Short || n instanceof Integer
                || n instanceof Long || n instanceof BigInteger;
    }

    private static BigInteger toBigInteger(Number n) {
        return n instanceof BigInteger bi ? bi : BigInteger.valueOf(n.longValue());
    }

    private static boolean isNaN(Number n) {
        return (n instanceof Double d && Double.isNaN(d))
                || (n instanceof Float f && Float.isNaN(f));
    }

    private static boolean isInfinite(Number n) {
        return (n instanceof Double d && Double.isInfinite(d))
                || (n instanceof Float f && Float.isInfinite(f));
    }

    private static BigDecimal toFiniteBigDecimal(Number n) {
        if (n instanceof BigDecimal bd) return bd;
        if (isIntegral(n)) return new BigDecimal(toBigInteger(n));
        if (n instanceof Float f) return new BigDecimal(Float.toString(f));
        if (n instanceof Double d) return new BigDecimal(Double.toString(d));
        try {
            return new BigDecimal(n.toString());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
