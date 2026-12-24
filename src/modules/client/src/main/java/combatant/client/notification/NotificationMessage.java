/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import java.util.List;
import java.util.Objects;

/** A producer's immutable payload; read/dismiss state and presentation belong to each consumer. */
public record NotificationMessage(Class<?> source, Kind kind, Severity severity, Text text, Boolean enabled,
                                  Lifetime lifetime) {
    public NotificationMessage {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(lifetime, "lifetime");
    }

    public static NotificationMessage message(Class<?> source, Severity severity, String text) {
        return new NotificationMessage(source, Kind.MESSAGE, severity, new Literal(text), null, Lifetime.TRANSIENT);
    }

    public static NotificationMessage persistentMessage(Class<?> source, Severity severity, String text) {
        return new NotificationMessage(source, Kind.MESSAGE, severity, new Literal(text), null, Lifetime.UNTIL_REMOVED);
    }

    public static NotificationMessage state(Class<?> source, Kind kind, String text, boolean enabled) {
        return new NotificationMessage(source, kind, Severity.INFO, new Literal(text), enabled, Lifetime.TRANSIENT);
    }

    public enum Kind { MESSAGE, STATE, MODULE_STATE, SILENT_MODULE_STATE }
    public enum Severity { INFO, SUCCESS, WARNING, ERROR }
    public enum Lifetime { TRANSIENT, UNTIL_REMOVED }

    public sealed interface Text permits Literal, Localized { }

    public record Literal(String value) implements Text {
        public Literal {
            if (value == null || value.isBlank()) throw new IllegalArgumentException("Empty notification text");
        }
    }

    public record Localized(String key, List<String> arguments) implements Text {
        public Localized {
            if (key == null || key.isBlank()) throw new IllegalArgumentException("Empty localization key");
            arguments = List.copyOf(arguments);
        }
    }
}
