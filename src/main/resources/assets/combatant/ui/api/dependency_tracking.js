/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// TODO: Extend existing dependency tracking for component props, bindings and environment changes; avoid unconditional script template rebuilds.
// Installed once per V8 isolate. The render function remains the module's own
// function. Tracking is enabled only for callers using bakeTracked().
export function renderTracked(render, context) {
  const MAX_DEPENDENCIES = 2048;
  const root = newDepNode([]);
  const proxies = new WeakMap();
  let orderedDeps = [];
  let rootPropsNode = null;
  let rootPropsValueIndex = -1;
  let overflow = false;

  function newDepNode(path) {
    return { path, value: false, has: false, keys: false, escaped: false, children: null };
  }

  function resetDependencies() {
    orderedDeps = [];
    rootPropsNode = null;
    rootPropsValueIndex = -1;
    root.value = false;
    root.has = false;
    root.keys = false;
    root.escaped = false;
    root.children = null;
  }

  function ensureChild(parent, key) {
    let children = parent.children;
    if (children === null) {
      children = new Map();
      parent.children = children;
    }
    let child = children.get(key);
    if (child === undefined) {
      child = newDepNode(null);
      children.set(key, child);
      if (parent === root && key === 'props') rootPropsNode = child;
    }
    return child;
  }

  function ensurePath(parent, key, node) {
    if (node.path === null) node.path = parent.path.concat(key);
    return node;
  }

  function markDep(node, kind) {
    if (overflow || node[kind]) return;
    if (orderedDeps.length >= MAX_DEPENDENCIES) {
      overflow = true;
      resetDependencies();
      return;
    }
    node[kind] = true;
    if (node === rootPropsNode && kind === 'value') {
      rootPropsValueIndex = orderedDeps.length;
    }
    orderedDeps.push([kind, node.path]);
  }

  function recordChild(parent, key, kind) {
    if (overflow) return;
    const node = ensureChild(parent, key);
    if (node[kind]) return;
    if (orderedDeps.length >= MAX_DEPENDENCIES) {
      overflow = true;
      resetDependencies();
      return;
    }
    if (node.path === null) node.path = parent.path.concat(key);
    node[kind] = true;
    if (node === rootPropsNode && kind === 'value') {
      rootPropsValueIndex = orderedDeps.length;
    }
    orderedDeps.push([kind, node.path]);
  }

  function wrap(value, node) {
    if (value === null || typeof value !== 'object') return value;
    // Cache object-valued reads per parent/path for this invocation only. A shared
    // input object reached through another path must retain that path's own proxy.
    // Allocate the cache lazily; scalar-only records need no child cache.
    let objectChildren;
    const proxy = new Proxy(value, {
      get(target, property, receiver) {
        if (typeof property === 'symbol') return Reflect.get(target, property, receiver);
        const child = Reflect.get(target, property, receiver);
        // Methods are stable on JavaScript's native arrays, and map()/forEach()
        // will independently record the array elements and length they read.
        if (Array.isArray(target) && typeof child === 'function' &&
            Object.prototype.hasOwnProperty.call(Array.prototype, property)) return child;
        const key = String(property);
        if (child === null || typeof child !== 'object') {
          recordChild(node, key, 'value');
          return child;
        }
        const desc = Object.getOwnPropertyDescriptor(target, property);
        if (desc && !desc.configurable && !desc.writable && !('get' in desc)) {
          recordChild(node, key, 'value');
          return child;
        }
        const cached = objectChildren?.get(property);
        // The first read already recorded this exact path. Always read the current
        // value above; never substitute a stale object if an accessor changed it.
        if (cached !== undefined && cached.target === child) return cached.proxy;
        const childNode = ensurePath(node, key, ensureChild(node, key));
        markDep(childNode, 'value');
        const wrapped = wrap(child, childNode);
        (objectChildren ??= new Map()).set(property, { target: child, proxy: wrapped });
        return wrapped;
      },
      has(target, property) {
        if (typeof property !== 'symbol') recordChild(node, String(property), 'has');
        return Reflect.has(target, property);
      },
      ownKeys(target) {
        markDep(node, 'keys');
        return Reflect.ownKeys(target);
      },
      getOwnPropertyDescriptor(target, property) {
        return Reflect.getOwnPropertyDescriptor(target, property);
      }
    });
    proxies.set(proxy, { target: value, node });
    return proxy;
  }

  function assignOwn(target, key, value) {
    // The packet decoder accepts arbitrary record keys as own data properties.
    // Assignment to __proto__ on an ordinary copy would instead change its
    // prototype (or drop a primitive value), corrupting escaped input records.
    if (key === '__proto__') {
      Object.defineProperty(target, key, { value, enumerable: true, writable: true, configurable: true });
    } else {
      target[key] = value;
    }
  }

  // Never return tracked proxies to the native object converter. A returned
  // object may itself be a live props object, even if the script never reads
  // its individual fields. Recording the escaped path keeps that dependency.
  // Allocate copies lazily so proxy-free subtrees avoid throwaway objects.
  const visited = new WeakMap();
  function unwrap(value) {
    if (value === null || typeof value !== 'object') return value;
    const source = proxies.get(value);
    if (source) {
      markDep(source.node, 'value');
      source.node.escaped = true;
      value = source.target;
    }
    if (visited.has(value)) return visited.get(value);
    const isArray = Array.isArray(value);
    const keys = Object.keys(value);
    let copy = null;
    if (source !== undefined) {
      copy = isArray ? new Array(value.length) : {};
      visited.set(value, copy);
    } else {
      visited.set(value, value);
    }
    for (let i = 0; i < keys.length; i++) {
      const key = keys[i];
      const original = value[key];
      const clean = unwrap(original);
      if (copy === null) {
        if (clean === original) continue;
        copy = isArray ? new Array(value.length) : {};
        visited.set(value, copy);
        for (let j = 0; j < i; j++) {
          const priorKey = keys[j];
          assignOwn(copy, priorKey, value[priorKey]);
        }
      }
      assignOwn(copy, key, clean);
    }
    // Preserve the original tree if it contained no tracked proxy at all.
    // Cyclic UI trees are rejected downstream, just as on the old render path.
    return copy === null ? value : copy;
  }

  const result = render(wrap(context, root));
  if (result && typeof result.then === 'function') {
    throw new Error('Asynchronous UI render results are not supported');
  }
  const tree = unwrap(result);
  if (overflow) return { tree, dependencies: null };

  // Reading ctx.props followed by ctx.props.foo must not turn every change
  // to an unrelated prop into a dependency. Nested properties are independent;
  // a path which escaped into the output was recorded above and is retained.
  const propsNode = rootPropsNode;
  const dropRootPropsValue = propsNode !== null && !propsNode.escaped &&
    (propsNode.keys || (propsNode.children !== null && propsNode.children.size > 0));
  if (dropRootPropsValue && rootPropsValueIndex >= 0) {
    orderedDeps.splice(rootPropsValueIndex, 1);
  }
  return { tree, dependencies: orderedDeps };
}
