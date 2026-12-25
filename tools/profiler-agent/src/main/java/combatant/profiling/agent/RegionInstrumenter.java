/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;

final class RegionInstrumenter {
    private static final String BRIDGE = "combatant/profiling/agent/TraceBridge";
    private static final int MAX_REGIONS = 1024;

    record Result(int regions, String rejection) {
        static Result reject(String reason) { return new Result(0, reason); }
    }

    static Result instrument(MethodNode method, TraceBridge.RegionSelection selection, long generation, String name) {
        if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                || method.name.equals("<init>") || method.name.equals("<clinit>"))
            return Result.reject("abstract/native/constructor/initializer region unsupported");
        List<AbstractInsnNode> code = new ArrayList<>();
        var lines = new IdentityHashMap<AbstractInsnNode, Integer>();
        Set<AbstractInsnNode> leaders = identitySet(), handlers = identitySet(), branchTargets = identitySet();
        int line = -1;
        for (AbstractInsnNode n : method.instructions.toArray()) {
            if (n instanceof LineNumberNode source) {
                line = source.line;
                if (selection.mode() == TraceBridge.RegionMode.LINES) addLeader(leaders, source);
            }
            if (n.getOpcode() < 0) continue;
            if (n.getOpcode() == Opcodes.JSR || n.getOpcode() == Opcodes.RET)
                return Result.reject("legacy subroutine bytecode unsupported");
            code.add(n); lines.put(n, line);
            if (n instanceof JumpInsnNode jump) addLeader(branchTargets, jump.label);
            else if (n instanceof TableSwitchInsnNode sw) {
                addLeader(branchTargets, sw.dflt);
                for (LabelNode label : sw.labels) addLeader(branchTargets, label);
            } else if (n instanceof LookupSwitchInsnNode sw) {
                addLeader(branchTargets, sw.dflt);
                for (LabelNode label : sw.labels) addLeader(branchTargets, label);
            }
            if (n instanceof JumpInsnNode || n instanceof TableSwitchInsnNode || n instanceof LookupSwitchInsnNode || terminal(n))
                addLeader(leaders, n.getNext());
            if (selection.mode() == TraceBridge.RegionMode.CALLS && call(n)) {
                leaders.add(n); addLeader(leaders, n.getNext());
            }
        }
        if (code.isEmpty()) return Result.reject("no executable instructions");
        if (selection.mode() == TraceBridge.RegionMode.INSTRUCTIONS) {
            if (selection.last() >= code.size()) return Result.reject("instruction ordinal outside method; count=" + code.size());
            leaders.add(code.get(selection.first()));
            if (selection.last() + 1 < code.size()) leaders.add(code.get(selection.last() + 1));
        }
        leaders.add(code.getFirst());
        leaders.addAll(branchTargets);
        for (TryCatchBlockNode block : method.tryCatchBlocks) {
            addLeader(leaders, block.start); addLeader(leaders, block.end);
            addLeader(handlers, block.handler);
        }
        leaders.addAll(handlers);
        for (int i = 0; i < code.size(); i++) {
            if (!handlers.contains(code.get(i))) continue;
            if (i == 0 || branchTargets.contains(code.get(i)) || fallsThrough(code.get(i - 1)))
                return Result.reject("handler also reachable by ordinary control flow");
        }
        var labels = new IdentityHashMap<AbstractInsnNode, String>();
        int count = 0;
        for (int i = 0; i < code.size(); i++) {
            AbstractInsnNode n = code.get(i);
            if (!leaders.contains(n)) continue;
            int end = i + 1;
            while (end < code.size() && !leaders.contains(code.get(end))) end++;
            int source = lines.get(n);
            boolean selected = switch (selection.mode()) {
                case BLOCKS -> true;
                case CALLS -> call(n);
                case LINES -> source >= selection.first() && source <= selection.last();
                case INSTRUCTIONS -> i >= selection.first() && i <= selection.last();
            };
            if (!selected) continue;
            if (++count > MAX_REGIONS) return Result.reject("region count exceeds " + MAX_REGIONS);
            String callee = n instanceof MethodInsnNode call ? " -> " + call.owner.replace('/', '.') + "#" + call.name + call.desc
                    : n instanceof InvokeDynamicInsnNode dynamic ? " -> invokedynamic " + dynamic.name + dynamic.desc : "";
            labels.put(n, name + " [" + selection.mode() + " insn=" + i + ".." + (end - 1)
                    + " line=" + (source < 0 ? "?" : source) + (selection.mode() == TraceBridge.RegionMode.CALLS ? callee : "") + "]");
        }
        if (count == 0) return Result.reject(selection.mode() == TraceBridge.RegionMode.LINES
                ? "no executable instructions in selected source lines (or missing line table)" : "no matching regions");
        int token = method.maxLocals++;
        LabelNode start = new LabelNode(), end = new LabelNode(), cleanup = new LabelNode();
        InsnList init = new InsnList();
        init.add(new InsnNode(Opcodes.ACONST_NULL)); init.add(new VarInsnNode(Opcodes.ASTORE, token)); init.add(start);
        method.instructions.insertBefore(method.instructions.getFirst(), init);
        for (AbstractInsnNode n : code) {
            if (leaders.contains(n)) {
                InsnList step = close(token, handlers.contains(n));
                String label = labels.get(n);
                if (label != null) {
                    step.add(new LdcInsnNode(generation)); step.add(new LdcInsnNode(label));
                    step.add(new InsnNode(Opcodes.ICONST_0));
                    step.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BRIDGE, "enter", "(JLjava/lang/String;Z)Ljava/lang/Object;", false));
                    step.add(new VarInsnNode(Opcodes.ASTORE, token));
                }
                method.instructions.insertBefore(n, step);
            }
            if (terminal(n)) method.instructions.insertBefore(n, close(token, n.getOpcode() == Opcodes.ATHROW));
        }
        method.instructions.add(end); method.instructions.add(cleanup);
        method.instructions.add(close(token, true)); method.instructions.add(new InsnNode(Opcodes.ATHROW));
        // Existing handlers retain priority; the final handler closes only escaping exceptions.
        method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, cleanup, null));
        return new Result(count, null);
    }

    private static InsnList close(int token, boolean exceptional) {
        InsnList instructions = new InsnList();
        instructions.add(new VarInsnNode(Opcodes.ALOAD, token));
        instructions.add(new InsnNode(exceptional ? Opcodes.ICONST_1 : Opcodes.ICONST_0));
        instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BRIDGE, "exit", "(Ljava/lang/Object;Z)V", false));
        instructions.add(new InsnNode(Opcodes.ACONST_NULL)); instructions.add(new VarInsnNode(Opcodes.ASTORE, token));
        return instructions;
    }
    private static boolean call(AbstractInsnNode n) { return n instanceof MethodInsnNode || n instanceof InvokeDynamicInsnNode; }
    private static boolean terminal(AbstractInsnNode n) {
        int opcode = n.getOpcode();
        return (opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) || opcode == Opcodes.ATHROW;
    }
    private static boolean fallsThrough(AbstractInsnNode n) {
        return !terminal(n) && n.getOpcode() != Opcodes.GOTO && !(n instanceof TableSwitchInsnNode) && !(n instanceof LookupSwitchInsnNode);
    }
    private static Set<AbstractInsnNode> identitySet() { return Collections.newSetFromMap(new IdentityHashMap<>()); }
    private static void addLeader(Set<AbstractInsnNode> set, AbstractInsnNode n) {
        while (n != null && n.getOpcode() < 0) n = n.getNext();
        if (n != null) set.add(n);
    }
}
