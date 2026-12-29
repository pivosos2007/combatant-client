/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.theme.ThemeDescriptor;
import combatant.client.features.gui.domain.theme.ThemeDraft;

public interface ThemeCommandPort {
    ThemeDescriptor saveDraft(ThemeDraft draft, boolean select) throws Exception;
    boolean deleteCustom(String id) throws Exception;
    void activate(String id) throws Exception;
}
