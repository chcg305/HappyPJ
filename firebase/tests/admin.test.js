// 관리자 이행 도구(migrations/admin.js) 시험. 로컬 Firestore 에뮬레이터에서만 돈다.
// 옛 모양 자료를 넣고 백업 → 계획 → 적용 → 검사 → 찌꺼기 정리 → 되돌리기를 차례로 확인한다.
'use strict';
const assert = require('assert');
if (!process.env.FIRESTORE_EMULATOR_HOST) { console.error('에뮬레이터에서만 실행합니다 (npm run test:admin).'); process.exit(1); }
const { initializeApp } = require('firebase-admin/app');
const types = require('firebase-admin/firestore');
const projectId = process.env.GCLOUD_PROJECT || 'demo-happy';
initializeApp({ projectId });
const db = types.getFirestore();
const tool = require('../migrations/admin');
const ctx = { types, db, projectId, emulator: true };
const T = (s) => types.Timestamp.fromDate(new Date(s));

let pass = 0, fail = 0;
async function test(name, fn) {
  try { await fn(); pass++; console.log('  ✓ ' + name); }
  catch (e) { fail++; console.log('  ✗ ' + name + '\n      ' + (e.stack || e.message).split('\n').slice(0, 4).join('\n      ')); }
}
async function wipe() {
  const dump = await tool.backup(ctx);
  await tool.deletePaths(db, dump.docs.filter(d => d.exists).map(d => d.path));
}
async function seedLegacy() {
  const due = T('2026-12-01T00:00:00Z');
  const w = db.batch();
  w.set(db.doc('users/alice'), { uid: 'alice', name: '앨리스', email: 'a@x.test', teamIds: ['t1'] });
  w.set(db.doc('users/bob'), { uid: 'bob', name: '밥', email: 'b@x.test', teamIds: [] });            // 소속 목록 누락
  w.set(db.doc('users/carol'), { uid: 'carol', name: '캐럴', email: 'c@x.test', teamIds: [] });      // 이미 나간 사람
  w.set(db.doc('users/dave'), { uid: 'dave', name: '데이브', email: 'd@x.test', teamIds: ['gone'] }); // 지워진 팀이 남음
  w.set(db.doc('teams/t1'), { name: '옛 팀', leaderUid: 'alice', inviteCode: 'ABC123', dueDate: due, phases: ['기획'] });
  w.set(db.doc('teams/t1/members/alice'), { uid: 'alice', role: '팀장', name: '앨리스' });
  w.set(db.doc('teams/t1/members/bob'), { uid: 'bob', role: '팀장', name: '밥' });                    // 역할 사본 불일치
  w.set(db.doc('teams/t1/delays/d1'), { taskId: 'k1', requesterUid: 'bob', scope: '팀장에게만', newDue: due });
  w.set(db.doc('teams/t1/delays/d2'), { taskId: 'k2', requesterUid: 'bob', newDue: due });
  w.set(db.doc('teams/t1/notices/n1'), { type: '지연요청', refId: 'd1', senderUid: 'bob', targetUid: 'alice', body: '비공개' });
  w.set(db.doc('teams/t1/notices/n2'), { type: '문서등록', senderUid: 'bob', body: '공개' });
  w.set(db.doc('teams/t1/notes/bob'), { memo: '밥의 노트' });
  w.set(db.doc('teams/t1/notes/carol'), { memo: '나간 사람의 노트' });
  w.set(db.doc('teams/gone/messages/m1'), { senderUid: 'dave', body: '지워진 팀의 글' });             // 팀 문서 없음
  await w.commit();
}
const get = async (p) => (await db.doc(p).get()).data();

// 표식 조회가 아닌 적용 대상 자체의 사전 스냅샷을 얻은 뒤에만 변경을 주입한다.
function afterPreflight(path, change) {
  const state = { injected: false, transactionStarted: false };
  const racingDb = {
    doc: p => db.doc(p),
    getAll: async (...refs) => {
      const snapshots = await db.getAll(...refs);
      const target = snapshots.find(snap => snap.ref.path === path);
      if (target && !state.injected) {
        await change(target);
        state.injected = true;
      }
      return snapshots;
    },
    runTransaction: work => {
      assert.ok(state.injected, '대상 사전 조회가 끝난 뒤 트랜잭션에 진입해야 한다');
      state.transactionStarted = true;
      return db.runTransaction(work);
    },
  };
  return { ctx: { ...ctx, db: racingDb }, state };
}

function backupOf(...entries) {
  return { format: 'happy-backup-1', projectId, docs: entries.map(([path, data]) => ({ path, data, exists: true })) };
}

(async () => {
  console.log('관리자 이행 도구');
  await wipe(); await seedLegacy();
  let dump, plan;

  await test('백업은 빈 부모 아래 문서와 시각 타입까지 담는다', async () => {
    dump = await tool.backup(ctx);
    const paths = dump.docs.filter(d => d.exists).map(d => d.path);
    assert.ok(paths.includes('teams/gone/messages/m1'));
    assert.ok(dump.docs.some(d => d.path === 'teams/gone' && !d.exists));
    assert.strictEqual(dump.docs.find(d => d.path === 'teams/t1').data.dueDate.__type, 'timestamp');
    JSON.parse(JSON.stringify(dump)); // 파일로 쓸 수 있어야 한다
  });

  await test('계획은 달라지는 값만 담는다', async () => {
    plan = tool.buildPlan(JSON.parse(JSON.stringify(dump)));
    const by = new Map(plan.writes.map(w => [w.path, w]));
    assert.deepStrictEqual(by.get('teams/t1').data, { memberCount: 2, invitePublished: true });
    assert.deepStrictEqual(by.get('teams/t1/members/bob').data, { role: '팀원' });
    assert.ok(!by.has('teams/t1/members/alice'), '이미 맞는 역할은 계획에 없어야 한다');
    assert.deepStrictEqual(by.get('users/bob').data, { teamIds: ['t1'] });
    assert.deepStrictEqual(by.get('users/dave').data, { teamIds: [] });
    assert.deepStrictEqual(by.get('teams/t1/delays/d1').data, { audience: 'leader', noticeId: 'n1' });
    assert.deepStrictEqual(by.get('teams/t1/delays/d2').data, { audience: 'team', noticeId: '' });
    assert.deepStrictEqual(by.get('teams/t1/notices/n1').data, { audience: 'leader' });
    assert.deepStrictEqual(by.get('teams/t1/notices/n2').data, { audience: 'team' });
    assert.ok(by.get('inviteCodes/ABC123').creates);
    assert.deepStrictEqual(by.get('teams/t1/noteOwners/bob').data, { uid: 'bob' });
    assert.ok(!plan.writes.some(w => w.path.startsWith('teams/gone/')), '지워진 팀 아래는 건드리지 않는다');
    assert.ok(tool.summarize(plan).includes('delays'));
  });

  await test('백업 뒤에 바뀐 문서가 있으면 아무것도 쓰지 않고 멈춘다', async () => {
    await db.doc('users/bob').update({ name: '밥2' });
    await assert.rejects(tool.apply(ctx, plan), /백업 뒤에 바뀐 문서/);
    assert.strictEqual((await get('teams/t1')).memberCount, undefined);
    assert.strictEqual((await get('teams/t1/delays/d1')).audience, undefined);
  });

  await test('사전 조회 직후 변경된 문서도 커밋 전제로 보호한다', async () => {
    const fresh = tool.buildPlan(await tool.backup(ctx));
    const target = fresh.writes.find(w => w.path === 'users/bob');
    const race = afterPreflight(target.path, async snap => {
      assert.deepStrictEqual(tool.encode(snap.updateTime), target.basedOn);
      await snap.ref.update({ name: '동시 수정' });
    });
    try {
      await assert.rejects(tool.apply(race.ctx, fresh), e => e.code === 9 || e.code === 10);
      assert.ok(race.state.transactionStarted);
      assert.strictEqual((await get(target.path)).name, '동시 수정');
      assert.deepStrictEqual((await get(target.path)).teamIds, []);
      assert.strictEqual((await get('teams/t1')).memberCount, undefined);
      assert.strictEqual(await get('inviteCodes/ABC123'), undefined);
    } finally {
      await db.doc(target.path).update({ name: '밥2' });
    }
  });

  for (const [path, data, marker] of [
    ['teams/race/noteOwners/departed', { uid: 'departed' }, 'accountDeletions/departed'],
    ['inviteCodes/RACE', { teamId: 'race' }, 'deletedTeams/race'],
  ]) {
    await test(`생성 대상 조회 후 생긴 ${marker} 표식을 커밋에서 확인한다`, async () => {
      const fresh = { format: 'happy-plan-1', projectId, writes: [{ path, data, creates: true, basedOn: null }] };
      const race = afterPreflight(path, async snap => {
        assert.strictEqual(snap.exists, false);
        await db.doc(marker).create({});
      });
      try {
        await assert.rejects(tool.apply(race.ctx, fresh), e => e.message.includes(`(${marker})`));
        assert.ok(race.state.transactionStarted);
        assert.strictEqual(await get(path), undefined);
      } finally {
        await tool.deletePaths(db, [marker, path]);
      }
    });
  }

  await test('다른 프로젝트의 계획은 거절한다', async () => {
    await assert.rejects(tool.apply(ctx, { ...plan, projectId: 'demo-other' }), /지금 접속한 곳/);
  });

  await test('다시 백업해 적용하면 값이 맞고, 본문과 시각은 그대로다', async () => {
    dump = await tool.backup(ctx);
    plan = tool.buildPlan(JSON.parse(JSON.stringify(dump)));
    await tool.apply(ctx, JSON.parse(JSON.stringify(plan)));
    const team = await get('teams/t1');
    assert.strictEqual(team.memberCount, 2); assert.strictEqual(team.leaderUid, 'alice'); assert.strictEqual(team.name, '옛 팀');
    assert.strictEqual((await get('teams/t1/members/bob')).role, '팀원');
    assert.deepStrictEqual((await get('users/bob')).teamIds, ['t1']);
    assert.strictEqual((await get('users/bob')).name, '밥2');
    assert.deepStrictEqual((await get('users/dave')).teamIds, []);
    assert.strictEqual((await get('teams/t1/notices/n1')).audience, 'leader');
    assert.strictEqual((await get('teams/t1/notices/n1')).body, '비공개');
    const code = await get('inviteCodes/ABC123');
    assert.strictEqual(code.teamId, 't1');
    assert.ok(code.dueDate instanceof types.Timestamp && code.dueDate.isEqual(team.dueDate), '시각이 시각 타입으로 돌아와야 한다');
  });

  await test('적용 뒤 다시 계획하면 0건이고 검사도 0건이다', async () => {
    const again = await tool.backup(ctx);
    assert.strictEqual(tool.buildPlan(again).writes.length, 0);
    const { problems, orphans } = tool.check(again);
    // 이행은 끝났지만 팀 문서 없는 프로젝트의 찌꺼기가 남아 있으면 검사는 통과하지 않는다(규칙 게시 전 필수 정리).
    assert.strictEqual(problems.length, 1, problems.join('|'));
    assert.ok(problems[0].includes('지워진 프로젝트 아래 남은 문서 1건') && problems[0].includes('teams/gone/messages/m1'));
    assert.deepStrictEqual(orphans.leftNotes.sort(), ['teams/t1/noteOwners/carol', 'teams/t1/notes/carol']);
    assert.deepStrictEqual(orphans.deletedTeamDocs, ['teams/gone/messages/m1']);
    assert.deepStrictEqual(orphans.unmarkedDeadTeams, ['gone']);
  });

  await test('검사는 인원 · 역할 · 소속이 어긋나면 알려 준다', async () => {
    await db.doc('teams/t1').update({ memberCount: 5 });
    const { problems } = tool.check(await tool.backup(ctx));
    assert.ok(problems.some(p => p.includes('teams/t1')), problems.join('|'));
    await db.doc('teams/t1').update({ memberCount: 2 });
  });

  await test('찌꺼기 정리는 나간 사람의 노트와 지워진 팀의 문서만 지운다', async () => {
    const removed = await tool.cleanOrphans(db, tool.findOrphans(await tool.backup(ctx)));
    assert.strictEqual(removed, 3);
    assert.strictEqual((await db.doc('teams/t1/notes/carol').get()).exists, false);
    assert.strictEqual((await db.doc('teams/gone/messages/m1').get()).exists, false);
    assert.strictEqual((await get('teams/t1/notes/bob')).memo, '밥의 노트');
    assert.strictEqual((await db.doc('teams/t1/noteOwners/bob').get()).exists, true);
    // 지워진 프로젝트 ID 에는 빈 삭제 표식이 채워져 같은 ID 로 다시 만들 수 없고, 검사도 통과한다.
    const marker = await db.doc('deletedTeams/gone').get();
    assert.ok(marker.exists && Object.keys(marker.data()).length === 0);
    const after = tool.check(await tool.backup(ctx));
    assert.deepStrictEqual(after.problems, []);
    assert.deepStrictEqual(after.orphans.unmarkedDeadTeams, []);
  });

  await test('사람이 12명을 넘는 팀은 계획 단계에서 멈춘다', async () => {
    const big = { format: 'happy-backup-1', projectId: ctx.projectId, docs: [{ path: 'teams/big', exists: true, data: { leaderUid: 'u0' } }] };
    for (let i = 0; i < 13; i++) {
      big.docs.push({ path: `teams/big/members/u${i}`, exists: true, data: { uid: `u${i}`, role: '팀원' } });
      big.docs.push({ path: `users/u${i}`, exists: true, data: { uid: `u${i}`, teamIds: ['big'] } });
    }
    assert.throws(() => tool.buildPlan(big), /인원 초과/);
    assert.ok(tool.check(big).problems.some(p => p.includes('이행 계획을 세울 수 없는')));
  });

  await test('되돌리기는 백업 시점의 값으로 덮어쓴다', async () => {
    const before = await tool.backup(ctx);
    await db.doc('teams/t1').update({ name: '망가진 이름', memberCount: 9 });
    await db.doc('teams/t1/notes/bob').delete();
    await tool.restore(ctx, JSON.parse(JSON.stringify(before)));
    assert.strictEqual((await get('teams/t1')).name, '옛 팀');
    assert.strictEqual((await get('teams/t1')).memberCount, 2);
    assert.strictEqual((await get('teams/t1/notes/bob')).memo, '밥의 노트');
    assert.ok((await get('teams/t1')).dueDate instanceof types.Timestamp);
    await assert.rejects(tool.restore(ctx, { ...before, projectId: 'demo-other' }), /지금 접속한 곳/);
  });

  await test('복원은 이미 익명화한 소식 본문을 지키고 나머지 필드를 복원한다', async () => {
    const notice = 'teams/history/notices/leader';
    const normal = 'teams/history/notices/normal';
    const kept = '__account_deleted__님이 팀장이 되었어요';
    const before = backupOf([notice, { senderUid: 'other', body: '이전 이름님이 팀장이 되었어요', type: '팀장확정' }],
      [normal, { body: '원래 본문' }]);
    await db.doc(notice).set({ senderUid: 'other', body: kept, changed: true });
    await db.doc(normal).set({ body: '변경한 본문' });
    for (let attempt = 0; attempt < 2; attempt++) {
      await tool.restore(ctx, before);
      assert.deepStrictEqual(await get(notice), { senderUid: 'other', type: '팀장확정', body: kept });
      assert.strictEqual((await get(normal)).body, '원래 본문');
    }
  });

  for (const [marker, path, data] of [
    ['accountDeletions/former', 'users/former', { uid: 'former' }],
    ['deletedTeams/closed', 'teams/closed/messages/m1', { body: '팀 기록' }],
  ]) {
    await test(`대상의 ${marker} 하나만으로 과거 자료 복원을 거절한다`, async () => {
      await db.doc(marker).create({});
      try {
        const before = backupOf([path, data]);
        await assert.rejects(tool.restore(ctx, before), e => e.message.includes(`(${marker})`));
        assert.strictEqual(await get(path), undefined);
        assert.deepStrictEqual(await get(marker), {});
      } finally {
        await tool.deletePaths(db, [marker, path]);
      }
    });
  }

  for (const [marker, residual, data] of [
    ['accountDeletions/former', 'users/former', { uid: 'former' }],
    ['accountDeletions/former', 'profilePhotos/former', { photo: '기존 사진' }],
    ['accountDeletions/former', 'teams/orphan/notes/former', { memo: '남은 노트' }],
    ['accountDeletions/former', 'teams/orphan/noteOwners/former', { uid: 'former' }],
    ['accountDeletions/former', 'teams/orphan/members/former', { name: '이전 이름' }],
    ['deletedTeams/closed', 'teams/closed', { name: '남은 팀' }],
    ['deletedTeams/closed', 'teams/closed/rooms/r/messages/m', { body: '남은 글' }],
    ['deletedTeams/closed', 'inviteCodes/CLOSED', { teamId: 'closed' }],
    ['deletedTeams/closed', 'users/has-team', { teamIds: ['closed'] }],
  ]) {
    await test(`백업 표식 가져오기 전 대상의 ${residual} 충돌로 전체 복원을 중단한다`, async () => {
      const unrelated = 'users/unrelated-restore';
      const before = backupOf([unrelated, { uid: 'unrelated-restore' }], [marker, {}]);
      await db.doc(residual).create(data);
      try {
        await assert.rejects(tool.restore(ctx, before), /삭제 표식과 충돌하는 대상 DB 자료/);
        assert.strictEqual(await get(marker), undefined);
        assert.strictEqual(await get(unrelated), undefined);
        assert.deepStrictEqual(await get(residual), data);
      } finally {
        await tool.deletePaths(db, [residual, marker, unrelated]);
      }
    });
  }

  await test('대상에만 남은 삭제 팀의 소속은 이행에서 제거하고 옛 값 복원은 막는다', async () => {
    const marker = 'deletedTeams/stale-link';
    const profile = 'users/stale-link-user';
    await db.doc(marker).create({});
    await db.doc(profile).create({ teamIds: ['stale-link'] });
    try {
      const saved = await db.doc(profile).get();
      const old = backupOf([marker, {}], [profile, saved.data()]);
      old.docs[1].updateTime = tool.encode(saved.updateTime);
      const repair = tool.buildPlan(old);
      assert.deepStrictEqual(repair.writes.map(w => w.data), [{ teamIds: [] }]);
      await tool.apply(ctx, repair);
      assert.deepStrictEqual((await get(profile)).teamIds, []);
      await assert.rejects(tool.restore(ctx, old), e => e.message.includes(`(${marker})`));
      assert.deepStrictEqual((await get(profile)).teamIds, []);
    } finally {
      await tool.deletePaths(db, [marker, profile]);
    }
  });

  await test('잔존 자료가 없는 계정·팀의 백업 표식은 다시 복원해도 유지된다', async () => {
    const marks = ['accountDeletions/former', 'deletedTeams/closed'];
    const before = backupOf(...marks.map(path => [path, {}]));
    assert.strictEqual(await tool.restore(ctx, before), 2);
    assert.strictEqual(await tool.restore(ctx, before), 0);
    for (const path of marks) assert.deepStrictEqual(await get(path), {});
  });

  await wipe();
  console.log(`\n합계 ${pass + fail}개 중 통과 ${pass} · 실패 ${fail}`);
  process.exit(fail ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
