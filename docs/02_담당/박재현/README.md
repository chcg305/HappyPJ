# 박재현 (팀장) — 몸통 · 로그인 · 홈 탭

> **이 폴더가 내 것의 전부다.** `README.md`(이 파일) = 할 일 · 순서 · 완료 기준. 옆의 스펙 파일 = 화면이 정확히 어떻게 동작하나(요구사항 번호 F-, 확인 기준 A-). 둘이 다르면 **스펙이 맞다.**
> 이번 스프린트에서 할 일은 `docs/00_시작/스프린트.md`, AI에게 시키는 법은 `docs/00_시작/AI에게_시키는_법.md`.


> **v1.4 (2026-10-25)** — 정본은 `docs/02_담당/박재현/홈.md`, `docs/01_공통/저장소_계약.md`, 마스터 PRD 입니다. 이 지시서와 다르면 그쪽을 따르세요.
> **AI에게 시킬 때**: `docs/00_시작/AI에게_시키는_법.md` 2절의 첫 문장을 붙여넣은 뒤, 마스터 PRD · 저장소 계약 · 홈 스펙 · `AGENTS.md` 를 첨부하세요.

설문 기준은 **40명 재집계(팀플 경험자 32명)**입니다. 수치는 [마스터 PRD 2.1](../../01_공통/마스터_PRD.md#21-지금-무엇이-문제인가)을 따릅니다.

## 내가 만드는 것

| 화면 | 이름 | 지금 상태 |
|---|---|---|
| S-01~03 | 로그인 · 팀 만들기 · 초대 · 코드로 참여 (`auth/`) | **동작함** — 10/07 `main` 의 것을 v1.4 구조로 옮겼다. Firebase 로 바꿀 때 `FirestoreRepo` 안쪽만 고친다 |
| S-04 | 홈 — 내 프로젝트 목록 | 옛 H01 모양. 홈 스펙대로 다시 만든다 |
| S-16 | 알림함 (홈 우측 상단 종) | 아직 |
| S-17 | 프로젝트 설정 (▾ 메뉴) | 아직 |

**내 폴더**: `home/` · `auth/`  ·  **내 브랜치**: `feature/home-auth` (`Home` 에서 딴다)
팀장 정하기(H11)는 v1.3부터 **역할 탭(아이게림, S-05)** 이 맡는다.

## 지금 상태 (11/03)

- 로그인·팀 만들기·초대·코드로 참여와 다섯 탭 연결은 동작합니다. `FirestoreRepo`는 계약 메서드가 있는 **앱 메모리 가짜 저장소**이며 실제 Firebase 연동은 남았습니다.
- 홈은 옛 H01입니다. 내 할 일 클릭 → `delay/DelayRequestActivity.java` 연결은 있지만 내 프로젝트 목록(S-04)·알림함(S-16)·설정(S-17)은 남았습니다.
- 대화 1차·날짜 줄, 일정 S-06·S-07 1차(PR #1 병합), 역할·문서·기한 조정 최소 뼈대가 있습니다. S3에는 실제 저장소와 두 계정 교차 확인을 이어갑니다.

## 몸통(공통) 담당으로서

**아래는 나만 고친다.** 다른 사람이 필요하다고 하면 계약 문서와 함께 고쳐서 올린다.

- `model/` 의 데이터 클래스 **11개** (Message 포함)
- `data/` — `FirestoreRepo`(메서드 목록은 `docs/01_공통/저장소_계약.md`) · `RepoCallback` · `RepoException` · `Subscription` · `CurrentProject` · `Templates` · `DemoData`
- `MainActivity.java`(하단 탭 홈 · 대화 · 역할 · 문서 · 일정), `themes.xml`, `AndroidManifest.xml`
- `strings.xml` 의 몸통 줄(`app_name` `tab_` `login_` `create_` `invite_` `join_` `err_`). 홈 줄은 `home_` `notice_` `settings_`. 나머지는 각자 자기 접두사만 더한다
- Firestore 보안 규칙

색 · 스타일 · 치수(`colors.xml` `styles.xml` `dimens.xml`)와 `ui/` 는 **UI 담당 강상준**이다.

## 순서

1. **Firebase 연동** — 프로젝트 만들기 → 팀원 4명 Editor 초대 → `google-services.json` 공유 → `FirestoreRepo` 메서드 몸통을 하나씩 실제 Firestore 로 바꾼다. **메서드 이름과 매개변수는 바꾸지 않는다.** 바꿔도 화면 코드는 그대로 돈다
2. **S-04 홈** — `loadMyTeams` 로 카드 목록, 카드를 누르면 `CurrentProject.set()`. 빈 상태가 생기면 `MainActivity` 의 임시 분기(팀이 없으면 팀 만들기로)를 지운다
3. **S-16 알림함** — `loadMyNotices`, 읽음은 사람별(`readBy`), 기한 조정은 그 자리에서 `ackDelayRequest(notice.teamId, notice.refId)`
4. **S-17 설정** — 팀원과 초대 코드(복사 · 공유, 홈 스펙 F-53), 알림 끄기(SharedPreferences), 완료 표시, 나가기(`leaveTeam`)

## 주의할 점

- `ackDelayRequest`의 **실제 구현은 acks 를 더할 때 refId 가 이 요청인 지연요청 소식 문서의 필드(예: updatedAt)도 같은 배치로 고쳐 notices 구독이 깨어나게 한다**. 가짜 저장소의 `changed("notices:"+teamId)`와 같은 효과가 있어야 대화 카드의 확인 이름·숫자가 갱신됩니다 (계약 3.5).

- `users.teamIds` 와 `teams/{id}/members` 는 **반드시 함께** 고친다. 한쪽만 고치면 홈 목록이 틀어진다
- 저장소 오류는 `RepoException` 으로 넘기고, 화면은 `Ui.errorText(context, e)` 로 보여 준다
- 콜백은 늘 나중에 온다. 콜백 안에서 `isAdded()` 부터 확인한다 (홈 화면이 다른 탭의 본보기다)

## 완료 기준

- [ ] 새 계정으로 가입 → 팀 만들기 → 다른 계정으로 초대 코드 참여까지 **실제 Firestore** 로 된다
- [ ] 두 계정에서 같은 팀이 보인다 (마스터 D-5)
- [ ] 홈 스펙 확인 기준(A-1~)을 캡처로 확인했다
