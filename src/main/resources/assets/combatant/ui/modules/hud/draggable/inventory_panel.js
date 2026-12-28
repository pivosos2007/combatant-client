/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { HudPanelLayout, abs, arr, c, n, prop } from "./panel_base.js";

class HudInventoryPanelLayout extends HudPanelLayout {
  constructor(ctx) {
    super(ctx);
    this.base.bodyY = 18.4;
    this._gx = prop(this.p, "gridStartX", null) == null
      ? this.contentInsetX()
      : n(this.p.gridStartX, this.base.leftInsetX);
    this._gy = n(this.p.gridStartY, 20.0);
    this._step = n(this.p.gridStep, 13.0);
    this._colsRaw = n(this.p.cols, 9);
    this._rowsRaw = n(this.p.rowsCount, 3);
    this._cols = Math.max(1, Math.round(this._colsRaw));
    this._rows = Math.max(1, Math.round(this._rowsRaw));
    this._lineT = n(this.p.gridLineThickness, 0.5);
    this._lineLen = n(this.p.gridLineLength, 9.0);
    this._lineOffsetX = n(this.p.gridLineOffsetX, 11.0);
    this._lineOffsetY = n(this.p.gridLineOffsetY, 10.0);
    this._itemSize = 16.0 * n(this.p.itemRenderScale, 0.5);
    this._gridDivider = c(this.p.gridDivider, "#2EFFFFFF");
  }

  counterLabel() {
    return "Items:";
  }

  gridLine(key, x, y, w, h) {
    return ui.shape({
      key,
      shape: "rounded",
      class: abs(x, y, w, h),
      radius: Math.max(0.25, Math.min(w, h) * 0.5),
      fill: this._gridDivider,
    });
  }

  itemNode(cell, index) {
    const slot = Math.max(0, Math.round(n(prop(cell, "slot", index), index)));
    const row = Math.floor(slot / this._cols);
    const col = slot % this._cols;
    const x = this._gx + col * this._step;
    const y = this._gy + row * this._step;
    return ui.item({
      key: `item:${slot}`,
      stack: prop(cell, "stack", null),
      item: c(prop(cell, "item", ""), ""),
      count: n(prop(cell, "count", 1), 1),
      damage: n(prop(cell, "damage", 0), 0),
      maxDamage: n(prop(cell, "maxDamage", 0), 0),
      overlay: true,
      class: abs(x, y, this._itemSize, this._itemSize),
    });
  }

  renderContent() {
    const cols = this._cols;
    const rows = this._rows;
    const colsRaw = this._colsRaw;
    const rowsRaw = this._rowsRaw;
    const gx = this._gx;
    const gy = this._gy;
    const step = this._step;
    const lineT = this._lineT;
    const lineLen = this._lineLen;
    const offsetX = this._lineOffsetX;
    const offsetY = this._lineOffsetY;
    const children = [];
    for (let row = 0; row < rows; row++) {
      for (let col = 0; col < cols; col++) {
        const itemX = gx + col * step;
        const itemY = gy + row * step;
        if (col < colsRaw - 1) {
          children.push(this.gridLine(`grid:v:${row}:${col}`, itemX + offsetX, itemY + 1, lineT, lineLen));
        }
        if (row < rowsRaw - 1) {
          children.push(this.gridLine(`grid:h:${row}:${col}`, itemX + 0.5, itemY + offsetY, lineLen, lineT));
        }
      }
    }
    const source = this.p.items;
    const items = Array.isArray(source) ? source : arr(source);
    for (let i = 0; i < items.length; i++) {
      children.push(this.itemNode(items[i], i));
    }
    return [
      ui.stack({
        key: "inventory:grid",
        class: abs(0, 0, this.w(), this.h()),
        children,
      }),
    ];
  }
}

export function render(ctx) {
  return new HudInventoryPanelLayout(ctx).render();
}
