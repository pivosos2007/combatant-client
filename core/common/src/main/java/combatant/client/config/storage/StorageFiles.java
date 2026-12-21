/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.storage;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Properties;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/**
 * Filesystem operations for storage bootstrap metadata and exclusive storage leases.
 *
 * <p>Metadata writes require an atomic move and attempt directory synchronization
 * after replacement. Path checks inspect existing components at the time of the
 * check; they do not prevent concurrent filesystem changes. Operations do not
 * acquire the storage lease automatically.
 */
public final class StorageFiles {
    private StorageFiles() { }

    /**
     * Checks for a directory entry without following the final symbolic link.
     * @param path the path to inspect
     * @return false only when attribute lookup reports a missing file; a dangling link can exist
     * @throws IOException if attribute lookup fails for another reason
     */
    public static boolean exists(Path path) throws IOException {
        try {
            Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
            return true;
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    /**
     * Checks existing components of the normalized absolute path for symbolic links,
     * special entries and differences between followed and unfollowed real paths.
     * Missing components are permitted. The root itself is not inspected by the loop.
     * This is a point-in-time check, not a race-free filesystem containment guarantee.
     * @param path the candidate path
     * @return the normalized absolute path, not necessarily an existing real path
     * @throws IOException if a component is rejected or attribute or real-path lookup fails
     */
    public static Path checked(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        Path cursor = absolute.getRoot();
        for (Path part : absolute) {
            cursor = cursor.resolve(part);
            if (!exists(cursor)) continue;
            BasicFileAttributes attributes = Files.readAttributes(cursor, BasicFileAttributes.class, NOFOLLOW_LINKS);
            if (attributes.isSymbolicLink() || attributes.isOther()
                    || !cursor.toRealPath().equals(cursor.toRealPath(NOFOLLOW_LINKS))) {
                throw new IOException("Filesystem links/reparse points are not supported: " + cursor);
            }
        }
        return absolute;
    }

    /**
     * Loads storage metadata using the Java properties file format. An absent file
     * yields empty properties; schema validation belongs to the caller.
     * @param file the metadata path
     * @return newly allocated properties
     * @throws IOException if path checking, reading or property decoding fails
     */
    public static Properties read(Path file) throws IOException {
        Path target = checked(file);
        Properties properties = new Properties();
        if (exists(target)) {
            try (var input = Files.newInputStream(target, NOFOLLOW_LINKS)) {
                properties.load(input);
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid storage metadata: " + target, e);
            }
        }
        return properties;
    }

    /**
     * Serializes properties to a sibling temporary file, forces its contents to storage,
     * atomically replaces the target and then attempts directory synchronization.
     * No non-atomic replacement is attempted. An exception after the move, including
     * a directory synchronization or cleanup failure, does not imply rollback.
     * @param file the metadata path, with a non-null parent
     * @param properties the metadata to serialize
     * @throws IOException if path checking, serialization, replacement, synchronization or cleanup fails
     */
    public static void write(Path file, Properties properties) throws IOException {
        Path target = checked(file);
        Files.createDirectories(target.getParent());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        properties.store(bytes, "Combatant storage metadata");
        Path temporary = Files.createTempFile(target.getParent(), ".combatant-metadata-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, WRITE, NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes.toByteArray());
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            // Do not downgrade to a non-atomic replacement of the authoritative root pointer.
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            forceDirectory(target.getParent());
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Attempts to force directory metadata using a read-only file channel.
     * Skips this operation when the OS name starts with {@code Windows}.
     * @param directory the directory whose entries are to be synchronized
     * @throws IOException if opening or forcing the directory channel fails
     */
    public static void forceDirectory(Path directory) throws IOException {
        // Windows does not expose directory fsync through FileChannel.
        if (System.getProperty("os.name", "").startsWith("Windows")) return;
        try (FileChannel channel = FileChannel.open(directory, READ)) {
            channel.force(true);
        }
    }

    /**
     * Attempts to acquire an exclusive file lock without waiting for a competing lock.
     * Opens or creates the lock file and retains its channel until the lease is closed.
     * @param file the lock path; its parent directory must already exist
     * @return the acquired lease, which the caller must close
     * @throws IOException if path checking, opening or lock acquisition fails, including an overlapping lock
     */
    public static Lease lock(Path file) throws IOException {
        Path target = checked(file);
        FileChannel channel = FileChannel.open(target, CREATE, WRITE, NOFOLLOW_LINKS);
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) throw new IOException("Storage is already in use: " + target);
            return new Lease(channel, lock);
        } catch (IOException | OverlappingFileLockException e) {
            channel.close();
            throw new IOException("Cannot exclusively lock storage: " + target, e);
        }
    }

    /**
     * Holds the channel and lock of an acquired storage lease. Closing the channel
     * releases its locks; closing this lease does not delete the lock file.
     * @param channel the retained channel
     * @param lock the acquired lock
     */
    public record Lease(FileChannel channel, FileLock lock) implements AutoCloseable {
        /**
         * Closes the retained channel, releasing its locks.
         * @throws IOException if channel closure fails
         */
        @Override public void close() throws IOException {
            channel.close();
        }
    }
}
