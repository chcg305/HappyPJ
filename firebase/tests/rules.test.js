// Firestore 규칙 시험. 앱이 실제로 쓰는 쓰기 방식(배치 · 트랜잭션)을 그대로 흉내 낸다.
// 실행: firebase/README.md 참고 (Emulator 가 필요하다)
const fs = require('fs');
const path = require('path');
const assert = require('assert');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const firebase = require('firebase/compat/app');
require('firebase/compat/firestore');
const FV = firebase.firestore.FieldValue;

let env;
const results = [];
async function t(name, fn) {
  try { await fn(); results.push([true, name]); console.log('  PASS', name); }
  catch (e) { results.push([false, name]); console.log('  FAIL', name, '\n      ', String(e.message).split('\n')[0]); }
}
const cache = {};
const db = (uid) => (cache[uid] = cache[uid] || env.authenticatedContext(uid).firestore());
const anon = () => (cache.__anon = cache.__anon || env.unauthenticatedContext().firestore());

const team = (id, leader, extra = {}) => ({ teamId: id, name: 'T-' + id, leaderUid: leader, inviteCode: 'CODE' + id.toUpperCase(),
  plan: 'free', memberCount: 1, phases: ['기획', '조사'], template: 'mid', ...extra });
const mem = (uid, role = '팀원', extra = {}) => ({ uid, role, roleName: '', roleDetail: '', weeklyHours: 8, name: uid, color: '#111', ...extra });

// 앱의 "팀 만들기"와 같은 묶음: 팀 · 팀장 · 내 teamIds · 초대 코드 · 업무
async function createTeam(uid, id, extra = {}) {
  const d = db(uid);
  const b = d.batch();
  b.set(d.doc(`teams/${id}`), team(id, uid, extra));
  b.set(d.doc(`teams/${id}/members/${uid}`), mem(uid, '팀장'));
  b.update(d.doc(`users/${uid}`), { teamIds: FV.arrayUnion(id) });
  b.set(d.doc(`inviteCodes/CODE${id.toUpperCase()}`), { teamId: id, name: 'T-' + id, template: 'mid', dueDate: null, phases: ['기획', '조사'] });
  b.set(d.doc(`teams/${id}/tasks/t1`), { taskId: 't1', title: 'x' });
  b.set(d.doc(`teams/${id}/slots/s1`), { slotId: 's1', title: 'x' });
  return b.commit();
}
// "초대 코드로 참여"와 같은 묶음
async function join(uid, id, code) {
  const d = db(uid);
  const b = d.batch();
  b.set(d.doc(`teams/${id}/members/${uid}`), mem(uid, '팀원', { joinCode: code }));
  b.update(d.doc(`users/${uid}`), { teamIds: FV.arrayUnion(id) });
  b.update(d.doc(`teams/${id}`), { memberCount: FV.increment(1) });
  return b.commit();
}
async function seedUsers(...uids) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const f = ctx.firestore();
    for (const u of uids) await f.doc(`users/${u}`).set({ uid: u, name: u, teamIds: [] });
  });
}
async function seed(fn) { await env.withSecurityRulesDisabled(async (ctx) => fn(ctx.firestore())); }

(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-happy',
    firestore: { rules: fs.readFileSync(path.join(__dirname, '..', 'firestore.rules'), 'utf8'), host: '127.0.0.1', port: 8080 },
  });
  const reset = async () => { await env.clearFirestore(); await seedUsers('alice', 'bob', 'carol', 'dave'); };

  console.log('\n[팀 만들기 · 격리]');
  await reset();
  await t('팀 만들기 묶음(팀·팀장·teamIds·초대코드·업무)이 통과한다', () => assertSucceeds(createTeam('alice', 'a1')));
  await t('팀원은 자기 팀을 읽는다', () => assertSucceeds(db('alice').doc('teams/a1').get()));
  await t('★ 비팀원은 팀 문서를 읽지 못한다', () => assertFails(db('bob').doc('teams/a1').get()));
  await t('★ 비팀원은 팀원 목록을 읽지 못한다', () => assertFails(db('bob').collection('teams/a1/members').get()));
  await t('★ 비팀원은 업무를 읽지 못한다', () => assertFails(db('bob').collection('teams/a1/tasks').get()));
  await t('★ 비팀원은 대화를 쓰지 못한다', () => assertFails(db('bob').doc('teams/a1/messages/m1').set({ senderUid: 'bob', body: 'hi', createdAt: new Date() })));
  await t('★ 비팀원은 업무를 지우지 못한다', () => assertFails(db('bob').doc('teams/a1/tasks/t1').delete()));
  await t('★ 비로그인은 아무것도 읽지 못한다', () => assertFails(anon().doc('teams/a1').get()));
  await t('★ 비로그인은 초대 코드도 못 본다', () => assertFails(anon().doc('inviteCodes/CODEA1').get()));
  await t('남의 이름으로 팀을 만들지 못한다', async () => {
    const d = db('bob'); const b = d.batch();
    b.set(d.doc('teams/x'), team('x', 'alice'));
    b.set(d.doc('teams/x/members/bob'), mem('bob', '팀장'));
    b.update(d.doc('users/bob'), { teamIds: FV.arrayUnion('x') });
    await assertFails(b.commit());
  });
  await t('내 사용자 문서는 나만 읽는다', async () => { await assertSucceeds(db('alice').doc('users/alice').get()); await assertFails(db('bob').doc('users/alice').get()); });
  await t('여러 팀 목록 조회(documentId in)가 팀원에게 통과한다', async () => {
    await assertSucceeds(createTeam('alice', 'a2'));
    await assertSucceeds(db('alice').collection('teams').where(firebase.firestore.FieldPath.documentId(), 'in', ['a1', 'a2']).get());
  });
  await t('★ 비팀원의 documentId in 조회는 막힌다', () => assertFails(db('bob').collection('teams').where(firebase.firestore.FieldPath.documentId(), 'in', ['a1', 'a2']).get()));
  await t('teams 전체 목록은 아무도 못 읽는다', () => assertFails(db('alice').collection('teams').get()));

  console.log('\n[초대 코드로 참여]');
  await reset(); await createTeam('alice', 'a1');
  await t('코드 한 문서 조회는 로그인하면 된다', () => assertSucceeds(db('bob').doc('inviteCodes/CODEA1').get()));
  await t('★ 초대 코드 목록 조회는 막힌다', () => assertFails(db('bob').collection('inviteCodes').get()));
  await t('★ 틀린 코드로는 참여하지 못한다', () => assertFails(join('bob', 'a1', 'WRONG1')));
  await t('★ 다른 팀의 코드로는 참여하지 못한다', async () => { await createTeam('carol', 'c1'); await assertFails(join('bob', 'a1', 'CODEC1')); });
  await t('올바른 코드로 참여한다', () => assertSucceeds(join('bob', 'a1', 'CODEA1')));
  await t('참여한 뒤에는 팀을 읽는다', () => assertSucceeds(db('bob').doc('teams/a1').get()));
  await t('★ 참여자가 자기 역할을 팀장으로 올리지 못한다', () => assertFails(db('bob').doc('teams/a1/members/bob').update({ role: '팀장' })));
  await t('참여자가 자기 이름은 바꾼다', () => assertSucceeds(db('bob').doc('teams/a1/members/bob').update({ name: 'Bobby' })));
  await t('★ 코드 없이 스스로 팀원 문서를 만들지 못한다', async () => {
    const d = db('dave'); const b = d.batch();
    b.set(d.doc('teams/a1/members/dave'), mem('dave', '팀원'));
    b.update(d.doc('users/dave'), { teamIds: FV.arrayUnion('a1') });
    b.update(d.doc('teams/a1'), { memberCount: FV.increment(1) });
    await assertFails(b.commit());
  });
  await t('★ 남을 팀원으로 끼워 넣지 못한다', async () => {
    const d = db('bob'); const b = d.batch();
    b.set(d.doc('teams/c1/members/bob'), mem('bob', '팀원', { joinCode: 'CODEA1' }));
    await assertFails(b.commit());
  });

  await t('팀원이 아닌 사람도 "내 팀원 문서가 없다"는 답은 받는다', () => assertSucceeds(db('dave').doc('teams/a1/members/dave').get()));
  await t('★ 비팀원은 다른 사람의 팀원 문서를 한 문서씩도 못 읽는다', () => assertFails(db('dave').doc('teams/a1/members/alice').get()));
  await t('★ 안내 문서에는 정해진 항목만 넣을 수 있다', async () => {
    await seed(async (s) => { await s.doc('teams/e1').set(team('e1', 'bob')); await s.doc('teams/e1/members/bob').set(mem('bob', '팀장')); });
    await assertFails(db('bob').doc('inviteCodes/CODEE1').set({ teamId: 'e1', name: 'x', secret: 'leak' }));
  });
  await t('옛 팀의 안내 문서는 팀장이 한 번 채운다', async () => {
    const d = db('bob'); const b = d.batch();
    b.set(d.doc('inviteCodes/CODEE1'), { teamId: 'e1', name: 'x', template: 'mid', dueDate: null, phases: [] });
    b.update(d.doc('teams/e1'), { invitePublished: true });
    await assertSucceeds(b.commit());
  });
  await t('★ 팀장이 아닌 사람은 안내 문서를 만들지 못한다', async () => {
    const d = db('dave'); const b = d.batch();
    b.set(d.doc('inviteCodes/CODEE1'), { teamId: 'e1', name: 'hijack', template: 'mid', dueDate: null, phases: [] });
    await assertFails(b.commit());
  });
  await t('★ 안내 문서는 고쳐 쓸 수 없다', () => assertFails(db('bob').doc('inviteCodes/CODEE1').update({ name: 'y' })));

  console.log('\n[한도]');
  await reset(); await createTeam('alice', 'a1');
  await t('★ 인원 12명이 차면 13번째는 못 들어온다', async () => {
    await seed(async (s) => { await s.doc('teams/a1').update({ memberCount: 12 }); });
    await assertFails(join('bob', 'a1', 'CODEA1'));
  });
  await t('인원 11명이면 12번째는 들어온다', async () => {
    await seed(async (s) => { await s.doc('teams/a1').update({ memberCount: 11 }); });
    await assertSucceeds(join('bob', 'a1', 'CODEA1'));
  });
  await t('★ 한 사람이 6번째 프로젝트에 참여하지 못한다', async () => {
    await reset();
    for (const id of ['p1', 'p2', 'p3', 'p4', 'p5']) await seed(async (s) => {
      await s.doc(`teams/${id}`).set(team(id, 'carol'));
      await s.doc(`inviteCodes/CODE${id.toUpperCase()}`).set({ teamId: id, name: id });
      await s.doc(`teams/${id}/members/carol`).set(mem('carol', '팀장'));
    });
    await seed(async (s) => { await s.doc('users/bob').update({ teamIds: ['p1', 'p2', 'p3', 'p4', 'p5'] }); });
    await seed(async (s) => { await s.doc('teams/z').set(team('z', 'carol')); await s.doc('inviteCodes/CODEZ').set({ teamId: 'z', name: 'z' }); await s.doc('teams/z/members/carol').set(mem('carol', '팀장')); });
    await assertFails(join('bob', 'z', 'CODEZ'));
  });
  await t('★ 6번째 프로젝트를 만들지 못한다', async () => {
    await reset();
    await seed(async (s) => { await s.doc('users/alice').update({ teamIds: ['p1', 'p2', 'p3', 'p4', 'p5'] }); });
    await assertFails(createTeam('alice', 'six'));
  });
  await t('프로젝트 이름이 31자면 만들지 못한다', async () => { await reset(); await assertFails(createTeam('alice', 'n1', { name: 'x'.repeat(31) })); });

  console.log('\n[글쓰기 무결성]');
  await reset(); await createTeam('alice', 'a1'); await join('bob', 'a1', 'CODEA1');
  await t('내 이름으로 대화를 쓴다', () => assertSucceeds(db('bob').doc('teams/a1/messages/m1').set({ senderUid: 'bob', body: 'hi', createdAt: new Date() })));
  await t('★ 남의 이름으로는 쓰지 못한다', () => assertFails(db('bob').doc('teams/a1/messages/m2').set({ senderUid: 'alice', body: 'hi', createdAt: new Date() })));
  await t('★ 1,001자 대화는 막힌다', () => assertFails(db('bob').doc('teams/a1/messages/m3').set({ senderUid: 'bob', body: 'x'.repeat(1001), createdAt: new Date() })));
  await t('대화는 수정하지 못한다', () => assertFails(db('bob').doc('teams/a1/messages/m1').update({ body: 'edit' })));
  await t('방 안 대화도 남의 이름으로 못 쓴다', async () => {
    await seed(async (s) => { await s.doc('teams/a1/rooms/r1').set({ roomId: 'r1', creatorUid: 'alice', name: 'r' }); });
    await assertSucceeds(db('bob').doc('teams/a1/rooms/r1/messages/m1').set({ senderUid: 'bob', body: 'hi', createdAt: new Date() }));
    await assertFails(db('bob').doc('teams/a1/rooms/r1/messages/m2').set({ senderUid: 'alice', body: 'hi', createdAt: new Date() }));
  });
  await t('★ 비팀원은 방 대화를 못 읽는다', () => assertFails(db('carol').collection('teams/a1/rooms/r1/messages').get()));

  console.log('\n[권한(팀장 · 팀원)]');
  await t('★ 팀원은 팀 이름을 바꾸지 못한다', () => assertFails(db('bob').doc('teams/a1').update({ name: 'hack' })));
  await t('팀원도 폴더(단계)는 더할 수 있다', () => assertSucceeds(db('bob').doc('teams/a1').update({ phases: FV.arrayUnion('설계') })));
  await t('팀장은 팀 이름을 바꾼다', () => assertSucceeds(db('alice').doc('teams/a1').update({ name: 'new' })));
  await t('★ 팀원은 팀장 자리를 가로채지 못한다', () => assertFails(db('bob').doc('teams/a1').update({ leaderUid: 'bob' })));
  await t('★ 팀원은 memberCount 를 마음대로 못 바꾼다', () => assertFails(db('bob').doc('teams/a1').update({ memberCount: 1 })));
  await t('팀장은 다른 팀원의 역할 칸을 고친다', () => assertSucceeds(db('alice').doc('teams/a1/members/bob').update({ roleName: '디자인' })));
  await t('★ 팀원은 다른 팀원의 문서를 고치지 못한다', () => assertFails(db('bob').doc('teams/a1/members/alice').update({ roleName: 'x' })));
  await t('팀장 넘기기(역할 · 팀장 자리)를 팀장이 한다', async () => {
    const d = db('alice'); const b = d.batch();
    b.update(d.doc('teams/a1'), { leaderUid: 'bob' });
    b.update(d.doc('teams/a1/members/alice'), { role: '팀원' });
    b.update(d.doc('teams/a1/members/bob'), { role: '팀장' });
    await assertSucceeds(b.commit());
  });

  console.log('\n[개인 정보]');
  await reset(); await createTeam('alice', 'a1'); await join('bob', 'a1', 'CODEA1');
  await t('내 업무노트는 내가 쓰고 읽는다', async () => { await assertSucceeds(db('bob').doc('teams/a1/notes/bob').set({ memo: 'x' })); await assertSucceeds(db('bob').doc('teams/a1/notes/bob').get()); });
  await t('★ 다른 팀원의 업무노트를 한 문서씩 읽지 못한다', () => assertFails(db('alice').doc('teams/a1/notes/bob').get()));
  await t('팀장은 삭제 정리용으로 노트 목록을 읽는다', () => assertSucceeds(db('alice').collection('teams/a1/notes').get()));
  await t('프로필 사진은 내 것만 바꾼다', async () => {
    await assertSucceeds(db('bob').doc('profilePhotos/bob').set({ photo: 'abc' }));
    await assertFails(db('bob').doc('profilePhotos/alice').set({ photo: 'abc' }));
    await assertSucceeds(db('alice').doc('profilePhotos/bob').get());
    await assertFails(anon().doc('profilePhotos/bob').get());
  });
  await t('★ 비정상으로 큰 사진은 막는다', () => assertFails(db('bob').doc('profilePhotos/bob').set({ photo: 'x'.repeat(200001) })));

  console.log('\n[나가기 · 삭제]');
  await reset(); await createTeam('alice', 'a1'); await join('bob', 'a1', 'CODEA1'); await join('carol', 'a1', 'CODEA1');
  await t('팀원이 나간다(문서 · teamIds · memberCount 한 묶음)', async () => {
    const d = db('bob'); const b = d.batch();
    b.delete(d.doc('teams/a1/members/bob'));
    b.update(d.doc('users/bob'), { teamIds: FV.arrayRemove('a1') });
    b.update(d.doc('teams/a1'), { memberCount: FV.increment(-1) });
    await assertSucceeds(b.commit());
  });
  await t('★ 남을 대신 내보내지 못한다', async () => {
    const d = db('bob'); const b = d.batch();
    b.delete(d.doc('teams/a1/members/carol'));
    await assertFails(b.commit());
  });
  await t('팀장이 나간다(팀장 자리도 비운다)', async () => {
    await seed(async (s) => { await s.doc('teams/a1').update({ memberCount: 2 }); });
    const d = db('alice'); const b = d.batch();
    b.delete(d.doc('teams/a1/members/alice'));
    b.update(d.doc('users/alice'), { teamIds: FV.arrayRemove('a1') });
    b.update(d.doc('teams/a1'), { memberCount: FV.increment(-1) });
    b.update(d.doc('teams/a1'), { leaderUid: '' });
    await assertSucceeds(b.commit());
  });

  await reset(); await createTeam('alice', 'a1'); await join('bob', 'a1', 'CODEA1');
  await seed(async (s) => {
    await s.doc('teams/a1/messages/m1').set({ senderUid: 'bob', body: 'hi' });
    await s.doc('teams/a1/rooms/r1').set({ roomId: 'r1', creatorUid: 'bob', name: 'r' });
    await s.doc('teams/a1/rooms/r1/messages/m1').set({ senderUid: 'bob', body: 'hi' });
    await s.doc('teams/a1/polls/main').set({ x: 1 }); await s.doc('teams/a1/polls/main/votes/bob').set({ s: [] });
    await s.doc('teams/a1/notes/bob').set({ memo: 'x' });
  });
  await t('★ 팀원은 프로젝트를 지우지 못한다', () => assertFails(db('bob').doc('teams/a1').delete()));
  await t('★ 팀원은 다른 사람의 대화를 지우지 못한다', async () => { await seed(async (x) => { await x.doc('teams/a1/messages/m9').set({ senderUid: 'alice', body: 'hi' }); }); await assertFails(db('bob').doc('teams/a1/messages/m9').delete()); });
  await t('팀장이 하위 문서를 지운다(삭제 정리)', async () => {
    const d = db('alice'); const b = d.batch();
    for (const p of ['tasks/t1', 'slots/s1', 'messages/m1', 'rooms/r1/messages/m1', 'rooms/r1', 'polls/main/votes/bob', 'polls/main', 'notes/bob']) b.delete(d.doc(`teams/a1/${p}`));
    await assertSucceeds(b.commit());
  });
  await t('팀장이 마지막 묶음(모든 팀원 teamIds · 팀원 문서 · 팀 문서)을 지운다', async () => {
    const d = db('alice');
    await assertSucceeds(d.runTransaction(async (tx) => {
      const cur = await tx.get(d.doc('teams/a1'));
      assert(cur.exists);
      for (const u of ['bob', 'alice']) {
        tx.update(d.doc(`users/${u}`), { teamIds: FV.arrayRemove('a1'), removedFrom: 'a1' });
        tx.delete(d.doc(`teams/a1/members/${u}`));
      }
      tx.delete(d.doc('teams/a1'));
      tx.delete(d.doc('inviteCodes/CODEA1'));
    }));
  });
  await t('★ 팀장이 아닌 사람은 다른 사람의 teamIds 를 건드리지 못한다', async () => {
    await reset(); await createTeam('alice', 'a1'); await join('bob', 'a1', 'CODEA1'); await createTeam('carol', 'c1');
    await assertFails(db('bob').doc('users/carol').update({ teamIds: FV.arrayRemove('c1'), removedFrom: 'c1' }));
    await assertFails(db('alice').doc('users/carol').update({ teamIds: FV.arrayRemove('c1') }));
  });
  await t('★ 팀장은 자기 팀과 상관없는 다른 팀의 teamIds 를 못 지운다', async () => {
    await assertFails(db('alice').doc('users/carol').update({ teamIds: FV.arrayRemove('c1'), removedFrom: 'a1' }));
  });

  const failed = results.filter((r) => !r[0]).length;
  console.log(`\n합계 ${results.length}개 중 통과 ${results.length - failed} · 실패 ${failed}`);
  await env.cleanup();
  process.exit(failed ? 1 : 0);
})();
