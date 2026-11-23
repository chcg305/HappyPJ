#!/usr/bin/env node
// 운영 Firestore 를 새 보안 규칙에 맞게 옮기는 관리자 도구. 콘솔 권한이 있는 사람이 자기 컴퓨터에서 한 번 돌린다.
// 관리자 권한(Admin SDK)은 보안 규칙을 건너뛰므로, 실수로 운영 자료를 망가뜨리지 않게 모든 쓰기 명령은
// --project <프로젝트 ID> 를 다시 적게 하고, 백업 뒤에 바뀐 문서가 있으면 적용을 멈춘다.
// 순서와 준비물(서비스 계정 키)은 같은 폴더의 README.md 를 따른다.
'use strict';
const fs = require('fs');
const path = require('path');
const { planMigration } = require('./prepare-release');

const USAGE = `사용법 (firebase/ 폴더에서)
  node migrations/admin.js backup  <백업.json>                 전체 문서를 파일로 내려받는다 (읽기만)
  node migrations/admin.js plan    <백업.json> <계획.json>     바꿀 내용을 계산해 파일로 쓴다 (서버에 접속하지 않는다)
  node migrations/admin.js apply   <계획.json> --project <ID>  계획을 서버에 적용한다
  node migrations/admin.js verify                              적용 뒤 남은 불일치가 0 인지 본다 (읽기만)
  node migrations/admin.js orphans [--delete --project <ID>]   나간 사람의 노트 · 지워진 프로젝트의 찌꺼기를 찾는다
  node migrations/admin.js restore <백업.json> --project <ID>  백업 파일의 문서를 그대로 되돌려 쓴다

접속: 운영은 GOOGLE_APPLICATION_CREDENTIALS=<서비스 계정 키.json>, 로컬 시험은 FIRESTORE_EMULATOR_HOST=127.0.0.1:8080`;

// ───────────── 값 ↔ JSON ─────────────
// 시각 · 참조 · 바이트는 JSON 에 그대로 못 담는다. 표시를 붙여 적어 두었다가 서버에 쓸 때 원래 타입으로 되돌린다.
function encode(v) {
  if (v === null || v === undefined) return null;
  if (Array.isArray(v)) return v.map(encode);
  if (typeof v !== 'object') return v;
  if (typeof v.toDate === 'function' && typeof v.seconds === 'number')
    return { __type: 'timestamp', seconds: v.seconds, nanoseconds: v.nanoseconds };
  if (typeof v.latitude === 'number' && typeof v.longitude === 'number' && Object.keys(v).length <= 2 && v.constructor && v.constructor.name === 'GeoPoint')
    return { __type: 'geopoint', latitude: v.latitude, longitude: v.longitude };
  if (v.constructor && v.constructor.name === 'DocumentReference') return { __type: 'ref', path: v.path };
  if (Buffer.isBuffer(v) || v instanceof Uint8Array) return { __type: 'bytes', base64: Buffer.from(v).toString('base64') };
  const out = {};
  for (const k of Object.keys(v)) out[k] = encode(v[k]);
  return out;
}
function decode(v, fs, db) {
  if (v === null || v === undefined) return null;
  if (Array.isArray(v)) return v.map(x => decode(x, fs, db));
  if (typeof v !== 'object') return v;
  if (v.__type === 'timestamp') return new fs.Timestamp(v.seconds, v.nanoseconds);
  if (v.__type === 'geopoint') return new fs.GeoPoint(v.latitude, v.longitude);
  if (v.__type === 'ref') return db.doc(v.path);
  if (v.__type === 'bytes') return Buffer.from(v.base64, 'base64');
  const out = {};
  for (const k of Object.keys(v)) out[k] = decode(v[k], fs, db);
  return out;
}
// 키 순서가 달라도 같은 값이면 같다고 본다.
function stable(v) {
  if (Array.isArray(v)) return '[' + v.map(stable).join(',') + ']';
  if (v && typeof v === 'object') return '{' + Object.keys(v).sort().map(k => JSON.stringify(k) + ':' + stable(v[k])).join(',') + '}';
  return JSON.stringify(v === undefined ? null : v);
}

// ───────────── 접속 ─────────────
function connect() {
  const { initializeApp, applicationDefault } = require('firebase-admin/app');
  const firestore = require('firebase-admin/firestore');
  const emulator = process.env.FIRESTORE_EMULATOR_HOST;
  let projectId;
  if (emulator) {
    projectId = process.env.GCLOUD_PROJECT || 'demo-happy';
    // demo- 로 시작하는 프로젝트는 Firebase 도구가 운영 서버로 보내지 않는다. 에뮬레이터 주소가 잡혀 있으면 그 이름만 허용한다.
    if (!projectId.startsWith('demo-')) throw new Error('에뮬레이터에서는 demo- 로 시작하는 프로젝트만 씁니다: ' + projectId);
    // 로컬에서는 구글 클라우드 메타데이터 서버를 찾지 않게 한다(찾다가 시간 초과 경고만 남긴다).
    process.env.METADATA_SERVER_DETECTION = 'none';
    initializeApp({ projectId });
  } else {
    const keyFile = process.env.GOOGLE_APPLICATION_CREDENTIALS;
    if (!keyFile || !fs.existsSync(keyFile)) throw new Error('GOOGLE_APPLICATION_CREDENTIALS 에 서비스 계정 키 파일 경로를 넣어 주세요. (README.md 2번)');
    projectId = JSON.parse(fs.readFileSync(keyFile, 'utf8')).project_id;
    initializeApp({ credential: applicationDefault(), projectId });
  }
  // types 는 시각 · 좌표 타입을 되살릴 때 쓴다 (decode)
  return { types: firestore, db: firestore.getFirestore(), projectId, emulator: !!emulator };
}
function requireProject(ctx, args) {
  const i = args.indexOf('--project');
  const typed = i >= 0 ? args[i + 1] : '';
  if (typed !== ctx.projectId)
    throw new Error(`쓰기 명령은 --project ${ctx.projectId} 를 직접 적어야 실행합니다. (적은 값: ${typed || '없음'})`);
}

// ───────────── 내려받기 ─────────────
// 부모 문서가 지워져도 하위 문서는 남는다. listDocuments 는 그런 빈 부모도 돌려주므로 찌꺼기까지 빠짐없이 담긴다.
async function readAll(db) {
  const docs = [];
  async function walk(col) {
    const refs = await col.listDocuments();
    for (let i = 0; i < refs.length; i += 100) {
      const snaps = await db.getAll(...refs.slice(i, i + 100));
      for (const snap of snaps) {
        docs.push({
          path: snap.ref.path, exists: snap.exists,
          updateTime: snap.exists ? encode(snap.updateTime) : null,
          data: snap.exists ? encode(snap.data()) : null,
        });
        for (const sub of await snap.ref.listCollections()) await walk(sub);
      }
    }
  }
  for (const col of await db.listCollections()) await walk(col);
  docs.sort((a, b) => (a.path < b.path ? -1 : a.path > b.path ? 1 : 0));
  return docs;
}
async function backup(ctx) {
  return { format: 'happy-backup-1', projectId: ctx.projectId, takenAt: new Date().toISOString(), docs: await readAll(ctx.db) };
}

// ───────────── 계획 ─────────────
// prepare-release 의 계획 가운데 실제로 값이 달라지는 것만 남긴다. 이미 옮긴 서버에 다시 돌리면 0건이 나와야 한다.
function buildPlan(dump) {
  const existing = dump.docs.filter(d => d.exists);
  const markers = new Set(existing.filter(isDeletionMarker).map(d => d.path));
  // 옛 users.teamIds에만 남은 팀은 계획기가 실제 멤버를 기준으로 걷어 낸다.
  assertNoDeletedRecords(existing, markers, false);
  const byPath = new Map(existing.map(d => [d.path, d]));
  const writes = [];
  for (const w of planMigration(existing.map(d => ({ path: d.path, data: d.data })))) {
    const current = byPath.get(w.path);
    const changed = {};
    for (const k of Object.keys(w.data)) {
      if (!current || !(k in current.data) || stable(current.data[k]) !== stable(w.data[k])) changed[k] = w.data[k];
    }
    if (Object.keys(changed).length === 0) continue;
    writes.push({ path: w.path, data: changed, creates: !current, basedOn: current ? current.updateTime : null });
  }
  assertNoDeletedRecords(writes, markers);
  return { format: 'happy-plan-1', projectId: dump.projectId, backupTakenAt: dump.takenAt, writes };
}
function kindOf(p) {
  const parts = p.split('/');
  return parts.length === 2 ? parts[0] : parts[2];
}
function summarize(plan) {
  const counts = {};
  for (const w of plan.writes) {
    const key = `${kindOf(w.path)} ${w.creates ? '새로 만듦' : '고침'} (${Object.keys(w.data).sort().join(',')})`;
    counts[key] = (counts[key] || 0) + 1;
  }
  return Object.keys(counts).sort().map(k => `  ${String(counts[k]).padStart(5)}  ${k}`).join('\n') || '  (바꿀 것이 없습니다)';
}

// 삭제 표식은 과거 백업보다 우선한다.
function isDeletionMarker(record) {
  return /^(accountDeletions|deletedTeams)\/[^/]+$/.test(record.path);
}

function deletionRefs(record, checkTeamIds = true) {
  const [root, id, collection, owner] = record.path.split('/');
  const refs = [];
  if (root === 'users' || root === 'profilePhotos') refs.push(`accountDeletions/${id}`);
  if (checkTeamIds && root === 'users' && Array.isArray(record.data.teamIds)) {
    for (const team of record.data.teamIds) refs.push(`deletedTeams/${team}`);
  }
  if (root === 'teams') {
    refs.push(`deletedTeams/${id}`);
    if (owner && ['members', 'notes', 'noteOwners'].includes(collection)) refs.push(`accountDeletions/${owner}`);
  }
  if (root === 'inviteCodes' && record.data.teamId) refs.push(`deletedTeams/${record.data.teamId}`);
  return refs;
}

function assertNoDeletedRecords(records, markers, checkTeamIds = true) {
  for (const record of records) {
    const conflict = deletionRefs(record, checkTeamIds).find(path => markers.has(path));
    if (conflict) throw new Error(`삭제 표식과 충돌하는 자료: ${record.path} (${conflict})`);
  }
}

async function guardDeleted(db, records, tx = null, extra = new Set()) {
  const paths = [...new Set(records.flatMap(record => deletionRefs(record)))];
  const markers = new Set(extra);
  for (let i = 0; i < paths.length; i += 100) {
    const refs = paths.slice(i, i + 100).map(p => db.doc(p));
    const snaps = await (tx || db).getAll(...refs);
    for (const snap of snaps) if (snap.exists) markers.add(snap.ref.path);
  }
  assertNoDeletedRecords(records, markers);
}

// ───────────── 적용 ─────────────
async function apply(ctx, plan) {
  if (plan.format !== 'happy-plan-1') throw new Error('계획 파일 형식이 다릅니다.');
  if (plan.projectId !== ctx.projectId) throw new Error(`계획은 ${plan.projectId} 의 것이고 지금 접속한 곳은 ${ctx.projectId} 입니다.`);
  const { db, types } = ctx;
  await guardDeleted(db, plan.writes);
  // 백업 뒤에 누군가 쓴 문서를 계획이 덮어쓰면 그 변경이 사라진다. 하나라도 바뀌었으면 아무것도 쓰지 않고 멈춘다.
  const refs = plan.writes.map(w => db.doc(w.path));
  const stale = [];
  for (let i = 0; i < refs.length; i += 100) {
    const snaps = await db.getAll(...refs.slice(i, i + 100));
    snaps.forEach((snap, j) => {
      const w = plan.writes[i + j];
      const now = snap.exists ? stable(encode(snap.updateTime)) : null;
      const then = w.basedOn ? stable(w.basedOn) : null;
      if (now !== then) stale.push(w.path);
    });
  }
  if (stale.length) {
    throw new Error(`백업 뒤에 바뀐 문서가 ${stale.length}개 있어 멈췄습니다. 쓰기를 막은 상태(유지보수 규칙)에서 backup 부터 다시 하세요.\n  예: ${stale.slice(0, 5).join('\n      ')}`);
  }
  for (let i = 0; i < plan.writes.length; i += 400) {
    const chunk = plan.writes.slice(i, i + 400);
    await db.runTransaction(async tx => {
      await guardDeleted(db, chunk, tx);
      for (const w of chunk) {
        const ref = db.doc(w.path);
        const data = decode(w.data, types, db);
        // 재시도해도 계획이 가리킨 판만 고치고, 생성 대상은 여전히 없어야 한다.
        if (w.creates) tx.create(ref, data);
        else tx.update(ref, data, { lastUpdateTime: decode(w.basedOn, types, db) });
      }
    });
  }
  return plan.writes.length;
}

// ───────────── 검사 ─────────────
function findOrphans(dump) {
  const exists = new Set(dump.docs.filter(d => d.exists).map(d => d.path));
  const leftNotes = [], deletedTeamDocs = [];
  for (const d of dump.docs) {
    if (!d.exists) continue;
    const parts = d.path.split('/');
    if (parts[0] !== 'teams' || parts.length < 4) continue;
    const team = `teams/${parts[1]}`;
    if (!exists.has(team)) { deletedTeamDocs.push(d.path); continue; }
    // 나간 사람의 개인 노트와 그 색인. 나갈 때 지워야 하는 개인 자료다(처리방침 5항).
    if (parts.length === 4 && (parts[2] === 'notes' || parts[2] === 'noteOwners') && !exists.has(`${team}/members/${parts[3]}`))
      leftNotes.push(d.path);
  }
  // 팀 문서 없이 하위 문서만 남은 프로젝트 ID 가운데 삭제 표식이 없는 것(표식 도입 전에 지워진 프로젝트).
  // 그대로 두면 누군가 같은 ID 로 프로젝트를 다시 만들었을 때 남은 멤버 문서와 자료가 되살아난다.
  const deadIds = [...new Set(deletedTeamDocs.map(p => p.split('/')[1]))];
  const unmarkedDeadTeams = deadIds.filter(id => !exists.has(`deletedTeams/${id}`));
  return { leftNotes, deletedTeamDocs, unmarkedDeadTeams };
}
// 찌꺼기를 지우고, 그 프로젝트 ID 에 빈 삭제 표식을 채운다(새로 지우는 프로젝트와 같은 상태로 맞춘다).
async function cleanOrphans(db, orphans) {
  await deletePaths(db, [...orphans.leftNotes, ...orphans.deletedTeamDocs]);
  for (let i = 0; i < orphans.unmarkedDeadTeams.length; i += 400) {
    const batch = db.batch();
    for (const id of orphans.unmarkedDeadTeams.slice(i, i + 400)) batch.set(db.doc(`deletedTeams/${id}`), {});
    await batch.commit();
  }
  return orphans.leftNotes.length + orphans.deletedTeamDocs.length;
}
function check(dump) {
  const problems = [];
  let plan = null;
  try { plan = buildPlan(dump); } catch (e) { problems.push('이행 계획을 세울 수 없는 자료: ' + e.message); }
  if (plan) for (const w of plan.writes) problems.push(`아직 옮기지 않음: ${w.path} (${Object.keys(w.data).join(',')})`);
  const existing = dump.docs.filter(d => d.exists);
  const byPath = new Map(existing.map(d => [d.path, d.data]));
  for (const d of existing) {
    const parts = d.path.split('/');
    if (parts[0] !== 'teams' || parts.length !== 4 || !byPath.has(`teams/${parts[1]}`)) continue;
    if ((parts[2] === 'delays' || parts[2] === 'notices') && !['team', 'leader'].includes(d.data.audience))
      problems.push(`audience 없음: ${d.path}`);
    if (parts[2] === 'notes' && !byPath.has(`teams/${parts[1]}/noteOwners/${parts[3]}`))
      problems.push(`노트 색인 없음: ${d.path}`);
    if (parts[2] === 'members') {
      const team = byPath.get(`teams/${parts[1]}`);
      const want = team.leaderUid === parts[3] ? '팀장' : '팀원';
      if (d.data.role !== want) problems.push(`역할 불일치: ${d.path} (${d.data.role} → ${want})`);
      const user = byPath.get(`users/${parts[3]}`);
      if (!user || !Array.isArray(user.teamIds) || !user.teamIds.includes(parts[1])) problems.push(`소속 목록에 없음: ${d.path}`);
    }
  }
  for (const d of existing) {
    const parts = d.path.split('/');
    if (parts[0] === 'teams' && parts.length === 2) {
      const members = existing.filter(x => x.path.startsWith(d.path + '/members/') && x.path.split('/').length === 4).length;
      if (d.data.memberCount !== members) problems.push(`인원 수 불일치: ${d.path} (${d.data.memberCount} ≠ ${members})`);
    }
    if (parts[0] === 'users' && parts.length === 2)
      for (const t of Array.isArray(d.data.teamIds) ? d.data.teamIds : [])
        if (!byPath.has(`teams/${t}/members/${parts[1]}`)) problems.push(`소속 목록에만 있음: ${d.path} → ${t}`);
  }
  const orphans = findOrphans(dump);
  // 규칙은 읽기마다 삭제 표식을 보지 않는다. 팀 문서 없는 프로젝트 아래에 문서가 남아 있으면 규칙을 게시하기 전에 반드시 지운다.
  if (orphans.deletedTeamDocs.length)
    problems.push(`지워진 프로젝트 아래 남은 문서 ${orphans.deletedTeamDocs.length}건 (orphans --delete 로 정리해야 규칙을 게시할 수 있다): 예 ${orphans.deletedTeamDocs[0]}`);
  return { problems, orphans };
}

async function deletePaths(db, paths) {
  for (let i = 0; i < paths.length; i += 400) {
    const batch = db.batch();
    for (const p of paths.slice(i, i + 400)) batch.delete(db.doc(p));
    await batch.commit();
  }
}
// 복원 파일에 없는 대상 DB 문서도 검사한다. 소유자 필드가 없는 옛 노트는 문서 ID가 근거다.
async function guardMarkerTargets(db, markerDocs, tx = null) {
  if (!markerDocs.length) return;
  const accounts = new Set();
  const teams = [];
  const refs = [];
  for (const marker of markerDocs) {
    const [root, id] = marker.path.split('/');
    if (root === 'accountDeletions') {
      accounts.add(id);
      refs.push(db.doc(`users/${id}`), db.doc(`profilePhotos/${id}`));
    } else {
      teams.push(id);
      refs.push(db.doc(`teams/${id}`));
    }
  }
  function conflict(path) { throw new Error('삭제 표식과 충돌하는 대상 DB 자료: ' + path); }
  for (let i = 0; i < refs.length; i += 100) {
    const snaps = await (tx || db).getAll(...refs.slice(i, i + 100), { fieldMask: [] });
    for (const snap of snaps) if (snap.exists) conflict(snap.ref.path);
  }
  const read = query => tx ? tx.get(query) : query.get();
  if (accounts.size) {
    for (const kind of ['members', 'notes', 'noteOwners']) {
      const docs = await read(db.collectionGroup(kind).select());
      for (const doc of docs.docs) {
        const parts = doc.ref.path.split('/');
        if (parts.length === 4 && parts[0] === 'teams' && accounts.has(doc.id)) conflict(doc.ref.path);
      }
    }
  }
  for (const team of teams) {
    // 부모 문서가 없어도 하위 컬렉션은 남을 수 있다. 본문을 내려받지 않고 검출한다.
    const children = await db.doc(`teams/${team}`).listCollections();
    if (children.length) conflict(children[0].path);
    const linked = [
      db.collection('inviteCodes').where('teamId', '==', team),
      db.collection('users').where('teamIds', 'array-contains', team),
    ];
    for (const query of linked) {
      const docs = await read(query.limit(1).select());
      if (!docs.empty) conflict(docs.docs[0].ref.path);
    }
  }
}

async function restore(ctx, dump) {
  if (dump.format !== 'happy-backup-1') throw new Error('백업 파일 형식이 다릅니다.');
  if (dump.projectId !== ctx.projectId) throw new Error(`백업은 ${dump.projectId} 의 것이고 지금 접속한 곳은 ${ctx.projectId} 입니다.`);
  const { db, types } = ctx;
  const docs = dump.docs.filter(d => d.exists);
  const markerDocs = docs.filter(isDeletionMarker);
  for (const marker of markerDocs) {
    if (!marker.data || typeof marker.data !== 'object' || Array.isArray(marker.data) || Object.keys(marker.data).length)
      throw new Error('비어 있지 않은 삭제 표식: ' + marker.path);
  }
  const markers = new Set(markerDocs.map(d => d.path));
  await guardDeleted(db, docs, null, markers);
  await guardMarkerTargets(db, markerDocs);

  // 표식을 먼저 설치해 뒤따르는 복원·이행 트랜잭션도 같은 삭제 상태를 보게 한다.
  const ordered = markerDocs.concat(docs.filter(d => !isDeletionMarker(d)));
  let restored = 0;
  for (let i = 0; i < ordered.length; i += 200) {
    const chunk = ordered.slice(i, i + 200);
    restored += await db.runTransaction(async tx => {
      const imported = chunk.filter(isDeletionMarker);
      await guardDeleted(db, chunk, tx, markers);
      await guardMarkerTargets(db, imported, tx);
      let count = 0;
      const missingMarkers = [];
      if (imported.length) {
        const current = await tx.getAll(...imported.map(d => db.doc(d.path)), { fieldMask: [] });
        for (const marker of current) if (!marker.exists) missingMarkers.push(marker.ref);
      }
      const notices = chunk.filter(d => /^teams\/[^/]+\/notices\/[^/]+$/.test(d.path));
      const keptBodies = new Map();
      if (notices.length) {
        const current = await tx.getAll(...notices.map(d => db.doc(d.path)), { fieldMask: ['body'] });
        for (const notice of current) {
          const body = notice.get('body');
          if (typeof body === 'string' && body.startsWith('__account_deleted__')) keptBodies.set(notice.ref.path, body);
        }
      }
      // 이미 있는 표식은 갱신하지 않는다. 재실행해도 최초 생성 시점이 보존된다.
      for (const ref of missingMarkers) tx.create(ref, {});
      for (const d of chunk) {
        if (isDeletionMarker(d)) continue;
        const data = decode(d.data, types, db);
        // 탈퇴 뒤 익명화된 본문은 같은 문서의 옛 실명보다 우선한다.
        if (keptBodies.has(d.path)) data.body = keptBodies.get(d.path);
        tx.set(db.doc(d.path), data);
        count++;
      }
      return count + missingMarkers.length;
    });
  }
  return restored;
}

function readJson(file) { return JSON.parse(fs.readFileSync(file, 'utf8')); }
// 백업에는 대화 · 노트 본문이 들어 있다. 만든 사람만 읽을 수 있게 쓴다.
function writeJson(file, value) { fs.writeFileSync(file, JSON.stringify(value), { mode: 0o600, flag: 'wx' }); }

async function main(args) {
  const cmd = args[0];
  if (cmd === 'plan') {
    if (!args[1] || !args[2]) throw new Error(USAGE);
    const plan = buildPlan(readJson(args[1]));
    writeJson(args[2], plan);
    console.log(`계획 ${plan.writes.length}건 → ${path.resolve(args[2])}\n${summarize(plan)}`);
    return;
  }
  if (!['backup', 'apply', 'verify', 'orphans', 'restore'].includes(cmd)) { console.log(USAGE); return; }
  const ctx = connect();
  console.log(`접속: ${ctx.projectId}${ctx.emulator ? ' (로컬 에뮬레이터)' : ' (운영 서버)'}`);
  if (cmd === 'backup') {
    if (!args[1]) throw new Error(USAGE);
    const dump = await backup(ctx);
    writeJson(args[1], dump);
    console.log(`문서 ${dump.docs.filter(d => d.exists).length}개(빈 부모 ${dump.docs.filter(d => !d.exists).length}개) → ${path.resolve(args[1])}`);
  } else if (cmd === 'apply') {
    if (!args[1]) throw new Error(USAGE);
    requireProject(ctx, args);
    console.log(`적용 ${await apply(ctx, readJson(args[1]))}건 완료. 이어서 verify 를 돌리세요.`);
  } else if (cmd === 'verify') {
    const { problems, orphans } = check(await backup(ctx));
    console.log(problems.length ? `남은 불일치 ${problems.length}건\n  ` + problems.slice(0, 50).join('\n  ') : '남은 불일치 0건');
    console.log(`나간 사람의 노트 ${orphans.leftNotes.length}건 · 지워진 프로젝트의 찌꺼기 ${orphans.deletedTeamDocs.length}건 (orphans 명령으로 정리)`);
    if (problems.length) process.exitCode = 2;
  } else if (cmd === 'orphans') {
    const orphans = findOrphans(await backup(ctx));
    const { leftNotes, deletedTeamDocs, unmarkedDeadTeams } = orphans;
    console.log(`나간 사람의 노트 ${leftNotes.length}건\n  ${leftNotes.slice(0, 30).join('\n  ')}`);
    console.log(`지워진 프로젝트의 찌꺼기 ${deletedTeamDocs.length}건 (규칙 게시 전 필수 정리)\n  ${deletedTeamDocs.slice(0, 30).join('\n  ')}`);
    console.log(`삭제 표식이 없는 지워진 프로젝트 ID ${unmarkedDeadTeams.length}개`);
    if (args.includes('--delete')) {
      requireProject(ctx, args);
      console.log(`삭제 ${await cleanOrphans(ctx.db, orphans)}건 · 표식 ${unmarkedDeadTeams.length}개 채움 완료.`);
    }
  } else if (cmd === 'restore') {
    if (!args[1]) throw new Error(USAGE);
    requireProject(ctx, args);
    console.log(`되돌려 쓴 문서 ${await restore(ctx, readJson(args[1]))}개. 백업 뒤에 새로 생긴 문서는 그대로 남습니다.`);
  }
}

module.exports = { encode, decode, readAll, backup, buildPlan, summarize, apply, check, findOrphans, cleanOrphans, deletePaths, restore };
if (require.main === module) main(process.argv.slice(2)).catch(e => { console.error(e.message); process.exit(1); });
