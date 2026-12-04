// Firestore 규칙 시험. 앱이 실제로 쓰는 쓰기 방식(배치 · 트랜잭션)을 그대로 흉내 낸다.
// 실행: firebase/README.md 참고 (Emulator 가 필요하다)
const fs = require('fs');
const path = require('path');
const assert = require('assert');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const firebase = require('firebase/compat/app');
require('firebase/compat/firestore');
firebase.firestore.setLogLevel('silent');
const FV = firebase.firestore.FieldValue;
const { query, collection, or, where, getDocs } = require('firebase/firestore');

let env;
const results = [];
async function t(name, fn) {
  try { await fn(); results.push([true, name]); console.log('  PASS', name); }
  catch (e) { results.push([false, name]); console.log('  FAIL', name, '\n      ', String(e.message)); }
}
const cache = {};
const db = (uid) => (cache[uid] = cache[uid] || env.authenticatedContext(uid, {auth_time: Math.floor(Date.now()/1000)}).firestore());
const anon = () => (cache.__anon = cache.__anon || env.unauthenticatedContext().firestore());
async function finishAccount(uid) {
  const d=db(uid);return d.runTransaction(async tx=>{
    const marker=d.doc(`accountDeletions/${uid}`),old=await tx.get(marker);if(old.exists)return;
    const ref=d.doc(`users/${uid}`),u=await tx.get(ref);assert.deepStrictEqual(u.data().teamIds,[]);
    tx.set(marker,{});tx.delete(d.doc(`profilePhotos/${uid}`));tx.delete(ref);
  });
}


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

const taskData=(id,extra={})=>({taskId:id,title:'업무',phase:'기획',assigneeUid:'',status:'대기',priority:'보통',estHours:2,detail:null,confirmed:false,dueDate:null,dependsOn:[],difficulty:null,difficultyApproved:false,createdByUid:null,difficultyByUid:null,...extra});
const slotData=(id,extra={})=>({slotId:id,title:'업무',phase:'',order:0,assigneeUid:'',taskId:'',fileId:'',linkUrl:'',filledAt:null,...extra});
const noticeData=(id,uid,type,extra={})=>({noticeId:id,teamId:'a1',type,targetUid:'',senderUid:uid,refId:'',body:'소식',readBy:[],createdAt:new Date(),audience:'team',...extra});
const editData=(uid,extra={})=>({taskId:'owned',requesterUid:uid,title:'수정 제목',phase:'기획',priority:'보통',estHours:3,detail:null,difficulty:3,kind:'정보수정',release:false,dueDate:null,createdAt:new Date(),...extra});
const logData=(uid,extra={})=>({logId:null,taskId:'owned',taskTitle:'업무',requesterUid:'bob',deciderUid:uid,result:'승인',changes:'난이도 변경',requestedAt:new Date(),decidedAt:new Date(),...extra});
const roomData=(id,uid)=>({roomId:id,name:'방',creatorUid:uid,participantUids:[uid],createdAt:new Date(),deletedAt:null});
const messageData=(id,uid)=>({msgId:id,senderUid:uid,body:'안녕하세요',createdAt:new Date()});
async function chooseLeader(actor,id,next,members) {
 const d=db(actor),b=d.batch();b.update(d.doc(`teams/${id}`),{leaderUid:next});
 for(const u of members)b.update(d.doc(`teams/${id}/members/${u}`),{role:u===next?'팀장':'팀원'});
 const n=d.collection(`teams/${id}/notices`).doc();b.set(n,{...noticeData(n.id,actor,'팀장확정'),teamId:id});return b.commit();
}
async function leave(uid,id,leader=false) {
 const d=db(uid),b=d.batch();b.delete(d.doc(`teams/${id}/members/${uid}`));b.update(d.doc(`users/${uid}`),{teamIds:FV.arrayRemove(id)});b.update(d.doc(`teams/${id}`),{memberCount:FV.increment(-1),...(leader?{leaderUid:''}:{})});return b.commit();
}
async function delayBatch(uid,id,req,taskId,scope) {
 const d=db(uid),old=await d.doc(`teams/${id}/tasks/${taskId}`).get();const oldDue=old.data().dueDate||null;
 const date=new Date((oldDue?oldDue.toMillis():Date.now())+86400000),privateRequest=scope==='팀장에게만';
 const request={reqId:req,noticeId:req,taskId,requesterUid:uid,oldDue,newDue:date,reason:'',acks:[],scope,createdAt:new Date(),audience:privateRequest?'leader':'team'};
 const b=d.batch();b.set(d.doc(`teams/${id}/delays/${req}`),request);b.update(d.doc(`teams/${id}/tasks/${taskId}`),{dueDate:date});
 b.set(d.doc(`teams/${id}/notices/${req}`),{...noticeData(req,uid,'지연요청',{refId:req,targetUid:privateRequest?'alice':'',audience:request.audience}),teamId:id});return b.commit();
}
async function decideDifficulty(uid,approve) {
 const d=db(uid),suffix=approve?'yes':'no';return d.runTransaction(async tx=>{
  await tx.get(d.doc('teams/a1'));await tx.get(d.doc('teams/a1/tasks/owned'));
  tx.update(d.doc('teams/a1/tasks/owned'),{difficulty:approve?3:2,difficultyApproved:true});
  tx.set(d.doc(`teams/a1/taskEditLogs/${suffix}`),logData(uid,{result:approve?'승인':'거절'}));
  tx.set(d.doc(`teams/a1/notices/${suffix}`),noticeData(suffix,uid,approve?'수정승인':'수정거절',{targetUid:'bob'}));
 });
}
async function makeRoom(uid,id) {
 const d=db(uid);return d.runTransaction(async tx=>{
  await tx.get(d.doc(`teams/a1/members/${uid}`));const ref=d.doc('teams/a1/chatMeta/rooms'),m=await tx.get(ref);
  const ids=m.exists?m.data().activeRoomIds:[];tx.set(d.doc(`teams/a1/rooms/${id}`),roomData(id,uid));tx.set(ref,{activeRoomIds:[...ids,id]});
 });
}

(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-happy',
    firestore: { rules: fs.readFileSync(path.join(__dirname, '..', 'firestore.rules'), 'utf8'),
      host: (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080').split(':')[0],
      port: Number((process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080').split(':')[1]) },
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
  await t('참여 한도 5개 팀 이름을 한 쿼리로 읽는다', async () => {
    const ids = ['a1', 'a2', 'a3', 'a4', 'a5'];
    for (const id of ids.slice(2)) await createTeam('alice', id);
    const q = db('alice').collection('teams').where(firebase.firestore.FieldPath.documentId(), 'in', ids);
    const snapshot = await assertSucceeds(q.get({source:'server'}));
    assert.deepStrictEqual(snapshot.docs.map(doc => doc.id).sort(), ids);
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
    await seed(async (s) => { await s.doc('teams/a1/rooms/r1').set({ roomId: 'r1', creatorUid: 'alice', name: 'r', participantUids: ['alice', 'bob'] }); });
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
  await t('내 업무노트는 내가 쓰고 읽는다', async () => { const d = db('bob'), b = d.batch(); b.set(d.doc('teams/a1/notes/bob'), { memo: 'x' }); b.set(d.doc('teams/a1/noteOwners/bob'), { uid: 'bob' }); await assertSucceeds(b.commit()); await assertSucceeds(db('bob').doc('teams/a1/notes/bob').get()); });
  await t('★ 다른 팀원의 업무노트를 한 문서씩 읽지 못한다', () => assertFails(db('alice').doc('teams/a1/notes/bob').get()));
  await t('★ 팀장도 노트 본문 목록은 읽지 못한다', () => assertFails(db('alice').collection('teams/a1/notes').get()));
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
    await assertSucceeds(db('alice').doc('teams/a1').update({deleting:true}));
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
      tx.set(d.doc('deletedTeams/a1'),{});tx.delete(d.doc('teams/a1'));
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

  console.log('\n[가입 · 한도 우회 · 삭제 재시도]');
  await reset();
  await t('회원가입 users 모델 전체 필드', () => assertSucceeds(db('new').doc('users/new').set({uid:'new',name:'새 사용자',email:'new@example.test',color:'#123456',createdAt:new Date(),createdCount:0,teamIds:[]})));
  await t('★ 회원가입에 소속 임의 주입 거부', () => assertFails(db('evil').doc('users/evil').set({uid:'evil',name:'x',teamIds:['a1']})));
  await createTeam('alice', 'a1');
  await t('★ 멤버를 남겨 놓고 내 teamIds만 비우기 거부', () => assertFails(db('alice').doc('users/alice').update({teamIds:[]})));
  await t('★ memberCount 쓰기를 빠뜨린 참여 거부', async () => {
    const d=db('bob'), b=d.batch(); b.set(d.doc('teams/a1/members/bob'),mem('bob','팀원',{joinCode:'CODEA1'})); b.update(d.doc('users/bob'),{teamIds:FV.arrayUnion('a1')}); await assertFails(b.commit());
  });
  await t('★ teamIds 쓰기를 빠뜨린 참여 거부', async () => {
    const d=db('bob'), b=d.batch(); b.set(d.doc('teams/a1/members/bob'),mem('bob','팀원',{joinCode:'CODEA1'})); b.update(d.doc('teams/a1'),{memberCount:FV.increment(1)}); await assertFails(b.commit());
  });
  await join('bob','a1','CODEA1');
  await t('★ 팀장도 인원만 임의로 줄이지 못한다', () => assertFails(db('alice').doc('teams/a1').update({memberCount:1})));
  await t('★ 본인 멤버만 지우고 인원/소속을 남기는 탈퇴 거부', () => assertFails(db('bob').doc('teams/a1/members/bob').delete()));
  await t('★ 팀장 정리 중 다른 ID 삽입 거부', async () => {
    const d=db('alice'),b=d.batch(); b.update(d.doc('users/bob'),{teamIds:['injected'],removedFrom:'a1'}); b.delete(d.doc('teams/a1/members/bob')); await assertFails(b.commit());
  });
  await t('★ 팀장 정리 중 기존 다른 ID도 제거 거부', async () => {
    await seed(s=>s.doc('users/bob').update({teamIds:['a1','other']}));
    const d=db('alice'),b=d.batch(); b.update(d.doc('users/bob'),{teamIds:[],removedFrom:'a1'}); b.delete(d.doc('teams/a1/members/bob')); await assertFails(b.commit());
  });
  await t('지워진 팀 get은 서버에서 부재를 확인한다', async () => assert.strictEqual((await assertSucceeds(db('bob').doc('teams/gone').get({source:'server'}))).exists,false));
  await t('이미 삭제된 팀의 내 소속만 정리한다', async () => { await seed(s=>s.doc('users/bob').update({teamIds:['a1','gone']})); await assertSucceeds(db('bob').doc('users/bob').update({teamIds:FV.arrayRemove('gone')})); });
  await t('★ 존재하는 타인 팀 get 거절은 삭제 성공 근거가 아니다', () => assertFails(db('carol').doc('teams/a1').get({source:'server'})));
  await t('★ users 목록과 팀장의 다른 사용자 get 금지', async () => { await assertFails(db('alice').collection('users').get()); await assertFails(db('alice').doc('users/bob').get()); });
  await t('★ 사용자 임의 필드 주입 금지', () => assertFails(db('bob').doc('users/bob').update({admin:true})));

  console.log('\n[12명 팀 삭제 · 팀장 공석]');
  await reset(); await createTeam('alice','a1');
  await seedUsers(...Array.from({length:11},(_,i)=>`member${i}`));
  for(let i=0;i<11;i++) await join(`member${i}`,'a1','CODEA1');
  await t('12명 setLeader 모양: 모든 역할 · 팀 · 소식 한 묶음', () => assertSucceeds(chooseLeader('alice','a1','member0', ['alice',...Array.from({length:11},(_,i)=>`member${i}`)])));
  await t('12명 프로젝트 삭제: 3명씩 소속 제거, 팀장은 마지막', async () => {
    await assertSucceeds(db('member0').doc('teams/a1').update({deleting:true}));
    const actor='member0', ids=['alice',...Array.from({length:10},(_,i)=>`member${i+1}`),actor],d=db(actor);
    for(let from=0;from<ids.length;from+=3) {
      const chunk=ids.slice(from,from+3),last=from+3>=ids.length;
      await assertSucceeds(d.runTransaction(async tx=>{
        const current=await tx.get(d.doc('teams/a1')); assert.strictEqual(current.data().leaderUid,actor);
        for(const u of chunk) { tx.update(d.doc(`users/${u}`),{teamIds:FV.arrayRemove('a1'),removedFrom:'a1'}); tx.delete(d.doc(`teams/a1/members/${u}`)); }
        if(last) {tx.delete(d.doc('inviteCodes/CODEA1'));tx.set(d.doc('deletedTeams/a1'),{});tx.delete(d.doc('teams/a1'));}
      }));
      if(!last) assert((await d.doc(`teams/a1/members/${actor}`).get()).exists);
    }
    for(const u of ids) assert.deepStrictEqual((await db(u).doc(`users/${u}`).get()).data().teamIds,[]);
    assert.strictEqual((await d.doc('teams/a1').get({source:'server'})).exists,false);
    await assertSucceeds(d.doc(`users/${actor}`).update({teamIds:FV.arrayRemove('a1')}));
  });
  await reset(); await createTeam('alice','a1'); await join('bob','a1','CODEA1'); await join('carol','a1','CODEA1');
  await leave('alice','a1',true);
  await t('공석에서 타인을 팀장으로 만들기는 거부', () => assertFails(chooseLeader('bob','a1','carol',['bob','carol'])));
  await t('공석에서 내가 맡기: 역할 · 팀 · 소식 묶음', () => assertSucceeds(chooseLeader('bob','a1','bob',['bob','carol'])));
  await t('★ 팀장 선출 없이 멤버 role만 올리지 못한다', () => assertFails(db('carol').doc('teams/a1/members/carol').update({role:'팀장'})));
  await t('★ 현재 팀장 외에는 새 팀장으로 넘기지 못한다', () => assertFails(chooseLeader('carol','a1','carol',['bob','carol'])));
  await t('★ 이전 팀장 role을 남기는 불완전 넘기기 거부', async()=>{
    const d=db('bob'),b=d.batch();b.update(d.doc('teams/a1'),{leaderUid:'carol'});b.update(d.doc('teams/a1/members/carol'),{role:'팀장'});await assertFails(b.commit());
  });

  console.log('\n[사진 · 개인 노트 · 기한 요청의 서버 비공개]');
  await reset(); await createTeam('alice','a1'); await join('bob','a1','CODEA1'); await join('carol','a1','CODEA1');
  await t('★ 사진 컬렉션 list/UID 제한 list 모두 차단', async()=>{await assertFails(db('alice').collection('profilePhotos').get());await assertFails(db('alice').collection('profilePhotos').where(firebase.firestore.FieldPath.documentId(),'==','bob').get());});
  await t('★ 사진의 추가 필드와 비문자열 거부', async()=>{await assertFails(db('bob').doc('profilePhotos/bob').set({photo:'x',email:'x'}));await assertFails(db('bob').doc('profilePhotos/bob').set({photo:7}));});
  await t('노트 본문+UID 색인 정상 저장과 팀장의 색인 조회', async()=>{
    const d=db('bob'),b=d.batch();b.set(d.doc('teams/a1/notes/bob'),{memo:'',memos:[{title:'제목',body:'비밀'}],items:[{text:'일',done:false}],updatedAt:new Date()});b.set(d.doc('teams/a1/noteOwners/bob'),{uid:'bob'});await assertSucceeds(b.commit());await assertSucceeds(db('alice').collection('teams/a1/noteOwners').get());
  });
  await t('★ 개인 노트 본문과 색인 위조를 모두 차단', async()=>{await assertFails(db('alice').doc('teams/a1/notes/bob').get());await assertFails(db('alice').collection('teams/a1/notes').get());await assertFails(db('bob').doc('teams/a1/noteOwners/bob').set({uid:'bob',memo:'leak'}));});
  await t('팀장은 본문 읽기 없이 경로로 노트+색인을 정리한다', async()=>{await assertSucceeds(db('alice').doc('teams/a1').update({deleting:true}));const d=db('alice'),b=d.batch();b.delete(d.doc('teams/a1/notes/bob'));b.delete(d.doc('teams/a1/noteOwners/bob'));await assertSucceeds(b.commit());await seed(s=>s.doc('teams/a1').update({deleting:false}));});
  await seed(s=>s.doc('teams/a1/tasks/owned').set(taskData('owned',{assigneeUid:'bob',dueDate:new Date('2026-12-01')})));
  await t('비공개 기한 요청 · 업무 기한 · 소식 정상 묶음',()=>assertSucceeds(delayBatch('bob','a1','private','owned','팀장에게만')));
  await t('작성자와 팀장 get 허용, 제3자 get 거부(요청+소식)',async()=>{
    for(const col of ['delays','notices']) {for(const u of ['bob','alice']) await assertSucceeds(db(u).doc(`teams/a1/${col}/private`).get()); await assertFails(db('carol').doc(`teams/a1/${col}/private`).get());}
  });
  await t('★ 일반 팀원은 전체 목록 쿼리를 못 한다',async()=>{for(const col of ['delays','notices']) await assertFails(db('carol').collection(`teams/a1/${col}`).get());});
  await t('일반 팀원은 공개+본인 제한 쿼리만 내려받는다',async()=>{
    for(const col of ['delays','notices']) {const author=col==='delays'?'requesterUid':'senderUid'; const filter=or(where('audience','==','team'),where(author,'==','carol'));const snap=await assertSucceeds(getDocs(query(collection(db('carol')._delegate,`teams/a1/${col}`),filter)));assert(!snap.docs.some(d=>d.id==='private'));}
  });
  await t('팀 전체 요청은 팀원 모두 읽고 확인한다',async()=>{await delayBatch('bob','a1','public','owned','팀 전체');await assertSucceeds(db('carol').doc('teams/a1/delays/public').get());await assertSucceeds(db('carol').doc('teams/a1/delays/public').update({acks:FV.arrayUnion('carol')}));});
  await t('★ 다른 사람 확인 UID를 대신 추가하지 못한다',()=>assertFails(db('carol').doc('teams/a1/delays/public').update({acks:FV.arrayUnion('alice')})));
  await t('★ 비공개 요청 확인·범위변경·요청자 위조 거부',async()=>{await assertFails(db('carol').doc('teams/a1/delays/private').update({acks:FV.arrayUnion('carol')}));await assertFails(db('bob').doc('teams/a1/delays/private').update({scope:'팀 전체',audience:'team'}));await assertFails(delayBatch('carol','a1','forged','owned','팀 전체'));});
  await t('확인과 소식 updatedAt 한 묶음이 구독을 깨운다',async()=>{const d=db('alice'),b=d.batch();b.update(d.doc('teams/a1/delays/private'),{acks:FV.arrayUnion('alice')});b.update(d.doc('teams/a1/notices/private'),{updatedAt:FV.serverTimestamp()});await assertSucceeds(b.commit());});
  await t('★ 비공개 소식을 공개로 위조해 생성하지 못한다',async()=>{await assertFails(db('bob').doc('teams/a1/notices/leak').set(noticeData('leak','bob','지연요청',{refId:'private',audience:'team'})));});
  await t('새 필드 없는 옛 비공개 요청도 get에서 차단',async()=>{
    await seed(async s=>{await s.doc('teams/a1/delays/old').set({taskId:'owned',requesterUid:'bob',scope:'팀장에게만',reason:'old',newDue:new Date()});await s.doc('teams/a1/notices/old').set({type:'지연요청',senderUid:'bob',targetUid:'alice',body:'old',refId:'old'});});
    for(const col of ['delays','notices']) {await assertFails(db('carol').doc(`teams/a1/${col}/old`).get());await assertSucceeds(db('bob').doc(`teams/a1/${col}/old`).get());}
  });
  await t('팀장 교체 뒤 새 팀장만 비공개를 읽는다',async()=>{await chooseLeader('alice','a1','carol',['alice','bob','carol']);for(const col of ['delays','notices']) {await assertFails(db('alice').doc(`teams/a1/${col}/private`).get());await assertSucceeds(db('carol').doc(`teams/a1/${col}/private`).get());await assertSucceeds(db('carol').collection(`teams/a1/${col}`).get());}});

  console.log('\n[업무 · 승인 · 요청 · 단계 · 문서 · 회의]');
  await reset(); await createTeam('alice','a1'); await join('bob','a1','CODEA1'); await join('carol','a1','CODEA1');
  await t('팀원 업무 만들기 + 미배치 칸 + 난이도 요청 소식',async()=>{const d=db('bob'),b=d.batch();b.set(d.doc('teams/a1/tasks/owned'),taskData('owned',{createdByUid:'bob',difficulty:3,difficultyByUid:'bob'}));b.set(d.doc('teams/a1/slots/linked'),slotData('linked',{taskId:'owned'}));b.set(d.doc('teams/a1/notices/ask'),noticeData('ask','bob','수정요청',{targetUid:'alice',refId:'owned'}));await assertSucceeds(b.commit());});
  await t('★ 팀원이 업무 만들 때 승인을 켜지 못한다',()=>assertFails(db('bob').doc('teams/a1/tasks/bad').set(taskData('bad',{difficulty:3,difficultyApproved:true,createdByUid:'bob'}))));
  await t('팀장이 만든 난이도는 바로 승인된다',()=>assertSucceeds(db('alice').doc('teams/a1/tasks/leader').set(taskData('leader',{difficulty:3,difficultyApproved:true,createdByUid:'alice'}))));
  await t('★ 일반 팀원 난이도/업무 확정 직접 변경 거부',async()=>{await assertFails(db('bob').doc('teams/a1/tasks/owned').update({difficultyApproved:true}));await assertFails(db('bob').doc('teams/a1/tasks/owned').update({confirmed:true}));});
  await t('팀장 난이도 승인 · 기록 · 소식 실제 묶음',()=>assertSucceeds(decideDifficulty('alice',true)));
  await t('팀원은 주인 없는 업무 고칠 때 난이도 승인을 초기화한다',async()=>{await assertSucceeds(db('bob').doc('teams/a1/tasks/owned').update({title:'변경',difficulty:1,difficultyApproved:false,difficultyByUid:'bob'}));await assertFails(db('bob').doc('teams/a1/tasks/owned').update({difficulty:3,difficultyApproved:true,difficultyByUid:'bob'}));});
  await t('팀장 난이도 거절 · 중으로 확정 · 기록 · 소식 묶음',()=>assertSucceeds(decideDifficulty('alice',false)));
  await t('업무 가져가기 트랜잭션, 중복 가져가기 거부',async()=>{await assertSucceeds(db('bob').runTransaction(async tx=>{const ref=db('bob').doc('teams/a1/tasks/owned');await tx.get(ref);tx.update(ref,{assigneeUid:'bob',status:'진행'});}));await assertFails(db('carol').doc('teams/a1/tasks/owned').update({assigneeUid:'carol'}));});
  await t('본인 업무 상태 변경 허용, 남의 상태 변경 거부',async()=>{await assertSucceeds(db('bob').doc('teams/a1/tasks/owned').update({status:'완료'}));await assertFails(db('carol').doc('teams/a1/tasks/owned').update({status:'진행'}));});
  await t('업무 수정 요청 + 팀장 소식 묶음',async()=>{const d=db('bob'),b=d.batch();b.set(d.doc('teams/a1/taskEdits/owned'),editData('bob'));b.set(d.doc('teams/a1/notices/edit'),noticeData('edit','bob','수정요청',{refId:'owned',targetUid:'alice'}));await assertSucceeds(b.commit());});
  await t('★ 요청자 위조 · 남의 회수 · 팀원 처리 기록 거부',async()=>{await assertFails(db('carol').doc('teams/a1/taskEdits/owned').set(editData('bob')));await assertFails(db('carol').doc('teams/a1/taskEdits/owned').delete());await assertFails(db('bob').doc('teams/a1/taskEditLogs/fake').set(logData('bob')));});
  await t('기한 조정 묶음이 기다리는 내 수정 요청의 기한도 함께 맞춘다 (승인 때 옛 기한으로 되돌아가지 않게)',async()=>{const d=db('bob'),old=await d.doc('teams/a1/tasks/owned').get(),due=new Date((old.data().dueDate?old.data().dueDate.toMillis():Date.now())+2*86400000),b=d.batch();b.set(d.doc('teams/a1/delays/withEdit'),{reqId:'withEdit',noticeId:'withEdit',taskId:'owned',requesterUid:'bob',oldDue:old.data().dueDate||null,newDue:due,reason:'',acks:[],scope:'팀 전체',createdAt:new Date(),audience:'team'});b.update(d.doc('teams/a1/tasks/owned'),{dueDate:due});b.update(d.doc('teams/a1/taskEdits/owned'),{dueDate:due});b.set(d.doc('teams/a1/notices/withEdit'),{...noticeData('withEdit','bob','지연요청',{refId:'withEdit',targetUid:'',audience:'team'}),teamId:'a1'});await assertSucceeds(b.commit());await assertFails(db('carol').doc('teams/a1/taskEdits/owned').update({dueDate:new Date()}));});
  await t('업무 승인 · 칸 이름 · 요청 삭제 · 처리 기록 · 소식 묶음',async()=>{const d=db('alice'),b=d.batch();b.update(d.doc('teams/a1/tasks/owned'),{title:'승인 제목',estHours:4,detail:'승인',difficulty:3,difficultyApproved:true,difficultyByUid:'bob'});b.update(d.doc('teams/a1/slots/linked'),{title:'승인 제목'});b.delete(d.doc('teams/a1/taskEdits/owned'));b.set(d.doc('teams/a1/taskEditLogs/edit'),logData('alice'));b.set(d.doc('teams/a1/notices/approved'),noticeData('approved','alice','수정승인',{targetUid:'bob'}));await assertSucceeds(b.commit());});
  await t('팀장 요청 거절 묶음과 본인 요청 회수',async()=>{await db('bob').doc('teams/a1/taskEdits/owned').set(editData('bob'));const d=db('alice'),b=d.batch();b.delete(d.doc('teams/a1/taskEdits/owned'));b.set(d.doc('teams/a1/taskEditLogs/reject'),logData('alice',{result:'거절'}));b.set(d.doc('teams/a1/notices/rejected'),noticeData('rejected','alice','수정거절',{targetUid:'bob'}));await assertSucceeds(b.commit());await db('bob').doc('teams/a1/taskEdits/owned').set(editData('bob'));await assertSucceeds(db('bob').doc('teams/a1/taskEdits/owned').delete());});
  await t('★ 처리 기록 수정 · 결정자 위조 거부',async()=>{await assertFails(db('alice').doc('teams/a1/taskEditLogs/edit').update({result:'거절'}));await assertFails(db('alice').doc('teams/a1/taskEditLogs/forged').set(logData('bob')));});
  await t('팀장 업무 확정 후 본인 되돌리기 차단',async()=>{await assertSucceeds(db('alice').doc('teams/a1/tasks/owned').update({confirmed:true}));await assertFails(db('bob').doc('teams/a1/tasks/owned').update({assigneeUid:'',status:'대기'}));});
  await t('★ 확정 업무의 기한은 담당자가 직접·기한 조정으로 못 바꾸고, 팀장은 바꾼다',async()=>{await assertFails(db('bob').doc('teams/a1/tasks/owned').update({dueDate:new Date(Date.now()+5*86400000)}));await assertFails(delayBatch('bob','a1','locked','owned','팀 전체'));await assertSucceeds(db('alice').doc('teams/a1/tasks/owned').update({dueDate:new Date(Date.now()+3*86400000)}));});
  await t('팀장 되돌리기 승인과 담당 해제',async()=>{const d=db('alice'),b=d.batch();b.update(d.doc('teams/a1/tasks/owned'),{confirmed:false,assigneeUid:'',status:'대기'});b.delete(d.doc('teams/a1/taskEdits/owned'));b.set(d.doc('teams/a1/notices/unassigned'),noticeData('unassigned','alice','담당해제',{targetUid:'bob'}));await assertSucceeds(b.commit());});
  await t('★ 생성자 변경 · 업무 임의 삭제 거부',async()=>{await assertFails(db('bob').doc('teams/a1/tasks/owned').update({createdByUid:'alice'}));await assertFails(db('bob').doc('teams/a1/tasks/owned').delete());});
  await t('기여도 양식 변경 + 소식 트랜잭션',async()=>{const d=db('alice');await assertSucceeds(d.runTransaction(async tx=>{await tx.get(d.doc('teams/a1'));tx.update(d.doc('teams/a1'),{creditFields:['estHours','difficulty'],creditFormRevision:1});tx.set(d.doc('teams/a1/notices/form'),noticeData('form','alice','양식변경'));}));});
  await t('★ 팀원은 양식·revision을 바꾸지 못한다',async()=>{await assertFails(db('bob').doc('teams/a1').update({creditFields:[]}));await assertFails(db('bob').doc('teams/a1').update({creditFormRevision:2}));});
  await t('★ 팀원 단계 삭제 · 이름 변경 · 순서 바꾸기 거부',async()=>{for(const phases of [[],['기획','이름변경'],['조사','기획']])await assertFails(db('bob').doc('teams/a1').update({phases}));});
  await t('팀원 단계 한 개 추가 허용',()=>assertSucceeds(db('bob').doc('teams/a1').update({phases:FV.arrayUnion('구현')})));
  await t('팀장 단계 이름 변경은 업무 · 칸 · 대기 요청과 함께',async()=>{await db('bob').doc('teams/a1/tasks/owned').update({assigneeUid:'bob',status:'진행'});await db('bob').doc('teams/a1/taskEdits/owned').set(editData('bob'));const d=db('alice'),b=d.batch();b.update(d.doc('teams/a1'),{phases:['새기획','조사','구현']});for(const c of ['tasks','slots','taskEdits'])b.update(d.doc(`teams/a1/${c}/${c==='slots'?'linked':'owned'}`),{phase:'새기획'});await assertSucceeds(b.commit());});
  await t('문서 칸 배치 · 링크 저장+소식 · 링크 비우기',async()=>{const d=db('bob');await assertSucceeds(d.doc('teams/a1/slots/linked').update({phase:'조사',order:1}));const b=d.batch();b.update(d.doc('teams/a1/slots/linked'),{linkUrl:'https://example.test/a',assigneeUid:'bob',filledAt:new Date()});b.set(d.doc('teams/a1/notices/file'),noticeData('file','bob','문서등록'));await assertSucceeds(b.commit());await assertSucceeds(d.doc('teams/a1/slots/linked').update({linkUrl:'',assigneeUid:'',filledAt:null}));});
  await t('★ 다른 사람 이름으로 문서 채우기와 소식 쓰기 거부',async()=>{await assertFails(db('bob').doc('teams/a1/slots/linked').update({assigneeUid:'alice',linkUrl:'x'}));await assertFails(db('bob').doc('teams/a1/notices/spoof').set(noticeData('spoof','alice','문서등록')));});
  await t('독립 파일 칸 만들기 · 삭제',async()=>{await assertSucceeds(db('bob').doc('teams/a1/slots/file').set(slotData('file',{linkUrl:'https://example.test/f',assigneeUid:'bob'})));await assertSucceeds(db('bob').doc('teams/a1/slots/file').delete());});
  await t('회의 생성 · 내 표 저장 · 팀장 확정과 소식',async()=>{await assertSucceeds(db('bob').doc('teams/a1/polls/main').set({pollId:null,title:'회의',from:new Date(),to:new Date(),minutes:60,confirmedSlot:''}));await assertSucceeds(db('bob').doc('teams/a1/polls/main/votes/bob').set({slotKeys:['월-9','화-15']}));const d=db('alice'),b=d.batch();b.update(d.doc('teams/a1/polls/main'),{confirmedSlot:'화-15'});b.set(d.doc('teams/a1/notices/meeting'),noticeData('meeting','alice','회의확정'));await assertSucceeds(b.commit());});
  await t('★ 다른 사람의 회의 표 · 일반 팀원 확정 거부',async()=>{await assertFails(db('bob').doc('teams/a1/polls/main/votes/alice').set({slotKeys:[]}));await assertFails(db('bob').doc('teams/a1/polls/main').update({confirmedSlot:'월-9'}));});
  await t('익명 컨디션 increment만 허용하고 작성자 필드 거부',async()=>{const r=db('bob').doc('teams/a1/conditions/2026-W48');await assertSucceeds(r.set({week:'2026-W48',counts:{'여유':FV.increment(1)}},{merge:true}));await assertSucceeds(r.set({week:'2026-W48',counts:{'빠듯':FV.increment(1)}},{merge:true}));await assertFails(r.update({'counts.여유':99}));await assertFails(r.update({uid:'bob'}));});
  await t('알림 읽음은 자기 UID만 추가, 본문/작성자 위조 차단',async()=>{const r=db('bob').doc('teams/a1/notices/meeting');await assertSucceeds(r.update({readBy:FV.arrayUnion('bob')}));await assertFails(r.update({readBy:FV.arrayUnion('carol')}));await assertFails(r.update({senderUid:'bob'}));await assertFails(r.update({body:'위조'}));});
  await t('닉네임 일괄 변경은 팀마다 본인 이름과 본인 소식만 고친다',async()=>{await createTeam('alice','a2');await join('bob','a2','CODEA2');for(const id of ['a1','a2']){const d=db('bob');await d.doc(`teams/${id}/notices/nick`).set({...noticeData('nick','bob','문서등록'),teamId:id});const docs=await assertSucceeds(d.collection(`teams/${id}/notices`).where('senderUid','==','bob').get());const b=d.batch();b.update(d.doc(`teams/${id}/members/bob`),{name:'새닉네임'});for(const n of docs.docs)b.update(n.ref,{body:'새닉네임님이 올렸어요'});await assertSucceeds(b.commit());}});
  await t('확정 업무를 맡은 팀원의 퇴장도 담당과 노트를 함께 정리한다',async()=>{await db('alice').doc('teams/a1/tasks/owned').update({confirmed:true,status:'완료'});const d=db('bob'),b=d.batch();b.update(d.doc('teams/a1/tasks/owned'),{assigneeUid:'',status:'완료'});b.delete(d.doc('teams/a1/notes/bob'));b.delete(d.doc('teams/a1/noteOwners/bob'));b.delete(d.doc('teams/a1/members/bob'));b.update(d.doc('users/bob'),{teamIds:FV.arrayRemove('a1')});b.update(d.doc('teams/a1'),{memberCount:FV.increment(-1)});await assertSucceeds(b.commit());});
  await t('팀장 단계 삭제는 관련 소식·요청·칸·업무 삭제와 단계 목록을 갱신한다',async()=>{const d=db('alice'),b=d.batch();for(const p of ['notices/edit','taskEdits/owned','taskEditLogs/edit','slots/linked','tasks/owned'])b.delete(d.doc(`teams/a1/${p}`));b.update(d.doc('teams/a1'),{phases:['조사','구현']});await assertSucceeds(b.commit());});

  console.log('\n[방 만들기 · 참여 · 정리]');
  await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
  await t('방+chatMeta 정상 트랜잭션 생성',()=>assertSucceeds(makeRoom('bob','r1')));
  await t('★ chatMeta 없이 방 생성 거부',()=>assertFails(db('bob').doc('teams/a1/rooms/orphan').set(roomData('orphan','bob'))));
  await t('★ 방 없이 chatMeta에 가짜 ID 추가 거부',()=>assertFails(db('bob').doc('teams/a1/chatMeta/rooms').update({activeRoomIds:FV.arrayUnion('fake')})));
  await t('★ 방 생성자 위조 · 소유권 변경 · 남의 삭제 표시 거부',async()=>{await assertFails(db('alice').doc('teams/a1/rooms/r1').update({creatorUid:'alice'}));await assertFails(db('alice').doc('teams/a1/rooms/r1').update({deletedAt:new Date()}));await assertFails(db('alice').doc('teams/a1/rooms/forged').set(roomData('forged','bob')));});
  await t('미참여자도 방 글을 읽지만 쓰기는 거부',async()=>{await assertSucceeds(db('alice').collection('teams/a1/rooms/r1/messages').get());await assertFails(db('alice').doc('teams/a1/rooms/r1/messages/a').set(messageData('a','alice')));});
  await t('내 UID로 참여한 뒤 메시지 쓰기 허용',async()=>{await assertSucceeds(db('alice').doc('teams/a1/rooms/r1').update({participantUids:FV.arrayUnion('alice')}));await assertSucceeds(db('alice').doc('teams/a1/rooms/r1/messages/a').set(messageData('a','alice')));});
  await t('★ 타인 참여 UID 추가 거부',()=>assertFails(db('alice').doc('teams/a1/rooms/r1').update({participantUids:FV.arrayUnion('carol')})));
  await t('방 5개는 생성, 6번째는 meta 한도로 거부',async()=>{for(let i=2;i<=5;i++)await assertSucceeds(makeRoom('bob',`r${i}`));await assertFails(makeRoom('bob','r6'));});
  await t('방 삭제 표시+meta 제거 뒤 글쓰기 거부, 만든 사람 글/방 정리 허용',async()=>{const d=db('bob'),b=d.batch();b.update(d.doc('teams/a1/rooms/r1'),{deletedAt:new Date()});b.update(d.doc('teams/a1/chatMeta/rooms'),{activeRoomIds:FV.arrayRemove('r1')});await assertSucceeds(b.commit());await assertFails(db('alice').doc('teams/a1/rooms/r1/messages/b').set(messageData('b','alice')));await assertSucceeds(d.doc('teams/a1/rooms/r1/messages/a').delete());await assertSucceeds(d.doc('teams/a1/rooms/r1').delete());});

  console.log('\n[문서 타입 · 길이 · 숫자 경계 · 옛 필드 호환]');
  for(const [name,fields] of [['제목101',{title:'x'.repeat(101)}],['내용501',{detail:'x'.repeat(501)}],['예상시간음수',{estHours:-1}],['예상시간문자',{estHours:'2'}],['난이도0',{difficulty:0}],['난이도4',{difficulty:4}],['난이도실수',{difficulty:1.5}],['추가필드',{admin:true}],['제목숫자',{title:7}]]) {
    await t(`★ 업무 입력 거부: ${name}`,()=>assertFails(db('bob').doc(`teams/a1/tasks/invalid`).set(taskData('invalid',fields))));
  }
  await t('업무 제목100 · 내용500 · 예상시간0 · 난이도1/3 허용',async()=>{for(const d of [1,3])await assertSucceeds(db('bob').doc(`teams/a1/tasks/boundary${d}`).set(taskData(`boundary${d}`,{title:'가'.repeat(100),detail:'나'.repeat(500),estHours:0,difficulty:d})));});
  await t('★ 팀·멤버·칸·회의·표·요청·소식·노트·방의 추가 필드 거부',async()=>{
    for(const [p,v] of [['teams/a1',{secret:1}],['teams/a1/members/alice',{secret:1}],['teams/a1/slots/s1',{secret:1}]])await assertFails(db('alice').doc(p).update(v));
    await assertFails(db('alice').doc('teams/a1/polls/main').set({title:'x',secret:1}));
    await assertFails(db('alice').doc('teams/a1/polls/main/votes/alice').set({slotKeys:[],secret:1}));
    await assertFails(db('bob').doc('teams/a1/taskEdits/owned').set({...editData('bob'),secret:1}));
    await assertFails(db('bob').doc('teams/a1/notices/invalid').set({...noticeData('invalid','bob','문서등록'),secret:1}));
    await assertFails(db('bob').doc('teams/a1/notes/bob').set({memo:'x',secret:1}));
    await assertFails(db('bob').doc('teams/a1/rooms/r2').update({secret:1}));
  });
  await t('새 필드 없는 옛 업무·칸·소식 수정 허용',async()=>{
    await seed(async s=>{await s.doc('teams/a1/tasks/old').set({title:'옛 업무',assigneeUid:'',status:'대기'});await s.doc('teams/a1/slots/old').set({title:'옛 칸'});await s.doc('teams/a1/notices/old').set({type:'문서등록',senderUid:'bob',body:'옛 글'});});
    await assertSucceeds(db('bob').doc('teams/a1/tasks/old').update({title:'수정'}));await assertSucceeds(db('bob').doc('teams/a1/slots/old').update({phase:'기획',order:0}));await assertSucceeds(db('bob').doc('teams/a1/notices/old').update({readBy:FV.arrayUnion('bob')}));
  });


  const maxJavaInt = 2147483647;
  await t('가입의 생성 횟수는 int 상한까지, 기여도 양식 버전은 long 범위도 허용한다', async () => {
    const user = db('typedUser').doc('users/typedUser');
    await assertFails(user.set({uid: user.id, teamIds: [], createdCount: maxJavaInt + 1}));
    await assertSucceeds(user.set({uid: user.id, teamIds: [], createdCount: maxJavaInt}));
    await assertSucceeds(db('alice').doc('teams/a1').update({creditFormRevision: maxJavaInt + 1}));
  });
  await t('업무와 수정 요청의 예상 시간은 Java int 상한까지 저장한다', async () => {
    const team = db('bob').doc('teams/a1');
    const task = team.collection('tasks').doc('typed-task');
    const edit = team.collection('taskEdits').doc(task.id);
    const fields = {assigneeUid: 'bob', estHours: maxJavaInt};
    await assertFails(task.set(taskData(task.id, {...fields, estHours: maxJavaInt + 1})));
    await assertSucceeds(task.set(taskData(task.id, fields)));
    await assertSucceeds(edit.set(editData('bob', {taskId: task.id, estHours: maxJavaInt})));
    await assertFails(edit.update({estHours: maxJavaInt + 1}));
  });
  await t('문서 칸 순서는 Java int 상한에서 한 칸 더 올릴 수 없다', async () => {
    const slot = db('bob').doc('teams/a1/slots/order-limit');
    await assertSucceeds(slot.set(slotData(slot.id, {order: maxJavaInt})));
    await assertFails(slot.update({order: FV.increment(1)}));
  });
  await t('컨디션 네 항목은 각각 Java Integer 상한에 도달한 뒤 증가를 거절한다', async () => {
    const ref = db('bob').doc('teams/a1/conditions/2026-W49');
    const levels = ['여유', '괜찮음', '빠듯', '버거움'];
    const counts = Object.fromEntries(levels.map(level => [level, maxJavaInt - 1]));
    await seed(d => d.doc(ref.path).set({week: ref.id, counts}));
    for (const level of levels) {
      const change = {['counts.' + level]: FV.increment(1)};
      await assertSucceeds(ref.update(change));
      await assertFails(ref.update(change));
    }
  });
  await t('소식 읽음 목록은 마지막 원소까지 문자열이어야 한다', async () => {
    const ref = db('bob').doc('teams/a1/notices/readers');
    const readers = Array.from({length: 999}, (_, i) => 'reader' + i);
    const write = last => ref.set(noticeData(ref.id, 'bob', '문서등록', {readBy: [...readers, last]}));
    for (const invalid of [1, false, null, {uid: 'alice'}]) await assertFails(write(invalid));
    await assertSucceeds(write('alice'));
  });
  await t('기한 확인·방 참여는 기존 목록에 잘못된 원소가 남아 있으면 거절한다', async () => {
    const team = db('bob').doc('teams/a1');
    const delay = team.collection('delays').doc('typed-delay');
    const room = team.collection('rooms').doc('typed-room');
    for (const prior of [['alice', 1], ['alice', 'carol']]) {
      await seed(async d => {
        await d.doc(delay.path).set({taskId: 't1', requesterUid: 'alice', newDue: new Date(), acks: prior});
        await d.doc(room.path).set({...roomData(room.id, 'alice'), participantUids: prior});
      });
      const expect = typeof prior[1] === 'string' ? assertSucceeds : assertFails;
      await expect(delay.update({acks: FV.arrayUnion('bob')}));
      await expect(room.update({participantUids: FV.arrayUnion('bob')}));
    }
  });
  await t('사용자 소속과 활성 방 목록의 기존 원소도 문자열이어야 한다', async () => {
    const d = db('bob'), user = d.doc('users/bob'), meta = d.doc('teams/a1/chatMeta/rooms');
    for (const invalid of [true, false]) {
      const teamIds = invalid ? ['a1', 7] : ['a1'];
      const activeRoomIds = invalid ? ['r2', 7] : ['r2'];
      await seed(async admin => {
        await admin.doc(user.path).update({teamIds});
        await admin.doc(meta.path).set({activeRoomIds});
      });
      const expect = invalid ? assertFails : assertSucceeds;
      await expect(user.update({name: '수정'}));
      await expect(meta.update({activeRoomIds}));
    }
  });
  await t('문서 칸 생성과 링크 변경은 웹 주소만 받고 빈 칸 표기를 유지한다', async () => {
    const slot = db('bob').doc('teams/a1/slots/web-link');
    await assertFails(slot.set(slotData(slot.id, {linkUrl: 'content://example.test/doc'})));
    await assertSucceeds(slot.set({slotId: slot.id, title: '문서'}));
    const save = linkUrl => slot.update({linkUrl, assigneeUid: 'bob'});
    for (const url of ['file:///doc', 'intent://example.test/doc', 'custom:doc', '//example.test', 'https://', 7])
      await assertFails(save(url));
    const base = 'https://example.test/';
    const longest = base.padEnd(4096, 'a');
    for (const url of ['http://example.test/doc', 'HTTPS://example.test/문서?q=1#p', longest, '', null])
      await assertSucceeds(save(url));
    await assertFails(save(longest + 'a'));
  });

  console.log('\n[이행 · 삭제 중 권한 · 넓은 앱 묶음]');
  await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
  await t('★ 프로젝트 삭제 시작 전 팀장도 남의 방·노트를 지우지 못한다',async()=>{
    await makeRoom('bob','privateRoom');
    const d=db('bob'),b=d.batch();b.set(d.doc('teams/a1/notes/bob'),{memo:'비밀'});b.set(d.doc('teams/a1/noteOwners/bob'),{uid:'bob'});await b.commit();
    await assertFails(db('alice').doc('teams/a1/rooms/privateRoom').delete());await assertFails(db('alice').doc('teams/a1/notes/bob').delete());
    await assertFails(db('bob').doc('teams/a1/noteOwners/bob').delete());
  });
  await t('삭제 시작 후 신규 참여와 팀장 교체를 차단한다',async()=>{
    await assertSucceeds(db('alice').doc('teams/a1').update({deleting:true}));
    await assertFails(join('carol','a1','CODEA1'));await assertFails(chooseLeader('alice','a1','bob',['alice','bob']));
    await assertFails(db('alice').doc('teams/a1').update({deleting:false}));
    const d=db('alice'),b=d.batch();b.delete(d.doc('teams/a1/rooms/privateRoom'));b.delete(d.doc('teams/a1/notes/bob'));b.delete(d.doc('teams/a1/noteOwners/bob'));await assertSucceeds(b.commit());
  });
  await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
  await t('업무 200개 담당 해제와 퇴장 트랜잭션도 규칙 한도 안이다',async()=>{
    await seed(async s=>{const b=s.batch();for(let i=0;i<200;i++)b.set(s.doc(`teams/a1/tasks/leave${i}`),taskData(`leave${i}`,{assigneeUid:'bob',confirmed:true,status:i%2?'완료':'진행'}));await b.commit();});
    const d=db('bob'),owned=await d.collection('teams/a1/tasks').where('assigneeUid','==','bob').get();
    await assertSucceeds(d.runTransaction(async tx=>{
      await tx.get(d.doc('teams/a1'));const tasks=[];for(const doc of owned.docs)tasks.push(await tx.get(doc.ref));
      for(const doc of tasks)tx.update(doc.ref,{assigneeUid:'',status:doc.data().status==='완료'?'완료':'대기'});
      tx.delete(d.doc('teams/a1/members/bob'));tx.delete(d.doc('teams/a1/notes/bob'));tx.delete(d.doc('teams/a1/noteOwners/bob'));
      tx.update(d.doc('users/bob'),{teamIds:FV.arrayRemove('a1')});tx.update(d.doc('teams/a1'),{memberCount:FV.increment(-1)});
    }));
  });
  await t('옛 문서 이행은 공개 목록·비공개 차단·탈퇴자 노트 색인을 보존한다',async()=>{
    await reset();
    const {planMigration}=require('../migrations/prepare-release');
    const docs=[
      {path:'teams/legacy',data:{teamId:'legacy',name:'옛 팀',leaderUid:'alice',inviteCode:'LEGACY',phases:['기획']}},
      {path:'teams/legacy/members/alice',data:mem('alice','팀원')},
      {path:'teams/legacy/members/bob',data:mem('bob','팀장')},
      {path:'teams/legacy/members/carol',data:mem('carol')},
      ...['alice','bob','carol'].map(u=>({path:`users/${u}`,data:{uid:u,name:u,teamIds:[]}})),
      {path:'teams/legacy/delays/public',data:{taskId:'x',requesterUid:'bob',newDue:new Date()}},
      {path:'teams/legacy/delays/secret',data:{taskId:'x',requesterUid:'bob',scope:'팀장에게만',newDue:new Date()}},
      {path:'teams/legacy/notices/public',data:{type:'문서등록',senderUid:'bob',body:'옛 소식'}},
      {path:'teams/legacy/notices/secret',data:{type:'지연요청',senderUid:'bob',targetUid:'alice',refId:'secret',body:'옛 비공개'}},
      {path:'teams/legacy/notes/departed',data:{memo:'탈퇴자의 옛 노트'}}
    ];
    const writes=planMigration(docs);
    await seed(async d=>{for(const item of docs)await d.doc(item.path).set(item.data);for(const item of writes)await d.doc(item.path).set(item.data,{merge:true});});
    for(const c of ['notices','delays']){
      const snapshot=await assertSucceeds(db('carol').collection(`teams/legacy/${c}`).where('audience','==','team').get());assert.deepStrictEqual(snapshot.docs.map(d=>d.id),['public']);
      await assertFails(db('carol').doc(`teams/legacy/${c}/secret`).get());await assertSucceeds(db('alice').doc(`teams/legacy/${c}/secret`).get());
    }
    assert((await db('alice').doc('teams/legacy/noteOwners/departed').get()).exists);
    assert.strictEqual((await db('bob').doc('teams/legacy/members/bob').get()).data().role,'팀원');
    await assertSucceeds(db('dave').doc('inviteCodes/LEGACY').get());
  });
  await t('이행 계획은 사용자 누락·한도 초과를 임의로 숨기지 않는다',()=>{
    const {planMigration}=require('../migrations/prepare-release');
    assert.throws(()=>planMigration([{path:'teams/t',data:{}},{path:'teams/t/members/x',data:mem('x')}]),/사용자 문서/);
    const docs=[{path:'users/a',data:{uid:'a',teamIds:[]}}];for(let i=0;i<6;i++){docs.push({path:`teams/t${i}`,data:{leaderUid:'a'}});docs.push({path:`teams/t${i}/members/a`,data:mem('a')});}
    assert.throws(()=>planMigration(docs),/참여 5개/);
  });

  await t('★ 단계·의존 업무 목록의 문자열 아닌 원소 거부',async()=>{
    await reset();await createTeam('alice','a1');
    await assertFails(db('alice').doc('teams/a1').update({phases:[123]}));
    await assertFails(db('alice').doc('teams/a1/tasks/t1').update({dependsOn:[123]}));
    for(const bad of [null,true,{},123]) await assertFails(db('alice').doc('teams/a1/tasks/t1').update({dependsOn:[...Array.from({length:199},(_,i)=>`task${i}`),bad]}));
    await assert.rejects(async()=>db('alice').doc('teams/a1/tasks/t1').update({dependsOn:[[]]}),/Nested arrays/);
    await assertFails(db('alice').doc('teams/a1').update({phases:['단계\u001f이름']}));
  });
  await t('★ 회의 격자 밖의 값 거부',async()=>{
    await assertFails(db('alice').doc('teams/a1/polls/main/votes/alice').set({slotKeys:['토-30']}));
  });
  await t('최종발표 템플릿 15업무·15칸·팀·초대·소속 전체 트랜잭션',async()=>{
    await reset();const d=db('alice');
    await assertSucceeds(d.runTransaction(async tx=>{
      await tx.get(d.doc('users/alice'));
      tx.set(d.doc('teams/full'),team('full','alice',{template:'최종발표',dueDate:null,invitePublished:true,creditFields:null,creditFormRevision:0,deleting:false}));
      tx.set(d.doc('teams/full/members/alice'),mem('alice','팀장',{joinCode:null}));
      tx.update(d.doc('users/alice'),{teamIds:FV.arrayUnion('full')});
      tx.set(d.doc('inviteCodes/CODEFULL'),{teamId:'full',name:'T-full',template:'최종발표',dueDate:null,phases:['기획','조사']});
      for(let i=0;i<15;i++){tx.set(d.doc(`teams/full/tasks/t${i}`),taskData(`t${i}`));tx.set(d.doc(`teams/full/slots/s${i}`),slotData(`s${i}`,{taskId:`t${i}`,phase:'기획',order:i}));}
    }));
  });
  await t('기한 확인은 요청 한 문서 읽기와 연결 소식 갱신만 한다',async()=>{
    await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
    await seed(d=>d.doc('teams/a1/tasks/owned').set(taskData('owned',{assigneeUid:'bob'})));
    await delayBatch('bob','a1','ask','owned','팀장에게만');const d=db('alice');
    await assertSucceeds(d.runTransaction(async tx=>{const ref=d.doc('teams/a1/delays/ask'),req=await tx.get(ref);tx.update(ref,{acks:FV.arrayUnion('alice')});tx.update(d.doc(`teams/a1/notices/${req.data().noticeId}`),{updatedAt:FV.serverTimestamp()});}));
  });
  await t('★ 기한 요청에서 소식 쓰기를 빼는 묶음 거부',async()=>{
    const d=db('bob'),b=d.batch(),due=new Date('2027-01-01'),old=await d.doc('teams/a1/tasks/owned').get();
    b.set(d.doc('teams/a1/delays/missingNotice'),{reqId:'missingNotice',noticeId:'missingNotice',taskId:'owned',requesterUid:'bob',oldDue:old.data().dueDate,newDue:due,reason:'',scope:'팀 전체',audience:'team',acks:[]});
    b.update(d.doc('teams/a1/tasks/owned'),{dueDate:due});await assertFails(b.commit());
  });
  await t('★ 기존 일반 소식을 재사용하는 기한 요청 거부',async()=>{
    const d=db('bob'),notice='existing',due=new Date('2027-01-02');
    await d.doc(`teams/a1/notices/${notice}`).set(noticeData(notice,'bob','문서등록',{refId:notice}));
    const old=await d.doc('teams/a1/tasks/owned').get(),b=d.batch();
    b.set(d.doc(`teams/a1/delays/${notice}`),{reqId:notice,noticeId:notice,taskId:'owned',requesterUid:'bob',oldDue:old.data().dueDate,newDue:due,reason:'',scope:'팀 전체',audience:'team',acks:[]});
    b.update(d.doc('teams/a1/tasks/owned'),{dueDate:due});await assertFails(b.commit());
  });
  await t('이행 계획은 아직 안내가 없는 두 팀의 코드 충돌도 거부한다',()=>{
    const {planMigration}=require('../migrations/prepare-release');
    const docs=[{path:'users/alice',data:{uid:'alice',teamIds:[]}}];
    for(const id of ['a','b']){docs.push({path:`teams/${id}`,data:{leaderUid:'alice',inviteCode:'SAME'}});docs.push({path:`teams/${id}/members/alice`,data:mem('alice','팀장')});}
    assert.throws(()=>planMigration(docs),/초대 코드 충돌/);
  });
  await t('단계 100개·의존 업무 200개 경계값도 규칙 계산 한도 안이다',async()=>{
    await reset();await createTeam('alice','a1');
    await assertSucceeds(db('alice').doc('teams/a1').update({phases:Array.from({length:100},(_,i)=>`단계${i}`)}));
    await assertSucceeds(db('alice').doc('teams/a1/tasks/t1').update({dependsOn:Array.from({length:200},(_,i)=>`task${i}`)}));
  });
  console.log('\n[출시 계정 · 동의]');
  const signupData = uid => ({uid, name: uid, email: `${uid}@example.test`, color: 'avatar_1',
    createdAt: new Date(), createdCount: 0, teamIds: [], agreedAt: null, termsVersion: null, over14: false});
  const consent = () => ({agreedAt: FV.serverTimestamp(), termsVersion: '2026-11-23', over14: true});
  await reset();
  await t('동의 없는 가입 첫 set(User): null·null·false 허용', () => assertSucceeds(db('new').doc('users/new').set(signupData('new'))));
  await t('동의 필드가 없는 옛 계정 복구 허용', () => assertSucceeds(db('legacy').doc('users/legacy').set({uid:'legacy',teamIds:[]})));
  await t('첫 생성에 서버 시각·버전·연령 동의를 함께 기록한다', () => assertSucceeds(db('consented').doc('users/consented').set({...signupData('consented'),...consent()})));
  for (const [label, fields] of [
    ['과거 시각', {agreedAt:new Date('2020-01-01'),termsVersion:'v1',over14:true}],
    ['시각만', {agreedAt:FV.serverTimestamp()}], ['버전만', {termsVersion:'v1'}], ['연령만', {over14:true}],
    ['41자 버전', {agreedAt:FV.serverTimestamp(),termsVersion:'v'.repeat(41),over14:true}],
    ['빈 버전', {agreedAt:FV.serverTimestamp(),termsVersion:'',over14:true}],
    ['잘못된 연령 타입', {over14:'true'}], ['잘못된 시각 타입', {agreedAt:'today'}], ['잘못된 버전 타입', {termsVersion:123}]
  ]) await t(`★ 가입 첫 쓰기의 ${label} 거절`, () => assertFails(db('invalid').doc('users/invalid').set({...signupData('invalid'),...fields})));
  await t('★ 남의 users 생성 거절', () => assertFails(db('bob').doc('users/other').set(signupData('other'))));
  await t('★ 비로그인 가입 문서 생성 거절', () => assertFails(anon().doc('users/anonymous').set(signupData('anonymous'))));
  await t('첫 쓰기 뒤 동의 merge는 서버 시각으로 저장한다', async () => {
    const ref=db('new').doc('users/new'); await assertSucceeds(ref.set(consent(),{merge:true}));
    const d=(await ref.get()).data(); assert(d.agreedAt instanceof firebase.firestore.Timestamp); assert.strictEqual(d.over14,true);
  });
  await t('옛 계정의 누락 동의도 merge로 채운다', () => assertSucceeds(db('legacy').doc('users/legacy').set(consent(),{merge:true})));
  await t('동의를 유지한 이름·소속 변경은 통과한다', async () => {
    await assertSucceeds(db('new').doc('users/new').update({name:'새 이름'})); await assertSucceeds(createTeam('new','consent-team'));
  });
  await t('다시 동의할 때 40자 버전과 새 서버 시각을 함께 쓴다', () => assertSucceeds(db('new').doc('users/new').set({...consent(),termsVersion:'v'.repeat(40)},{merge:true})));
  for(const [label, fields] of [
    ['과거 시각 위조',{...consent(),agreedAt:new Date('2020-01-01')}],
    ['동의 세 필드 null 초기화',{agreedAt:null,termsVersion:null,over14:false}],
    ['동의 필드 삭제',{agreedAt:FV.delete(),termsVersion:FV.delete(),over14:FV.delete()}],
    ['시각만 삭제',{agreedAt:null}], ['연령 철회',{over14:false}], ['버전만 변경',{termsVersion:'v2'}],
    ['새 시각에 연령 누락',{agreedAt:FV.serverTimestamp(),over14:false}]
  ]) await t(`★ 동의 수정의 ${label} 거절`, () => assertFails(db('new').doc('users/new').update(fields)));
  await t('★ 남의 동의 merge 거절', () => assertFails(db('bob').doc('users/new').set(consent(),{merge:true})));
  await t('★ 팀장 정리 removedByLeader로 남의 동의를 바꾸지 못한다', async () => {
    await createTeam('alice','a1'); await join('bob','a1','CODEA1');
    await db('bob').doc('users/bob').set(consent(),{merge:true});
    await db('alice').doc('teams/a1').update({deleting:true});
    const d=db('alice'), b=d.batch(); b.delete(d.doc('teams/a1/members/bob'));
    b.update(d.doc('users/bob'),{teamIds:FV.arrayRemove('a1'),removedFrom:'a1',...consent()});
    await assertFails(b.commit());
  });
  await t('팀장 정리는 남의 동의를 그대로 보존하면 허용한다', async () => {
    const d=db('alice'), b=d.batch(); b.delete(d.doc('teams/a1/members/bob'));
    b.update(d.doc('users/bob'),{teamIds:FV.arrayRemove('a1'),removedFrom:'a1'}); await assertSucceeds(b.commit());
    assert.strictEqual((await db('bob').doc('users/bob').get()).data().over14,true);
  });

  console.log('\n[출시 계정 · 본인 삭제]');
  await reset(); await createTeam('alice','a1');
  await t('★ 표식 없는 users 단독 삭제 거절', () => assertFails(db('bob').doc('users/bob').delete()));
  await t('소속 없는 본인 계정 최종 묶음 삭제 허용', () => assertSucceeds(finishAccount('bob')));
  await t('이미 없는 본인 users 재삭제 허용', () => assertSucceeds(db('bob').doc('users/bob').delete()));
  await t('★ 소속 남은 본인 users 삭제 거절', () => assertFails(db('alice').doc('users/alice').delete()));
  await t('★ 남의 users 삭제 거절', () => assertFails(db('alice').doc('users/carol').delete()));
  await t('★ 없는 남의 users 삭제도 거절', () => assertFails(db('alice').doc('users/bob').delete()));
  await t('★ 비로그인 본인 경로 삭제도 거절', () => assertFails(anon().doc('users/alice').delete()));
  await t('★ 멤버를 남겨 두고 소속만 비운 뒤 삭제하는 묶음 거절', async () => {
    const d=db('alice'),b=d.batch();b.update(d.doc('users/alice'),{teamIds:[]});await assertFails(b.commit());
  });

  // AccountOps의 1인 확인 트랜잭션 → RealBackend의 삭제 표시/8건 정리/마지막 소속 묶음을 재현한다.
  const lockSolo = async (uid,id) => {
    const d=db(uid); return d.runTransaction(async tx=>{
      const ref=d.doc(`teams/${id}`), current=await tx.get(ref), self=await tx.get(d.doc(`teams/${id}/members/${uid}`));
      if(!current.exists || !self.exists || current.data().memberCount!==1 || current.data().leaderUid!==uid) throw new Error('account state changed');
      tx.update(ref,{deleting:true});
    });
  };
  const finishSolo = async (uid,id) => {
    const d=db(uid),root=`teams/${id}`;
    await d.doc(root).update({deleting:true});
    const refs=[];
    for(const [parent,child] of [['polls','votes'],['rooms','messages']]) {
      for(const p of (await d.collection(`${root}/${parent}`).get()).docs) {
        for(const c of (await p.ref.collection(child).get()).docs) refs.push(c.ref);
        refs.push(p.ref);
      }
    }
    for(const sub of ['tasks','slots','messages','notices','delays','files','taskEdits','taskEditLogs','noteOwners','leaderVotes','conditions','chatMeta']) {
      for(const doc of (await d.collection(`${root}/${sub}`).get()).docs) {
        if(sub==='noteOwners') refs.push(d.doc(`${root}/notes/${doc.id}`));
        refs.push(doc.ref);
      }
    }
    for(let i=0;i<refs.length;i+=8) {const b=d.batch();for(const ref of refs.slice(i,i+8))b.delete(ref);await b.commit();}
    await d.runTransaction(async tx=>{
      const ref=d.doc(root),current=await tx.get(ref);assert.strictEqual(current.data().leaderUid,uid);
      tx.update(d.doc(`users/${uid}`),{teamIds:FV.arrayRemove(id),removedFrom:id});
      tx.delete(d.doc(`${root}/members/${uid}`));tx.delete(d.doc(`inviteCodes/${current.data().inviteCode}`));tx.set(d.doc(`deletedTeams/${id}`),{});tx.delete(ref);
    });
  };
  const seedSoloChildren = async (uid,id) => seed(async d=>{
    const root=`teams/${id}`;
    await d.doc(`${root}/notes/${uid}`).set({memo:'개인 노트'});await d.doc(`${root}/noteOwners/${uid}`).set({uid});
    await d.doc(`${root}/rooms/one`).set(roomData('one',uid));await d.doc(`${root}/rooms/one/messages/msg`).set(messageData('msg',uid));
    await d.doc(`${root}/polls/main`).set({title:'회의'});await d.doc(`${root}/polls/main/votes/${uid}`).set({slotKeys:[]});
  });
  for(const vacant of [false,true]) await t(`1인 팀 삭제 전체 흐름: ${vacant?'팀장 공석에서 맡기':'기존 팀장'}`,async()=>{
    await reset();await createTeam('alice','solo');await seedSoloChildren('alice','solo');
    if(vacant) {
      await seed(async d=>{await d.doc('teams/solo').update({leaderUid:''});await d.doc('teams/solo/members/alice').update({role:'팀원'});});
      await assertSucceeds(chooseLeader('alice','solo','alice',['alice']));
    }
    await assertSucceeds(lockSolo('alice','solo')); await assertSucceeds(finishSolo('alice','solo'));
    assert(!(await db('alice').doc('teams/solo').get()).exists);assert.deepStrictEqual((await db('alice').doc('users/alice').get()).data().teamIds,[]);
    await seed(async d=>{for(const p of ['notes/alice','noteOwners/alice','rooms/one/messages/msg','polls/main/votes/alice','members/alice'])assert(!(await d.doc(`teams/solo/${p}`).get()).exists);});
  });
  await t('★ 마지막 한 명은 나가기로 인원을 0 으로 만들지 못한다 (팀장이든 공석이든)',async()=>{
    await reset();await createTeam('alice','solo');
    await assertFails(leave('alice','solo',true));
    await seed(async d=>{await d.doc('teams/solo').update({leaderUid:''});await d.doc('teams/solo/members/alice').update({role:'팀원'});});
    await assertFails(leave('alice','solo'));
    assert((await db('alice').doc('teams/solo/members/alice').get()).exists);
  });
  await t('★ 공석 1인 팀의 팀장 role 없이 leaderUid만 쓰기 거절',async()=>{
    await reset();await createTeam('alice','solo');await seed(async d=>{await d.doc('teams/solo').update({leaderUid:''});await d.doc('teams/solo/members/alice').update({role:'팀원'});});
    await assertFails(db('alice').doc('teams/solo').update({leaderUid:'alice'}));
  });
  await t('★ 팀장 공석에서 leaderUid와 deleting을 한 번에 변경하면 거절',async()=>{
    const d=db('alice'),b=d.batch();b.update(d.doc('teams/solo'),{leaderUid:'alice',deleting:true});b.update(d.doc('teams/solo/members/alice'),{role:'팀장'});await assertFails(b.commit());
  });
  await t('★ 폐기한 accountDeleteUid 필드는 여전히 거절',async()=>{
    await chooseLeader('alice','solo','alice',['alice']);await assertFails(db('alice').doc('teams/solo').update({accountDeleteUid:'alice'}));
  });
  await t('★ 인원 재확인 전에 새 팀원이 들어오면 탈퇴 삭제 잠금을 중단한다',async()=>{
    await join('bob','solo','CODESOLO');await assert.rejects(lockSolo('alice','solo'),/account state changed/);
    assert.strictEqual((await db('alice').doc('teams/solo').get()).data().deleting,undefined);
  });
  await t('★ 삭제 표시 뒤 새 참여는 거절하고 기존 소속을 보존한다',async()=>{
    await reset();await createTeam('alice','solo');await lockSolo('alice','solo');
    await assertFails(join('bob','solo','CODESOLO'));assert.deepStrictEqual((await db('bob').doc('users/bob').get()).data().teamIds,[]);
  });
  await t('삭제 표시 뒤 중단해도 같은 잠금과 삭제를 재시도한다',async()=>{
    await assertSucceeds(lockSolo('alice','solo'));await assertSucceeds(finishSolo('alice','solo'));
  });
  await t('없는 팀은 본인 소속만 정리하고 노트 삭제 권한은 넓히지 않는다',async()=>{
    await seed(d=>d.doc('users/bob').update({teamIds:['gone']}));
    await assertFails(db('bob').doc('teams/gone/notes/bob').delete());
    await assertSucceeds(db('bob').doc('users/bob').update({teamIds:FV.arrayRemove('gone')}));
  });

  console.log('\n[출시 계정 · 팀장확정 익명화]');
  await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
  const deletedLeaderBody='__account_deleted__님이 팀장이 되었어요';
  const putLeaderNotice=async (id,extra={})=>seed(d=>d.doc(`teams/a1/notices/${id}`).set(noticeData(id,'alice','팀장확정',{body:'bob님이 팀장이 되었어요',...extra}),{merge:true}));
  await putLeaderNotice('leader');
  await t('일반 팀원도 audience=team 팀장확정 소식을 조회한다',()=>assertSucceeds(db('bob').collection('teams/a1/notices').where('audience','==','team').where('type','==','팀장확정').get()));
  await t('★ audience 없는 팀장확정 전체 쿼리는 계속 거절한다',()=>assertFails(db('bob').collection('teams/a1/notices').where('type','==','팀장확정').get()));
  await t('타인 작성 팀장확정의 현재 본인 이름만 정확한 익명 문장으로 바꾼다',async()=>{
    await assertSucceeds(db('bob').doc('teams/a1/notices/leader').update({body:deletedLeaderBody}));
    const d=(await db('bob').doc('teams/a1/notices/leader').get()).data();assert.strictEqual(d.senderUid,'alice');assert.strictEqual(d.body,deletedLeaderBody);
  });
  for(const [label,old,change] of [
    ['다른 문장',{body:'bob님이 팀장이 되었어요!'},{}], ['다른 이름',{body:'carol님이 팀장이 되었어요'},{}],
    ['다른 종류',{type:'문서등록'},{}], ['비공개 소식',{audience:'leader'},{}], ['audience 누락',{audience:FV.delete()},{}],
    ['임의 새 본문',{}, {body:'임의 본문'}], ['다른 필드 동시 변경',{}, {readBy:['bob']}], ['발신자 위조',{}, {senderUid:'bob'}]
  ]) await t(`★ 팀장확정 익명화의 ${label} 거절`,async()=>{
    await putLeaderNotice('invalid',old);await assertFails(db('bob').doc('teams/a1/notices/invalid').update({body:deletedLeaderBody,...change}));
  });
  await t('★ 비팀원의 이름이 같아도 익명화 거절',async()=>{
    await putLeaderNotice('outsider',{body:'carol님이 팀장이 되었어요'});await assertFails(db('carol').doc('teams/a1/notices/outsider').update({body:deletedLeaderBody}));
  });

  await t('탈퇴 전체 순서: 소식 익명화→여러 명 팀 나가기→혼자 팀 삭제→사진→users→재삭제',async()=>{
    await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');await createTeam('bob','solo');await seedSoloChildren('bob','solo');
    await putLeaderNotice('leave');
    await seed(async d=>{
      await d.doc('teams/a1/notes/bob').set({memo:'내 노트'});await d.doc('teams/a1/noteOwners/bob').set({uid:'bob'});
      await d.doc('teams/a1/tasks/owned').set(taskData('owned',{assigneeUid:'bob',status:'완료',confirmed:true}));
      await d.doc('teams/a1/messages/kept').set(messageData('kept','bob'));
    });
    const d=db('bob');await d.doc('profilePhotos/bob').set({photo:'sample'});
    await assertFails(d.doc('users/bob').delete());await assertSucceeds(d.doc('teams/a1/notices/leave').update({body:deletedLeaderBody}));
    await assertSucceeds(d.runTransaction(async tx=>{
      await tx.get(d.doc('teams/a1'));await tx.get(d.doc('teams/a1/tasks/owned'));
      tx.update(d.doc('teams/a1/tasks/owned'),{assigneeUid:'',status:'완료'});tx.delete(d.doc('teams/a1/notes/bob'));tx.delete(d.doc('teams/a1/noteOwners/bob'));
      tx.delete(d.doc('teams/a1/members/bob'));tx.update(d.doc('users/bob'),{teamIds:FV.arrayRemove('a1')});tx.update(d.doc('teams/a1'),{memberCount:FV.increment(-1)});
    }));
    await assertFails(d.doc('users/bob').delete());await assertSucceeds(lockSolo('bob','solo'));await assertSucceeds(finishSolo('bob','solo'));
    await assertSucceeds(d.doc('profilePhotos/bob').delete());
    await assertSucceeds(finishAccount('bob'));
    await assertSucceeds(d.doc('profilePhotos/bob').delete());await assertSucceeds(d.doc('users/bob').delete());
    assert(!(await d.doc('users/bob').get()).exists);await assertFails(d.doc('profilePhotos/bob').get());
    await seed(async s=>{for(const p of ['notes/bob','noteOwners/bob','members/bob'])assert(!(await s.doc(`teams/a1/${p}`).get()).exists);});
    assert((await db('alice').doc('teams/a1/messages/kept').get()).exists);assert.strictEqual((await db('alice').doc('teams/a1/tasks/owned').get()).data().status,'완료');
    assert.strictEqual((await db('alice').doc('teams/a1').get()).data().memberCount,1);
  });

  await t('참여·나가기 복구 시 본인 소속과 멤버 부재 동시 조회',async()=>{
    await reset();await createTeam('alice','a1');const d=db('bob');
    // 불일치 자료도 본인이 읽어 오류로 판정할 수 있어야 한다.
    for(const [ids,present] of [[['a1'],true],[['a1'],false],[[],true],[[],false],[null,false]]) {
      await seed(async admin=>{
        await admin.doc('users/bob').set({uid:'bob',teamIds:ids});
        if(present) await admin.doc('teams/a1/members/bob').set(mem('bob'));
        else await admin.doc('teams/a1/members/bob').delete();
      });
      await assertSucceeds(d.runTransaction(async tx=>{
        const u=await tx.get(d.doc('users/bob'));const m=await tx.get(d.doc('teams/a1/members/bob'));
        assert.deepStrictEqual(u.data().teamIds,ids);assert.strictEqual(m.exists,present);
      }));
    }
    await assertFails(db('carol').doc('users/bob').get());
    await assertFails(db('carol').doc('teams/a1/members/bob').get());
  });

  await t('삭제 표시와 같은 묶음 및 표시 후 하위 쓰기 거절',async()=>{
    await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
    const d=db('alice'),b=d.batch();b.update(d.doc('teams/a1'),{deleting:true});
    b.set(d.doc('teams/a1/messages/new'),messageData('new','alice'));await assertFails(b.commit());
    await d.doc('teams/a1').update({deleting:true});
    await assertFails(db('bob').doc('teams/a1/messages/new').set(messageData('new','bob')));
    await assertFails(d.doc('teams/a1/tasks/t1').update({title:'새 이름'}));
  });
  await t('프로젝트 직접 삭제와 삭제된 ID 재생성 거절',async()=>{
    await reset();await createTeam('alice','a1');await assertFails(db('alice').doc('teams/a1').delete());
    await lockSolo('alice','a1');await finishSolo('alice','a1');await assertFails(createTeam('bob','a1'));
  });
  await t('탈퇴 표식의 원자성 및 다른 세션 복원 거절',async()=>{
    await reset();await createTeam('alice','a1');await db('bob').doc('profilePhotos/bob').set({photo:'sample'});
    const d=db('bob');await assertFails(d.doc('accountDeletions/bob').set({}));
    const b=d.batch();b.set(d.doc('accountDeletions/bob'),{});b.delete(d.doc('users/bob'));await assertFails(b.commit());
    await assertSucceeds(finishAccount('bob'));await assertSucceeds(d.doc('accountDeletions/bob').get());
    await assertFails(d.doc('accountDeletions/bob').delete());await assertFails(d.doc('accountDeletions/bob').update({extra:1}));
    await assertFails(db('alice').doc('accountDeletions/bob').get());await assertFails(d.collection('accountDeletions').get());
    const other=env.authenticatedContext('bob',{auth_time:Math.floor(Date.now()/1000)}).firestore();
    await assertFails(other.doc('users/bob').set({uid:'bob',teamIds:[]}));await assertFails(other.doc('profilePhotos/bob').set({photo:'again'}));
    await assertFails(join('bob','a1','CODEA1'));await assertFails(other.doc('inviteCodes/CODEA1').get());await assertSucceeds(finishAccount('bob'));
  });
  await t('오래된 재인증으로 탈퇴 표식 생성 거절',async()=>{
    await reset();const d=env.authenticatedContext('bob',{auth_time:Math.floor(Date.now()/1000)-3600}).firestore();
    const b=d.batch();b.set(d.doc('accountDeletions/bob'),{});b.delete(d.doc('users/bob'));b.delete(d.doc('profilePhotos/bob'));await assertFails(b.commit());
  });

  await t('사진은 본인과 같은 프로젝트만 조회하고 다른 프로젝트는 거절',async()=>{
    await reset();await createTeam('alice','a1');await join('bob','a1','CODEA1');
    await db('bob').doc('profilePhotos/bob').set({photo:'x'});
    await assertSucceeds(db('alice').doc('profilePhotos/bob').get());await assertSucceeds(db('bob').doc('profilePhotos/bob').get());
    await assertFails(db('carol').doc('profilePhotos/bob').get());
    await leave('bob','a1',false);await assertFails(db('alice').doc('profilePhotos/bob').get());
  });

  await t('가입은 명시한 빈 소속 배열이 필요하고 가입 뒤에도 필드를 지울 수 없다', async () => {
    await reset();
    const user = db('new').doc('users/new');
    for (const fields of [{}, {teamIds:null}, {teamIds:'a1'}, {teamIds:['a1']}]) {
      await assertFails(user.set({uid:'new', ...fields}));
    }
    await assertSucceeds(user.set({uid:'new', teamIds:[]}));
    await assertFails(user.update({teamIds:FV.delete()}));
    await assertSucceeds(finishAccount('new'));
  });

  await t('옛 소속 누락은 관리자가 실제 소속을 이행한 다음 탈퇴할 수 있다', async () => {
    await reset();
    await seed(d => d.doc('users/bob').update({teamIds:FV.delete()}));
    const d = db('bob'), batch = d.batch();
    batch.set(d.doc('accountDeletions/bob'), {});
    batch.delete(d.doc('users/bob'));
    await assertFails(batch.commit());
    await assertFails(d.doc('users/bob').update({teamIds:[]}));
    await seed(admin => admin.doc('users/bob').update({teamIds:[]}));
    await assertSucceeds(finishAccount('bob'));
  });

  await t('팀 삭제 후 남은 멤버·대화·초대 코드·사진은 읽을 수 없다', async () => {
    await reset();
    await createTeam('alice','a1');
    await join('bob','a1','CODEA1');
    await seed(async d => {
      await d.doc('teams/a1/messages/old').set(messageData('old','alice'));
      await d.doc('profilePhotos/alice').set({photo:'sample'});
      await d.doc('teams/a1').delete();
    });
    const d = db('bob'), server = {source:'server'};
    async function denyResidualReads() {
      for (const path of ['teams/a1/members/bob', 'teams/a1/messages/old', 'inviteCodes/CODEA1', 'profilePhotos/alice']) {
        await assertFails(d.doc(path).get(server));
      }
      await assertFails(d.collection('teams/a1/messages').get(server));
    }
    await denyResidualReads();
    await seed(admin => admin.doc('deletedTeams/a1').set({}));
    await denyResidualReads();
    assert.strictEqual((await d.doc('teams/a1').get(server)).exists, false);
    // 삭제 표식이 있는 ID 는 앱(규칙)으로는 다시 만들 수 없다. 팀 문서가 없으니 남은 자료도 계속 읽히지 않는다.
    await assertFails(db('bob').doc('teams/a1').set(team('a1','bob')));
    await assertFails(db('alice').doc('teams/a1').set(team('a1','alice')));
    await denyResidualReads();
    // 알고 두는 한계(11/24, 무료 한도에 맞춘 결정): 읽기마다 삭제 표식을 조회하지 않는다. 관리자가 규칙을 건너뛰어
    // 표식이 있는 팀 문서를 직접 되살리면 남은 자료가 예전 멤버에게 다시 읽힌다. 관리자 도구의 되돌리기는
    // 표식과 충돌하면 멈추므로(admin.test.js) 그 길은 도구에서 막는다.
  });

  await t('지워진 프로젝트에 남은 문서는 남은 멤버 문서로도 지우지 못한다 (탈퇴 뒤 남은 로그인 포함)', async () => {
    await reset();
    await createTeam('alice','a1');
    await join('bob','a1','CODEA1');
    await seed(async d => {
      await d.doc('teams/a1/messages/mine').set(messageData('mine','bob'));
      await d.doc('teams/a1').delete();
      await d.doc('users/bob').update({teamIds: []});
    });
    // 팀 문서가 없으면 남은 멤버 문서만으로는 삭제도 안 된다(읽기는 위 시험).
    await assertFails(db('bob').doc('teams/a1/slots/s1').delete());
    await assertFails(db('bob').doc('teams/a1/messages/mine').delete());
    // 탈퇴까지 마친 뒤에도 같다. 팀 안에서는 탈퇴 표식을 다시 조회하지 않지만 팀 문서 확인이 막는다.
    await seed(async d => { await d.doc('accountDeletions/bob').set({}); await d.doc('users/bob').delete(); });
    await assertFails(db('bob').doc('teams/a1/slots/s1').delete());
    await assertFails(db('bob').doc('teams/a1/messages/mine').delete());
  });

  await t('팀장도 멤버만 지울 수 없고 삭제 중 타인의 소속을 함께 정리한다', async () => {
    await reset();
    await createTeam('alice','a1');
    await join('bob','a1','CODEA1');
    const d = db('alice'), member = d.doc('teams/a1/members/bob');
    const removeMember = () => {
      const batch = d.batch();
      batch.delete(member);
      batch.update(d.doc('users/bob'), {teamIds:FV.arrayRemove('a1'), removedFrom:'a1'});
      return batch.commit();
    };
    await assertFails(member.delete());
    await assertFails(removeMember());
    await d.doc('teams/a1').update({deleting:true});
    await assertFails(member.delete());
    await assertSucceeds(removeMember());
    assert.deepStrictEqual((await db('bob').doc('users/bob').get({source:'server'})).data().teamIds, []);
  });

  await t('예전 소속 목록만 남아도 사진 조회 양쪽의 실제 멤버를 확인한다', async () => {
    await reset();
    await createTeam('alice','a1');
    await join('bob','a1','CODEA1');
    await db('alice').doc('profilePhotos/alice').set({photo:'a'});
    await db('bob').doc('profilePhotos/bob').set({photo:'b'});
    await seed(d => d.doc('teams/a1/members/bob').delete());
    await assertFails(db('bob').doc('profilePhotos/alice').get({source:'server'}));
    await assertFails(db('alice').doc('profilePhotos/bob').get({source:'server'}));
    await createTeam('alice','a2');
    await join('bob','a2','CODEA2');
    await assertSucceeds(db('bob').doc('profilePhotos/alice').get({source:'server'}));
  });

  await t('삭제 담당 팀장의 퇴장·단독 소속 정리와 일반 수정은 막고 마지막 삭제는 허용한다', async () => {
    await reset();
    await createTeam('alice','a1');
    await join('bob','a1','CODEA1');
    const d = db('alice'), root = d.doc('teams/a1'), code = d.doc('inviteCodes/CODEA1');
    const invitation = (await code.get()).data();
    await code.delete();
    const lockAndPublish = d.batch();
    lockAndPublish.update(root, {deleting:true});
    lockAndPublish.set(code, invitation);
    await assertFails(lockAndPublish.commit());
    await root.update({deleting:true});
    await assertFails(code.set(invitation));
    await assertFails(root.update({name:'변경'}));
    await assertFails(db('bob').doc('teams/a1').update({phases:FV.arrayUnion('추가')}));
    await assertFails(leave('alice','a1',true));
    const early = d.batch();
    early.delete(d.doc('teams/a1/members/alice'));
    early.update(d.doc('users/alice'), {teamIds:FV.arrayRemove('a1')});
    await assertFails(early.commit());
    const incomplete = d.batch();
    incomplete.set(d.doc('deletedTeams/a1'), {});
    incomplete.delete(root);
    await assertFails(incomplete.commit());
    const finalBatch = d.batch();
    for (const uid of ['bob','alice']) {
      finalBatch.delete(d.doc(`teams/a1/members/${uid}`));
      finalBatch.update(d.doc(`users/${uid}`), {teamIds:FV.arrayRemove('a1'), removedFrom:'a1'});
    }
    finalBatch.set(d.doc('deletedTeams/a1'), {});
    finalBatch.delete(root);
    await assertSucceeds(finalBatch.commit());
  });

  // ── 사용량 추정치 (앱 data/Usage) ──
  await reset(); await createTeam('alice', 'a1'); await join('bob', 'a1', 'CODEA1');
  const FVm = firebase.firestore.FieldValue;
  await t('사용량: 팀원은 오늘 문서를 만든다(increment)', () => assertSucceeds(db('bob').doc('teams/a1/usage/20261130').set({ ops: FVm.increment(40) }, { merge: true })));
  await t('사용량: 팀원은 값을 더한다', () => assertSucceeds(db('alice').doc('teams/a1/usage/20261130').set({ ops: FVm.increment(60) }, { merge: true })));
  await t('사용량: 팀원은 읽는다', () => assertSucceeds(db('bob').doc('teams/a1/usage/20261130').get()));
  await t('★ 사용량: 줄이지 못한다', () => assertFails(db('bob').doc('teams/a1/usage/20261130').set({ ops: FVm.increment(-10) }, { merge: true })));
  await t('★ 사용량: 한 번에 1,000 넘게 부풀리지 못한다', () => assertFails(db('bob').doc('teams/a1/usage/20261130').set({ ops: FVm.increment(1001) }, { merge: true })));
  await t('★ 사용량: 다른 칸을 넣지 못한다', () => assertFails(db('bob').doc('teams/a1/usage/20261130').set({ ops: FVm.increment(1), x: 1 }, { merge: true })));
  await t('★ 사용량: 날짜가 아닌 문서 ID 는 막힌다', () => assertFails(db('bob').doc('teams/a1/usage/today').set({ ops: 5 })));
  await t('★ 사용량: 비팀원은 읽지 못한다', () => assertFails(db('carol').doc('teams/a1/usage/20261130').get()));
  await t('★ 사용량: 비팀원은 쓰지 못한다', () => assertFails(db('carol').doc('teams/a1/usage/20261130').set({ ops: FVm.increment(1) }, { merge: true })));
  await t('★ 사용량: 팀원은 지우지 못한다', () => assertFails(db('bob').doc('teams/a1/usage/20261130').delete()));
  await t('사용량: 팀장은 프로젝트를 지울 때 지운다', () => assertSucceeds(db('alice').doc('teams/a1/usage/20261130').delete()));

  const failed = results.filter((r) => !r[0]).length;
  console.log(`\n합계 ${results.length}개 중 통과 ${results.length - failed} · 실패 ${failed}`);
  await env.cleanup();
  process.exit(failed ? 1 : 0);
})();
