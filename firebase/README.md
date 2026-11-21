# firebase/ — 보안 규칙과 시험

앱이 아니라 **서버(Firestore) 쪽 설정**이다. 규칙을 콘솔에 붙여넣기 전에 반드시 여기서 시험한다.

| 파일 | 역할 |
|---|---|
| `firestore.rules` | 보안 규칙 본문. 콘솔 → Firestore → 규칙에 붙여넣는다 |
| `tests/rules.test.js` | 앱이 실제로 쓰는 쓰기 방식(배치 · 트랜잭션)으로 규칙을 시험한다 |
| `firebase.json` | Emulator 설정(Firestore 8080, Auth 9099) |

## 규칙을 시험하는 법 (한 번)

Node 와 Java 가 있어야 한다. 이 폴더에서

```bash
npm install
npm test
```

마지막 줄이 `합계 63개 중 통과 63 · 실패 0` 이면 통과다. 하나라도 실패하면 콘솔에 붙이지 않는다.

## 앱 화면으로 규칙을 시험하는 법

1. 이 폴더에서 `npx firebase emulators:start --only firestore,auth --project demo-happy`
2. `app/.../data/Backend.java` 의 `EMULATOR` 를 `true` 로 바꾸고 디버그 빌드를 설치한다 (맥의 Emulator 는 에뮬레이터 안에서 `10.0.2.2` 로 보인다)
3. 앱에서 회원가입 → 프로젝트 만들기 → 다른 계정으로 코드 참여 → 대화 · 업무 → 프로젝트 삭제를 눌러 본다. 규칙에 막히면 `adb logcat | grep PERMISSION_DENIED` 에 나온다
4. **끝나면 `EMULATOR` 를 반드시 `false` 로 되돌린다**

## 규칙을 서비스에 적용할 때 (순서가 중요하다)

규칙과 앱은 **같은 날 함께** 바꿔야 한다. 규칙만 먼저 적용하면 옛 앱이 막히고, 앱만 먼저 배포하면 `inviteCodes` 문서가 없는 옛 팀은 코드로 참여할 수 없다.

1. 새 앱(`Home` 최신)을 팀원 모두가 받아 한 번씩 켠다. 팀장이 켜면 옛 팀의 `inviteCodes` 안내 문서가 자동으로 만들어진다(`invitePublished`)
2. 콘솔에서 팀마다 `inviteCodes/{코드}` 문서가 생겼는지 확인한다
3. `firestore.rules` 를 콘솔에 붙여넣고 게시한다
4. 앱에서 로그인 · 대화 · 업무 · 참여가 되는지 확인한다. 이상하면 콘솔에서 이전 규칙으로 되돌린다

## 알고 두는 한계

규칙 파일 맨 위 주석을 본다. 같은 팀 안의 세부 권한(팀장만 승인 등)은 앱 화면에서만 지킨다.
