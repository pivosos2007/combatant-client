/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

final class SettingErrorViewDiagnosticsTest {

    private static final class ProbeSetting extends Setting {
        private ProbeSetting(String name) {
            super(name);
        }

        @Override
        public void render(float x, float y, float width, float mouseX, float mouseY) {
        }

        @Override
        public void mouseClicked(double mx, double my, int button) {
        }

        @Override
        public float getHeight() {
            return 10f;
        }
    }

    private final List<Object> owners = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (Object owner : owners) ErrorHandler.unregister(owner);
        owners.clear();
        SettingErrorView.clearSession();
    }

    @Test
    void cleanSourceIsReturnedWithoutCopying() {
        ProbeSetting a = new ProbeSetting("a");
        ProbeSetting b = new ProbeSetting("b");
        List<Setting> source = List.of(a, b);
        Object owner = new Object();

        assertSame(source, SettingErrorView.withDiagnostics(owner, source));
        assertSame(source, SettingErrorView.withDiagnostics((Object) null, source));
        assertEquals(List.of(), SettingErrorView.withDiagnostics(owner, null));
    }

    @Test
    void unrelatedFailuresDoNotDisableFastPath() {
        Object failed = new Object();
        Object clean = new Object();
        owners.add(failed);
        ErrorHandler.report(failed, FailureRegistry.Scope.COMPONENT, "failed", "comp", "render",
                new RuntimeException("boom"), FailureBoundary.ISOLATE);
        List<Setting> source = List.of(new ProbeSetting("a"));

        assertSame(source, SettingErrorView.withDiagnostics(clean, source));
    }

    @Test
    void ownerFailurePrependsOneSharedDiagnosticAndFiltersSyntheticRows() {
        Object owner = new Object();
        owners.add(owner);
        ProbeSetting a = new ProbeSetting("a");
        ProbeSetting b = new ProbeSetting("b");
        List<Setting> source = List.of(a, b);
        ErrorHandler.report(owner, FailureRegistry.Scope.COMPONENT, "owner", "comp", "render",
                new RuntimeException("boom"), FailureBoundary.ISOLATE);

        List<Setting> withDiagnostic = SettingErrorView.withDiagnostics(owner, source);
        assertNotSame(source, withDiagnostic);
        assertEquals(3, withDiagnostic.size());
        assertSame(a, withDiagnostic.get(1));
        assertSame(b, withDiagnostic.get(2));

        List<Setting> second = SettingErrorView.withDiagnostics(owner, source);
        assertEquals(3, second.size());
        assertSame(withDiagnostic.get(0), second.get(0), "one synthetic view per owner");
        assertSame(a, second.get(1));
        assertSame(b, second.get(2));

        List<Setting> fromSynthetic = SettingErrorView.withDiagnostics(owner, withDiagnostic);
        assertNotSame(withDiagnostic, fromSynthetic);
        assertEquals(3, fromSynthetic.size());
        assertSame(withDiagnostic.get(0), fromSynthetic.get(0));
        assertEquals(1, java.util.Collections.frequency(fromSynthetic, withDiagnostic.get(0)));

        ErrorHandler.unregister(owner);
        List<Setting> filtered = SettingErrorView.withDiagnostics(owner, withDiagnostic);
        assertNotSame(withDiagnostic, filtered);
        assertEquals(List.of(a, b), filtered);
    }
}
