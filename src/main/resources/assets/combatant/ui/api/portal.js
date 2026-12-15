/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const fields = globalThis.__combatant_ui_contract?.portalOpening;
if (!Array.isArray(fields) || fields.length === 0) {
  throw new Error("Combatant portal API was loaded without the generated opening contract.");
}
const fieldKeys = new Set(fields.map(field => field.key));

function normalize(field, value) {
  switch (field.kind) {
    case "enum":
      if (typeof value === "string" && field.values.includes(value)) return value;
      break;
    case "boolean":
      if (typeof value === "boolean") return value;
      break;
    case "positiveFloat":
    case "nonnegativeFloat": {
      if (typeof value !== "number" || !Number.isFinite(value) || value < 0) break;
      const narrowed = Math.fround(value);
      if (Number.isFinite(narrowed) && (field.kind === "nonnegativeFloat" || narrowed > 0)) {
        return narrowed === 0 ? 0 : narrowed;
      }
      break;
    }
    default:
      throw new Error("Unknown generated portal field kind: " + field.kind);
  }
  throw new TypeError("Invalid portal opening field: " + field.key);
}

/** Produces the complete detached policy; the native owner admits an explicit opening edge. */
function opening(options) {
  if (options === null || typeof options !== "object") {
    throw new TypeError("Portal opening options must be a plain record.");
  }
  const prototype = Object.getPrototypeOf(options);
  if (prototype !== Object.prototype && prototype !== null) {
    throw new TypeError("Portal opening options must be a plain record.");
  }
  const descriptors = Object.getOwnPropertyDescriptors(options);
  for (const key of Reflect.ownKeys(descriptors)) {
    if (!fieldKeys.has(key)) throw new TypeError("Unknown portal opening field: " + String(key));
    const descriptor = descriptors[key];
    if (!descriptor.enumerable || !Object.hasOwn(descriptor, "value")) {
      throw new TypeError("Portal opening fields must be enumerable data properties: " + key);
    }
  }
  const declaration = {};
  for (const field of fields) {
    const key = field.key;
    if (!Object.hasOwn(descriptors, key) && !Object.hasOwn(field, "default")) {
      throw new TypeError("Missing portal opening field: " + key);
    }
    declaration[key] = normalize(field, Object.hasOwn(descriptors, key) ? descriptors[key].value : field.default);
  }
  // Descriptor reads alone do not observe scalar values on tracked authoring props.
  // Never publish a value different from the validated data snapshot.
  for (const key of Reflect.ownKeys(descriptors)) {
    if (!Object.is(Reflect.get(options, key), descriptors[key].value)) {
      throw new TypeError("Inconsistent portal opening field: " + key);
    }
  }
  return Object.freeze(declaration);
}

export const portal = Object.freeze({ opening });
