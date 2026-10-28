# 이슬롬벡 — 문서 탭 (제출판)

> **이 폴더가 내 것의 전부다.** `README.md`(이 파일) = 할 일 · 순서 · 완료 기준. 옆의 스펙 파일 = 화면이 정확히 어떻게 동작하나(요구사항 번호 F-, 확인 기준 A-). 둘이 다르면 **스펙이 맞다.**
> 이번 스프린트에서 할 일은 `docs/00_시작/스프린트.md`, AI에게 시키는 법은 `docs/00_시작/AI에게_시키는_법.md`.


> **v1.4 (2026-10-25)** — 정본은 `docs/02_담당/이슬롬벡/문서.md` 입니다. 이 지시서와 다르면 스펙을 따르세요.
> **AI에게 시킬 때**: `docs/00_시작/AI에게_시키는_법.md` 2절의 첫 문장을 붙여넣은 뒤, 마스터 PRD · 저장소 계약 · 문서 스펙 · `AGENTS.md` 를 첨부하세요.

## 내가 만드는 것

| 화면 | 이름 | 하는 일 |
|---|---|---|
| S-11 | 문서 — 제출판 | 위쪽 **미배치 줄** + 단계별 칸(3열 같은 너비), 빈 칸 · 채운 칸 구분, 칸 채우기 시트(1차는 링크), 새 단계 만들기 |
| S-12 | 칸 추천 | 다른 앱에서 [공유] → 해피프로젝트로 들어올 때 들어갈 칸 제안 |

**내 폴더**: `doc/`  ·  **내 브랜치**: `feature/doc` (`Home` 에서 딴다)

## 이 탭이 하는 일

설문에서 **"하나만 만든다면" 공동 1위(32%)** 였던 기능입니다. 카톡·드라이브에 흩어진 자료를 **단계별 제출판 한 곳**에 모읍니다.

## 저장소가 대신 해 주는 일 (계약 v1.4)

| 이렇게 부르면 | 저장소가 함께 하는 일 |
|---|---|
| (역할 탭의) `createTask` | 빈 칸이 phase `""`(미배치)로 생긴다. 칸의 `taskId` 로 업무와 이어진다 — 빈 칸의 D-day 는 그 업무의 기한 |
| `saveSlotLink` | 채운 사람(`assigneeUid`) · 채운 때(`filledAt`)를 쓰고 대화 탭에 "〈이름〉님이 〈칸〉을/를 올렸어요" 소식을 남긴다 |
| `clearSlotLink` | 링크 · 채운 사람 · 채운 때를 함께 비운다 |

## 핵심 구현

**다른 앱에서 공유받기** — `AndroidManifest.xml` 에 등록해야 공유 목록에 뜹니다 (매니페스트는 박재현에게 부탁).

```xml
<activity android:name=".doc.ShareReceiveActivity" android:exported="true">
    <intent-filter>
        <action android:name="android.intent.action.SEND" />
        <category android:name="android.intent.category.DEFAULT" />
        <data android:mimeType="text/plain" />
    </intent-filter>
</activity>
```

**실기기 없이 테스트하는 법** — `adb shell input text` 처럼 한글이 깨질 수 있어 **영문 링크**로 보냅니다.

```bash
adb shell am start -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "https://www.notion.so/persona-draft"
```

**칸 추천** — 1차는 **AI 없이 키워드 규칙**입니다. 예: 링크나 제목에 "경쟁사"가 있으면 "경쟁사 분석" 칸.

## 주의할 점

- **1차는 파일 업로드가 아니라 "링크 붙여넣기"입니다.** Cloud Storage 가 2026년 2월부터 무료에서 빠졌습니다
- 제출판은 **빈 칸이 한눈에 보이는 게 목적**입니다. 빈 칸은 `@drawable/bg_dashed_muted`, 들어갈 자리는 `bg_dashed` (마스터 6.5)
- 칸 너비는 모두 같습니다(3열). 예전 "키보드형 · 최종 보고서 8칸"은 v2 목업에서 없어졌습니다

## 완료 기준

- [ ] 역할 탭에서 업무를 만들면 미배치 줄에 칸이 생기고, 길게 눌러 단계에 배치할 수 있다
- [ ] 칸에 링크를 넣으면 대화 탭에 소식이 뜬다
- [ ] `adb` 공유 명령을 실행하면 공유 목록에 해피프로젝트가 뜨고, 받은 링크가 칸에 저장된다
- [ ] 문서 스펙 확인 기준(A-1~)을 캡처로 확인했다
