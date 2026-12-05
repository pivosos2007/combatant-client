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

import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;

public final class FileFontFace extends FontFace {
    public FileFontFace(FontInfo info, LocalFile source) {
        super(info, source, Purpose.TEXT);
    }

    @Override
    public InputStream toStream() {
        LocalFile file = (LocalFile) source();
        try {
            BasicFileAttributes attributes = Files.readAttributes(file.path(), BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || attributes.size() != file.size() || attributes.lastModifiedTime().toMillis() != file.modifiedMillis()) {
                throw new IllegalStateException("Font file changed; refresh the font catalog: " + file.path());
            }
            return Files.newInputStream(file.path(), java.nio.file.LinkOption.NOFOLLOW_LINKS);
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to load font from " + file.path(), failure);
        }
    }

}
