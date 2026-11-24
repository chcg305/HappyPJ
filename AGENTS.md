# AGENTS.md — AI 에이전트에게 주는 규칙

이 파일은 사람이 아니라 **AI에게 주는 작업 규칙**이다.
Claude Code, Cursor, Copilot은 저장소를 열 때 이 파일을 먼저 읽는다.
ChatGPT나 Gemini 웹을 쓴다면 이 파일 내용을 대화 맨 앞에 붙여 넣는다.

---

## 1. 이 저장소가 무엇인가

국민대 모바일프로그래밍 2팀의 팀플 관리 안드로이드 앱이다.
다섯 명이 각자 한 화면씩 맡아 동시에 개발한다.

**로그인 · 팀 만들기 · 초대 · 코드로 참여 · 대화 탭은 동작한다.** 일정 S-06·S-07은 1차 완료(PR #1 병합)했고, 11/04 일정 탭에 프로젝트 일정 카드 · 7칸 날짜 줄 · 다음 마감을 더했다. 대화 날짜 줄도 있다.
역할 나누기·업무 만들기는 **1차 완료**(아이게림)다. 문서 제출판·링크 채우기, 기한 조정 요청과 홈 내 할 일 클릭 연결은 **최소 뼈대**다.
홈은 **내 프로젝트 목록(S-04 1차)** 이고, 네 탭 맨 위 프로젝트 이름 줄의 ▾ 로 프로젝트를 바꾼다(11/03). 역할 업무량·진행·팀장, 홈 알림함·설정은 아직이다.
저장소(`data/FirestoreRepo`)는 아직 **앱 메모리 가짜**지만 계약 메서드가 전부 있고 모든 탭이 같은 데이터를 본다.
하단 탭 순서는 **홈 · 대화 · 역할 · 문서 · 일정**이다 (마스터 v1.3).

데모 계정 `demo@happy.kr` / `happy1234` 로 로그인하면 목업과 같은 팀(5명)이 들어 있다.

---

## 2. 작업을 시작하기 전에 읽을 것

순서대로 읽는다.

| 순서 | 파일 | 무엇을 알 수 있나 |
|---|---|---|
| 1 | `docs/01_공통/마스터_PRD.md` | 왜 만드나, 전체 화면, 공통 규칙, 안 만드는 것 |
| 2 | `docs/01_공통/저장소_계약.md` | 화면이 부를 수 있는 저장소 메서드 전부. **여기 없는 메서드는 만들지 않는다** |
| 3 | `docs/02_담당/<담당자>/<내 모듈>.md` | 내가 만들 화면이 정확히 어떻게 동작하나 |
| 4 | 이 파일 (`AGENTS.md`) | AI가 지킬 규칙 |

**지시가 마스터 PRD와 다르면 PRD를 따른다.** 다르다는 사실을 사람에게 먼저 알린다.

---

## 3. 기술 제약

아래는 **바꾸면 안 된다.** 수업에서 정한 설정이고, 바꾸면 다른 팀원 환경에서 빌드가 깨진다.

| 항목 | 값 |
|---|---|
| 언어 | Java 17 |
| 빌드 스크립트 | Groovy DSL (`build.gradle`) |
| compileSdk / targetSdk | 36 |
| minSdk | 24 |
| UI | XML 레이아웃 |
| 저장소 | Firebase Cloud Firestore |
| 인증 | Firebase Authentication (이메일·비밀번호) |

**쓰지 않는 것**

- Kotlin — 수업이 Java다
- Jetpack Compose — 수업이 XML 레이아웃이다
- ViewModel, LiveData, Hilt, Dagger, RxJava, Coroutines — 수업 범위 밖이다
- Room — Firestore를 직접 쓴다
- Firebase Cloud Storage — 2026-02부터 무료에서 빠졌다
- Cloud Functions — 결제 필요, 수업 범위 밖
- FCM 푸시 — 서버 키 필요. 앱 안 알림함으로 대체

**새 라이브러리를 `app/build.gradle`에 더하지 않는다.**
꼭 필요하면 더하지 말고 사람에게 물어본다.

---

## 4. 해도 되는 것과 안 되는 것

### 해도 되는 것

- 내가 맡은 `<모듈>/` 안의 파일을 만들고 고치기
- 내 모듈의 레이아웃 `res/layout/fragment_<모듈>.xml` 고치기
- 내 모듈용 `item_*.xml` 만들기

### 묻고 나서 하는 것

아래는 모든 팀원에게 영향이 간다. **먼저 사람에게 말하고 동의를 받는다.**

- `model/`의 모델에 필드 더하기 — 박재현
- `data/FirestoreRepo.java`에 메서드 더하기 — 박재현 (계약 문서도 함께 고친다)
- `res/values/colors.xml · dimens.xml · styles.xml`에 색 · 치수 · 스타일 더하기, `ui/` 부품 더하기 — **UI 담당 강상준**
- `AndroidManifest.xml`에 화면 더하기
- 공유 레이아웃(`item_task_row.xml` 등) 고치기

### 하면 안 되는 것

- 다른 사람의 모듈 폴더 건드리기
- `MainActivity.java` · `auth/` 고치기 (몸통 담당 것이다)
- 화면에 색 코드(`#4B5CF2`)나 글자 크기(`15sp`)를 직접 쓰기 — `@color/*`, `@style/Text.*`, `@dimen/*` 를 쓴다 (마스터 6.5)
- 요청하지 않은 리팩터링 — 이름 바꾸기, 파일 옮기기, 포맷 전체 고치기
- 인터페이스의 메서드 이름이나 매개변수를 스펙 없이 바꾸기
- 테스트를 지우거나 주석 처리해서 통과시키기
- 동작하지 않는데 "완료"라고 보고하기

---

## 5. 코드 쓰는 방식

### 구조

```
<모듈>/
  <모듈>Fragment.java          화면. Firestore를 직접 부르지 않는다
  <모듈>Adapter.java           목록이 필요하면
  (필요한 추가 파일)
```

**화면은 `data/FirestoreRepo`의 메서드만 부른다.** Firestore를 직접 열지 않는다.

```java
// 맞다
FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
    @Override public void onResult(List<Task> tasks) { adapter.setItems(tasks); }
    @Override public void onError(Exception e)       { showError(e); }
});

// 틀렸다 — 화면에서 Firestore를 직접 쓰고 있다
db.collection("teams").document(teamId).collection("tasks").get()...
```

### 이름

| 대상 | 방식 | 예 |
|---|---|---|
| 클래스 | 파스칼 | `ScheduleFragment` |
| 메서드, 변수 | 캐멀 | `confirmedMeeting`, `teamId` |
| 상수 | 대문자와 밑줄 | `MAX_HOURS` |
| 레이아웃 파일 | 소문자와 밑줄 | `fragment_schedule.xml` |
| 뷰 id | 캐멀 | `@+id/btnConfirm`, `@+id/tvBest` |

뷰 id 앞에 타입을 붙인다. `btn` 버튼, `tv` 글씨, `et` 입력칸, `iv` 이미지, `rv` 목록, `ll`/`cl` 레이아웃.

### 주석

- **무엇을 하는지가 아니라 왜 그렇게 했는지**를 적는다
- 한국어로 쓴다
- 아직 안 만든 자리는 `// TODO(일정 담당) ...` 처럼 누가 할 일인지 적는다

```java
// 좋다 — 왜인지 알 수 있다
// 겹치는 칸이 여럿이면 요일이 빠른 것을 고른다 (스펙 F-07)

// 나쁘다 — 코드를 읽으면 아는 내용이다
// slots를 반복한다
```

### 글자

- 사용자에게 보이는 글은 **한국어 높임말로 짧게** 쓴다
- 사용자를 탓하지 않는다
- 마스터 PRD 6.2의 말투 규칙을 따른다
- 하드코딩 금지. `strings.xml`에 넣는다

---

## 6. 일하는 순서

1. **읽는다** — 마스터 PRD와 내 모듈 스펙. 특히 "하지 않는 일"과 "틀어지는 경우"
2. **확인한다** — 스펙에 없는 것이 나오면 멈추고 사람에게 묻는다. 추측으로 메우지 않는다
3. **만든다** — 한 번에 한 가지씩. 요구사항 번호(F-01)를 주석에 달아 두면 나중에 맞춰 보기 쉽다
4. **빌드한다** — `./gradlew assembleDebug`
5. **돌려 본다** — 아래 7절
6. **맞춰 본다** — 스펙의 확인 기준(A-1, A-2 …)을 하나씩 O / X로 매긴다
7. **보고한다** — 아래 8절

---

## 7. 돌려서 확인하는 법

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.kookmin.happyproject/.MainActivity
adb exec-out screencap -p > 화면.png
```

계정을 바꾸거나 처음부터 보려면

```bash
adb shell pm clear com.kookmin.happyproject
```

앱이 죽었는지 보려면

```bash
adb logcat -d | grep FATAL
```

**빌드만 되고 끝내지 않는다.** 화면을 띄워 눈으로 보고, 캡처를 남긴다.
`adb`를 쓸 수 없는 환경이면 **"실행하지 못했고 코드를 읽어 추적한 결과"라고 밝힌다.**
실행하지 않은 결과를 실행한 것처럼 말하지 않는다.

---

## 8. 보고하는 방식

작업을 마치면 아래를 적는다.

```
했다
  - 〈무엇을 만들었나〉
  - 고친 파일 : 〈목록〉

확인 기준
  A-1  O
  A-2  O
  A-3  X  — 〈왜 안 됐나〉

안 한 것
  - 〈스펙에 있는데 못 한 것과 이유〉

막힌 것
  - 〈사람이 정해 줘야 하는 것〉
```

**못 한 것을 못 했다고 적는다.** 다 됐다고 적고 안 되는 것이 가장 나쁘다.

---

## 9. 자주 틀리는 곳

이 저장소에서 실제로 겪은 것들이다.

| 함정 | 어떻게 피하나 |
|---|---|
| targetSdk 36은 화면을 시스템 바 아래까지 늘린다 | 루트에 `android:fitsSystemWindows="true"` |
| `adb shell input text`는 한글이 안 들어간다 | 자동 테스트 입력은 영문으로 |
| 콜백이 null을 돌려주면 화면이 죽는다 | 빈 목록을 돌려준다 |
| Firestore `toObject()`에 기본 생성자가 없으면 예외 | 모든 모델에 `public ClassName() {}` |
| 리스너를 해제하지 않으면 화면이 죽은 뒤에도 콜백이 온다 | `listen…` 이 돌려준 `Subscription` 을 `onStop()`에서 `remove()` |
| `google-services.json`이 없으면 빌드 실패 | 더미 콜백으로 개발. json 없이 빌드되게 설정돼 있음 |
| 가짜 저장소인데도 콜백이 바로 안 온다 | 일부러 메인 스레드에 **나중에** 보낸다. 실제 Firestore와 같게 하려는 것. 콜백 안에서 `isAdded()` 를 확인한다 |
| 앱을 끄면 만든 팀 · 메시지가 사라진다 | 가짜 저장소라서 그렇다. 데모 계정의 샘플은 켤 때마다 다시 생긴다 |
| 탭이 "프로젝트를 찾지 못했어요"를 띄운다 | 팀 ID는 `CurrentProject.get(context)` 로 얻는다. 직접 만든 ID를 쓰지 않는다 |
| 버튼 글자가 안 보이고 파란 덩어리만 보인다 | 테마가 MaterialComponents 라 `<Button>` 이 MaterialButton 으로 바뀌어 바탕을 primary 로 덧칠한다. `<androidx.appcompat.widget.AppCompatButton>` 을 쓴다 (UI 규격) |
| `ScrollView` 안의 `RecyclerView` 가 첫 화면에 들어가는 줄 수만큼만 그려지고 더 내려가지 않는다 | 안드로이드 6.0 부터 기본 `ScrollView` 가 목록에 화면 높이를 알려 줘서 생긴다. 바깥을 `androidx.core.widget.NestedScrollView` 로 쓴다 (홈 · 일정 · 회의 투표 · 역할이 이렇게 돼 있다) |
| 탭 맨 위 이름 줄에 ▾ 가 두 개 생기거나, 직접 붙인 눌림이 안 먹는다 | 몸통(`MainActivity`)이 `tvProjectName` 이 있는 화면마다 ▾ 와 프로젝트 바꾸기 메뉴를 붙인다. 이름 줄(점 + `tvProjectName`)은 그대로 두고 ▾ 나 눌림을 직접 더하지 않는다 (계약 5절) |
| 에뮬레이터가 "not enough disk space"로 안 켜진다 | 맥 디스크 여유가 수 GB 필요하다. 공간을 비우고 다시 켠다 |
| 프로젝트가 없는 사람이 탭을 누르거나 로그아웃 직후에 앱이 꺼진다 | 그때는 팀 ID · 내 ID 가 빈 글자다. 빈 글자로 Firestore 문서 경로를 만들면 그 자리에서 예외가 난다. 화면은 팀 ID 가 비면 저장소를 부르지 말고 안내만 보인다(다른 탭과 같이). 저장소(`RealBackend`)에서 문서 경로를 만들 때는 `docId(...)` 로 감싼다 (11/24) |
| 화면 제목이 상태 표시줄(시계) 밑에 겹친다 | 루트에 `fitsSystemWindows` 가 있어도 `setContentView` 를 `onCreate` 뒤에 늦게 부르면 여백이 전달되지 않는다. 바로 뒤에 `getWindow().getDecorView().requestApplyInsets()` 를 부른다 (`ShareReceiveActivity`, 11/24) |
| 가로로 돌렸을 때 화면이 이상하다 | 화면은 전부 세로 고정이다(`AndroidManifest.xml`). 새 액티비티를 더하면 `android:screenOrientation="portrait"` 를 같이 넣는다 |

---

## 10. 사람에게 물어야 할 때

아래 상황에서는 **멈추고 묻는다.** 추측해서 진행하지 않는다.

- 스펙에 없는 경우가 나왔다 (예: 값이 같을 때 무엇을 고르나)
- 스펙과 피그마가 서로 다르다
- 스펙대로 하면 다른 모듈이 깨진다
- 공통 파일(`model/`, `data/`, `MainActivity`, `colors.xml`)을 고쳐야 할 것 같다
- 새 라이브러리가 필요하다
- 수업에서 안 배운 기술을 써야 풀린다
