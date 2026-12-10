/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.interop.converters.JavetObjectConverter;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.V8ValueFunction;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** First-party resource preprocessing. No Minecraft runtime, Node or second UI authoring model. */
public final class UiScriptPreprocessor {
    private UiScriptPreprocessor() { }

    private record Source(String id, Path path) { }
    private record Pending(String id, String source, String key, Path artifact) { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected resource root and generated resource root");
        Path resources = Path.of(args[0]);
        Path output = Path.of(args[1]).resolve(UiScriptCompilerProgram.ARTIFACT_DIRECTORY);
        Files.createDirectories(output);
        List<Source> sources = discover(resources.resolve("assets"));
        Set<String> live = new HashSet<>();
        List<Pending> pending = new ArrayList<>();
        if (!sources.isEmpty()) {
            Path api = resources.resolve("assets/combatant/ui/api");
            String context = UiScriptCompilerProgram.contextKey(Files.readString(api.resolve("ui.js")),
                    Files.readString(api.resolve("dependency_tracking.js")));
            for (Source source : sources) {
                String code = Files.readString(source.path(), StandardCharsets.UTF_8);
                String key = UiScriptCompilerProgram.artifactKey(context, source.id(), code);
                String name = key + ".bin";
                live.add(name);
                Path target = output.resolve(name);
                if (!valid(target, key)) pending.add(new Pending(source.id(), code, key, target));
            }
        }
        if (!pending.isEmpty()) {
            try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
                runtime.setConverter(new JavetObjectConverter());
                try (V8ValueFunction compiler = UiScriptCompilerProgram.open(runtime)) {
                    for (Pending source : pending) {
                        UiScriptCompilerProgram.Result compiled;
                        try (var guard = runtime.getGuard();
                             V8Value result = compiler.call(runtime.getGlobalObject(), source.id(), source.source())) {
                            compiled = UiScriptCompilerProgram.decode(source.id(), runtime.toObject(result));
                        }
                        if (compiled.error() != null) throw new IllegalArgumentException(compiled.error());
                        publish(source.artifact(), UiScriptCompilerProgram.encodeArtifact(source.key(), compiled.code()));
                    }
                }
            }
        }
        // The task exclusively owns this directory. Prune old content-addressed products only after success.
        try (var files = Files.list(output)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (name.matches("[0-9a-f]{64}\\.bin") && !live.contains(name)) Files.delete(file);
            }
        }
        System.out.printf("UI script preprocessing: %d transformed, %d reused%n", pending.size(), sources.size() - pending.size());
    }

    private static List<Source> discover(Path assets) throws IOException {
        List<Source> result = new ArrayList<>();
        if (!Files.isDirectory(assets)) return result;
        try (var namespaces = Files.list(assets)) {
            for (Path namespace : namespaces.filter(Files::isDirectory).toList()) {
                Path ui = namespace.resolve("ui");
                if (!Files.isDirectory(ui)) continue;
                try (var files = Files.walk(ui)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        String path = ui.relativize(file).toString().replace('\\', '/');
                        if (!path.endsWith(".tsx") && !path.endsWith(".jsx")
                                && (!path.endsWith(".ts") || path.endsWith(".d.ts"))) continue;
                        String ns = namespace.getFileName().toString();
                        if (!ns.matches("[a-z0-9_.-]+") || !path.matches("[a-z0-9_./-]+")) {
                            throw new IllegalArgumentException("Invalid UI resource identity: " + file);
                        }
                        result.add(new Source(ns + ":" + path, file));
                    }
                }
            }
        }
        result.sort(Comparator.comparing(Source::id));
        return result;
    }

    private static boolean valid(Path path, String key) throws IOException {
        if (!Files.isRegularFile(path)) return false;
        try (var stream = Files.newInputStream(path)) {
            return UiScriptCompilerProgram.readArtifact(stream, key) != null;
        }
    }

    private static void publish(Path path, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(path.getParent(), "ui-script-", ".tmp");
        try {
            Files.write(temporary, bytes);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException failure) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
