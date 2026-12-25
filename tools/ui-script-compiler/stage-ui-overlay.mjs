/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../..');
const MAIN_UI = path.join(ROOT, 'src/main/resources/assets/combatant/ui');
const DEV_UI = path.join(ROOT, 'src/dev/resources/assets/combatant/ui');

/** Mirrors Gradle's main + dev resource overlay so dev-only kit modules share one API root. */
export function stageUiOverlay(prefix = 'combatant-ui-stage-') {
  const stage = fs.mkdtempSync(path.join(os.tmpdir(), prefix));
  const ui = path.join(stage, 'ui');
  fs.cpSync(MAIN_UI, ui, { recursive: true });
  fs.cpSync(DEV_UI, ui, { recursive: true });
  return {
    stage,
    ui,
    api: pathToFileURL(path.join(ui, 'api') + path.sep).href,
    contract: JSON.parse(fs.readFileSync(path.join(ui, 'api', 'ui.contract.json'), 'utf8')),
    dispose() {
      fs.rmSync(stage, { recursive: true, force: true });
    },
  };
}
