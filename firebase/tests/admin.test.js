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
    assert.deepStrictEqual(problems, []);
    assert.deepStrictEqual(orphans.leftNotes.sort(), ['teams/t1/noteOwners/carol', 'teams/t1/notes/carol']);
    assert.deepStrictEqual(orphans.deletedTeamDocs, ['teams/gone/messages/m1']);
  });

  await test('검사는 인원 · 역할 · 소속이 어긋나면 알려 준다', async () => {
    await db.doc('teams/t1').update({ memberCount: 5 });
    const { problems } = tool.check(await tool.backup(ctx));
    assert.ok(problems.some(p => p.includes('teams/t1')), problems.join('|'));
    await db.doc('teams/t1').update({ memberCount: 2 });
  });

  await test('찌꺼기 정리는 나간 사람의 노트와 지워진 팀의 문서만 지운다', async () => {
    const { leftNotes, deletedTeamDocs } = tool.findOrphans(await tool.backup(ctx));
    await tool.deletePaths(db, [...leftNotes, ...deletedTeamDocs]);
    assert.strictEqual((await db.doc('teams/t1/notes/carol').get()).exists, false);
    assert.strictEqual((await db.doc('teams/gone/messages/m1').get()).exists, false);
    assert.strictEqual((await get('teams/t1/notes/bob')).memo, '밥의 노트');
    assert.strictEqual((await db.doc('teams/t1/noteOwners/bob').get()).exists, true);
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

  await wipe();
  console.log(`\n합계 ${pass + fail}개 중 통과 ${pass} · 실패 ${fail}`);
  process.exit(fail ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
