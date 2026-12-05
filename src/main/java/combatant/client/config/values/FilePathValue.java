/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import java.util.List;

public final class FilePathValue extends StringValue {
    private final List<String> extensions;

    public FilePathValue(String name, List<String> extensions) {
        super(name, "");
        this.extensions = List.copyOf(extensions);
        if (this.extensions.isEmpty()) throw new IllegalArgumentException("File extensions required");
    }

    @Override protected String normalizeValue(String candidate) {
        String path = super.normalizeValue(candidate).trim();
        if (path.length() >= 2 && path.startsWith("\"") && path.endsWith("\"")) {
            path = path.substring(1, path.length() - 1);
        }
        return path;
    }

    public List<String> extensions() { return extensions; }
}
