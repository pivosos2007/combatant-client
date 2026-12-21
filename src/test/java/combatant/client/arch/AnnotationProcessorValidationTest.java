/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.arch;

import combatant.processor.CombatantIndexProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AnnotationProcessorValidationTest {
    private static final Map<String, String> STUBS = stubs();

    @TempDir
    Path tempDir;

    @Test
    void acceptsValidModuleCommandSettingAndEventHandlerDeclarations() throws Exception {
        List<String> errors = compile(Map.of(
                "valid/ValidDeclaration.java", """
                        package valid;
                        import combatant.client.config.*;
                        import combatant.client.config.values.*;
                        import combatant.client.events.*;
                        import combatant.client.features.command.*;
                        import combatant.client.features.module.Module;
                        import combatant.client.features.module.ModuleInfo;

                        @ModuleInfo(id = "valid_module", displayName = "Valid Module",
                                aliases = {"valid_alias"}, requiredMods = {"fabricloader"})
                        public final class ValidDeclaration extends Module {
                            @SettingId("flag") private final BooleanValue flag = null;
                            @SettingId("target") @CommonSetting({"common.target", "target"}) private final SetValue target = null;
                            @SettingId("hold") @BindSetting private final ActionBind hold = null;
                            @EventHandler private void onEvent(Event event) {}
                        }

                        @CommandInfo(id = "validcmd", aliases = {"vc"})
                        final class ValidCommand implements ClientCommand {}
                        """));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void rejectsDuplicateModuleIdsAliasesAndIdAliasConflicts() throws Exception {
        List<String> errors = compile(Map.of(
                "dup/A.java", moduleSource("dup.A", "dup_module", "shared_alias"),
                "dup/B.java", moduleSource("dup.B", "dup_module", "other_alias"),
                "dup/C.java", moduleSource("dup.C", "c_module", "SHARED_ALIAS"),
                "dup/D.java", moduleSource("dup.D", "shared_alias", "")
        ));

        assertTrue(errors.stream().anyMatch(message -> message.contains("Duplicate @ModuleInfo id")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> {
            String lower = message.toLowerCase(java.util.Locale.ROOT);
            return lower.contains("alias 'shared_alias'")
                    && (lower.contains("duplicate") || lower.contains("conflicts"));
        }), errors.toString());
    }

    @Test
    void rejectsMalformedSettingMetadata() throws Exception {
        List<String> errors = compile(Map.of(
                "bad/BadSettings.java", """
                        package bad;
                        import combatant.client.config.*;
                        import combatant.client.config.values.*;
                        import combatant.client.features.module.Module;
                        import combatant.client.features.module.ModuleInfo;

                        @ModuleInfo(id = "bad_settings", displayName = "Bad Settings")
                        public final class BadSettings extends Module {
                            @SettingId("not_value") private String wrongType = "";
                            @SettingId("binding") private ActionBind missingBindMode = null;
                            @SettingId("wrong_bind") @BindSetting private SetValue wrongBindType = null;
                            @SettingId("static_field") private static BooleanValue staticValue = null;
                            @SettingPicker(0) private SetValue pickerWithoutId = null;
                            @SettingId("dup") private BooleanValue first = null;
                            @SettingId("dup") private BooleanValue second = null;
                        }
                        """));
        assertTrue(errors.stream().anyMatch(message -> message.contains("requires a ConfigValue or ActionBind")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("@BindSetting is required for an ActionBind")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("@BindSetting field must be ActionBind or KeyBindValue")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("Setting annotations require an instance field")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("@SettingPicker requires @SettingId")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("Duplicate @SettingId 'dup'")),
                errors.toString());
    }

    @Test
    void rejectsMalformedEventHandlersAndCommandDeclarations() throws Exception {
        List<String> errors = compile(Map.of(
                "bad/BadHandlers.java", """
                        package bad;
                        import combatant.client.events.*;

                        final class BadHandlers {
                            @EventHandler private void noParameter() {}
                            @EventHandler private void wrongParameter(String value) {}
                            @EventHandler private int returnsInt(Event event) { return 0; }
                        }
                        """,
                "bad/NotACommand.java", """
                        package bad;
                        import combatant.client.features.command.*;

                        @CommandInfo(id = "not_command")
                        final class NotACommand {}
                        """,
                "bad/FirstCommand.java", commandSource("bad.FirstCommand", "samecmd", "alias"),
                "bad/SecondCommand.java", commandSource("bad.SecondCommand", "alias", "")));
        assertTrue(errors.stream().anyMatch(message -> message.contains("requires exactly one Event parameter")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("parameter must be an Event subclass")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("must return void")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("@CommandInfo requires a ClientCommand")),
                errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("Duplicate @CommandInfo id")
                || message.contains("conflicts with command id")
                || message.contains("conflicts with alias")), errors.toString());
    }

    @Test
    void indexIsSortedAndRemovesDeletedOrMovedDeclarations() throws Exception {
        Map<String, String> first = new LinkedHashMap<>();
        first.put("moved/Alpha.java", moduleSource("moved.Alpha", "alpha", "alpha_alias"));
        first.put("moved/Beta.java", moduleSource("moved.Beta", "beta", ""));
        assertTrue(compileInto(first, "alpha", tempDir.resolve("first")).isEmpty());
        List<String> alphaLines = indexLines(tempDir.resolve("first"), "alpha");
        assertEquals(List.of(
                "MODULE\tmoved.Alpha",
                "MODULE\tmoved.Beta"), alphaLines);

        Map<String, String> deleted = new LinkedHashMap<>();
        deleted.put("moved/Beta.java", moduleSource("moved.Beta", "beta", ""));
        assertTrue(compileInto(deleted, "alpha", tempDir.resolve("after-delete")).isEmpty());
        assertEquals(List.of("MODULE\tmoved.Beta"),
                indexLines(tempDir.resolve("after-delete"), "alpha"));

        Map<String, String> moved = new LinkedHashMap<>();
        moved.put("moved/Alpha.java", moduleSource("moved.Alpha", "alpha", "alpha_alias"));
        assertTrue(compileInto(moved, "beta", tempDir.resolve("after-move")).isEmpty());
        assertEquals(List.of("MODULE\tmoved.Alpha"),
                indexLines(tempDir.resolve("after-move"), "beta"));
    }

    private List<String> compile(Map<String, String> sources) throws Exception {
        return compileInto(sources, "test", tempDir);
    }

    private List<String> compileInto(Map<String, String> sources, String indexName, Path workDir) throws Exception {
        Path sourceRoot = workDir.resolve("sources");
        Path classes = workDir.resolve("classes");
        Files.createDirectories(classes);
        Map<String, Path> sourceFiles = new LinkedHashMap<>();
        Map<String, String> allSources = new LinkedHashMap<>(STUBS);
        allSources.putAll(sources);
        for (Map.Entry<String, String> entry : allSources.entrySet()) {
            Path file = sourceRoot.resolve(entry.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, entry.getValue(), StandardCharsets.UTF_8);
            sourceFiles.put(entry.getKey(), file);
        }

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(
                diagnostics, null, StandardCharsets.UTF_8)) {
            List<Path> files = new ArrayList<>(sourceFiles.values());
            Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromPaths(files);
            JavaCompiler.CompilationTask task = compiler.getTask(null, fileManager, diagnostics,
                    List.of("-d", classes.toString(), "-proc:only",
                            "-Acombatant.indexName=" + indexName), null, units);
            task.setProcessors(List.of(new CombatantIndexProcessor()));
            task.call();
        }
        List<String> errors = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) errors.add(diagnostic.getMessage(null));
        }
        return errors;
    }

    private static List<String> indexLines(Path workDir, String indexName) throws Exception {
        Path index = workDir.resolve("classes/META-INF/combatant/index/" + indexName + ".idx");
        assertTrue(Files.isRegularFile(index), "Missing generated index: " + index);
        return Files.readAllLines(index, StandardCharsets.UTF_8).stream()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .toList();
    }

    private static String moduleSource(String qualifiedName, String id, String aliases) {
        int dot = qualifiedName.lastIndexOf('.');
        String pkg = qualifiedName.substring(0, dot);
        String simple = qualifiedName.substring(dot + 1);
        String aliasClause = aliases.isBlank() ? "" : ", aliases = {\"" + aliases + "\"}";
        return "package " + pkg + ";\n"
                + "import combatant.client.features.module.Module;\n"
                + "import combatant.client.features.module.ModuleInfo;\n"
                + "@ModuleInfo(id = \"" + id + "\", displayName = \"" + simple + "\"" + aliasClause + ")\n"
                + "final class " + simple + " extends Module {}\n";
    }

    private static String commandSource(String qualifiedName, String id, String aliases) {
        int dot = qualifiedName.lastIndexOf('.');
        String pkg = qualifiedName.substring(0, dot);
        String simple = qualifiedName.substring(dot + 1);
        String aliasClause = aliases.isBlank() ? "" : ", aliases = {\"" + aliases + "\"}";
        return "package " + pkg + ";\n"
                + "import combatant.client.features.command.*;\n"
                + "@CommandInfo(id = \"" + id + "\"" + aliasClause + ")\n"
                + "final class " + simple + " implements ClientCommand {}\n";
    }

    private static Map<String, String> stubs() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("combatant/client/features/module/Module.java", """
                package combatant.client.features.module;
                public abstract class Module {}
                """);
        files.put("combatant/client/features/module/ModuleInfo.java", """
                package combatant.client.features.module;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.TYPE)
                public @interface ModuleInfo {
                    String id();
                    String displayName();
                    String[] aliases() default {};
                    String[] requiredMods() default {};
                }
                """);
        files.put("combatant/client/features/command/ClientCommand.java", """
                package combatant.client.features.command;
                public interface ClientCommand {}
                """);
        files.put("combatant/client/features/command/CommandInfo.java", """
                package combatant.client.features.command;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.TYPE)
                public @interface CommandInfo {
                    String id();
                    String[] aliases() default {};
                }
                """);
        files.put("combatant/client/events/Event.java", """
                package combatant.client.events;
                public class Event {}
                """);
        files.put("combatant/client/events/EventHandler.java", """
                package combatant.client.events;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.METHOD)
                public @interface EventHandler {
                    int priority() default 0;
                }
                """);
        files.put("combatant/client/config/SettingId.java", """
                package combatant.client.config;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.FIELD)
                public @interface SettingId { String value() default ""; }
                """);
        files.put("combatant/client/config/BindSetting.java", """
                package combatant.client.config;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.FIELD)
                public @interface BindSetting {}
                """);
        files.put("combatant/client/config/SettingPicker.java", """
                package combatant.client.config;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.FIELD)
                public @interface SettingPicker { int value(); }
                """);
        files.put("combatant/client/config/CommonSetting.java", """
                package combatant.client.config;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.FIELD)
                public @interface CommonSetting { String[] value(); }
                """);
        files.put("combatant/client/config/DisableSettingI18n.java", """
                package combatant.client.config;
                import java.lang.annotation.*;
                @Retention(RetentionPolicy.RUNTIME)
                @Target(ElementType.FIELD)
                public @interface DisableSettingI18n {
                    boolean name() default true;
                    boolean options() default true;
                }
                """);
        files.put("combatant/client/config/values/ConfigValue.java", """
                package combatant.client.config.values;
                public class ConfigValue<T> {}
                """);
        files.put("combatant/client/config/values/ActionBind.java", """
                package combatant.client.config.values;
                public final class ActionBind {}
                """);
        files.put("combatant/client/config/values/KeyBindValue.java", """
                package combatant.client.config.values;
                public final class KeyBindValue extends ConfigValue<String> {}
                """);
        files.put("combatant/client/config/values/BooleanValue.java", """
                package combatant.client.config.values;
                public final class BooleanValue extends ConfigValue<Boolean> {}
                """);
        files.put("combatant/client/config/values/SetValue.java", """
                package combatant.client.config.values;
                public final class SetValue extends ConfigValue<Object> {}
                """);
        files.put("combatant/client/config/values/ItemIdSetValue.java", """
                package combatant.client.config.values;
                public final class ItemIdSetValue extends ConfigValue<Object> {}
                """);
        files.put("combatant/client/config/values/ColorListValue.java", """
                package combatant.client.config.values;
                public final class ColorListValue extends ConfigValue<Object> {}
                """);
        return Map.copyOf(files);
    }
}
