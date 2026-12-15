/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createAnimationExchange } from '../../src/main/resources/assets/combatant/ui/api/animation.js';

const SESSION = 9007199254740993n;
const TOKEN = SESSION + 1n;
const REVISION = SESSION + 2n;
const CAPACITY = 1024;

function packet(session = SESSION, ticket = 0n, records = [], status = ticket === 0n ? 0 : 1, definitionRevision = 0n) {
  const buffer = new ArrayBuffer(64 + CAPACITY);
  const v = new DataView(buffer);
  v.setUint32(0, 0x584d4e41, true);
  v.setInt32(4, 1, true);
  v.setBigInt64(8, session, true);
  v.setBigInt64(16, ticket, true);
  v.setBigInt64(24, definitionRevision, true);
  v.setInt32(32, status, true);
  v.setInt32(40, CAPACITY, true);
  v.setInt32(44, CAPACITY, true);
  if (records.length) {
    v.setInt32(36, 24 + 56 * records.length, true);
    v.setUint32(64, 0x4d494e41, true);
    v.setUint16(68, 1, true);
    v.setUint16(70, 2, true);
    v.setInt32(72, records.length, true);
    v.setBigInt64(80, session, true);
    records.forEach((r, i) => {
      const p = 88 + 56 * i;
      v.setBigInt64(p, r.request ?? 1n, true);
      v.setBigInt64(p + 8, r.token ?? TOKEN, true);
      v.setBigInt64(p + 16, r.revision ?? REVISION, true);
      v.setInt32(p + 24, r.kind ?? 1, true);
      v.setInt32(p + 28, r.code ?? 0, true);
      v.setInt32(p + 32, r.a ?? 0, true);
      v.setInt32(p + 36, r.b ?? 0, true);
      v.setBigInt64(p + 40, r.c ?? 0n, true);
      v.setBigInt64(p + 48, r.d ?? 0n, true);
    });
  }
  return buffer;
}

const ack = {};
const marker = {kind:2, a:7, b:1, c:1n, d:25n};
const completion = {kind:3, code:1};
const cases = [
  ['play revision', 'play', [{c:REVISION+1n}], true],
  ['missing play revision', 'play', [ack], false],
  ['skipped play revision', 'play', [{c:REVISION+2n}], false],
  ['play cannot emit marker', 'play', [{c:REVISION+1n}, marker], false],
  ['retarget retains revision', 'retarget', [ack], true],
  ['retarget cannot advance revision', 'retarget', [{c:REVISION+1n}], false],
  ['timeline play revision', 'play-timeline', [{c:REVISION+1n}], true],
  ['invalid definition ACK', 'play', [{code:5}], true],
  ['failed play cannot advance revision', 'play', [{code:5,c:REVISION+1n}], false],
  ['collect ordered marker and completion', 'collect', [ack, marker, completion], true],
  ['event before ACK', 'collect', [marker, ack], false],
  ['duplicate completion', 'collect', [ack, completion, completion], false],
  ['marker after completion', 'collect', [ack, completion, marker], false],
  ['collect output full', 'collect', [{code:3,a:3}], true],
  ['invalid output capacity hint', 'collect', [{code:3,a:1}], false],
  ['output full cannot drain marker', 'collect', [{code:3,a:3}, marker], false],
  ['stale collect cannot complete', 'collect', [{code:1}, completion], false],
  ['completion reserved field', 'collect', [ack, {...completion,c:1n}], false],
  ['ACK reserved integer', 'collect', [{b:1}], false],
  ['ACK reserved long', 'collect', [{d:1n}], false],
  ['playback-only code in control', 'collect', [{code:7}], false],
  ['cancel cannot emit completion', 'cancel-keep', [ack, completion], false],
  ['forget cannot report output full', 'forget', [{code:3,a:2}], false],
  ['collect can report inactive pending group', 'collect', [{code:2}], true],
  ['collect cannot report active', 'collect', [{code:4}], false],
  ['cancel keep can report inactive', 'cancel-keep', [{code:2}], true],
  ['cancel restore can report inactive', 'cancel-restore', [{code:2}], true],
  ['cancel keep cannot report active', 'cancel-keep', [{code:4}], false],
  ['cancel restore cannot report active', 'cancel-restore', [{code:4}], false],
  ['forget can report active', 'forget', [{code:4}], true],
  ['forget can report stale', 'forget', [{code:1}], true],
  ['forget cannot report inactive', 'forget', [{code:2}], false],
];

// Header revision is separate from the per-command target revision in the receipt.
for (const kind of ['install','playback','control']) test(`${kind} reply revision must match the mailbox contract`,()=>{
  let calls=0;
  const tableRevision=9007199254740993n;
  const exchange=createAnimationExchange(x=>{
    ++calls;
    const address={session:x.session,token:TOKEN,revision:REVISION};
    if (calls===1) x.install(tableRevision,[],[]);
    else if (calls===2) {
      assert.equal(x.definitionRevision,tableRevision);
      assert.equal(x.reply.definitionRevision,tableRevision);
      if (kind==='install') x.install(tableRevision+1n,[],[]);
      else if (kind==='playback') x.playback([{kind:'play',address,definition:1n,tableRevision}]);
      else x.control([{kind:'collect',address}]);
    } else {
      assert.equal(x.reply.status,'ok');
      assert.equal(x.definitionRevision,kind==='install'?tableRevision+1n:tableRevision);
      assert.equal(x.reply.definitionRevision,x.definitionRevision);
    }
  });
  exchange(packet());
  assert.throws(()=>exchange(packet(SESSION,1n,[],1,0n)),/definition revision/);
  assert.throws(()=>exchange(packet(SESSION,1n,[],1,tableRevision+1n)),/definition revision/);
  assert.equal(calls,1);
  exchange(packet(SESSION,1n,[],1,tableRevision));
  const records=kind==='install'?[]:kind==='playback'?[{c:REVISION+1n}]:[ack];
  for (const status of [2,3,4]) {
    assert.throws(()=>exchange(packet(SESSION,2n,[],status,tableRevision)),/definition revision/);
    assert.equal(calls,2);
  }
  assert.throws(()=>exchange(packet(SESSION,2n,records,1,tableRevision)),/definition revision/);
  assert.equal(calls,2);
  exchange(packet(SESSION,2n,records,1,kind==='install'?tableRevision+1n:0n));
  assert.equal(calls,3);
});

test('valid rejected install and command leave the acknowledged table revision unchanged',()=>{
  let calls=0;
  const exchange=createAnimationExchange(x=>{
    const address={session:x.session,token:TOKEN,revision:REVISION};
    switch (++calls) {
      case 1: x.install(1n,[],[]); break;
      case 2: assert.equal(x.definitionRevision,1n); x.install(2n,[],[]); break;
      case 3:
        assert.equal(x.reply.status,'rejected'); assert.equal(x.definitionRevision,1n);
        assert.equal(x.control([{kind:'collect',address}]),1n); break;
      case 4:
        assert.equal(x.reply.status,'capacity'); assert.equal(x.reply.definitionRevision,1n);
        assert.equal(x.control([{kind:'collect',address}]),2n); break;
      case 5: assert.equal(x.reply.records[0].request,2n); assert.equal(x.definitionRevision,1n); break;
      default: assert.fail('unexpected callback');
    }
  });
  exchange(packet());
  exchange(packet(SESSION,1n,[],1,1n));
  exchange(packet(SESSION,2n,[],4));
  exchange(packet(SESSION,3n,[],3));
  exchange(packet(SESSION,4n,[{request:2n}]));
  assert.equal(calls,5);
});

for (const [name, kind, records, accepted] of cases) test(name, () => {
  let calls = 0, reply;
  const exchange = createAnimationExchange(x => {
    if (++calls === 1) {
      const address = {session:x.session, token:TOKEN, revision:REVISION};
      const first = ['play','retarget','play-timeline'].includes(kind)
        ? x.playback([{kind, address, definition:1n, tableRevision:1n}])
        : x.control([{kind, address}]);
      assert.equal(first, 1n);
    } else reply = x.reply;
  });
  exchange(packet());
  const response = packet(SESSION, 1n, records);
  if (accepted) {
    exchange(response);
    assert.equal(calls, 2);
    assert.equal(reply.records.length, records.length);
    assert.equal(reply.records[0].address.token, TOKEN);
    assert.equal(reply.records[0].address.revision, REVISION);
    new Uint8Array(response).fill(0);
    assert.equal(reply.records[0].address.token, TOKEN);
  } else {
    assert.throws(() => exchange(response));
    assert.equal(calls, 1);
  }
});

for (const [name, records, accepted] of [
  ['ordered two-command batch', [ack, marker, {...ack,request:2n}, {...completion,request:2n}], true],
  ['late event from preceding command', [ack, {...ack,request:2n}, marker], false],
  ['missing second ACK', [ack], false],
  ['ACK out of order', [{...ack,request:2n}, ack], false],
  ['wrong address in event', [ack, {...marker,token:TOKEN+1n}, {...ack,request:2n}], false],
]) test(name, () => {
  let calls = 0;
  const exchange = createAnimationExchange(x => {
    if (++calls === 1) {
      const address = {session:x.session, token:TOKEN, revision:REVISION};
      x.control([{kind:'collect',address},{kind:'collect',address}]);
    }
  });
  exchange(packet());
  if (accepted) exchange(packet(SESSION, 1n, records));
  else assert.throws(() => exchange(packet(SESSION, 1n, records)));
  assert.equal(calls, accepted ? 2 : 1);
});

test('new native session retires pending addresses and callback writer', () => {
  let previous, address, phase = 0;
  const exchange = createAnimationExchange(x => {
    if (++phase === 1) {
      previous = x;
      address = {session:x.session, token:TOKEN, revision:REVISION};
      x.control([{kind:'collect',address}]);
    } else if (phase === 2) {
      assert.equal(x.changed, true);
      assert.equal(x.reply, null);
      assert.equal(x.definitionRevision, 0n);
      assert.throws(() => previous.control([{kind:'collect',address}]));
      assert.throws(() => x.control([{kind:'collect',address}]));
      assert.equal(x.control([{kind:'collect',address:{...address,session:x.session}}]), 1n);
    } else {
      assert.equal(x.changed, false);
      assert.equal(x.reply.records[0].request, 1n);
      assert.equal(x.reply.records[0].address.session, SESSION+1n);
    }
  });
  exchange(packet());
  exchange(packet(SESSION+1n));
  exchange(packet(SESSION+1n, 1n, [ack]));
  assert.equal(phase, 3);
});
