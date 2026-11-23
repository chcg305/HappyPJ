# 운영 자료 옮기기 — 새 보안 규칙을 적용하기 전에 한 번

새 규칙(`../firestore.rules`)은 옛 문서에 없던 값(인원 수, 역할 사본, 공개 범위, 노트 색인)을 본다.
그 값을 채우지 않고 규칙만 바꾸면 옛 소식 · 기한 요청이 목록에서 사라지고 비공개 요청을 가리는 근거가 틀어진다.
그래서 **규칙 적용 전에 이 순서를 한 번** 돌린다. Firebase 콘솔 권한이 있는 사람이 자기 컴퓨터에서 한다. 자료량에 따라 시간이 달라지므로 유지보수 시간을 따로 확보한다.

| 파일 | 하는 일 |
|---|---|
| `admin.js` | 백업 · 계획 · 적용 · 검사 · 찌꺼기 정리 · 되돌리기 명령 |
| `prepare-release.js` | 무엇을 바꿀지 계산하는 함수(서버 접속 없음) |
| `../maintenance.rules` | 옮기는 동안만 쓰는 "전부 막기" 규칙 |
| `../tests/admin.test.js` | 이 도구의 시험 (`npm run test:admin`, 로컬 에뮬레이터) |

## 1. 준비

Node 가 있어야 한다. `firebase/` 폴더에서

```bash
npm install
```

## 2. 서비스 계정 키 (관리자 열쇠)

Firebase 콘솔 › 프로젝트 설정 › 서비스 계정 › **새 비공개 키 생성**. 받은 파일을 저장소 밖으로 옮긴다.

```bash
# 받은 정확한 파일 하나를 관리자가 선택한다. 와일드카드나 기존 키 덮어쓰기를 쓰지 않는다.
mkdir -p ~/.happypj
chmod 700 ~/.happypj
# 파일을 직접 옮긴 뒤 해당 파일에만 권한을 제한한다.
chmod 600 ~/.happypj/admin-key.json
```

```bash
export GOOGLE_APPLICATION_CREDENTIALS=~/.happypj/admin-key.json
```

이 파일은 보안 규칙을 건너뛰어 모든 자료를 읽고 쓸 수 있다. 깃 · 단톡방 · 공유 폴더에 올리지 않는다. **작업이 끝나면 콘솔의 같은 화면에서 이 키를 삭제한다.**

## 3. 쓰기 멈추기

1. 팀에 "유지보수 종료를 알릴 때까지 앱을 쓰지 말아 달라"고 알린다.
2. 콘솔 › Firestore › 규칙의 현재 내용을 복사해 `~/.happypj/rules-before.txt` 로 보관한다.
3. `../maintenance.rules` 내용을 붙여 넣고 게시한다. 이때부터 모든 앱이 읽기 · 쓰기를 못 한다.

## 4. 백업 → 계획 → 적용 → 검사

```bash
node migrations/admin.js backup ~/.happypj/backup-before.json
```

```bash
node migrations/admin.js plan ~/.happypj/backup-before.json ~/.happypj/plan.json
```

계획 요약(무엇을 몇 건 고치는지)이 화면에 나온다. 이상하면 여기서 멈춘다. 이 단계까지는 서버를 바꾸지 않는다.
계획이 아래 이유로 멈추면 유지보수 상태를 유지한 채 관리자가 백업과 소속 관계를 확인하여 정리하고 3번부터 다시 한다.

| 멈춘 이유 | 먼저 할 일 |
|---|---|
| 인원 초과 팀 | 그 프로젝트의 팀원을 12명 이하로 줄인다 |
| 참여 5개 초과 사용자 | 그 사람이 프로젝트에서 나가거나 안 쓰는 프로젝트를 지운다 |
| 사용자 문서 없는 멤버 | 콘솔에서 그 `members/{uid}` 문서를 지운다(탈퇴했거나 깨진 계정) |
| 초대 코드 충돌 | 두 프로젝트 가운데 하나의 `inviteCode` 를 콘솔에서 바꾼다 |

```bash
node migrations/admin.js apply ~/.happypj/plan.json --project <프로젝트 ID>
```

`--project` 뒤에는 Firebase 프로젝트 ID 를 직접 적는다(실수로 다른 곳에 쓰지 않게 하려는 확인이다). 사전 확인에서 변경이 발견되면 쓰기 전에 멈춘다. 사전 확인 이후의 변경도 각 묶음의 생성/변경 시각 전제 조건으로 거절한다. 여러 묶음 중 뒤 묶음이 실패하면 앞 묶음은 이미 적용됐을 수 있으므로 유지보수 상태에서 다시 백업·계획·검사한다.

```bash
node migrations/admin.js orphans
```

나간 사람의 개인 노트와, 이미 지워진 프로젝트(팀 문서 없음) 아래 남은 문서를 보여 준다.
**지워진 프로젝트 아래 남은 문서는 규칙을 게시하기 전에 반드시 지운다.** 새 규칙은 읽기마다 삭제 표식을 보지 않아서, 남은 멤버 문서와 자료가 있는 상태에서 누군가 같은 ID 로 프로젝트를 다시 만들면 예전 자료가 되살아난다. 목록을 확인한 뒤

```bash
node migrations/admin.js orphans --delete --project <프로젝트 ID>
```

남은 문서를 지우고, 그 프로젝트 ID 에 빈 삭제 표식(`deletedTeams/{id}`)을 채운다(같은 ID 로 다시 만들 수 없게 된다).

```bash
node migrations/admin.js verify
```

`남은 불일치 0건`이 나와야 한다. 지워진 프로젝트 아래 문서가 남아 있어도 불일치로 센다. 0이 아니면 규칙을 적용하지 않는다.

## 5. 새 규칙과 새 앱

1. `cd firebase && npm test` 가 전부 통과하는지 본다.
2. 콘솔 › Firestore › 규칙에 `../firestore.rules` 를 붙여 넣고 게시한다.
3. 팀원 모두 새 앱으로 바꾼다. 옛 앱은 소식 · 기한 요청 목록을 읽지 못한다.
4. 계정 두 개로 로그인 · 대화 · 업무 만들기 · 기한 조정 요청(팀장에게만) · 프로젝트 나가기를 눌러 본다.

## 6. 문제가 생기면

다시 `../maintenance.rules` 를 게시해 쓰기를 멈추고 백업으로 되돌린다.

```bash
node migrations/admin.js restore ~/.happypj/backup-before.json --project <프로젝트 ID>
```

되돌리기는 백업 시점의 문서를 그대로 덮어쓴다. 백업 뒤에 새로 생긴 문서는 남는다.
**옛 규칙으로 그냥 돌아가지 않는다.** 이전 운영 규칙의 실제 접근 범위는 확인 전이므로 안전하다고 가정하지 않는다.

## 7. 뒷정리

- 콘솔 › 프로젝트 설정 › 서비스 계정에서 2번의 키를 삭제하고 `~/.happypj/admin-key.json` 도 지운다.
- 백업 파일에는 이메일 · 대화 · 노트가 들어 있다. 출시가 안정되면(2주쯤) 지운다. 다른 사람에게 보내지 않는다.
- 종량제(Blaze)로 바꾼 뒤에는 콘솔의 예약 백업을 켠다(`docs/03_참고/출시_절차.md` 3-5).

## 시험

```bash
npm run test:admin
```

로컬 에뮬레이터(`demo-happy`)에 옛 모양 자료를 넣고 위 순서를 전부 돌려 본다. 운영 서버에는 접속하지 않는다.

## 시험 도구의 취약점 점검 (2026-11-23)

`npm audit` 결과를 보고 시험 도구를 올렸다(firebase-tools 15.35.0, firebase 13.2.0, firebase-admin 14.5.0, rules-unit-testing 6.0.0, gRPC 는 `overrides` 로 1.14.7). 치명 1 · 높음 11 · 보통 23 이던 것이 보통 13 으로 줄었다.
남은 보통 13건은 firebase-tools 안쪽 의존성(glob, minimatch, uuid, opentelemetry) 네 가지에서 나오고, 낮은 버전으로 내리는 것 말고는 고칠 길이 아직 없다.
이 도구들은 개발자 컴퓨터에서 로컬 에뮬레이터를 돌릴 때만 쓰고 앱(APK)에는 들어가지 않는다. 버전은 정확히 고정했고 `package-lock.json` 을 함께 올린다. 올릴 때는 배포된 지 2주가 지난 버전을 고른다.

백업·계획 출력은 기존 파일을 덮어쓰지 않는다. 재시도할 때 새 파일 이름을 사용한다.
