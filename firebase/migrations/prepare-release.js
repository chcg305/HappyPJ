// 네트워크와 파일 쓰기가 없는 이행 계획 함수. 운영 관리자가 내보낸 문서 사본으로 검토한 뒤 적용한다.
// 입력: [{path: 'teams/t', data: {...}}, ...]. 출력: [{path, data, merge: true}, ...].
// Timestamp는 호출자가 SDK 객체 그대로 보존한다. 규칙 시험은 Emulator 관리자 컨텍스트로만 적용한다.
function planMigration(documents) {
  const byPath = new Map(documents.map(d => [d.path, d.data]));
  const writes = new Map();
  const memberships = new Map();
  const put = (path, data) => writes.set(path, { path, data: {...(writes.get(path)?.data || {}), ...data}, merge: true });
  for (const [path, team] of byPath) {
    if (!/^teams\/[^/]+$/.test(path)) continue;
    const id=path.split('/')[1], prefix=`${path}/members/`;
    const members=documents.filter(d=>d.path.startsWith(prefix) && d.path.split('/').length===4);
    if (members.length>12) throw new Error(`인원 초과 팀은 사람이 먼저 정리해야 합니다: ${id}`);
    const uids=members.map(d=>d.path.split('/')[3]);
    const leader=uids.includes(team.leaderUid)?team.leaderUid:'';
    put(path,{memberCount:members.length,leaderUid:leader});
    for(const m of members) {
      const uid=m.path.split('/')[3];
      if(!byPath.has(`users/${uid}`)) throw new Error(`사용자 문서 없는 멤버는 먼저 복구해야 합니다: ${m.path}`);
      put(m.path,{role:uid===leader?'팀장':'팀원'});
      memberships.set(uid,[...(memberships.get(uid)||[]),id]);
    }
    if(team.inviteCode && leader) {
      const codePath=`inviteCodes/${team.inviteCode}`,old=writes.get(codePath)?.data || byPath.get(codePath);
      if(old && old.teamId!==id) throw new Error(`초대 코드 충돌: ${id}`);
      if(!old) put(codePath,{teamId:id,name:team.name||'',template:team.template||null,dueDate:team.dueDate||null,phases:team.phases||[]});
      put(path,{invitePublished:true});
    }
  }
  for(const [path, user] of byPath) {
    if(!/^users\/[^/]+$/.test(path)) continue;
    const joined=memberships.get(path.split('/')[1])||[];
    if(joined.length>5) throw new Error(`참여 5개 초과 사용자는 사람이 먼저 정리해야 합니다: ${path}`);
    const previous=Array.isArray(user.teamIds)?user.teamIds:[];
    put(path,{teamIds:[...new Set([...previous.filter(id=>joined.includes(id)),...joined])]});
  }
  for(const [path,d] of byPath) {
    const parts=path.split('/');
    if(parts.length!==4 || parts[0]!=='teams')continue;
    const teamPath=parts.slice(0,2).join('/');
    if(!byPath.has(teamPath)) continue; // 이미 지워진 팀의 잔존 문서는 별도 관리자가 검토한다.
    if(parts[2]==='notes')put(`${teamPath}/noteOwners/${parts[3]}`,{uid:parts[3]});
    if(parts[2]==='delays') {
      const linked=documents.find(item=>item.path.startsWith(`${teamPath}/notices/`) && item.path.split('/').length===4
        && item.data.type==='지연요청' && item.data.refId===parts[3]);
      put(path,{audience:d.scope==='팀장에게만'?'leader':'team',noticeId:linked?linked.path.split('/')[3]:''});
    }
    if(parts[2]==='notices') {
      const delay=d.type==='지연요청'?byPath.get(`${teamPath}/delays/${d.refId}`):null;
      // 짝이 없는 옛 지연 소식도 특정 수신자가 있으면 공개하지 않는다.
      const privateRequest=d.type==='지연요청' && (delay?delay.scope==='팀장에게만':!!d.targetUid);
      put(path,{audience:privateRequest?'leader':'team'});
    }
  }
  return [...writes.values()];
}
module.exports={planMigration};
