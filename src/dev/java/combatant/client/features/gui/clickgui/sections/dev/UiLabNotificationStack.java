/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections.dev;

import combatant.client.notification.NotificationChannelDefinition;
import combatant.client.notification.NotificationCollector;
import combatant.client.notification.NotificationEntry;
import combatant.client.notification.NotificationMessage;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Presentation lifecycle for the lab notification stack. Ordered entries and capacity
 * eviction come from the shared {@link NotificationCollector}; this adapter only keeps
 * dismissal/enter/exit presentation metadata until each native animation completes.
 */
final class UiLabNotificationStack {
    private static final int LIMIT = 4;
    private static final long DURATION_NANOS = 4_000_000_000L;
    private static final long EXIT_NANOS = 200_000_000L;
    private static final String[][] SAMPLES = {
            {"Saved to workspace", "Your changes are synced. You can continue editing or invite collaborators from the share menu."},
            {"Copied to clipboard", "The snippet is ready to paste wherever you need it."},
            {"Connection lost", "We will retry automatically. Check your network if this message persists."}
    };

    private static final class View {
        final NotificationEntry.Handle handle;
        final long id;
        final String title;
        final String description;
        final String rim;
        final boolean closeButton;
        long revision;
        long createdEpoch;
        boolean entered;
        long enteredEpoch;
        boolean exiting;
        long exitAt;
        long remainingNanos = DURATION_NANOS;

        View(NotificationEntry entry, boolean closeButton) {
            this.handle = entry.handle();
            this.id = entry.handle().sequence();
            this.revision = entry.revision();
            String text = switch (entry.message().text()) {
                case NotificationMessage.Literal literal -> literal.value();
                case NotificationMessage.Localized localized -> net.minecraft.client.resources.language.I18n.get(
                        localized.key(), localized.arguments().toArray());
            };
            int split = text.indexOf('\n');
            this.title = split >= 0 ? text.substring(0, split) : text;
            this.description = split >= 0 ? text.substring(split + 1) : "";
            this.rim = switch (entry.message().severity()) {
                case SUCCESS -> "success";
                case ERROR, WARNING -> "destructive";
                default -> "default";
            };
            this.closeButton = closeButton;
        }
    }

    private final NotificationCollector collector = new NotificationCollector(
            new NotificationChannelDefinition(LIMIT, new NotificationChannelDefinition.Timed(Duration.ofHours(1))));
    private final LinkedHashMap<NotificationEntry.Handle, View> views = new LinkedHashMap<>();
    private final Map<NotificationEntry.Handle, Boolean> closeButtons = new LinkedHashMap<>();
    private final Set<Long> registeredActions = new LinkedHashSet<>();
    private long epoch;
    private long lastSync;
    private boolean hovered;
    private int sampleIndex;

    void push(String kind) {
        String rim = "default";
        boolean close = !"default".equals(kind);
        String title;
        String description;
        NotificationMessage.Severity severity;
        if ("success".equals(kind)) {
            rim = "success";
            severity = NotificationMessage.Severity.SUCCESS;
            title = "Saved to workspace";
            description = "Your changes are synced. You can continue editing or invite collaborators.";
        } else if ("error".equals(kind)) {
            rim = "destructive";
            severity = NotificationMessage.Severity.ERROR;
            title = "Something went wrong";
            description = "We could not complete that action. Try again or contact support if it keeps happening.";
        } else {
            String[] sample = SAMPLES[sampleIndex++ % SAMPLES.length];
            severity = NotificationMessage.Severity.INFO;
            title = sample[0];
            description = sample[1];
        }
        NotificationMessage message = NotificationMessage.message(
                UiComponentLabSection.class, severity, title + "\n" + description);
        NotificationEntry entry = collector.publish(message);
        closeButtons.put(entry.handle(), close);
    }

    void dismiss(long id, long now) {
        for (View view : views.values()) {
            if (view.id == id) {
                startExit(view, now);
                return;
            }
        }
    }

    void clear(long now) {
        collector.clear();
        for (View view : views.values()) startExit(view, now);
    }

    void sync(long now, boolean hovered) {
        long dt = lastSync == 0 ? 0L : Math.max(0L, now - lastSync);
        lastSync = now;
        epoch++;
        NotificationCollector.Snapshot snapshot = collector.snapshot();
        Set<NotificationEntry.Handle> live = new HashSet<>();
        for (NotificationEntry entry : snapshot.entries()) {
            live.add(entry.handle());
            View view = views.get(entry.handle());
            if (view == null) {
                view = new View(entry, closeButtons.getOrDefault(entry.handle(), false));
                view.createdEpoch = epoch;
                views.put(entry.handle(), view);
            } else {
                view.revision = entry.revision();
            }
        }
        closeButtons.keySet().retainAll(live);
        for (View view : views.values()) {
            if (!live.contains(view.handle)) startExit(view, now);
        }
        this.hovered = hovered;
        Iterator<View> iterator = views.values().iterator();
        while (iterator.hasNext()) {
            View view = iterator.next();
            if (view.exiting) {
                if (now - view.exitAt >= EXIT_NANOS) iterator.remove();
                continue;
            }
            if (!view.entered) {
                if (view.createdEpoch == epoch) continue;
                view.entered = true;
                view.enteredEpoch = epoch;
            }
        }
        View front = null;
        for (View view : views.values()) front = view;
        if (front != null && front.exiting) front = null;
        for (View view : views.values()) {
            if (view.exiting || !view.entered || view.enteredEpoch == epoch) continue;
            // Only the fully visible front toast counts down while collapsed; hidden
            // entries wait their turn, and hovering pauses every timer.
            if (hovered || view != front) continue;
            view.remainingNanos -= dt;
            if (view.remainingNanos <= 0L) startExit(view, now);
        }
    }

    private void startExit(View view, long now) {
        if (view.exiting) return;
        view.exiting = true;
        view.exitAt = now;
        collector.dismiss(view.handle, view.revision);
    }

    boolean hasViews() {
        return !views.isEmpty();
    }

    boolean expanded() {
        return hovered && views.size() > 1;
    }

    Set<Long> ids() {
        Set<Long> ids = new LinkedHashSet<>();
        for (View view : views.values()) ids.add(view.id);
        return ids;
    }

    Set<Long> unregisteredIds() {
        Set<Long> ids = new LinkedHashSet<>();
        for (View view : views.values()) if (!registeredActions.contains(view.id)) ids.add(view.id);
        return ids;
    }

    void markRegistered(long id) {
        registeredActions.add(id);
    }

    void clearRegistered() {
        registeredActions.clear();
    }

    List<Map<String, Object>> models() {
        List<Map<String, Object>> result = new ArrayList<>(views.size());
        for (View view : views.values()) {
            Map<String, Object> model = new LinkedHashMap<>();
            model.put("id", view.id);
            model.put("title", view.title);
            if (!view.description.isEmpty()) model.put("description", view.description);
            model.put("rim", view.rim);
            model.put("closeButton", view.closeButton);
            model.put("progress", view.entered && !view.exiting ? 1 : 0);
            result.add(model);
        }
        return result;
    }
}
