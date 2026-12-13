/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.shader;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.util.shaderc.Shaderc.shaderc_compile_into_spv;

final class ShadercTestCompiler {
    private ShadercTestCompiler() { }

    // Expanded material sources can exceed MemoryStack capacity. The caller owns the shaderc result.
    static long compile(long compiler, String source, int kind, String name, String entry, long options) {
        var utf8 = MemoryUtil.memUTF8(source, false);
        try (var stack = MemoryStack.stackPush()) {
            return shaderc_compile_into_spv(compiler, utf8, kind, stack.UTF8(name), stack.UTF8(entry), options);
        } finally {
            MemoryUtil.memFree(utf8);
        }
    }
}
