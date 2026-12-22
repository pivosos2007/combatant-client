# Combatant icon

Rendering also updates the five Intake window icons in `src/modules/client/src/main/resources/assets/combatant/icons`.

Run from the repository root with Node.js, Edge, GPU acceleration and ImageMagick 7.

```powershell
npm.cmd install --prefix .tmp/icon-tools playwright-core@1.66.1
$env:NODE_PATH="$pwd/.tmp/icon-tools/node_modules"
node app-icon/render.cjs
```

Check the printed renderer for hardware acceleration. Edge decodes the original cb.svg. WebGL 2 renders the three finishes at 3072 px. ImageMagick downsamples to 1024 px, builds preview.png and packs Intake into combatant.ico.
