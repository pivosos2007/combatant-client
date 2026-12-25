/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.text;

import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;

public abstract class FontFace {
    public final FontInfo info;
    private final Source source;
    private final Purpose purpose;

    protected FontFace(FontInfo info, Source source, Purpose purpose) {
        this.info = Objects.requireNonNull(info, "info");
        if (info.family() == null || info.family().isBlank()) throw new IllegalArgumentException("Missing font family");
        this.source = Objects.requireNonNull(source, "source");
        this.purpose = Objects.requireNonNull(purpose, "purpose");
    }

    public final Source source() { return source; }
    public final Purpose purpose() { return purpose; }

    public abstract InputStream toStream();

    public boolean isAtlasOnly() { return false; }

    public enum Purpose { TEXT, SYMBOL }

    public sealed interface Source permits Resource, LocalFile { }

    public record Resource(Identifier id) implements Source {
        public Resource { Objects.requireNonNull(id, "id"); }
    }

    public sealed interface LocalFile extends Source permits SystemFile, ExternalFile {
        Path path();
        long size();
        long modifiedMillis();
    }

    public record SystemFile(Path path, long size, long modifiedMillis) implements LocalFile {
        public SystemFile { Objects.requireNonNull(path, "path"); }
    }

    public record ExternalFile(Path path, long size, long modifiedMillis, String sha256) implements LocalFile {
        public ExternalFile {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(sha256, "sha256");
        }
    }

    @Override
    public String toString() { return info + " (" + source + ")"; }
}
