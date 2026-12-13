# Bundled TypeScript compiler

`typescript-5.8.3.js.gz` is the gzip-compressed, unmodified `lib/typescript.js` from the official TypeScript 5.8.3 npm distribution (Microsoft, Apache-2.0).

- Source: https://www.npmjs.com/package/typescript/v/5.8.3
- Decompressed SHA-256: `dd17428736a07e1db1a138d8a14295ddb2699ba780ee15038acdd2c6da5373a0`
- `typescript-LICENSE.txt` and `typescript-ThirdPartyNoticeText.txt` are the upstream notices (line endings and trailing whitespace normalized).
- `transpile.js` is Combatant's compiler driver. It does not execute authored module code; V8 performs ESM linking/evaluation separately.
