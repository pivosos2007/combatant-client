/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.TimeUnit;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Build-time GLSL -> Java std140 / std430 binding generator. Runs as a compiled Gradle worker
 * or as a standalone JDK program:
 * java tools/uniform-codegen/UniformCodegen.java generate <shader-root> <manifest> <java-output-root> [metadata-output-root]
 * java tools/uniform-codegen/UniformCodegen.java discover <shader-root> <metadata-output-root> [<cache-root> <codegen-source>]
 * java tools/uniform-codegen/UniformCodegen.java test
 *
 * The manifest contains one shader path per line. Add #BlockName only when that shader has
 * multiple explicit std140/std430 blocks. Generated classes are named BlockNameBinding.
 */
public final class UniformCodegen {
    private static final String PACKAGE = "combatant.client.render.engine.uniform.generated";
    private static final Pattern BLOCK = Pattern.compile("\\blayout\\s*\\(([^)]*)\\)\\s*(?:(?:readonly|writeonly|coherent|restrict|volatile)\\s+)*(uniform|buffer)\\s+(\\w+)\\s*\\{");
    private static final Pattern STRUCT = Pattern.compile("\\bstruct\\s+(\\w+)\\s*\\{([^{}]*)}\\s*;", Pattern.DOTALL);
    // A GLSL member declaration has one type and potentially multiple declarators:
    // vec4 p0, p1; float weights[4], bias;  The members must be laid out in order.
    private static final Pattern MEMBER_DECLARATION = Pattern.compile(
            "^(?:(?:highp|mediump|lowp|precise)\\s+)*([A-Za-z_]\\w*)\\s+(.+)$", Pattern.DOTALL);
    private static final Pattern MEMBER_DECLARATOR = Pattern.compile(
            "^([A-Za-z_]\\w*)\\s*(?:\\[\\s*([^\\[\\]]*)\\s*])?$");
    private static final Pattern DEFINE = Pattern.compile("(?m)^[ \\t]*#define[ \\t]+(\\w+)[ \\t]+([^\\r\\n]+)");
    private static final Pattern INTEGER_CONSTANT = Pattern.compile("\\bconst\\s+int\\s+(\\w+)\\s*=\\s*([^;]+);");
    private static final Pattern LOCAL_IMPORT = Pattern.compile("(?m)^\\s*#include\\s+<combatant:([A-Za-z0-9_./-]+)>[ \t]*$");
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");

    private UniformCodegen() { }

    /**
     * Runs one generator, discovery, verification or self-test operation.
     *
     * @param args command and ordered input/output paths; discovery and verification may
     *             include cache paths and a changed-file list
     * @throws IllegalArgumentException if the command or supported input contract is invalid
     * @throws Exception if the selected operation fails
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("test")) {
            selfTest();
            System.out.println("UniformCodegen: all layout tests passed");
        } else if ((args.length == 3 || args.length >= 5) && args[0].equals("discover")) {
            discover(Path.of(args[1]), Path.of(args[2]), args.length >= 5
                    ? new ShaderLayoutCache(Path.of(args[3]), Path.of(args[4])) : null, changedFiles(args));
        } else if ((args.length == 3 || args.length >= 5) && args[0].equals("verify")) {
            verifyBindings(Path.of(args[1]), args[2], args.length >= 5
                    ? new VerificationCache(Path.of(args[3]), Path.of(args[4]), changedFiles(args)) : null);
        } else if ((args.length == 4 || args.length == 5) && args[0].equals("generate")) {
            generate(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]),
                    args.length == 5 ? Path.of(args[4]) : null);
        } else {
            throw new IllegalArgumentException("Usage: discover <shaders-dir> <metadata-output-dir> [<cache-dir> <codegen-source>] | verify <metadata-file> <java-source-root> [<cache-dir> <codegen-source>] | generate <shaders-dir> <manifest> <generated-java-dir> [metadata-output-dir] | test");
        }
    }

    private record ChangedFiles(boolean all, Set<Path> paths) {
        boolean includes(Path path) { return all || paths.contains(path.toAbsolutePath().normalize()); }
    }

    private static ChangedFiles changedFiles(String[] args) {
        if (args.length <= 5) return new ChangedFiles(false, Set.of());
        if (!args[5].equals("--changed")) throw new IllegalArgumentException("Expected --changed after cache paths");
        if (args.length == 7 && args[6].equals("--all")) return new ChangedFiles(true, Set.of());
        Set<Path> paths = new HashSet<>();
        for (int i = 6; i < args.length; i++) paths.add(Path.of(args[i]).toAbsolutePath().normalize());
        return new ChangedFiles(false, paths);
    }

    private static void generate(Path root, Path manifest, Path output, Path metadataOutput) throws IOException {
        if (!Files.isDirectory(root)) throw new IllegalArgumentException("Missing shader directory " + root);
        if (!Files.isRegularFile(manifest)) throw new IllegalArgumentException("Missing uniform binding manifest " + manifest);
        root = root.toAbsolutePath().normalize();
        Path packageDir = output.resolve(PACKAGE.replace('.', '/'));
        Files.createDirectories(packageDir);
        Map<String, Path> classes = new LinkedHashMap<>();
        Set<Path> generated = new HashSet<>();
        Set<String> entries = new HashSet<>();
        List<Binding> bindings = new ArrayList<>();
        List<String> lines = Files.readAllLines(manifest, StandardCharsets.UTF_8);
        for (int lineNumber = 1; lineNumber <= lines.size(); lineNumber++) {
            String line = lines.get(lineNumber - 1).trim();
            if (line.isEmpty() || line.startsWith("//")) continue;
            int separator = line.indexOf('#');
            String relativeText = (separator < 0 ? line : line.substring(0, separator)).trim();
            String blockName = separator < 0 ? null : line.substring(separator + 1).trim();
            if (relativeText.isEmpty() || separator >= 0 && (blockName.isEmpty() || blockName.indexOf('#') >= 0)) {
                throw new IllegalArgumentException(manifest + ":" + lineNumber + ": expected shader/path or shader/path#BlockName");
            }
            Path relative = Path.of(relativeText).normalize();
            if (relative.isAbsolute() || relative.startsWith("..")) {
                throw new IllegalArgumentException(manifest + ":" + lineNumber + ": shader must be relative to " + root);
            }
            String entryKey = relative.toString() + "#" + (blockName == null ? "" : blockName);
            if (!entries.add(entryKey)) throw new IllegalArgumentException(manifest + ":" + lineNumber + ": duplicate entry " + line);
            Path shader = root.resolve(relative).normalize();
            if (!shader.startsWith(root) || !Files.isRegularFile(shader)) {
                throw new IllegalArgumentException(manifest + ":" + lineNumber + ": missing shader " + relative);
            }
            String source = readShader(shader, root, new HashSet<>());
            Binding binding = parse(source, shader.toString(), blockName);
            bindings.add(binding);
            Path previous = classes.putIfAbsent(binding.className, shader);
            if (previous != null) {
                throw new IllegalArgumentException("Generated class '" + binding.className + "' selected from both " + previous + " and " + shader);
            }
            Path target = packageDir.resolve(binding.className + ".java");
            String java = emit(binding);
            if (!Files.exists(target) || !Files.readString(target, StandardCharsets.UTF_8).equals(java)) {
                Files.writeString(target, java, StandardCharsets.UTF_8);
            }
            generated.add(target);
            System.out.println(binding.className + " <= " + root.relativize(shader) + "#" + binding.blockName
                    + " (" + binding.standard + ", " + binding.layout.size + " bytes)");
        }
        // Delete stale generated bindings when the manifest changes. Only own package.
        try (Stream<Path> paths = Files.list(packageDir)) {
            for (Path file : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                if (!generated.contains(file)) Files.delete(file);
            }
        }
        if (classes.isEmpty()) throw new IllegalArgumentException("No uniform bindings declared in " + manifest);
        if (metadataOutput != null) writeMetadata(metadataOutput,
                bindings.stream().map(binding -> new MetadataBinding(binding.blockName, binding)).toList());
    }

    /**
     * Collects explicit layouts in sorted shader-path order, reconciling declarations
     * by block name and packing standard. A compatible longer member prefix wins;
     * incompatible layouts abort discovery before metadata publication.
     * When both standards use a name, only the std430 key receives the suffix {@code @std430}.
     */
    private static void discover(Path root, Path metadataOutput, ShaderLayoutCache cache,
                                 ChangedFiles changes) throws IOException {
        if (!Files.isDirectory(root)) throw new IllegalArgumentException("Missing shader directory " + root);
        Path absoluteRoot = root.toAbsolutePath().normalize();
        Map<String, Binding> byName = new LinkedHashMap<>();
        Map<String, String> origins = new LinkedHashMap<>();
        SourceGraph graph = cache == null ? null : new SourceGraph(absoluteRoot, cache.directory, cache.generatorHash, changes);
        try (Stream<Path> paths = Files.walk(absoluteRoot)) {
            for (Path shader : paths.filter(Files::isRegularFile)
                    .filter(UniformCodegen::isShaderSource).sorted().toList()) {
                String relative = absoluteRoot.relativize(shader).toString().replace('\\', '/');
                List<Binding> parsed = cache == null
                        ? parseAll(readShader(shader, absoluteRoot, new HashSet<>()), shader.toString())
                        : cache.readOrParse(shader, relative, graph);
                for (Binding binding : parsed) {
                    String schemaKey = binding.blockName + "@" + binding.standard.name().toLowerCase(Locale.ROOT);
                    Binding previous = byName.putIfAbsent(schemaKey, binding);
                    if (previous != null && !signature(previous).equals(signature(binding))) {
                        if (layoutSubset(previous.layout, binding.layout)) {
                            byName.put(schemaKey, binding);
                            origins.put(schemaKey, relative);
                        } else if (!layoutSubset(binding.layout, previous.layout)) {
                            throw new IllegalArgumentException("Incompatible GLSL layout for block " + schemaKey
                                    + " in " + origins.get(schemaKey) + " and " + relative
                                    + ". Shared blocks may omit trailing members but cannot change offsets/types.");
                        }
                    }
                    origins.putIfAbsent(schemaKey, relative);
                }
            }
        }
        if (byName.isEmpty()) throw new IllegalArgumentException("No explicit std140/std430 blocks found under " + root);
        List<MetadataBinding> metadata = new ArrayList<>();
        for (Binding binding : byName.values()) {
            String otherStandard = binding.blockName + "@" + (binding.standard == Standard.STD140 ? "std430" : "std140");
            boolean ambiguous = byName.containsKey(otherStandard);
            String key = ambiguous && binding.standard == Standard.STD430
                    ? binding.blockName + "@std430" : binding.blockName;
            metadata.add(new MetadataBinding(key, binding));
        }
        writeMetadata(metadataOutput, metadata);
        if (cache != null) {
            graph.save();
            cache.prune();
            System.out.println("UniformCodegen cache: " + cache.hits + " hits, " + cache.misses + " misses"
                    + "; source graph: " + graph.statHits + " stat hits, " + graph.reads + " reads, "
                    + graph.expansions + " expansions");
        }
        System.out.println("Discovered " + byName.size() + " uniform layouts");
    }

    /**
     * Persistent per-shader parse cache keyed by the transitive source dependency fingerprint
     * and generator source, so included-file edits invalidate only dependent layouts.
     * The cache is an optimization only: invalid entries are reparsed, and discovery still
     * validates cross-shader layouts on every invocation.
     */
    private static final class ShaderLayoutCache {
        private static final int MAGIC = 0x55434c31; // UCL1
        private static final int FORMAT_VERSION = 2;
        private static final int MAX_BINDINGS = 1024;
        private static final int MAX_MEMBERS = 4096;
        private final Path directory;
        private final String generatorHash;
        private final Set<Path> active = new HashSet<>();
        int hits;
        int misses;

        ShaderLayoutCache(Path directory, Path generatorSource) throws IOException {
            if (!Files.isRegularFile(generatorSource)) {
                throw new IllegalArgumentException("Missing UniformCodegen source for cache invalidation: " + generatorSource);
            }
            this.directory = directory.toAbsolutePath().normalize();
            this.generatorHash = sha256(Files.readAllBytes(generatorSource));
        }

        List<Binding> readOrParse(Path shader, String relative, SourceGraph graph) throws IOException {
            Path entry = directory.resolve(sha256(relative.getBytes(StandardCharsets.UTF_8)) + ".bin");
            active.add(entry);
            String sourceHash = graph.fingerprint(relative);
            if (Files.isRegularFile(entry)) {
                try (DataInputStream in = new DataInputStream(Files.newInputStream(entry))) {
                    if (in.readInt() == MAGIC && in.readInt() == FORMAT_VERSION
                            && in.readUTF().equals(generatorHash)
                            && in.readUTF().equals(relative)
                            && in.readUTF().equals(sourceHash)) {
                        int count = checkedCount(in.readInt(), MAX_BINDINGS);
                        List<Binding> cached = new ArrayList<>(count);
                        for (int i = 0; i < count; i++) {
                            String className = in.readUTF();
                            String blockName = in.readUTF();
                            Standard standard = Standard.valueOf(in.readUTF());
                            Layout layout = readLayout(in, 0);
                            cached.add(new Binding(className, blockName, standard, layout, Map.of(), shader.toString()));
                        }
                        if (in.read() != -1) throw new IOException("Trailing bytes in uniform cache");
                        hits++;
                        return cached;
                    }
                } catch (IOException | IllegalArgumentException ignored) {
                    // Cache is stale/corrupted: use the authoritative GLSL parser.
                }
            }
            misses++;
            List<Binding> parsed = parseAll(graph.expand(relative), shader.toString());
            write(entry, relative, sourceHash, parsed);
            return parsed;
        }

        private void write(Path entry, String relative, String sourceHash, List<Binding> parsed) {
            Path temporary = null;
            try {
                Files.createDirectories(directory);
                temporary = Files.createTempFile(directory, "uniform-", ".tmp");
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(temporary))) {
                    out.writeInt(MAGIC);
                    out.writeInt(FORMAT_VERSION);
                    out.writeUTF(generatorHash);
                    out.writeUTF(relative);
                    out.writeUTF(sourceHash);
                    out.writeInt(parsed.size());
                    for (Binding binding : parsed) {
                        out.writeUTF(binding.className);
                        out.writeUTF(binding.blockName);
                        out.writeUTF(binding.standard.name());
                        writeLayout(out, binding.layout);
                    }
                }
                try {
                    Files.move(temporary, entry, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, entry, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ignored) {
                // A read-only or unavailable cache must not break code generation.
            } finally {
                if (temporary != null) {
                    try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
                }
            }
        }

        void prune() {
            if (!Files.isDirectory(directory)) return;
            try (Stream<Path> paths = Files.list(directory)) {
                for (Path path : paths.filter(p -> p.getFileName().toString().endsWith(".bin")).toList()) {
                    if (!active.contains(path)) Files.deleteIfExists(path);
                }
            } catch (IOException ignored) {
                // Cache maintenance is best-effort, like cache writes.
            }
        }

        private static void writeLayout(DataOutputStream out, Layout layout) throws IOException {
            out.writeInt(layout.alignment);
            out.writeInt(layout.size);
            out.writeInt(layout.members.size());
            for (Member member : layout.members) {
                out.writeUTF(member.type);
                out.writeUTF(member.name);
                out.writeBoolean(member.array);
                out.writeInt(member.count);
                out.writeInt(member.offset);
                out.writeInt(member.stride);
                out.writeInt(member.occupied);
                out.writeBoolean(member.nested != null);
                if (member.nested != null) writeLayout(out, member.nested);
            }
        }

        private static Layout readLayout(DataInputStream in, int depth) throws IOException {
            if (depth > 32) throw new IOException("Uniform cache nesting too deep");
            int alignment = in.readInt();
            int size = in.readInt();
            int count = checkedCount(in.readInt(), MAX_MEMBERS);
            if (alignment <= 0 || size < 0) throw new IOException("Invalid cached layout");
            List<Member> members = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String type = in.readUTF();
                String name = in.readUTF();
                boolean array = in.readBoolean();
                int arrayCount = in.readInt();
                Member member = new Member(type, name, array, arrayCount);
                member.offset = in.readInt();
                member.stride = in.readInt();
                member.occupied = in.readInt();
                if (arrayCount < 0 || member.offset < 0 || member.stride < 0 || member.occupied < 0)
                    throw new IOException("Invalid cached member");
                if (in.readBoolean()) member.nested = readLayout(in, depth + 1);
                members.add(member);
            }
            return new Layout(members, alignment, size);
        }

        private static int checkedCount(int value, int limit) throws IOException {
            if (value < 0 || value > limit) throw new IOException("Invalid uniform cache item count: " + value);
            return value;
        }

        private static String sha256(byte[] bytes) {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException("SHA-256 is unavailable", impossible);
            }
        }
    }

    /** Cached dependency graph. A file is read only when its metadata changes or its text is needed for parsing. */
    private static final class SourceGraph {
        private static final int MAGIC = 0x55434732;
        private static final int VERSION = 1;
        private final Path root;
        private final Path index;
        private final String generatorHash;
        private final ChangedFiles changes;
        private final Map<String, GraphNode> previous = new HashMap<>();
        private final Map<String, GraphNode> current = new HashMap<>();
        private final Map<String, String> fingerprints = new HashMap<>();
        private final Map<String, String> contents = new HashMap<>();
        private final Map<String, String> expanded = new HashMap<>();
        int statHits;
        int reads;
        int expansions;

        private record GraphNode(long size, long mtimeNanos, String fileKey, String contentHash,
                                 List<String> includes) { }

        SourceGraph(Path root, Path directory, String generatorHash, ChangedFiles changes) {
            this.root = root;
            this.index = directory.resolve("source-graph.idx");
            this.generatorHash = generatorHash;
            this.changes = changes;
            if (!Files.isRegularFile(index)) return;
            try (DataInputStream in = new DataInputStream(Files.newInputStream(index))) {
                if (in.readInt() != MAGIC || in.readInt() != VERSION || !in.readUTF().equals(generatorHash)) return;
                int count = ShaderLayoutCache.checkedCount(in.readInt(), 100000);
                for (int i = 0; i < count; i++) {
                    String relative = in.readUTF();
                    long size = in.readLong(), modified = in.readLong();
                    String key = in.readUTF(), hash = in.readUTF();
                    int deps = ShaderLayoutCache.checkedCount(in.readInt(), 4096);
                    List<String> imports = new ArrayList<>(deps);
                    for (int j = 0; j < deps; j++) imports.add(in.readUTF());
                    if (size < 0 || !hash.matches("[0-9a-f]{64}") || !valid(relative))
                        throw new IOException("Invalid source graph entry");
                    previous.put(relative, new GraphNode(size, modified, key, hash, imports));
                }
                if (in.read() != -1) throw new IOException("Trailing source graph data");
            } catch (IOException | IllegalArgumentException error) {
                previous.clear();
            }
        }

        private boolean valid(String relative) {
            Path path = root.resolve(relative).normalize();
            return !Path.of(relative).isAbsolute() && path.startsWith(root) && !path.equals(root);
        }

        private Path resolve(String relative) {
            if (!valid(relative)) throw new IllegalArgumentException("Shader import outside root: " + relative);
            Path path = root.resolve(relative).normalize();
            if (!Files.isRegularFile(path))
                throw new IllegalArgumentException("Shader import is missing or outside shader root: " + path);
            return path;
        }

        private String relative(Path path) {
            Path normalized = path.normalize();
            if (!normalized.startsWith(root))
                throw new IllegalArgumentException("Shader import outside shader root: " + normalized);
            return root.relativize(normalized).toString().replace('\\', '/');
        }

        private String includedPath(String name) {
            Path path = name.startsWith("shaders/")
                    ? root.resolve(name.substring("shaders/".length()))
                    : root.resolve("include").resolve(name);
            return relative(path);
        }

        private GraphNode node(String relative) throws IOException {
            GraphNode existing = current.get(relative);
            if (existing != null) return existing;
            Path path = resolve(relative);
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            long size = attributes.size();
            long modified = attributes.lastModifiedTime().to(TimeUnit.NANOSECONDS);
            String fileKey = String.valueOf(attributes.fileKey());
            GraphNode old = previous.get(relative);
            if (old != null && !changes.includes(path) && old.size == size
                    && old.mtimeNanos == modified && old.fileKey.equals(fileKey)) {
                statHits++;
                current.put(relative, old);
                return old;
            }
            String source = Files.readString(path, StandardCharsets.UTF_8);
            reads++;
            contents.put(relative, source);
            Matcher matcher = LOCAL_IMPORT.matcher(source);
            List<String> includes = new ArrayList<>();
            while (matcher.find()) includes.add(includedPath(matcher.group(1)));
            GraphNode fresh = new GraphNode(size, modified, fileKey,
                    ShaderLayoutCache.sha256(source.getBytes(StandardCharsets.UTF_8)), List.copyOf(includes));
            current.put(relative, fresh);
            return fresh;
        }

        String fingerprint(String relative) throws IOException {
            return fingerprint(relative, new HashSet<>());
        }

        private String fingerprint(String relative, Set<String> visiting) throws IOException {
            if (!visiting.add(relative)) throw new IllegalArgumentException("Recursive GLSL import: " + root.resolve(relative));
            try {
                String result = fingerprints.get(relative);
                if (result != null) return result;
                GraphNode file = node(relative);
                StringBuilder signature = new StringBuilder(file.contentHash);
                for (String included : file.includes) {
                    signature.append('\n').append(included).append(':')
                            .append(fingerprint(included, visiting));
                }
                result = ShaderLayoutCache.sha256(signature.toString().getBytes(StandardCharsets.UTF_8));
                fingerprints.put(relative, result);
                return result;
            } finally {
                visiting.remove(relative);
            }
        }

        String expand(String relative) throws IOException {
            return expand(relative, new HashSet<>());
        }

        private String expand(String relative, Set<String> visiting) throws IOException {
            if (!visiting.add(relative)) throw new IllegalArgumentException("Recursive GLSL import: " + root.resolve(relative));
            try {
                String cached = expanded.get(relative);
                if (cached != null) return cached;
                node(relative);
                String source = contents.get(relative);
                if (source == null) {
                    source = Files.readString(resolve(relative), StandardCharsets.UTF_8);
                    reads++;
                    contents.put(relative, source);
                }
                Matcher matcher = LOCAL_IMPORT.matcher(source);
                StringBuilder target = new StringBuilder();
                while (matcher.find()) {
                    String included = includedPath(matcher.group(1));
                    matcher.appendReplacement(target, Matcher.quoteReplacement("\n" + expand(included, visiting) + "\n"));
                }
                matcher.appendTail(target);
                String result = target.toString();
                expanded.put(relative, result);
                expansions++;
                return result;
            } finally {
                visiting.remove(relative);
            }
        }

        void save() {
            Path temp = null;
            try {
                Files.createDirectories(index.getParent());
                temp = Files.createTempFile(index.getParent(), "uniform-graph-", ".tmp");
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(temp))) {
                    out.writeInt(MAGIC);
                    out.writeInt(VERSION);
                    out.writeUTF(generatorHash);
                    out.writeInt(current.size());
                    for (String relative : current.keySet().stream().sorted().toList()) {
                        GraphNode node = current.get(relative);
                        out.writeUTF(relative);
                        out.writeLong(node.size);
                        out.writeLong(node.mtimeNanos);
                        out.writeUTF(node.fileKey);
                        out.writeUTF(node.contentHash);
                        out.writeInt(node.includes.size());
                        for (String included : node.includes) out.writeUTF(included);
                    }
                }
                replaceAtomically(temp, index);
            } catch (IOException ignored) {
                // No dependency on writable local cache state.
            } finally {
                if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
            }
        }
    }

    private static void replaceAtomically(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Expands Combatant GLSL #include directives for declaration analysis, including array constants. */
    private static String readShader(Path shader, Path root, Set<Path> visiting) throws IOException {
        shader = shader.toAbsolutePath().normalize();
        if (!shader.startsWith(root) || !Files.isRegularFile(shader)) {
            throw new IllegalArgumentException("Shader import is missing or outside shader root: " + shader);
        }
        if (!visiting.add(shader)) throw new IllegalArgumentException("Recursive GLSL import: " + shader);
        try {
            String contents = Files.readString(shader, StandardCharsets.UTF_8);
            Matcher matcher = LOCAL_IMPORT.matcher(contents);
            StringBuilder expanded = new StringBuilder();
            while (matcher.find()) {
                String name = matcher.group(1);
                Path imported = (name.startsWith("shaders/")
                        ? root.resolve(name.substring("shaders/".length()))
                        : root.resolve("include").resolve(name)).normalize();
                matcher.appendReplacement(expanded, Matcher.quoteReplacement("\n" + readShader(imported, root, visiting) + "\n"));
            }
            matcher.appendTail(expanded);
            return expanded.toString();
        } finally {
            visiting.remove(shader);
        }
    }

    private static final Pattern DECLARED_BLOCK = Pattern.compile("\\b([A-Za-z_]\\w*)\\s*=\\s*ShaderUniformBindings\\.block\\(\\s*\"([^\"]+)\"\\s*\\)");
    private static final Pattern DECLARED_WRITER = Pattern.compile("\\b([A-Za-z_]\\w*)\\s*=\\s*([A-Za-z_]\\w*)\\.writer\\([^;]*?\\)");
    private static final Pattern SELECTED_WRITER = Pattern.compile("\\b([A-Za-z_]\\w*)\\s*=\\s*[^;]*?\\?\\s*([A-Za-z_]\\w*)\\s*:\\s*([A-Za-z_]\\w*)\\s*;");
    private static final Pattern WRITES = Pattern.compile("\\.(vec4|mat4|floats|ints)\\s*\\(\\s*\"([^\"]+)\"");
    private static final Pattern MEMBER_READ = Pattern.compile("\\b([A-Za-z_]\\w*)\\.member\\(\\s*\"([^\"]+)\"");

    private record Reference(int kind, String block, String field, String operation) { }
    private record ScannedJava(List<Reference> references) { }

    /** Fails the build if a Java uniform reference no longer matches a GLSL block contract. */
    private static void verifyBindings(Path metadataFile, String sourceRoots, VerificationCache cache) throws IOException {
        if (!Files.isRegularFile(metadataFile)) throw new IllegalArgumentException("Missing generated metadata " + metadataFile);
        Map<String, Map<String, String>> contracts = new LinkedHashMap<>();
        String block = null;
        List<String> metadataLines = Files.readAllLines(metadataFile, StandardCharsets.UTF_8);
        if (metadataLines.isEmpty() || !metadataLines.getFirst().equals("COMBATANT_UNIFORM_BINDINGS\t3"))
            throw new IllegalArgumentException("Unsupported uniform metadata header in " + metadataFile);
        for (String line : metadataLines) {
            String[] fields = line.split("\\t", -1);
            if (fields[0].equals("block")) {
                if (fields.length != 5 || contracts.containsKey(fields[1])) throw new IllegalArgumentException("Bad block in metadata: " + line);
                block = fields[1];
                contracts.put(block, new LinkedHashMap<>());
            } else if (fields[0].equals("member")) {
                if (block == null || fields.length != 6) throw new IllegalArgumentException("Bad metadata member: " + line);
                if (contracts.get(block).putIfAbsent(fields[1], fields[2]) != null)
                    throw new IllegalArgumentException("Duplicate member in generated metadata: " + block + "." + fields[1]);
            } else if (fields[0].equals("end")) {
                if (block == null) throw new IllegalArgumentException("Stray metadata block end");
                block = null;
            } else if (!line.isBlank() && !line.startsWith("COMBATANT_UNIFORM_BINDINGS\t")) {
                throw new IllegalArgumentException("Unexpected metadata: " + line);
            }
        }
        if (block != null || contracts.isEmpty()) throw new IllegalArgumentException("Incomplete or empty generated uniform metadata");
        String metadataHash = ShaderLayoutCache.sha256(Files.readAllBytes(metadataFile));
        boolean reuseVerified = cache != null && metadataHash.equals(cache.previousMetadataHash);
        int checked = 0;
        int skipped = 0;
        for (String root : sourceRoots.split(java.io.File.pathSeparator)) {
            Path sourceRoot = Path.of(root);
            if (!Files.isDirectory(sourceRoot)) throw new IllegalArgumentException("Missing Java source root " + sourceRoot);
            try (Stream<Path> paths = Files.walk(sourceRoot)) {
                for (Path java : paths.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
                    String relative = sourceRoot.relativize(java).toString().replace('\\', '/');
                    ScannedJava scan = cache == null ? scanJava(java) : cache.readOrScan(java, relative);
                    if (cache != null && reuseVerified && cache.wasHit(relative)) {
                        checked += scan.references.size();
                        skipped += scan.references.size();
                        continue;
                    }
                    for (Reference reference : scan.references) {
                        Map<String, String> members = contracts.get(reference.block);
                        if (reference.kind == 0) {
                            if (members == null)
                                throw new IllegalArgumentException(java + ": unknown shader block " + reference.block);
                        } else if (reference.kind == 1) {
                            if (members == null || !members.containsKey(reference.field))
                                throw new IllegalArgumentException(java + ": " + reference.block + "." + reference.field + " is missing");
                        } else {
                            String actual = members == null ? null : members.get(reference.field);
                            boolean compatible = actual != null && switch (reference.operation) {
                                case "floats" -> actual.matches("float|vec[234]|mat[234](x[234])?");
                                case "ints" -> actual.matches("int|uint|bool|[iub]vec[234]");
                                default -> reference.operation.equals(actual);
                            };
                            if (!compatible)
                                throw new IllegalArgumentException(java + ": " + reference.block + "." + reference.field
                                        + " is " + (actual == null ? "missing" : actual) + ", but written as " + reference.operation);
                        }
                        checked++;
                    }
                }
            }
        }
        if (checked == 0) throw new IllegalArgumentException("No Java uniform bindings were verified");
        if (cache != null) {
            cache.save(metadataHash);
            System.out.println("Uniform verifier cache: " + cache.hits + " hits, " + cache.misses + " misses, "
                    + skipped + " previously validated references reused");
        }
        System.out.println("Verified " + checked + " static Java GLSL binding references");
    }

    private static ScannedJava scanJava(Path java) throws IOException {
        String source = stripComments(Files.readString(java, StandardCharsets.UTF_8));
        if (!source.contains("ShaderUniformBindings")) return new ScannedJava(List.of());
        List<Reference> references = new ArrayList<>();
        Map<String, String> blocks = new LinkedHashMap<>();
        Matcher matcher = DECLARED_BLOCK.matcher(source);
        while (matcher.find()) {
            blocks.put(matcher.group(1), matcher.group(2));
            references.add(new Reference(0, matcher.group(2), "", ""));
        }
        Map<String, String> writers = new LinkedHashMap<>();
        matcher = DECLARED_WRITER.matcher(source);
        while (matcher.find()) {
            String owner = blocks.get(matcher.group(2));
            if (owner == null) throw new IllegalArgumentException(java + ": cannot resolve writer " + matcher.group(1));
            writers.put(matcher.group(1), owner);
        }
        matcher = SELECTED_WRITER.matcher(source);
        while (matcher.find()) {
            String left = writers.get(matcher.group(2)), right = writers.get(matcher.group(3));
            if (left != null && left.equals(right)) writers.put(matcher.group(1), left);
        }
        matcher = MEMBER_READ.matcher(source);
        while (matcher.find()) {
            String owner = blocks.get(matcher.group(1));
            if (owner != null) references.add(new Reference(1, owner, matcher.group(2), ""));
        }
        matcher = WRITES.matcher(source);
        while (matcher.find()) {
            String expression = source.substring(expressionStart(source, matcher.start()), matcher.start());
            String binding = null;
            int lastPosition = -1;
            for (Map.Entry<String, String> writer : writers.entrySet()) {
                Matcher reference = Pattern.compile("\\b" + Pattern.quote(writer.getKey()) + "\\b").matcher(expression);
                while (reference.find()) {
                    if (reference.start() >= lastPosition) {
                        binding = writer.getValue();
                        lastPosition = reference.start();
                    }
                }
            }
            if (binding == null)
                throw new IllegalArgumentException(java + ": cannot resolve generated writer for ."
                        + matcher.group(1) + "(\"" + matcher.group(2) + "\")");
            references.add(new Reference(2, binding, matcher.group(2), matcher.group(1)));
        }
        return new ScannedJava(List.copyOf(references));
    }

    /** Persistent reference extraction cache; every invocation revalidates references against current metadata. */
    private static final class VerificationCache {
        private static final int MAGIC = 0x55435631;
        private static final int VERSION = 2;
        private final Path index;
        private final String generatorHash;
        private final ChangedFiles changes;
        private String previousMetadataHash;
        private final Set<String> hitFiles = new HashSet<>();
        private final Map<String, FileEntry> previous = new HashMap<>();
        private final Map<String, FileEntry> current = new HashMap<>();
        int hits;
        int misses;

        private record FileEntry(long size, long modified, String key, ScannedJava scan) { }

        VerificationCache(Path directory, Path generatorSource, ChangedFiles changes) throws IOException {
            if (!Files.isRegularFile(generatorSource))
                throw new IllegalArgumentException("Missing UniformCodegen source for cache invalidation: " + generatorSource);
            this.generatorHash = ShaderLayoutCache.sha256(Files.readAllBytes(generatorSource));
            this.changes = changes;
            this.index = directory.toAbsolutePath().normalize().resolve("java-references.idx");
            if (!Files.isRegularFile(index)) return;
            try (DataInputStream in = new DataInputStream(Files.newInputStream(index))) {
                if (in.readInt() != MAGIC || in.readInt() != VERSION || !in.readUTF().equals(generatorHash)) return;
                previousMetadataHash = in.readUTF();
                int count = ShaderLayoutCache.checkedCount(in.readInt(), 150000);
                for (int i = 0; i < count; i++) {
                    String path = in.readUTF();
                    long size = in.readLong(), modified = in.readLong();
                    String key = in.readUTF();
                    int refs = ShaderLayoutCache.checkedCount(in.readInt(), 200000);
                    List<Reference> references = new ArrayList<>(refs);
                    for (int j = 0; j < refs; j++) {
                        int kind = in.readInt();
                        String block = in.readUTF(), field = in.readUTF(), op = in.readUTF();
                        if (kind < 0 || kind > 2) throw new IOException("Invalid cached Java reference kind");
                        references.add(new Reference(kind, block, field, op));
                    }
                    if (size < 0) throw new IOException("Invalid cached Java reference entry");
                    previous.put(path, new FileEntry(size, modified, key, new ScannedJava(List.copyOf(references))));
                }
                if (in.read() != -1) throw new IOException("Trailing Java reference cache data");
            } catch (IOException | IllegalArgumentException failure) {
                previous.clear();
                previousMetadataHash = null;
            }
        }

        boolean wasHit(String relative) {
            return hitFiles.contains(relative);
        }

        ScannedJava readOrScan(Path java, String relative) throws IOException {
            BasicFileAttributes attributes = Files.readAttributes(java, BasicFileAttributes.class);
            long modified = attributes.lastModifiedTime().to(TimeUnit.NANOSECONDS);
            String key = String.valueOf(attributes.fileKey());
            FileEntry previousEntry = previous.get(relative);
            if (previousEntry != null && !changes.includes(java) && previousEntry.size == attributes.size()
                    && previousEntry.modified == modified && previousEntry.key.equals(key)) {
                hits++;
                hitFiles.add(relative);
                current.put(relative, previousEntry);
                return previousEntry.scan;
            }
            misses++;
            ScannedJava scan = scanJava(java);
            current.put(relative, new FileEntry(attributes.size(), modified, key, scan));
            return scan;
        }

        void save(String metadataHash) {
            Path temp = null;
            try {
                Files.createDirectories(index.getParent());
                temp = Files.createTempFile(index.getParent(), "uniform-references-", ".tmp");
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(temp))) {
                    out.writeInt(MAGIC);
                    out.writeInt(VERSION);
                    out.writeUTF(generatorHash);
                    out.writeUTF(metadataHash);
                    out.writeInt(current.size());
                    for (String path : current.keySet().stream().sorted().toList()) {
                        FileEntry entry = current.get(path);
                        out.writeUTF(path);
                        out.writeLong(entry.size);
                        out.writeLong(entry.modified);
                        out.writeUTF(entry.key);
                        out.writeInt(entry.scan.references.size());
                        for (Reference ref : entry.scan.references) {
                            out.writeInt(ref.kind);
                            out.writeUTF(ref.block);
                            out.writeUTF(ref.field);
                            out.writeUTF(ref.operation);
                        }
                    }
                }
                replaceAtomically(temp, index);
            } catch (IOException ignored) {
                // Verification never depends on the cache being writable.
            } finally {
                if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
            }
        }
    }

    private static int expressionStart(String source, int end) {
        int parentheses = 0;
        for (int i = end - 1; i >= 0; i--) {
            char c = source.charAt(i);
            if (c == ')') parentheses++;
            else if (c == '(') parentheses--;
            else if (parentheses == 0 && (c == ';' || c == '{' || c == '}')) return i + 1;
        }
        return 0;
    }

    private static boolean isShaderSource(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".vert") || name.endsWith(".frag") || name.endsWith(".geom")
                || name.endsWith(".comp") || name.endsWith(".glsl");
    }

    private static List<Binding> parseAll(String source, String file) {
        String withoutComments = stripComments(source);
        Matcher matcher = BLOCK.matcher(withoutComments);
        ArrayList<String> names = new ArrayList<>();
        while (matcher.find()) {
            String layout = matcher.group(1);
            if (Pattern.compile("(?:^|,)\\s*std(?:140|430)\\s*(?:,|$)").matcher(layout).find()) {
                String name = matcher.group(3);
                if (!names.contains(name)) names.add(name);
            }
        }
        ArrayList<Binding> bindings = new ArrayList<>(names.size());
        for (String name : names) bindings.add(parse(source, file, name));
        return bindings;
    }

    /**
     * Checks the ordered member prefix recursively, including relative offsets, types,
     * array shape and stride. This is a layout compatibility check, not a comparison
     * of binding slots or shader access qualifiers.
     */
    private static boolean layoutSubset(Layout smaller, Layout larger) {
        if (smaller.size > larger.size || smaller.members.size() > larger.members.size()) return false;
        for (int i = 0; i < smaller.members.size(); i++) {
            Member a = smaller.members.get(i), b = larger.members.get(i);
            if (!a.name.equals(b.name) || !a.type.equals(b.type) || a.offset != b.offset
                    || a.count != b.count || a.array != b.array || a.stride != b.stride
                    || (a.nested == null) != (b.nested == null)) return false;
            if (a.nested != null && !layoutSubset(a.nested, b.nested)) return false;
        }
        return true;
    }

    private static String signature(Binding binding) {
        StringBuilder value = new StringBuilder(binding.standard.name()).append(':').append(binding.layout.size);
        appendSignature(value, binding.layout);
        return value.toString();
    }

    private static void appendSignature(StringBuilder value, Layout layout) {
        for (Member member : layout.members) {
            value.append('|').append(member.name).append(':').append(member.type).append(':')
                    .append(member.offset).append(':').append(member.count).append(':').append(member.stride);
            if (member.nested != null) appendSignature(value, member.nested);
        }
    }

    private static void writeMetadata(Path output, List<MetadataBinding> bindings) throws IOException {
        Path target = output.resolve("combatant/uniform-bindings-v3.tsv");
        Files.createDirectories(target.getParent());
        // Remove artifacts left by older generator versions so they cannot be packaged accidentally.
        Files.deleteIfExists(target.resolveSibling("uniform-bindings-v1.tsv"));
        Files.deleteIfExists(target.resolveSibling("uniform-bindings-v2.tsv"));
        StringBuilder text = new StringBuilder("COMBATANT_UNIFORM_BINDINGS\t3\n");
        for (MetadataBinding metadata : bindings) {
            Binding binding = metadata.binding;
            text.append("block\t").append(metadata.key).append('\t').append(binding.blockName).append('\t')
                    .append(binding.standard.name().toLowerCase(Locale.ROOT)).append('\t')
                    .append(binding.layout.size).append('\n');
            appendMetadata(text, binding.layout, "");
            text.append("end\n");
        }
        String value = text.toString();
        if (!Files.exists(target) || !Files.readString(target, StandardCharsets.UTF_8).equals(value)) {
            Files.writeString(target, value, StandardCharsets.UTF_8);
        }
    }

    /**
     * Writes member rows in declaration order. Nested names use dot-separated paths;
     * offsets remain relative to each containing struct. Counts are zero for an
     * unsized array and one for a scalar member; stride is zero for nonarrays.
     */
    private static void appendMetadata(StringBuilder text, Layout layout, String prefix) {
        for (Member member : layout.members) {
            String path = prefix + member.name;
            text.append("member\t").append(path).append('\t').append(member.type).append('\t')
                    .append(member.offset).append('\t').append(member.count).append('\t')
                    .append(member.stride).append('\n');
            if (member.nested != null) appendMetadata(text, member.nested, path + ".");
        }
    }

    private static Binding parse(String source, String file, String requestedBlock) {
        Map<String, Constant> defines = new HashMap<>();
        String withoutComments = stripComments(source);
        Matcher defineMatcher = DEFINE.matcher(withoutComments);
        while (defineMatcher.find()) {
            String value = defineMatcher.group(2).replaceAll("//.*$", "").trim();
            if (!value.isEmpty()) {
                addConstant(defines, defineMatcher.group(1), value,
                        file + ": conflicting definitions for #define " + defineMatcher.group(1));
            }
        }
        Matcher integerMatcher = INTEGER_CONSTANT.matcher(withoutComments);
        while (integerMatcher.find()) {
            String name = integerMatcher.group(1);
            String value = integerMatcher.group(2).trim();
            addConstant(defines, name, value, file + ": conflicting GLSL integer constant " + name);
        }
        Map<String, List<Member>> structs = new LinkedHashMap<>();
        Matcher structMatcher = STRUCT.matcher(withoutComments);
        while (structMatcher.find()) {
            String name = structMatcher.group(1);
            if (structs.putIfAbsent(name, parseMembers(structMatcher.group(2), defines, file)) != null)
                throw new IllegalArgumentException(file + ": duplicate GLSL struct " + name);
        }
        List<Binding> candidates = new ArrayList<>();
        Matcher block = BLOCK.matcher(withoutComments);
        while (block.find()) {
            String layoutText = block.group(1);
            boolean std140 = Pattern.compile("(?:^|,)\\s*std140\\s*(?:,|$)").matcher(layoutText).find();
            boolean std430 = Pattern.compile("(?:^|,)\\s*std430\\s*(?:,|$)").matcher(layoutText).find();
            if (!std140 && !std430) continue;
            String blockName = block.group(3);
            if (requestedBlock != null && !requestedBlock.equals(blockName)) continue;
            if (std140 && std430) throw new IllegalArgumentException(file + ": both std140 and std430 declared for " + blockName);
            if (block.group(2).equals("buffer") && std140)
                throw new IllegalArgumentException(file + ": std140 storage buffers are not supported");
            if (layoutText.matches("(?s).*\\b(row_major|offset|align)\\b.*"))
                throw new IllegalArgumentException(file + ": explicit offset/align and row_major require a dedicated generator extension");
            int close = withoutComments.indexOf('}', block.end());
            if (close < 0 || withoutComments.substring(block.end(), close).contains("{"))
                throw new IllegalArgumentException(file + ": nested block declaration is invalid: " + blockName);
            String body = withoutComments.substring(block.end(), close);
            List<Member> members = parseMembers(body, defines, file + " " + blockName);
            validateRuntimeArrays(members, block.group(2).equals("buffer"), file + " " + blockName);
            Standard standard = std140 ? Standard.STD140 : Standard.STD430;
            Layout layout = layout(members, structs, standard, new HashSet<>(), file);
            String className = upperCamel(blockName) + "Binding";
            if (!CLASS_NAME.matcher(className).matches()) {
                throw new IllegalArgumentException(file + ": block name cannot produce a Java binding class: " + blockName);
            }
            candidates.add(new Binding(className, blockName, standard, layout, structs, file));
        }
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException(file + ": no explicit std140/std430 block"
                    + (requestedBlock == null ? " found" : " named " + requestedBlock));
        }
        if (candidates.size() > 1) {
            Binding first = candidates.getFirst();
            for (int i = 1; i < candidates.size(); i++) {
                Binding other = candidates.get(i);
                if (!first.blockName.equals(other.blockName)) {
                    throw new IllegalArgumentException(file + ": multiple std140/std430 blocks "
                            + candidates.stream().map(Binding::blockName).toList()
                            + "; select one with shader/path#BlockName");
                }
                // Both sides of an #if/#else may declare the same block with different
                // readonly/writeonly qualifiers. These do not affect std140/std430 layout.
                // Do not silently accept conditional declarations with incompatible layouts.
                if (!signature(first).equals(signature(other))) {
                    throw new IllegalArgumentException(file + ": incompatible conditional layouts for block "
                            + first.blockName);
                }
            }
        }
        return candidates.getFirst();
    }

    private static String stripComments(String input) {
        return input.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//[^\\r\\n]*", " ");
    }

    private record Constant(String expression, String conflict) { }

    private static void addConstant(Map<String, Constant> defines, String name, String value, String conflict) {
        defines.merge(name, new Constant(value, null), (previous, next) ->
                previous.conflict != null || previous.expression.equals(next.expression)
                        ? previous : new Constant(previous.expression, conflict));
    }

    private static List<Member> parseMembers(String body, Map<String, Constant> defines, String context) {
        List<Member> members = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (String raw : body.split(";", -1)) {
            String declaration = raw.trim();
            if (declaration.isEmpty()) continue;
            Matcher parsed = MEMBER_DECLARATION.matcher(declaration);
            if (!parsed.matches()) {
                throw new IllegalArgumentException(context + ": unsupported GLSL declaration '" + declaration + "'");
            }
            // Square matrix aliases share one metadata and generated layout type.
            String type = switch (parsed.group(1)) {
                case "mat2x2" -> "mat2";
                case "mat3x3" -> "mat3";
                case "mat4x4" -> "mat4";
                default -> parsed.group(1);
            };
            for (String part : splitDeclarators(parsed.group(2), context, declaration)) {
                Matcher member = MEMBER_DECLARATOR.matcher(part.trim());
                if (!member.matches()) {
                    throw new IllegalArgumentException(context + ": unsupported GLSL declarator '" + part.trim()
                            + "' in '" + declaration + "'");
                }
                String name = member.group(1);
                if (!names.add(name)) throw new IllegalArgumentException(context + ": duplicate member " + name);
                boolean array = member.group(2) != null;
                boolean runtimeArray = array && member.group(2).isBlank();
                int count = runtimeArray ? 0 : array ? evaluate(member.group(2), defines, new HashSet<>()) : 1;
                if (!runtimeArray && count <= 0) {
                    throw new IllegalArgumentException(context + ": array must have positive fixed length: " + name);
                }
                members.add(new Member(type, name, array, count));
            }
        }
        return members;
    }

    /** Commas inside GLSL array-size expressions are not declaration separators. */
    private static List<String> splitDeclarators(String source, String context, String declaration) {
        List<String> parts = new ArrayList<>();
        int brackets = 0, parentheses = 0, start = 0;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            switch (c) {
                case '[' -> brackets++;
                case ']' -> brackets--;
                case '(' -> parentheses++;
                case ')' -> parentheses--;
                case ',' -> {
                    if (brackets == 0 && parentheses == 0) {
                        String part = source.substring(start, i).trim();
                        if (part.isEmpty()) throw new IllegalArgumentException(context
                                + ": empty GLSL declarator in '" + declaration + "'");
                        parts.add(part);
                        start = i + 1;
                    }
                }
                default -> { }
            }
            if (brackets < 0 || parentheses < 0) {
                throw new IllegalArgumentException(context + ": unbalanced GLSL declaration '" + declaration + "'");
            }
        }
        if (brackets != 0 || parentheses != 0 || source.substring(start).isBlank()) {
            throw new IllegalArgumentException(context + ": malformed GLSL declaration '" + declaration + "'");
        }
        parts.add(source.substring(start).trim());
        return parts;
    }

    /**
     * Rejects an unsized array unless it is the final member of a storage block.
     * Nested structs are checked with storage admission disabled.
     */
    private static void validateRuntimeArrays(List<Member> members, boolean storage, String context) {
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).count == 0 && (!storage || i != members.size() - 1)) {
                throw new IllegalArgumentException(context + ": runtime array must be the last member of a storage block: " + members.get(i).name);
            }
        }
    }

    private static int evaluate(String expression, Map<String, Constant> defines, Set<String> seen) {
        class Expression {
            int pos;
            final String s;
            Expression(String s) { this.s = s; }
            void spaces() { while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++; }
            boolean eat(char c) { spaces(); if (pos < s.length() && s.charAt(pos) == c) { pos++; return true; } return false; }
            int expression() {
                int value = term();
                while (true) {
                    if (eat('+')) value = Math.addExact(value, term());
                    else if (eat('-')) value = Math.subtractExact(value, term());
                    else return value;
                }
            }
            int term() {
                int value = factor();
                while (true) {
                    if (eat('*')) value = Math.multiplyExact(value, factor());
                    else if (eat('/')) { int divisor = factor(); if (divisor == 0) throw new IllegalArgumentException("Division by zero"); value /= divisor; }
                    else return value;
                }
            }
            int factor() {
                if (eat('+')) return factor();
                if (eat('-')) return Math.negateExact(factor());
                if (eat('(')) {
                    int value = expression();
                    if (!eat(')')) throw new IllegalArgumentException("Unclosed constant expression: " + s);
                    return value;
                }
                spaces();
                int start = pos;
                while (pos < s.length() && (Character.isLetterOrDigit(s.charAt(pos)) || s.charAt(pos) == '_')) pos++;
                if (start == pos) throw new IllegalArgumentException("Unexpected token in GLSL constant expression: " + s);
                String token = s.substring(start, pos);
                if (Character.isDigit(token.charAt(0))) return Integer.parseInt(token);
                Constant constant = defines.get(token);
                if (constant == null) throw new IllegalArgumentException("Unknown GLSL array constant " + token + " in " + s);
                // Variant-specific binding slots do not affect packing; array dimensions must be unambiguous.
                if (constant.conflict != null) throw new IllegalArgumentException(constant.conflict);
                if (!seen.add(token)) throw new IllegalArgumentException("Recursive GLSL #define: " + token);
                try { return evaluate(constant.expression, defines, seen); }
                finally { seen.remove(token); }
            }
        }
        Expression parser = new Expression(expression);
        int n = parser.expression();
        parser.spaces();
        if (parser.pos != expression.length()) throw new IllegalArgumentException("Unsupported GLSL constant expression: " + expression);
        return n;
    }

    private enum Standard { STD140, STD430 }
    private static final class Member {
        final String type, name;
        final boolean array;
        final int count;
        int offset, stride, occupied;
        Layout nested;
        Member(String type, String name, boolean array, int count) {
            this.type = type; this.name = name; this.array = array; this.count = count;
        }
    }
    private record Layout(List<Member> members, int alignment, int size) { }
    private record Binding(String className, String blockName, Standard standard, Layout layout,
                           Map<String, List<Member>> structs, String source) { }
    private record MetadataBinding(String key, Binding binding) { }
    private record Value(int alignment, int size, int columns, int rows, boolean floating, boolean bool, boolean matrix) { }

    /**
     * Returns byte alignment and occupied extent for supported 32-bit scalar, vector
     * and column-major matrix types, or null for a name requiring struct resolution.
     * A three-component vector occupies 12 bytes; array or matrix-column padding
     * is applied separately according to the packing standard.
     */
    private static Value primitive(String name, Standard standard) {
        if (name.equals("float") || name.equals("int") || name.equals("uint") || name.equals("bool"))
            return new Value(4, 4, 1, 1, name.equals("float"), name.equals("bool"), false);
        Matcher vector = Pattern.compile("([biu]?vec)([234])").matcher(name);
        if (vector.matches()) {
            int rows = Integer.parseInt(vector.group(2));
            return new Value(rows == 2 ? 8 : 16, rows * 4, 1, rows, name.startsWith("vec"), name.startsWith("bvec"), false);
        }
        Matcher matrix = Pattern.compile("mat([234])(?:x([234]))?").matcher(name);
        if (matrix.matches()) {
            int columns = Integer.parseInt(matrix.group(1));
            int rows = matrix.group(2) == null ? columns : Integer.parseInt(matrix.group(2));
            int columnAlignment = rows == 2 ? 8 : 16;
            int matrixStride = align(rows * 4, standard == Standard.STD140 ? 16 : columnAlignment);
            return new Value(Math.max(columnAlignment, standard == Standard.STD140 ? 16 : 1), matrixStride * columns,
                    columns, rows, true, false, true);
        }
        return null;
    }

    /**
     * Computes fresh member offsets, strides and occupied extents in declaration order.
     * A fixed-size struct is padded to its maximum member alignment (at least 16
     * for std140); an unsized tail leaves the extent at its starting offset.
     * Nested layouts are expanded recursively; the visiting set detects recursive types.
     * Checked arithmetic rejects byte extents that exceed the signed int range.
     */
    private static Layout layout(List<Member> declarations, Map<String, List<Member>> structs,
                                 Standard standard, Set<String> visiting, String context) {
        List<Member> members = new ArrayList<>();
        int cursor = 0, maximumAlignment = 1;
        for (Member declaration : declarations) {
            Member m = new Member(declaration.type, declaration.name, declaration.array, declaration.count);
            Value p = primitive(m.type, standard);
            int size, alignment;
            if (p != null) { alignment = p.alignment; size = p.size; }
            else {
                List<Member> nested = structs.get(m.type);
                if (nested == null) throw new IllegalArgumentException(context + ": unsupported GLSL member type " + m.type);
                validateRuntimeArrays(nested, false, context + " struct " + m.type);
                if (!visiting.add(m.type)) throw new IllegalArgumentException(context + ": recursive GLSL struct " + m.type);
                try { m.nested = layout(nested, structs, standard, visiting, context); }
                finally { visiting.remove(m.type); }
                alignment = m.nested.alignment;
                size = m.nested.size;
            }
            if (m.array) alignment = Math.max(alignment, standard == Standard.STD140 ? 16 : 1);
            m.stride = m.array ? align(size, alignment) : 0;
            m.occupied = m.array ? Math.multiplyExact(m.stride, m.count) : size;
            cursor = align(cursor, alignment);
            m.offset = cursor;
            cursor = Math.addExact(cursor, m.occupied);
            maximumAlignment = Math.max(maximumAlignment, alignment);
            members.add(m);
        }
        maximumAlignment = Math.max(maximumAlignment, standard == Standard.STD140 ? 16 : 1);
        return new Layout(members, maximumAlignment, runtimeArray(members) == null ? align(cursor, maximumAlignment) : cursor);
    }

    private static Member runtimeArray(List<Member> members) {
        return !members.isEmpty() && members.getLast().count == 0 ? members.getLast() : null;
    }

    private static int align(int size, int alignment) { return Math.multiplyExact((Math.addExact(size, alignment - 1) / alignment), alignment); }

    private static String emit(Binding b) {
        Member runtime = runtimeArray(b.layout.members);
        StringBuilder out = new StringBuilder();
        line(out, "/* Generated by tools/uniform-codegen/UniformCodegen.java from " + Path.of(b.source).getFileName().toString() + ". DO NOT EDIT. */");
        line(out, "package " + PACKAGE + ";");
        line(out, "");
        line(out, "import java.nio.ByteBuffer;");
        line(out, "import java.nio.ByteOrder;");
        line(out, "import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;");
        if (b.standard == Standard.STD140) {
            line(out, "import com.mojang.renderpearl.api.buffers.GpuBufferSlice;");
            line(out, "import combatant.client.render.engine.core.CombatantRenderSystem;");
        }
        if (b.standard == Standard.STD430) {
            line(out, "import combatant.client.render.engine.rhi.shader.Std430StructLayout;");
            line(out, "import combatant.client.render.engine.rhi.shader.Std430Type;");
        }
        if (containsMatrix(b.layout)) {
            line(out, "import org.joml.*;");
        }
        line(out, "");
        line(out, "/** Generated " + b.standard.name().toLowerCase(Locale.ROOT) + " CPU layout for GLSL block " + b.blockName + ". */");
        line(out, "public final class " + b.className + " {");
        line(out, "    public static final String BLOCK_NAME = \"" + b.blockName + "\";");
        line(out, "    public static final String STANDARD = \"" + b.standard.name().toLowerCase(Locale.ROOT) + "\";");
        line(out, "    public static final int SIZE = " + b.layout.size + ";");
        emitOffsets(out, b.layout, "", 0);
        if (b.standard == Standard.STD430) {
            line(out, "    public static final Std430StructLayout LAYOUT = " + layoutExpression(b.layout, "        ") + ";");
        }
        if (runtime != null) {
            line(out, "    public static int size(int runtimeArrayLength) {");
            line(out, "        if (runtimeArrayLength < 0) throw new IllegalArgumentException(\"runtimeArrayLength\");");
            line(out, "        return Math.addExact(SIZE, Math.multiplyExact(" + runtime.stride + ", runtimeArrayLength));");
            line(out, "    }");
        }
        line(out, "");
        line(out, "    private " + b.className + "() { }");
        line(out, "");
        line(out, "    public static final class Writer implements CombatantUniformAllocator.UniformWriter {");
        line(out, "        private final ByteBuffer data;");
        line(out, "        private final ByteBuffer readView;");
        if (runtime != null) line(out, "        private final int runtimeArrayLength;");
        line(out, "        public Writer(" + (runtime == null ? "" : "int runtimeArrayLength") + ") {");
        if (runtime != null) line(out, "            this.runtimeArrayLength = runtimeArrayLength;");
        line(out, "            data = ByteBuffer.allocateDirect(" + (runtime == null ? "SIZE" : "size(runtimeArrayLength)") + ").order(ByteOrder.nativeOrder());");
        line(out, "            readView = data.asReadOnlyBuffer().order(data.order());");
        line(out, "        }");
        line(out, "        public int byteSize() { return data.capacity(); }");
        line(out, "        public ByteBuffer buffer() { return readView.position(0).limit(byteSize()); }");
        line(out, "        @Override public void write(ByteBuffer target) {");
        line(out, "            if (target.remaining() < byteSize()) throw new IllegalArgumentException(\"GPU destination smaller than \" + byteSize());");
        line(out, "            int position = target.position();");
        line(out, "            target.put(position, data, 0, byteSize());");
        line(out, "            target.position(position + byteSize());");
        line(out, "        }");
        if (b.standard == Standard.STD140) {
            line(out, "        public GpuBufferSlice upload(int expectedWritesPerFrame) {");
            line(out, "            return CombatantRenderSystem.uniforms().write(");
            line(out, "                    \"Combatant - \" + BLOCK_NAME + \" UBO\", SIZE, expectedWritesPerFrame, this);");
            line(out, "        }");
        }
        line(out, "");
        emitSetters(out, b.layout, b.standard, "", "", "", new ArrayList<>());
        line(out, "    }");
        line(out, "}");
        return out.toString();
    }

    private static String layoutExpression(Layout l, String prefix) {
        StringBuilder sb = new StringBuilder("Std430StructLayout.builder()");
        for (Member m : l.members) {
            if (m.nested != null) {
                sb.append(m.count == 0 ? ".runtimeStructArray(\"" : m.array ? ".structArray(\"" : ".struct(\"").append(m.name).append("\", ")
                        .append(layoutExpression(m.nested, prefix + "    "));
                if (m.array && m.count != 0) sb.append(", ").append(m.count);
                sb.append(")");
            } else {
                sb.append(m.count == 0 ? ".runtimeArray(\"" : m.array ? ".array(\"" : ".member(\"").append(m.name).append("\", Std430Type.")
                        .append(m.type.toUpperCase(Locale.ROOT)).append(m.array && m.count != 0 ? ", " + m.count + ")" : ")");
            }
        }
        return sb.append(".build()").toString();
    }

    private static boolean containsMatrix(Layout l) {
        for (Member m : l.members) if (m.nested != null ? containsMatrix(m.nested) : m.type.startsWith("mat")) return true;
        return false;
    }

    /**
     * Emits absolute byte offsets for the first element of each nested path and
     * separate array count/stride constants; runtime element indices are not folded
     * into the offset constants.
     */
    private static void emitOffsets(StringBuilder out, Layout l, String prefix, int base) {
        for (Member m : l.members) {
            String key = prefix + m.name;
            String constant = "OFFSET_" + constantName(key);
            line(out, "    public static final int " + constant + " = " + (base + m.offset) + ";");
            if (m.array) {
                line(out, "    public static final int COUNT_" + constantName(key) + " = " + m.count + ";");
                line(out, "    public static final int STRIDE_" + constantName(key) + " = " + m.stride + ";");
            }
            if (m.nested != null) emitOffsets(out, m.nested, key + "_", base + m.offset);
        }
    }

    private static String upperCamel(String name) {
        StringBuilder out = new StringBuilder();
        for (String piece : name.split("_+")) {
            if (piece.isEmpty()) continue;
            out.append(Character.toUpperCase(piece.charAt(0))).append(piece.substring(1));
        }
        return out.toString();
    }

    private static String constantName(String s) {
        return s.replaceAll("([a-z0-9])([A-Z])", "$1_$2").replaceAll("[^A-Za-z0-9]+", "_").toUpperCase(Locale.ROOT);
    }

    private record Index(String variable, int count, int stride) { }

    private static void emitSetters(StringBuilder out, Layout l, Standard standard, String path, String base,
                                    String javaName, List<Index> indices) {
        for (Member m : l.members) {
            String componentName = javaName + upperCamel(m.name);
            String offset = base.isEmpty() ? Integer.toString(m.offset) : base + " + " + m.offset;
            List<Index> next = new ArrayList<>(indices);
            if (m.array) {
                String indexName = "index" + next.size();
                next.add(new Index(indexName, m.count, m.stride));
                offset += " + " + indexName + " * " + m.stride;
            }
            if (m.nested != null) {
                emitSetters(out, m.nested, standard, path + m.name + ".", offset, componentName, next);
                continue;
            }
            Value value = primitive(m.type, Standard.STD430);
            StringBuilder args = new StringBuilder();
            StringBuilder checks = new StringBuilder();
            for (Index i : next) {
                if (!args.isEmpty()) args.append(", ");
                args.append("int ").append(i.variable);
                checks.append("            if (").append(i.variable).append(" < 0 || ").append(i.variable).append(" >= ")
                        .append(i.count == 0 ? "runtimeArrayLength" : Integer.toString(i.count)).append(") throw new IndexOutOfBoundsException(\"").append(path).append(m.name)
                        .append(" ").append(i.variable).append("=\" + ").append(i.variable).append(");\n");
            }
            int componentCount = value.columns * value.rows;
            if (value.matrix && value.columns == value.rows) {
                if (!args.isEmpty()) args.append(", ");
                args.append(matrixType(value)).append(" value");
            } else {
                for (int component = 0; component < componentCount; component++) {
                    if (!args.isEmpty()) args.append(", ");
                    args.append(value.bool ? "boolean" : value.floating ? "float" : "int").append(" v").append(component);
                }
            }
            line(out, "        public Writer set" + componentName + "(" + args + ") {");
            out.append(checks);
            line(out, "            int pos = " + offset + ";");
            if (value.matrix) {
                if (value.columns == value.rows) line(out, "            if (value == null) throw new IllegalArgumentException(\"" + m.name + " matrix is null\");");
                int matrixStride = align(value.rows * 4, standard == Standard.STD140 ? 16 : value.rows == 2 ? 8 : 16);
                for (int col = 0; col < value.columns; col++) {
                    for (int row = 0; row < value.rows; row++) {
                        line(out, "            data.putFloat(pos + " + (col * matrixStride + row * 4)
                                + ", " + (value.columns == value.rows ? "value.m" + col + row + "()" : "v" + (col * value.rows + row)) + ");");
                    }
                }
            } else {
                for (int component = 0; component < componentCount; component++) {
                    line(out, "            data.put" + (value.floating ? "Float" : "Int") + "(pos + " + (component * 4)
                            + ", " + (value.bool ? "(v" + component + " ? 1 : 0)" : "v" + component) + ");");
                }
            }
            line(out, "            return this;");
            line(out, "        }");
        }
    }

    private static String matrixType(Value v) {
        String suffix = v.columns == v.rows ? Integer.toString(v.columns) : v.columns + "x" + v.rows;
        return "Matrix" + suffix + "fc";
    }

    private static void line(StringBuilder out, String s) { out.append(s).append('\n'); }

    private static void selfTest() {
        // GLSL allows several variables of one type, including independently sized arrays.
        testLayout("vec4 p0, p1, p2, p3; uvec4 style;", Standard.STD430, 80,
                new int[]{0, 16, 32, 48, 64}, new int[]{0, 0, 0, 0, 0});
        testLayout("vec4 a, b[2]; vec2 c, d; float e;", Standard.STD140, 80,
                new int[]{0, 16, 48, 56, 64}, new int[]{0, 16, 0, 0, 0});
        testLayout("vec4 a, b[2]; vec2 c, d; float e;", Standard.STD430, 80,
                new int[]{0, 16, 48, 56, 64}, new int[]{0, 16, 0, 0, 0});
        testLayout("highp vec4 a, b; mediump vec2 uv; precise float tint;", Standard.STD430, 48,
                new int[]{0, 16, 32, 40}, new int[]{0, 0, 0, 0});
        testLayout("float a; vec3 b; float c; vec2 d;", Standard.STD140, 48,
                new int[]{0, 16, 28, 32}, new int[]{0,0,0,0});
        testLayout("float a; vec3 b; float c; vec2 d;", Standard.STD430, 48,
                new int[]{0, 16, 28, 32}, new int[]{0,0,0,0});
        testLayout("float a[3]; vec2 b[2]; mat2 c; mat3 d;", Standard.STD140, 160,
                new int[]{0,48,80,112}, new int[]{16,16,0,0});
        testLayout("float a[3]; vec2 b[2]; mat2 c; mat3 d;", Standard.STD430, 96,
                new int[]{0,16,32,48}, new int[]{4,8,0,0});
        String commaStruct = "#define N (2 + 1)\nstruct Face { vec4 p0, p1, p2, p3; vec2 uv[N], extra; }; "
                + "layout(std430) readonly buffer Faces { Face faces[]; };";
        Binding faces = parse(commaStruct, "schematic.vert", null);
        assertEq(96, faces.layout.members.getFirst().stride, "combined struct layout stride");
        if (!emit(faces).contains("OFFSET_FACES_P3 = 48")) throw new AssertionError("missing member offset");
        if (!emit(faces).contains("setFacesUv(int index0, int index1, float v0, float v1)"))
            throw new AssertionError("combined declaration array setter missing");
        mustFail("layout(std430) buffer Bad { vec4 a, a; };", null, "duplicate member a");
        mustFail("layout(std430) buffer Bad { vec4 a,, b; };", null, "empty GLSL declarator");
        mustFail("layout(std430) buffer Bad { vec4 a,; };", null, "malformed GLSL declaration");
        mustFail("layout(std430) buffer Bad { float a[], b; };", null, "last member of a storage block");
        mustFail("layout(std430) buffer Bad { vec4 a[3], b[0]; };", null, "positive fixed length");
        String nested = "struct Child { float x; vec2 uv; };\n" +
                "layout(std430, binding = 1) buffer Node { Child child[2]; float end; };";
        Binding b = parse(nested, "test.comp", null);
        assertEq(40, b.layout.size, "struct size");
        assertEq(32, b.layout.members.get(1).offset, "struct end offset");
        assertEq(16, b.layout.members.getFirst().stride, "struct array stride");
        if (!emit(b).contains("setChildUv(int index0, float v0, float v1)")) throw new AssertionError("nested setters missing");
        String defines = "#define A 4\n#define B (A * 3)\nlayout(std140) uniform Test { vec4 a[B]; };";
        assertEq(192, parse(defines, "test.frag", null).layout.size, "macro expression");
        String conditionalMacros = """
                #ifndef COVERAGE_TABLE
                #define COVERAGE_TABLE
                #ifdef STORAGE
                #define DATA_PARAM
                #define DATA_ARG
                #define BITS(i) words[i]
                #else
                #define DATA_PARAM sampler2D fieldData,
                #define DATA_ARG fieldData,
                #define BITS(i) readWord(fieldData, i)
                #endif
                #define COUNT (2 + 1)
                layout(std140) uniform Test { vec4 values[COUNT]; };
                #undef DATA_PARAM
                #undef DATA_ARG
                #undef BITS
                #endif
                """;
        for (String newline : List.of("\n", "\r\n")) {
            assertEq(48, parse(conditionalMacros.replace("\n", newline), "coverage.glsl", null).layout.size,
                    "empty conditional macros preserve following directives");
            assertEq(48, parse(("#define EMPTY\t \n#define COUNT 3\n"
                    + "layout(std140) uniform Test { vec4 values[COUNT]; };").replace("\n", newline),
                    "empty.glsl", null).layout.size, "empty macro with trailing whitespace");
        }
        mustFail("#define COUNT 3\n#define COUNT 4\nlayout(std140) uniform Bad { vec4 values[COUNT]; };",
                null, "conflicting definitions for #define COUNT");
        String conditionalSlot = """
                #ifdef COMBINED
                #define SLOT 7
                #else
                #define SLOT 5
                #endif
                """;
        assertEq(16, parse(conditionalSlot + "layout(std140, binding = SLOT) uniform Range { ivec4 range; };",
                "material.glsl", null).layout.size, "conditional binding slot does not affect packing");
        mustFail(conditionalSlot + "#define COUNT (SLOT + 1)\n"
                + "layout(std140) uniform Bad { vec4 values[COUNT]; };", null,
                "conflicting definitions for #define SLOT");
        mustFail(conditionalSlot + "#define SLOT 7\n"
                + "struct Child { vec4 values[SLOT]; }; layout(std140) uniform Bad { Child child; };", null,
                "conflicting definitions for #define SLOT");
        assertEq(32, parse("/*\n#define COUNT 9\n*/\n#define COUNT 2\n"
                + "layout(std140) uniform Test { vec4 values[COUNT]; };", "comment.glsl", null).layout.size,
                "commented definitions do not affect packing");
        Binding selected = parse("layout(std140) uniform First { float a; };\n"
                + "layout(std430) buffer Second { float b; };", "multi.glsl", "Second");
        if (!selected.className.equals("SecondBinding")) throw new AssertionError("automatic class name");
        Binding conditional = parse("layout(std430) readonly buffer Shared { uint flags[]; }; "
                + "layout(std430) writeonly buffer Shared { uint flags[]; };", "conditional.glsl", null);
        assertEq(0, conditional.layout.size, "duplicate conditional block");
        mustFail("layout(std430) buffer Shared { vec4 a; }; layout(std430) buffer Shared { vec2 a; };",
                "Shared", "incompatible conditional layouts");
        mustFail("layout(std140) uniform First { float a; }; layout(std430) buffer Second { float b; };",
                null, "multiple std140/std430 blocks");
        Binding rain = parse("struct Drop { vec4 center; vec4 motion; }; layout(std430) buffer RainVisible { Drop visible[]; };", "rain.comp", null);
        assertEq(0, rain.layout.size, "runtime-only prefix size");
        assertEq(32, rain.layout.members.getFirst().stride, "runtime struct stride");
        Binding tail = parse("layout(std430) buffer Tail { vec4 header; float count; float values[]; };", "tail.comp", null);
        assertEq(20, tail.layout.size, "runtime prefix is not rounded to block alignment");
        assertEq(4, tail.layout.members.getLast().stride, "runtime scalar stride");
        mustFail("layout(std140) uniform Bad { float a[]; };", null, "last member of a storage block");
        mustFail("layout(std430) buffer Bad { float a[]; float b; };", null, "last member of a storage block");
        mustFail("struct Child { float a[]; }; layout(std430) buffer Bad { Child children[]; };", null, "last member of a storage block");
        mustFail("layout(std430) buffer Bad { float a[0]; };", null, "positive fixed length");
        mustFail("layout(std430) buffer Bad { double a; };", null, "unsupported GLSL member type");
        mustFail("layout(std140, row_major) uniform Bad { mat3 a; };", null, "row_major");
        mustFail("#define N N\nlayout(std140) uniform Bad { vec4 a[N]; };", null, "Recursive");
    }

    private static void testLayout(String members, Standard standard, int size, int[] offsets, int[] strides) {
        Layout l = layout(parseMembers(members, Map.of(), "test"), Map.of(), standard, new HashSet<>(), "test");
        assertEq(size, l.size, "size " + members + " " + standard);
        for (int i = 0; i < offsets.length; i++) {
            assertEq(offsets[i], l.members.get(i).offset, "offset " + i + " " + standard);
            assertEq(strides[i], l.members.get(i).stride, "stride " + i + " " + standard);
        }
    }

    private static void assertEq(int expected, int actual, String context) {
        if (expected != actual) throw new AssertionError(context + ": expected " + expected + ", got " + actual);
    }

    private static void mustFail(String source, String blockName, String message) {
        try { parse(source, "test", blockName); }
        catch (IllegalArgumentException expected) {
            if (expected.getMessage().contains(message)) return;
            throw new AssertionError("Expected error '" + message + "', got '" + expected.getMessage() + "'");
        }
        throw new AssertionError("Expected to reject GLSL: " + source);
    }
}
