/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;

public class StringValue extends ConfigValue<String> {

    public StringValue(String name, String def) {
        super(name, def);
    }

    @Override
    public Object toJson() {
        return value;
    }

    @Override
    public LoadResult fromJson(Object json) {
        return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
    }
}
