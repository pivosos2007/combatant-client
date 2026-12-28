/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.*;
import de.marhali.json5.*;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.runtime.time.MonotonicClock;
import net.minecraft.client.Minecraft;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.SettingFailure;
import combatant.client.runtime.error.FailureBoundary;

import combatant.client.config.subsystem.ConfigSubsystem;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModulePersistence;
import combatant.client.util.logging.DebugLog;

import combatant.client.config.persist.AtomicFileStore;
import combatant.client.config.persist.ConfigDocument;
import combatant.client.config.persist.ConfigWriteScheduler;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public enum ConfigSerializer {
    ;

    private static Path configDir() {
        return ConfigPaths.root();
    }
    private static final long SAVE_DEBOUNCE_MS = 220L;
    private static final long CAPTURE_QUIET_NANOS = TimeUnit.MILLISECONDS.toNanos(SAVE_DEBOUNCE_MS);
    private static final long CAPTURE_MAX_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final Object CAPTURE_LOCK = new Object();
    private static final Map<Path, DirtyCapture> dirty = new LinkedHashMap<>();
    private static volatile boolean hasDirtyCaptures;
    private static final ConfigWriteScheduler SCHEDULER =
            new ConfigWriteScheduler(SAVE_DEBOUNCE_MS, ConfigWriteScheduler.fileSink());
    private static final Json5 JSON5 = newJson5();
    private static final Json5 WRITE_JSON5 = newJson5();

    private static Json5 newJson5() {
        return Json5.builder(builder -> builder.trailingComma().indentFactor(2).quoteSingle().build());
    }

    private record DirtyCapture(ConfigObject object, long firstDirty, long due) { }

    // Gson serializer for modules (strict JSON)
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    //   Bulk load / save helpers

    @SuppressWarnings("unused")
    public static void loadAll() {
        List<String> classNames;
        try {
            classNames = CombatantIndex.classNames(CombatantIndex.Kind.CONFIG, "combatant.client");
        } catch (Exception e) {
            DebugLog.error("ConfigSerializer.loadAll failed", e);
            return;
        }
        for (String className : classNames) {
            try {
                Class<?> cls = Class.forName(className, false, ConfigSerializer.class.getClassLoader());
                ConfigObject inst = singletonConfigObjectFor(cls);
                if (inst != null && !(inst instanceof ConfigAggregate)) {
                    load(inst);
                }
            } catch (Exception e) {
                DebugLog.error("ConfigSerializer.loadAll failed for %s", e, className);
            }
        }
    }

    public static void saveAll() {
        List<String> classNames;
        try {
            classNames = CombatantIndex.classNames(CombatantIndex.Kind.CONFIG, "combatant.client");
        } catch (Exception e) {
            DebugLog.error("ConfigSerializer.saveAll failed", e);
            return;
        }
        for (String className : classNames) {
            try {
                Class<?> cls = Class.forName(className, false, ConfigSerializer.class.getClassLoader());
                ConfigObject inst = singletonConfigObjectFor(cls);
                if (inst != null && !(inst instanceof ConfigAggregate)) {
                    save(inst);
                }
            } catch (Exception e) {
                DebugLog.error("ConfigSerializer.saveAll failed for %s", e, className);
            }
        }
    }

    private static ConfigObject singletonConfigObjectFor(Class<?> cls) throws IllegalAccessException {
        if (cls == null) return null;

        for (Field field : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) continue;
            if (!ConfigObject.class.isAssignableFrom(field.getType())) continue;

            field.setAccessible(true);
            Object value = field.get(null);
            if (value instanceof ConfigObject configObject) {
                return configObject;
            }
        }

        return null;
    }


    public static void save(ConfigObject obj) {
        if (obj == null || obj instanceof TransientConfigObject) return;
        if (obj instanceof ConfigAggregate aggregate) {
            for (ConfigObject child : aggregate.configChildren()) save(child);
            return;
        }
        saveNow(obj);
    }

    public static void requestSave(ConfigObject obj) {
        if (obj == null || obj instanceof TransientConfigObject) return;
        if (obj instanceof ConfigAggregate aggregate) {
            for (ConfigObject child : aggregate.configChildren()) requestSave(child);
            return;
        }
        Path path = fileOf(obj);
        synchronized (CAPTURE_LOCK) {
            long now = MonotonicClock.nowNanos();
            DirtyCapture old = dirty.get(path);
            long first = old == null ? now : old.firstDirty();
            long delay = Math.min(CAPTURE_QUIET_NANOS,
                    MonotonicClock.remainingNanos(now, first + CAPTURE_MAX_NANOS));
            dirty.put(path, new DirtyCapture(obj, first, now + delay));
            hasDirtyCaptures = true;
        }
    }

    /** Called on the client owner thread, including ticks without an active world. */
    public static void captureDue() {
        capturePending(false);
    }

    private static void capturePending(boolean force) {
        if (!hasDirtyCaptures) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread())
            throw new IllegalStateException("Config snapshot requires the client owner thread");
        Map<Path, DirtyCapture> batch = null;
        synchronized (CAPTURE_LOCK) {
            long now = MonotonicClock.nowNanos();
            for (var entry : dirty.entrySet()) {
                if (force || MonotonicClock.reached(now, entry.getValue().due())) {
                    if (batch == null) batch = new LinkedHashMap<>();
                    batch.put(entry.getKey(), entry.getValue());
                }
            }
        }
        if (batch == null) return;
        for (var entry : batch.entrySet()) {
            Path path = entry.getKey();
            DirtyCapture capture = entry.getValue();
            synchronized (CAPTURE_LOCK) {
                if (dirty.get(path) != capture) continue;
            }
            PendingWrite write = buildWrite(capture.object());
            synchronized (CAPTURE_LOCK) {
                if (dirty.get(path) != capture) continue;
                if (write == null || !path.equals(write.path())) {
                    long now = MonotonicClock.nowNanos();
                    dirty.put(path, new DirtyCapture(capture.object(), now, now + TimeUnit.SECONDS.toNanos(2)));
                    continue;
                }
                SCHEDULER.scheduleReady(write.path(), write.document());
                dirty.remove(path);
                hasDirtyCaptures = !dirty.isEmpty();
            }
        }
    }

    public static void load(ConfigObject obj) {
        if (obj == null || obj instanceof TransientConfigObject) return;
        if (obj instanceof ConfigAggregate aggregate) {
            for (ConfigObject child : aggregate.configChildren()) load(child);
            return;
        }
        if (isModule(obj)) {
            loadModule(obj);
        } else if (isJsonConfig(obj)) {
            loadJson(obj);
        } else {
            loadJson5(obj);
        }
    }

    private static boolean isModule(ConfigObject obj) {
        return obj instanceof Module;
    }

    private static boolean isJsonConfig(ConfigObject obj) {
        return obj instanceof JsonConfigObject;
    }

    private static String configNameOf(ConfigObject obj) {
        String name = null;
        if (obj instanceof ConfigNameProvider provider) {
            name = provider.getConfigName();
        }
        if (name == null || name.isBlank()) {
            name = obj.getClass().getSimpleName();
        }
        return sanitizeConfigName(name);
    }

    static String sanitizeConfigName(String name) {
        if (name == null) return "config";
        String base = name.trim().toLowerCase(Locale.ROOT);
        if (base.isEmpty()) return "config";
        StringBuilder out = new StringBuilder(base.length());
        for (int i = 0; i < base.length(); i++) {
            char c = base.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                out.append(c);
            } else if (c == '.') {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != '.') {
                    out.append('.');
                }
            } else {
                out.append('_');
            }
        }
        int end = out.length();
        while (end > 0 && out.charAt(end - 1) == '.') {
            end--;
        }
        int start = 0;
        while (start < end && out.charAt(start) == '.') {
            start++;
        }
        String sanitized = start < end ? out.substring(start, end) : "";
        if (sanitized.isEmpty()) return "config";
        int dot = sanitized.indexOf('.');
        String stem = dot >= 0 ? sanitized.substring(0, dot) : sanitized;
        if (isWindowsReservedDevice(stem)) {
            sanitized = "_" + sanitized;
        }
        return sanitized;
    }

    private static boolean isWindowsReservedDevice(String stem) {
        return switch (stem) {
            case "con", "prn", "aux", "nul",
                 "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
                 "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9" -> true;
            default -> false;
        };
    }

    private static Path namedJsonFile(String configName) {
        return configDir().resolve(sanitizeConfigName(configName) + ".json");
    }

    private static Path namedJson5File(String configName) {
        return configDir().resolve(sanitizeConfigName(configName) + ".json5");
    }

    private static ConfigSubsystem subsystemOf(ConfigObject obj) {
        return obj == null ? null : obj.getClass().getAnnotation(ConfigSubsystem.class);
    }

    private static Path subsystemFile(ConfigObject obj, String extension) {
        ConfigSubsystem subsystem = subsystemOf(obj);
        if (subsystem == null) return null;
        return ConfigPaths.subsystemFile(subsystem.value(), extension);
    }

    private static Path moduleFile(ConfigObject obj) {
        String category = "uncategorized";
        if (obj instanceof Module module && module.getCategory() != null) {
            category = sanitizeConfigName(module.getCategory().name());
        }
        return configDir().resolve("modules")
                .resolve(category)
                .resolve(configNameOf(obj) + ".json");
    }

    private static Path jsonFile(ConfigObject obj) {
        Path subsystem = subsystemFile(obj, ".json");
        if (subsystem != null) return subsystem;
        if (obj instanceof ConfigPathProvider pathProvider) {
            String subdirectory = pathProvider.configSubdirectory();
            if (subdirectory != null && !subdirectory.isBlank()) {
                return configDir()
                        .resolve(sanitizeConfigSubdirectory(subdirectory))
                        .resolve(configNameOf(obj) + ".json");
            }
        }
        return namedJsonFile(configNameOf(obj));
    }

    private static Path sanitizeConfigSubdirectory(String subdirectory) {
        Path out = Path.of("");
        for (String segment : subdirectory.replace('\\', '/').split("/+")) {
            if (segment == null || segment.isBlank()) continue;
            out = out.resolve(sanitizeConfigName(segment));
        }
        return out;
    }

    private static Path utilFile(ConfigObject obj) {
        if (isJsonConfig(obj)) return jsonFile(obj);
        Path subsystem = subsystemFile(obj, ".json5");
        return subsystem != null ? subsystem : namedJson5File(configNameOf(obj));
    }

    private static Path fileOf(ConfigObject obj) {
        return isModule(obj) ? moduleFile(obj) : utilFile(obj);
    }


    private static PendingWrite buildModuleWrite(ConfigObject obj) {
        try {
            JsonObject root = new JsonObject();
            for (ConfigValue<?> v : obj.getConfigValues()) {
                root.add(v.getName(), toJsonElement(v.toJson()));
            }

            Path out = moduleFile(obj);
            return new PendingWrite(out, ConfigDocument.json(GSON, root, retiredKeys(obj)));
        } catch (Exception e) {
            DebugLog.error("Failed to serialize config %s", e, fileOf(obj).toAbsolutePath());
            return null;
        }
    }

    private static void loadModule(ConfigObject obj) {
        Path path = moduleFile(obj);
        JsonObject root = readJsonObject(path);
        if (root == null) {
            DebugLog.config("Config defaults created: %s", path.toAbsolutePath());
            save(obj);
            return;
        }

        DebugLog.config("Config loading: %s", path.toAbsolutePath());

        Module module = (Module) obj;

        boolean usedLegacyAlias = false;
        boolean usedLegacyMigration = false;
        boolean rejected = false;
        JsonElement legacySettings = root.get("settings");
        if (legacySettings != null) {
            ModulePersistence.LegacySettingsResult legacyOutcome =
                    ModulePersistence.applyLegacySettings(module, unwrapJsonElement(legacySettings));
            usedLegacyMigration = legacyOutcome.migrated();
            rejected = legacyOutcome.rejected();
        }

        for (ConfigValue<?> v : obj.getConfigValues()) {
            JsonLookup lookup = findJsonElement(obj, root, v.getName());
            if (lookup.element() != null) {
                boolean ok = applyJsonValue(obj, v, unwrapJsonElement(lookup.element()), path);
                rejected |= !ok;
                if (ok && lookup.alias()) usedLegacyAlias = true;
            } else if (v instanceof FlagSetValue<?> group) {
                LoadResult migrated = group.loadLegacy(key -> unwrapJsonElement(root.get(key)));
                if (migrated.status() != LoadResult.Status.IGNORED) {
                    boolean ok = migrated.status() != LoadResult.Status.INVALID
                            && migrated.status() != LoadResult.Status.FAILED;
                    if (!ok) {
                        DebugLog.config("Rejected legacy grouped value %s#%s from %s: %s",
                                obj.getClass().getSimpleName(), v.getName(),
                                path == null ? "<memory>" : path.toAbsolutePath(), migrated.reason());
                    }
                    rejected |= !ok;
                    if (ok) usedLegacyAlias = true;
                }
            }
        }

        if ((usedLegacyAlias || usedLegacyMigration) && !rejected) {
            requestSave(obj);
        }
    }


    private static PendingWrite buildJsonWrite(ConfigObject obj) {
        try {
            JsonObject root = new JsonObject();
            for (ConfigValue<?> v : obj.getConfigValues()) {
                root.add(v.getName(), toJsonElement(v.toJson()));
            }

            Path out = jsonFile(obj);
            return new PendingWrite(out, ConfigDocument.json(GSON, root, retiredKeys(obj)));
        } catch (Exception e) {
            DebugLog.error("Failed to serialize config %s", e, fileOf(obj).toAbsolutePath());
            return null;
        }
    }

    private static void loadJson(ConfigObject obj) {
        try {
            Path path = jsonFile(obj);
            boolean targetPresent = Files.exists(path) || Files.exists(AtomicFileStore.backupOf(path));
            JsonObject root = readJsonObject(path);
            if (root == null) {
                if (!targetPresent && loadLegacySubsystem(obj)) {
                    DebugLog.config("Config migrated to subsystem: %s", path.toAbsolutePath());
                    save(obj);
                    return;
                }
                DebugLog.config("Config defaults created: %s", path.toAbsolutePath());
                save(obj);
                return;
            }

            DebugLog.config("Config loading: %s", path.toAbsolutePath());

            ApplyOutcome outcome = applyJsonObjectOutcome(obj, root, path);
            if (outcome.shouldScheduleSave()) {
                requestSave(obj);
            }

        } catch (Exception e) {
            DebugLog.error("Failed to load config %s", e, fileOf(obj).toAbsolutePath());
        }
    }


    private static PendingWrite buildJson5Write(ConfigObject obj) {
        try {
            Json5Object root = new Json5Object();

            for (ConfigValue<?> v : obj.getConfigValues()) {
                Object raw = v.toJson();
                root.add(v.getName(), toJson5Element(raw));
            }

            Path out = utilFile(obj);
            return new PendingWrite(out, ConfigDocument.json5(WRITE_JSON5, root, retiredKeys(obj)));
        } catch (Exception e) {
            DebugLog.error("Failed to serialize config %s", e, fileOf(obj).toAbsolutePath());
            return null;
        }
    }

    private static void loadJson5(ConfigObject obj) {
        try {
            Path path = utilFile(obj);
            boolean targetPresent = Files.exists(path) || Files.exists(AtomicFileStore.backupOf(path));
            Json5Object root = readJson5Object(path);
            if (root == null) {
                if (!targetPresent && loadLegacySubsystem(obj)) {
                    DebugLog.config("Config migrated to subsystem: %s", path.toAbsolutePath());
                    save(obj);
                    return;
                }
                DebugLog.config("Config defaults created: %s", path.toAbsolutePath());
                save(obj);
                return;
            }

            DebugLog.config("Config loading: %s", path.toAbsolutePath());

            Map<String, Json5Element> map = root.asMap();

            ApplyOutcome outcome = applyJson5MapOutcome(obj, map, path);

            if (outcome.shouldScheduleSave()) {
                requestSave(obj);
            }

        } catch (Exception e) {
            DebugLog.error("Failed to load config %s", e, fileOf(obj).toAbsolutePath());
        }
    }


    private static boolean loadLegacySubsystem(ConfigObject obj) {
        ConfigSubsystem subsystem = subsystemOf(obj);
        if (subsystem == null) return false;

        for (String legacyName : subsystem.legacyNames()) {
            if (legacyName == null || legacyName.isBlank()) continue;
            String sanitized = sanitizeConfigName(legacyName);

            Path json = namedJsonFile(sanitized);
            if (Files.exists(json) && loadLegacyJson(obj, json)) return true;

            Path json5 = namedJson5File(sanitized);
            if (Files.exists(json5) && loadLegacyJson5(obj, json5)) return true;
        }
        for (String legacyPath : subsystem.legacySubsystems()) {
            if (legacyPath == null || legacyPath.isBlank()) continue;

            Path json = ConfigPaths.subsystemFile(legacyPath, ".json");
            if (Files.exists(json) && loadLegacyJson(obj, json)) return true;

            Path json5 = ConfigPaths.subsystemFile(legacyPath, ".json5");
            if (Files.exists(json5) && loadLegacyJson5(obj, json5)) return true;
        }
        return false;
    }

    private static boolean loadLegacyJson(ConfigObject obj, Path path) {
        try {
            JsonElement parsed = GSON.fromJson(Files.readString(path), JsonElement.class);
            if (!(parsed instanceof JsonObject root)) return false;

            boolean loaded = false;
            for (ConfigValue<?> value : obj.getConfigValues()) {
                JsonLookup lookup = findJsonElement(obj, root, value.getName());
                if (lookup.element() == null) continue;
                if (applyJsonValue(obj, value, unwrapJsonElement(lookup.element()), path)) {
                    loaded = true;
                }
            }
            if (loaded) DebugLog.config("Config legacy source loaded: %s", path.toAbsolutePath());
            return loaded;
        } catch (Exception e) {
            DebugLog.error("Failed to migrate legacy config %s", e, path.toAbsolutePath());
            return false;
        }
    }

    private static boolean loadLegacyJson5(ConfigObject obj, Path path) {
        try {
            Json5Element parsed = JSON5.parse(Files.readString(path));
            if (!(parsed instanceof Json5Object root)) return false;

            Map<String, Json5Element> map = root.asMap();
            boolean loaded = false;
            for (ConfigValue<?> value : obj.getConfigValues()) {
                Json5Lookup lookup = findJson5Element(obj, map, value.getName());
                if (lookup.element() == null) continue;
                if (applyJsonValue(obj, value, unwrapJson5(lookup.element()), path)) {
                    loaded = true;
                }
            }
            if (loaded) DebugLog.config("Config legacy source loaded: %s", path.toAbsolutePath());
            return loaded;
        } catch (Exception e) {
            DebugLog.error("Failed to migrate legacy config %s", e, path.toAbsolutePath());
            return false;
        }
    }


    private static JsonLookup findJsonElement(ConfigObject obj, JsonObject root, String valueName) {
        if (root == null || valueName == null) return JsonLookup.missing();
        JsonElement direct = root.get(valueName);
        if (direct != null && !direct.isJsonNull()) {
            return new JsonLookup(direct, false);
        }
        if (obj instanceof ConfigValueAliasProvider provider) {
            List<String> aliases = provider.getLegacyValueNames(valueName);
            if (aliases != null) {
                for (String alias : aliases) {
                    if (alias == null || alias.isBlank()) continue;
                    JsonElement legacy = root.get(alias);
                    if (legacy != null && !legacy.isJsonNull()) {
                        return new JsonLookup(legacy, true);
                    }
                }
            }
        }
        return JsonLookup.missing();
    }

    static void applyJsonObject(ConfigObject obj, JsonObject root, Path path) {
        applyJsonObjectOutcome(obj, root, path);
    }

    static void applyJson5Map(ConfigObject obj, Map<String, Json5Element> map, Path path) {
        applyJson5MapOutcome(obj, map, path);
    }

    static void applyJson5Text(ConfigObject obj, String json5Text, Path path) {
        Json5Element parsed = JSON5.parse(json5Text);
        if (parsed instanceof Json5Object root) {
            applyJson5MapOutcome(obj, root.asMap(), path);
        }
    }

    static ApplyOutcome applyJsonObjectOutcome(ConfigObject obj, JsonObject root, Path path) {
        boolean missing = false;
        boolean usedLegacyAlias = false;
        boolean rejected = false;
        for (ConfigValue<?> v : obj.getConfigValues()) {
            JsonLookup lookup = findJsonElement(obj, root, v.getName());
            if (lookup.element() != null) {
                boolean ok = applyJsonValue(obj, v, unwrapJsonElement(lookup.element()), path);
                rejected |= !ok;
                if (ok && lookup.alias()) usedLegacyAlias = true;
            } else {
                missing = true;
            }
        }
        return new ApplyOutcome(missing, usedLegacyAlias, rejected);
    }

    private static ApplyOutcome applyJson5MapOutcome(ConfigObject obj, Map<String, Json5Element> map, Path path) {
        boolean missing = false;
        boolean usedLegacyAlias = false;
        boolean rejected = false;
        for (ConfigValue<?> v : obj.getConfigValues()) {
            Json5Lookup lookup = findJson5Element(obj, map, v.getName());
            if (lookup.element() != null) {
                boolean ok = applyJsonValue(obj, v, unwrapJson5(lookup.element()), path);
                rejected |= !ok;
                if (ok && lookup.alias()) usedLegacyAlias = true;
            } else {
                missing = true;
            }
        }
        return new ApplyOutcome(missing, usedLegacyAlias, rejected);
    }

    private static boolean applyJsonValue(ConfigObject obj, ConfigValue<?> v, Object raw, Path path) {
        try {
            LoadResult result = v.fromJson(raw);
            if (result.status() == LoadResult.Status.INVALID || result.status() == LoadResult.Status.FAILED) {
                DebugLog.config("Rejected persisted value %s#%s from %s: %s",
                        obj.getClass().getSimpleName(), v.getName(),
                        path == null ? "<memory>" : path.toAbsolutePath(), result.reason());
                return false;
            }
            return true;
        } catch (RuntimeException e) {
            FailureBoundary.requireRecoverable(e);
            String incident = SettingFailure.report(v, "load", e);
            DebugLog.error("Failed to load config value %s#%s from %s (incident %s)", e,
                    obj.getClass().getSimpleName(), v.getName(),
                    path == null ? "<memory>" : path.toAbsolutePath(),
                    incident == null ? "unreported" : incident);
            return false;
        }
    }

    record ApplyOutcome(boolean missing, boolean usedLegacyAlias, boolean rejected) {
        boolean shouldScheduleSave() {
            return (missing || usedLegacyAlias) && !rejected;
        }
    }

    private static Json5Lookup findJson5Element(ConfigObject obj, Map<String, Json5Element> map, String valueName) {
        if (map == null || valueName == null) return Json5Lookup.missing();
        Json5Element direct = map.get(valueName);
        if (direct != null && !direct.isJson5Null()) {
            return new Json5Lookup(direct, false);
        }
        if (obj instanceof ConfigValueAliasProvider provider) {
            List<String> aliases = provider.getLegacyValueNames(valueName);
            if (aliases != null) {
                for (String alias : aliases) {
                    if (alias == null || alias.isBlank()) continue;
                    Json5Element legacy = map.get(alias);
                    if (legacy != null && !legacy.isJson5Null()) {
                        return new Json5Lookup(legacy, true);
                    }
                }
            }
        }
        return Json5Lookup.missing();
    }

    private static Number detachNumber(Number n) {
        if (n instanceof Byte || n instanceof Short || n instanceof Integer || n instanceof Long
                || n instanceof Float || n instanceof Double || n instanceof BigInteger || n instanceof BigDecimal)
            return n;
        return new BigDecimal(n.toString());
    }

    private static JsonElement toJsonElement(Object v) {
        if (v == null) return JsonNull.INSTANCE;
        if (v instanceof JsonElement el) return toJsonElement(unwrapJsonElement(el));
        if (v instanceof Boolean b) return new JsonPrimitive(b);
        if (v instanceof Number n) return new JsonPrimitive(detachNumber(n));
        if (v instanceof CharSequence s) return new JsonPrimitive(s.toString());
        if (v instanceof Map<?, ?> map) {
            JsonObject obj = new JsonObject();
            for (var e : map.entrySet()) {
                obj.add(String.valueOf(e.getKey()), toJsonElement(e.getValue()));
            }
            return obj;
        }
        if (v instanceof Iterable<?> it) {
            JsonArray arr = new JsonArray();
            for (Object el : it) arr.add(toJsonElement(el));
            return arr;
        }
        return new JsonPrimitive(String.valueOf(v));
    }

    private static Json5Element toJson5Element(Object v) {
        if (v == null) {
            return Json5Primitive.fromNull();
        }
        if (v instanceof Json5Element el) {
            return toJson5Element(unwrapJson5(el));
        }
        if (v instanceof Boolean b) {
            return Json5Primitive.fromBoolean(b);
        }
        if (v instanceof Number n) {
            return Json5Primitive.fromNumber(detachNumber(n));
        }
        if (v instanceof CharSequence s) {
            return Json5Primitive.fromString(s.toString());
        }
        if (v instanceof Map<?, ?> map) {
            Json5Object obj = new Json5Object();
            for (var e : map.entrySet()) {
                String key = String.valueOf(e.getKey());
                obj.add(key, toJson5Element(e.getValue()));
            }
            return obj;
        }
        if (v instanceof Iterable<?> it) {
            Json5Array arr = new Json5Array();
            for (Object el : it) {
                arr.add(toJson5Element(el));
            }
            return arr;
        }

        return Json5Primitive.fromString(String.valueOf(v));
    }

    //   Helpers

    private static Object unwrapJsonElement(JsonElement el) {
        if (el == null || el.isJsonNull()) return null;
        if (el.isJsonPrimitive()) {
            JsonPrimitive p = el.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isNumber()) return p.getAsNumber();
            return p.getAsString();
        }
        if (el.isJsonArray()) {
            List<Object> out = new ArrayList<>();
            for (JsonElement child : el.getAsJsonArray()) {
                out.add(unwrapJsonElement(child));
            }
            return out;
        }
        if (el.isJsonObject()) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (var e : el.getAsJsonObject().entrySet()) {
                out.put(e.getKey(), unwrapJsonElement(e.getValue()));
            }
            return out;
        }
        return null;
    }

    private static Object unwrapJson5(Json5Element el) {
        if (el == null || el.isJson5Null()) return null;
        if (el.isJson5Primitive()) {
            Json5Primitive p = el.getAsJson5Primitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isNumber()) return p.getAsNumber();
            return p.getAsString();
        }
        if (el.isJson5Array()) {
            List<Object> out = new ArrayList<>();
            for (Json5Element child : el.getAsJson5Array()) {
                out.add(unwrapJson5(child));
            }
            return out;
        }
        if (el.isJson5Object()) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (var e : el.getAsJson5Object().asMap().entrySet()) {
                out.put(e.getKey(), unwrapJson5(e.getValue()));
            }
            return out;
        }
        return null;
    }

    private static PendingWrite buildWrite(ConfigObject obj) {
        if (obj == null || obj instanceof ConfigAggregate) return null;
        if (isModule(obj)) return buildModuleWrite(obj);
        if (isJsonConfig(obj)) return buildJsonWrite(obj);
        return buildJson5Write(obj);
    }

    private static void saveNow(ConfigObject obj) {
        Path path = fileOf(obj);
        DirtyCapture expected;
        synchronized (CAPTURE_LOCK) {
            expected = dirty.get(path);
        }
        PendingWrite write = buildWrite(obj);
        if (write == null) {
            requestSave(obj);
            return;
        }
        synchronized (CAPTURE_LOCK) {
            if (dirty.get(path) == expected) dirty.remove(path);
            hasDirtyCaptures = !dirty.isEmpty();
        }
        SCHEDULER.writeNow(write.path(), write.document());
    }

    /** Captures pending model state on its owner thread, then flushes the detached documents. */
    public static void flushPending() {
        capturePending(true);
        SCHEDULER.flushAll();
        int remaining = pendingSaveCount();
        if (remaining > 0) DebugLog.error("Config flush left %d dirty or failed snapshots", remaining);
    }

    /** Flushes already-scheduled detached documents synchronously from any thread (e.g. JVM shutdown hook). */
    public static void flushScheduledOnly() {
        SCHEDULER.flushAll();
    }

    static void scheduleDocumentForTest(Path path, ConfigDocument document) {
        SCHEDULER.schedule(path, document);
    }

    public static int pendingSaveCount() {
        synchronized (CAPTURE_LOCK) { return dirty.size() + SCHEDULER.pendingCount(); }
    }

    //   Recovering read / unknown-field helpers

    static JsonObject readJsonObject(Path path) {
        // Reuse the validated tree on the common path. Recovery can validate multiple files.
        class Reader implements AtomicFileStore.Validator {
            JsonObject root;

            @Override
            public boolean isValid(byte[] bytes) {
                root = ConfigDocument.parseObject(bytes);
                return root != null;
            }
        }
        Reader reader = new Reader();
        AtomicFileStore.ReadResult result = AtomicFileStore.readRecovering(path, reader);
        if (!result.found()) return null;
        return result.origin() == AtomicFileStore.Origin.PRIMARY
                ? reader.root : ConfigDocument.parseObject(result.bytes());
    }

    private static final AtomicFileStore.Validator ANY_JSON_VALIDATOR = bytes -> {
        if (bytes == null || bytes.length == 0) return false;
        try {
            JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    };
    /** Parses a JSON5 object root, or returns {@code null} when the bytes are not a valid JSON5 object. */
    private static Json5Object parseJson5Object(byte[] bytes) {
        try {
            return JSON5.parse(new String(bytes, StandardCharsets.UTF_8)) instanceof Json5Object root ? root : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Reads a JSON5 object, reusing the validated primary parse and recovering from {@code .bak} when needed. */
    static Json5Object readJson5Object(Path path) {
        // Reuse the validated tree on the common path. Recovery can validate multiple files.
        class Reader implements AtomicFileStore.Validator {
            Json5Object root;

            @Override
            public boolean isValid(byte[] bytes) {
                root = parseJson5Object(bytes);
                return root != null;
            }
        }
        Reader reader = new Reader();
        AtomicFileStore.ReadResult result = AtomicFileStore.readRecovering(path, reader);
        if (!result.found()) return null;
        return result.origin() == AtomicFileStore.Origin.PRIMARY
                ? reader.root : parseJson5Object(result.bytes());
    }

    /** Reads a config validating it, recovering from {@code .bak} when needed; null when nothing usable exists. */
    private static String readConfigText(Path path, AtomicFileStore.Validator validator) {
        AtomicFileStore.ReadResult result = AtomicFileStore.readRecovering(path, validator);
        return result.found() ? new String(result.bytes(), StandardCharsets.UTF_8) : null;
    }

    /** Top-level keys that are retired spellings of known values and must not be preserved as "unknown". */
    private static Set<String> retiredKeys(ConfigObject obj) {
        Set<String> out = new HashSet<>();
        if (isModule(obj)) out.add("settings");
        if (obj instanceof ConfigValueAliasProvider provider) {
            for (ConfigValue<?> v : obj.getConfigValues()) {
                List<String> aliases = provider.getLegacyValueNames(v.getName());
                if (aliases != null) out.addAll(aliases);
            }
        }
        return out;
    }

    private record JsonLookup(JsonElement element, boolean alias) {
        static JsonLookup missing() {
            return new JsonLookup(null, false);
        }
    }

    private record Json5Lookup(Json5Element element, boolean alias) {
        static Json5Lookup missing() {
            return new Json5Lookup(null, false);
        }
    }

    private record PendingWrite(Path path, ConfigDocument document) {
    }

    //   Auxiliary JSON stores (theme, presets, proxy, addon state)

    /** Debounced atomic write of a JSON-object file that is not a ConfigObject; unknown top-level keys on disk are kept. */
    public static void requestJsonWrite(Path path, String jsonText) {
        synchronized (CAPTURE_LOCK) {
            dirty.remove(path);
            hasDirtyCaptures = !dirty.isEmpty();
            SCHEDULER.schedule(path, ConfigDocument.json(GSON, jsonText, Set.of()));
        }
    }

    /** Drops a debounced write that has not hit disk yet (call before deleting the file). */
    public static void discardPendingWrite(Path path) {
        synchronized (CAPTURE_LOCK) {
            dirty.remove(path);
            hasDirtyCaptures = !dirty.isEmpty();
            SCHEDULER.cancel(path);
        }
    }

    /** Validated read of a JSON file with {@code .bak} recovery; null if absent or unusable. */
    public static String readJsonRecovering(Path path) {
        return readConfigText(path, ANY_JSON_VALIDATOR);
    }
}
