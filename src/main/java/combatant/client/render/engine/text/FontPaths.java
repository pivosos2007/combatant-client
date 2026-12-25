/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.config.subsystem.VisualConfig;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.NotificationMessage;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.runtime.task.TaskScope;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.CancellationException;

@ClientService(requires = NotificationChannels.class)
public final class FontPaths implements ClientServiceProvider {
    private static final long MAX_FILE_BYTES = 64L * 1024 * 1024;
    private static FontPaths active;

    private OwnerScope owner;
    private TaskScope tasks;
    private boolean bound;
    private boolean loading;
    private boolean pending;
    private Set<String> wanted = Set.of();
    private Map<String, String> errors = Map.of();

    private record Loaded(Map<String, FontFace> faces, Map<String, String> errors) { }

    public FontPaths() { }

    @Override public void start(OwnerScope owner) {
        this.owner = owner;
        tasks = owner.tasks(2);
        active = this;
        owner.own(() -> { if (active == this) active = null; });
        if (Fonts.catalogRevision() != 0) onCatalogReload();
    }

    static void onCatalogReload() {
        FontPaths service = active;
        if (service == null) return;
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        client.schedule(() -> {
            if (active != service || service.owner.isClosed()) return;
            if (!service.bound) {
                VisualConfig.get().observeFontPaths(service.owner, () -> service.reload(false));
                service.bound = true;
            }
            service.reload(true);
        });
    }

    private void reload(boolean force) {
        Set<String> paths = VisualConfig.get().activeFontPaths();
        if (!force && paths.equals(wanted)) return;
        wanted = paths;
        pending = true;
        loadPending();
    }

    private void loadPending() {
        if (loading || !pending || owner.isClosed()) return;
        pending = false;
        Set<String> paths = wanted;
        if (paths.isEmpty()) {
            publish(new Loaded(Map.of(), Map.of()));
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Map<String, FontFace> previous = Fonts.fileFaces();
        loading = true;
        try {
            tasks.submit(Util.nonCriticalIoPool().service(), task -> {
                Loaded result = load(paths, previous, task);
                task.checkCancelled();
                client.schedule(() -> task.tryCommit(() -> {
                    loading = false;
                    if (paths.equals(wanted) && !pending) publish(result);
                    loadPending();
                }));
            });
        } catch (RuntimeException failure) {
            loading = false;
            DebugLog.error("Could not schedule font file validation", failure);
        }
    }

    private void publish(Loaded result) {
        try {
            Fonts.publishFileFaces(result.faces());
            for (var entry : result.errors().entrySet()) {
                if (Objects.equals(errors.get(entry.getKey()), entry.getValue())) continue;
                DebugLog.warn("Cannot load font file %s: %s", entry.getKey(), entry.getValue());
                NotificationChannels.publish(ClientNotificationChannel.class, new NotificationMessage(
                        FontPaths.class, NotificationMessage.Kind.MESSAGE, NotificationMessage.Severity.ERROR,
                        new NotificationMessage.Localized("typography.file.failed", List.of(entry.getValue())),
                        null, NotificationMessage.Lifetime.TRANSIENT));
            }
            errors = result.errors();
        } catch (RuntimeException failure) {
            DebugLog.error("Could not publish font files", failure);
        }
    }

    private static Loaded load(Set<String> paths, Map<String, FontFace> previous, TaskScope.Task task) {
        Map<FontFace.Source, FontFace> cached = new HashMap<>();
        for (FontFace face : previous.values()) cached.put(face.source(), face);
        Map<String, FontFace> faces = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        for (String raw : paths) {
            task.checkCancelled();
            try {
                Path requested = Path.of(raw);
                if (!requested.isAbsolute()) throw new IOException("Absolute file path required");
                Path file = requested.toRealPath();
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".ttf") && !name.endsWith(".otf")) throw new IOException("TTF or OTF required");
                BasicFileAttributes before = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!before.isRegularFile() || before.size() <= 0 || before.size() > MAX_FILE_BYTES) {
                    throw new IOException("Invalid font size or file type");
                }
                String hash = hashFile(file, task);
                FontFace.ExternalFile source = new FontFace.ExternalFile(file, before.size(), before.lastModifiedTime().toMillis(), hash);
                FontFace face = cached.get(source);
                if (face == null) {
                    FontInfo info = validate(file, before.size());
                    face = new FileFontFace(info, source);
                    cached.put(source, face);
                }
                BasicFileAttributes after = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!after.isRegularFile() || before.size() != after.size()
                        || !before.lastModifiedTime().equals(after.lastModifiedTime())
                        || !Objects.equals(before.fileKey(), after.fileKey())) {
                    throw new IOException("Font changed during validation");
                }
                faces.put(raw, face);
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (IOException | RuntimeException | LinkageError failure) {
                errors.put(raw, message(failure));
            }
        }
        return new Loaded(Map.copyOf(faces), Map.copyOf(errors));
    }

    private static FontInfo validate(Path file, long size) throws IOException {
        if (size <= 0 || size > MAX_FILE_BYTES) throw new IOException("Invalid font size");
        FontInfo info = FontUtils.readFontInfo(file.toFile(), true);
        if (info == null) throw new IOException("Invalid or unsupported static OpenType/TrueType font (collections and variable axes are not supported)");
        ByteBuffer buffer = MemoryUtil.memAlloc((int) size);
        try (var channel = Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             MemoryStack stack = MemoryStack.stackPush()) {
            while (buffer.hasRemaining()) {
                if (channel.read(buffer) < 0) throw new IOException("Truncated font");
            }
            if (channel.size() != size) throw new IOException("Font changed during validation");
            buffer.flip();
            if (!STBTruetype.stbtt_InitFont(STBTTFontinfo.malloc(stack), buffer)) {
                throw new IOException("Font not supported by the outline rasterizer");
            }
        } finally {
            MemoryUtil.memFree(buffer);
        }
        return info;
    }

    private static String hashFile(Path file, TaskScope.Task task) throws IOException {
        MessageDigest digest = sha256();
        long count = 0;
        try (var in = new DigestInputStream(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS), digest)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1; ) {
                task.checkCancelled();
                count += n;
                if (count > MAX_FILE_BYTES) throw new IOException("Font exceeds 64 MiB limit");
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static String message(Throwable failure) {
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }
}
