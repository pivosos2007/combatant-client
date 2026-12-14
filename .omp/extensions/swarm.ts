import type { ExtensionAPI } from "@oh-my-pi/pi-coding-agent";
import { readdir, readFile } from "node:fs/promises";
import { join } from "node:path";

const SWARM_DIR = join("docs", "swarm");
interface SwarmCommandCtx {
	cwd: string;
	agent?: { kind?: string };
	ui: { notify(message: string, level: "info" | "warning" | "error"): void };
}

interface SwarmToolCtx {
	cwd: string;
}
const CONTEXT_FILE = join(SWARM_DIR, "CONTEXT.md");
const LEDGER_FILE = join(SWARM_DIR, "LEDGER.md");

async function readOptional(path: string) {
	try {
		return await readFile(path, "utf8");
	} catch {
		return null;
	}
}

function ledgerEntries(ledger: string | null) {
	if (!ledger) return [];
	const entries: string[] = [];
	for (const line of ledger.split(/\r?\n/)) {
		const match = /^- ([A-Z]+-\d+) — (.+)$/.exec(line.trim());
		if (match) entries.push(match[1] + " — " + match[2]);
	}
	return entries;
}

async function reasoningFiles(cwd: string) {
	try {
		const names = await readdir(join(cwd, SWARM_DIR));
		return names
			.filter(function (name) {
				if (!name.endsWith(".md")) return false;
				if (name === "CONTEXT.md") return false;
				if (name === "LEDGER.md") return false;
				return true;
			})
			.sort()
			.map(function (name) { return "docs/swarm/" + name; });
	} catch {
		return [];
	}
}

function coordinatorPrompt(target: string) {
	const scope = target.trim() || "(no target given — derive the next uncovered slice from LEDGER.md; if every mapped slice is already landed, propose fresh slices on uncovered paths)";
	const lines = [
		"Run a swarm improvement wave as coordinator. Follow skill://swarm exactly; the hard rules in docs/swarm/CONTEXT.md govern every worker.",
		"",
		"Wave target: " + scope,
		"",
		"Sequence:",
		"1. Call swarm_status and read docs/swarm/CONTEXT.md and docs/swarm/LEDGER.md in full. Confirm worktree and branch; record both in the wave header you add to LEDGER.md.",
		"2. Map disjoint owned-path slices. Drop any slice whose only candidates already appear in LEDGER.md; re-grep the current tree before re-dispatching a slice done in another worktree.",
		'3. Dispatch one batched task call, agent "swarm-worker" on every item, shared context quoting the CONTEXT.md hard rules, per-item task with # Target (owned globs, non-goals) and # Change (the one reasoning file path under docs/swarm/).',
		"4. Workers never run builds or git mutations. When all workers return, you compile once for the wave (gradlew.bat compileJava on Windows) and fix any breakage caused by slicing.",
		"5. Append landed improvements to LEDGER.md (one `- ID — title (wave N, reasoning-file)` line under the wave header), update CONTEXT.md header facts if the worktree moved, and report the wave: slices dispatched, IDs landed, reasoning files, build result, unverified items.",
		"",
		"Never redo an improvement already in LEDGER.md. Never commit, stash, or revert user changes."
	];
	return lines.join("\n");
}

export default function (pi: ExtensionAPI) {
	const z = pi.zod;
	pi.setLabel("OMP Swarm");

	pi.on("session_start", async function (_event, ctx) {
		if (ctx.agent) {
			if (ctx.agent.kind === "sub") return;
		}
		ctx.ui.notify("OMP Swarm loaded — /swarm [target] (alias /swarmfficial), swarm_status tool", "info");
	});

	async function startSwarm(args: string, ctx: SwarmCommandCtx) {
		if (ctx.agent) {
			if (ctx.agent.kind === "sub") {
				ctx.ui.notify("Swarm waves are coordinator-only (main session).", "warning");
				return;
			}
		}
		const context = await readOptional(join(ctx.cwd, CONTEXT_FILE));
		if (context === null) {
			ctx.ui.notify("Missing " + CONTEXT_FILE + " — run /swarm from the repo root.", "error");
			return;
		}
		pi.sendUserMessage(coordinatorPrompt(args ?? ""));
	}

	pi.registerCommand("swarm", {
		description: "Run a swarm improvement wave as coordinator (optional target paths/topic)",
		handler: startSwarm
	});
	pi.registerCommand("swarmfficial", {
		description: "Alias of /swarm — OMP Swarm Extension entrypoint",
		handler: startSwarm
	});

	pi.registerTool({
		name: "swarm_status",
		label: "Swarm Status",
		description: "Report swarm state: CONTEXT/LEDGER presence, landed improvement IDs in docs/swarm/LEDGER.md, and reasoning files under docs/swarm/. Read-only.",
		parameters: z.object({}),
		async execute(_toolCallId: string, _params: unknown, _signal: unknown, _onUpdate: unknown, ctx: SwarmToolCtx) {
			const results = await Promise.all([
				readOptional(join(ctx.cwd, CONTEXT_FILE)),
				readOptional(join(ctx.cwd, LEDGER_FILE)),
				reasoningFiles(ctx.cwd)
			]);
			const context = results[0];
			const ledger = results[1];
			const files = results[2];
			const entries = ledgerEntries(ledger);
			const lines = [
				"CONTEXT.md: " + (context === null ? "missing (docs/swarm/CONTEXT.md)" : "present"),
				"LEDGER.md: " + (ledger === null ? "missing (docs/swarm/LEDGER.md)" : "present, " + entries.length + " landed improvement(s)")
			];
			for (const entry of entries) lines.push("- " + entry);
			lines.push("Reasoning files (" + files.length + "): " + (files.length ? files.join(", ") : "none"));
			return {
				content: [{ type: "text", text: lines.join("\n") }],
				details: { contextPresent: context !== null, ledgerPresent: ledger !== null, entries: entries, reasoningFiles: files }
			};
		}
	});
}
