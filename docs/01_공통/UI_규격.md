# UI 규격 — 화면을 만들 때 한 장만 보면 되는 문서

| | |
|---|---|
| 담당 | 강상준 (UI/UX) |
| 문서 판 | v1.1 |
| 고친 날 | 2026-10-27 |
| 누가 읽나 | 화면을 만드는 다섯 명 전부. 마스터 PRD 6.3~6.5를 **쓰는 법** 중심으로 풀어 쓴 것이다 |
| 원본 | 피그마 v2 https://www.figma.com/design/8EEz0TqfVLuclWlN1Dp4bB · `docs/03_참고/목업/해피프로젝트_v2목업_1~5_*.pdf` |

이 문서에 있는 이름은 전부 `app/src/main/res/values/` 와 `res/drawable/` 에 **이미 있다.** 화면에서는 이름만 부른다.
없는 색·크기·부품이 필요하면 **5절 방법으로 요청**한다. 직접 더하지 않는다 (AGENTS 4절).

---

## 1. 한눈에 — 모든 화면이 같은 틀

```
┌──────────────────────────────────┐
│ ● 프로젝트 이름 ▾        (Caption) │  ← 홈을 뺀 네 탭 공통. 점은 dot_primary 8dp
│ 화면 제목               (ScreenTitle) │  ← 위 줄과 6dp 간격
│                                  │  ← 제목과 첫 내용 사이 12dp
│ ┌ 카드 ───────────────────────┐ │
│ │ 흰 바탕 · 1dp 테두리 · 16dp 둥글게 │ │  ← @style/Card
│ └──────────────────────────────┘ │  ← 카드 사이 8dp (card_gap)
│ 섹션 제목               (Section)  │  ← 앞 내용과 20dp, 아래 카드와 8dp
│ ┌ 카드 ───────────────────────┐ │
│ └──────────────────────────────┘ │
│                                  │
│ 좌우 여백 16dp (screen_margin)       │
└──────────────────────────────────┘
```

> **맨 위 이름 줄의 ▾ 는 탭이 그리지 않는다.** 점 + `tvProjectName` 줄만 두면 몸통(`MainActivity`)이 이름 끝에 ▾(`ic_caret_down`)를 붙이고, 누르면 프로젝트 바꾸기 메뉴가 열린다(계약 5절, 11/03). 그 줄에 눌림을 직접 붙이지 않는다.

| 규칙 | 값 | 이름 |
|---|---|---|
| 좌우 여백 | 16dp | `@dimen/screen_margin` |
| 제목 ↔ 첫 내용 | 12dp | (숫자) |
| 섹션 제목 위 | 20dp | (숫자) |
| 섹션 제목 ↔ 아래 카드 | 8dp | `@dimen/card_gap` |
| 카드 사이 | 8dp | `@dimen/card_gap` |
| 카드 안쪽 | 16dp | `@dimen/card_padding` (Card 스타일에 들어 있음) |
| 카드 모서리 | 16dp | `@dimen/card_radius` |
| 한 줄 안에서 글과 버튼 사이 | 12dp | `@dimen/gap_inline` |
| 버튼 높이 | 48dp | `@dimen/button_height` (Button 스타일에 들어 있음) |
| 화면 맨 아래 고정 전체 폭 버튼 | 56dp | `@style/Button.Primary.Large` · `Button.Outline.Large` (글자 16sp). 카드 안에서는 쓰지 않는다 |
| 로그인처럼 가운데 정렬 한 장 화면의 좌우 여백 | 24dp | `@dimen/screen_margin_wide` — 이 경우만 |
| 아바타 | 36dp | `@dimen/avatar_size` |
| 하단 탭 | 80dp | `@dimen/bottom_nav_height` — 몸통이 쓴다 |

화면 루트에는 꼭 `android:fitsSystemWindows="true"` 와 `android:background="@color/bg"` 를 둔다 (AGENTS 9절).

---

## 2. 색 — 14개뿐이다

| 쓰는 곳 | 이름 | 값 |
|---|---|---|
| 주요 버튼 · 선택됨 · 강조 글자 · 내 말풍선 | `@color/primary` | #4B5CF2 |
| 눌린 상태 (드로어블 안에서만) | `@color/primary_dark` | #2F3BC2 |
| 강조 배경 — Tonal 버튼 · 안내 상자 · 시스템 알약 | `@color/primary_tint` | #F0F2FF |
| primary 위의 글자·아이콘 | `@color/on_primary` | #FFFFFF |
| 본문 글자 | `@color/ink` | #191B1F |
| 보조 글자 (이름 · 설명) | `@color/sub` | #5F6570 |
| 흐린 안내 · 라벨 · 빈 상태 · 힌트 | `@color/muted` | #9AA0AA |
| 화면 배경 | `@color/bg` | #F4F5FB |
| 카드 · 입력바 배경 | `@color/surface` | #FFFFFF |
| 카드 테두리 · 구분선 · 꺼진 버튼 | `@color/border` | #E6E8F0 |
| 끝남 · 완료 체크 | `@color/done` | #1E9E6A |
| 늦어짐 · 경고 · 나가기 | `@color/late` | #D93025 |
| 요청 · 높음 우선순위 점 | `@color/request` | #E8851A |
| 상태 태그와 경고 줄의 연한 바탕 | `@color/done_tint` · `late_tint` · `request_tint` | — |
| 아바타 (Member.color 가 비었을 때) | `@color/avatar_1~5` | Ui 가 고른다 |

**네 가지만 기억하면 된다.**

1. 강조는 `primary` 하나. 팀원마다 · 카드마다 색을 다르게 하지 않는다.
2. 상태색은 done · late · request 셋. **8dp 점, 태그 글자, 막대**에만 쓴다. 큰 면을 칠하지 않는다.
3. 카드 바탕은 흰색. 색 카드는 **경고 줄**(`bg_card_late`, 역할 > 업무량 "서연님이 평균보다 5시간 많아요")과 **안내 상자**(`primary_tint`, 역할 > 팀장 "팀장은 이런 걸 맡아요")뿐이다.
4. 아바타만 사람마다 다른 색이다. 그것도 `Ui.bindAvatar()` 가 정한다. 화면이 고르지 않는다.

레이아웃에 `#4B5CF2` 같은 색 코드를 쓰면 안 된다. 푸시 전에 `grep -rn "#" app/src/main/res/layout/` 가 비어야 한다.

---

## 3. 글자 — 여섯 단계

| 쓰임 | 스타일 | 크기 · 굵기 · 색 | 예 |
|---|---|---|---|
| 화면 제목 | `@style/Text.ScreenTitle` | 24sp bold ink | "대화", "역할", "내 프로젝트" |
| 섹션 제목 | `@style/Text.Section` | 16sp bold ink | "이번 주 마감", "확인해 주세요" |
| 카드 제목 | `@style/Text.CardTitle` | 15sp bold ink | 업무 이름, 프로젝트 이름 |
| 본문 | `@style/Text.Body` | 14sp regular ink | 설명문, 말풍선 |
| 보조 설명 | `@style/Text.Caption` | 12sp regular **sub** | "조사 · 약 2시간", 말풍선 이름 |
| 라벨 · 주석 | `@style/Text.Label` | 11sp regular **muted** | 입력칸 라벨, 시각 "오후 1:42", 안내 |

```xml
<!-- 맞다 -->
<TextView style="@style/Text.CardTitle" android:text="@string/..." />

<!-- 틀렸다 — 같은 모양을 세 줄로 다시 적고 있다. 나중에 바꿀 때 전부 놓친다 -->
<TextView android:textSize="@dimen/text_card_title" android:textStyle="bold" android:textColor="@color/ink" />
```

색만 바꾸고 싶으면 스타일을 쓴 뒤 `android:textColor` 만 덮는다. 크기는 덮지 않는다.

**예외 다섯 개** — 로그인 · 팀 만들기 · 참여 화면(박재현)과 말풍선에서만 쓴다. 새 화면은 위 여섯 단계 안에서 고른다.

| 이름 | 크기 | 어디 |
|---|---|---|
| `text_display` 28sp | 앱 이름 "해피프로젝트" | 로그인 |
| `text_heading_m` 22sp · `text_heading_s` 20sp | 뒤로 가기 화살표 · 보조 화면 제목 | 팀 만들기 · 참여 |
| `text_lead` 17sp | 큰 입력칸 글자 | 팀 이름 · 마감 |
| `text_note` 13sp | 작은 링크 글 | "초대 코드를 받았나요?" |
| 말풍선 본문 15sp regular | `@style/Text.Bubble` | 대화 — 글이 주인공이라 한 단계 키웠다 |

숫자가 큰 글(D-16, "12시간", "12개 중 5개 끝남") 은 `Text.ScreenTitle` 을 쓰고 색만 바꾼다 (D-day 는 primary, 지났으면 late).

사용자에게 보이지 않는 입력칸(참여 화면의 숨은 코드 칸, `text_hidden` 1sp · 투명 글자)은 이 표의 대상이 아니다.

**하단 탭** — `activity_main.xml` 의 BottomNavigationView 가 `@style/NavIndicator` 로 선택 알약(primary_tint 64×32)을 그리고 글자는 다섯 개 다 보인다. 테마는 `Theme.MaterialComponents.Light` 그대로다 (M3 로 바꾸면 모든 기본 부품 색이 바뀌어 위험해서, 알약만 M3 스타일을 빌려 왔다).

---

## 4. 부품 — 복사해서 쓰는 조각

### 4.1 카드

```xml
<LinearLayout style="@style/Card"
    android:layout_width="match_parent" android:layout_height="wrap_content"
    android:layout_marginBottom="@dimen/card_gap" android:orientation="vertical">
```

| 종류 | 배경 | 언제 |
|---|---|---|
| 보통 카드 | `@style/Card` (= `bg_card`) | 거의 전부 |
| 선택된 카드 | `bg_card_select` (`setSelected(true)` 면 흰 바탕 + primary 2dp 테두리) | 팀 만들기 템플릿, 투표에서 내 표, 홈 "보는 중", 문서 채우기 시트 |
| 요청 카드 | `bg_card_request` (primary 1.5dp 테두리) | 대화의 기한 조정 카드 |
| 경고 카드 | `bg_card_late` (late 테두리) | 업무량이 평균보다 많은 사람 |
| 점선 칸 | `bg_dashed` (primary) · `bg_dashed_muted` (회색) | NEW 업무 · 끌어다 놓을 자리 / 아직 빈 제출 칸 |

### 4.2 버튼


> **버튼 태그는 `androidx.appcompat.widget.AppCompatButton` 을 쓴다.** 앱 테마가 MaterialComponents 라서 그냥 `<Button>` 은 MaterialButton 으로 바뀌고, `android:background` 위에 primary 색을 덧칠한다. 그러면 `Button.Tonal` · `Button.Outline` 은 글자(primary)와 바탕이 같은 색이 되어 글자가 사라진다 (11/03 에뮬레이터에서 확인).

```xml
<androidx.appcompat.widget.AppCompatButton style="@style/Button.Primary" android:layout_width="match_parent"
    android:layout_height="wrap_content" android:text="@string/..." />
```

| 종류 | 언제 | 예 |
|---|---|---|
| `Button.Primary` | 화면에서 **가장 중요한 한 번** | 만들기, 보내기, 저장하기, 괜찮아요 |
| `Button.Tonal` | 두 번째 행동 · 반복되는 행동 | 가져가기, 대화로, 새로운 프로젝트 생성 |
| `Button.Outline` | 취소 · 되돌리기 · 다시 시도 · 투표 | 다시 시도, 투표, 초대 코드로 참여 |

- 한 화면에 Primary 는 **하나**다. 둘이 보이면 하나를 Tonal 로 내린다.
- 글자는 동사로 쓴다. "확인" 이 아니라 "보내기" (마스터 6.2).
- 못 누를 때는 `setEnabled(false)` 만 부른다. 회색으로 바뀌는 것은 드로어블이 한다.
- 높이는 스타일의 48dp 를 그대로 둔다. `layout_height` 에 54dp 같은 값을 적지 않는다. 더 큰 버튼이 필요하면 `Button.Primary.Large` (56dp) 하나뿐이다.
- 전체 폭 버튼은 화면 **맨 아래**에 고정하고 위 내용은 스크롤한다 (회의 시간 맞추기 · 업무 만들기 시트).

### 4.3 상태 태그 · 점

```xml
<TextView style="@style/Tag.Late" android:text="@string/tag_late" />   <!-- 늦어짐 -->
```

| 뜻 | 태그 | 점 (8dp) |
|---|---|---|
| 끝남 · 확정 | `Tag.Done` | `dot_status` + `backgroundTint=@color/done` |
| 진행 · 팀장 · 보는 중 · NEW | `Tag.Primary` | `dot_primary` |
| 늦어짐 | `Tag.Late` | tint late |
| 요청 · 높음 | `Tag.Request` | tint request |
| 대기 · 보통 | `Tag.Muted` | tint muted |

### 4.4 고르기 — 칩 · 세그먼트

| 부품 | 언제 | 쓰는 법 |
|---|---|---|
| `@style/Chip` | 여러 개 중 하나 (사유, 단계, 우선순위) | `setSelected(true)` 면 primary 테두리 + 글자 |
| `bg_segment` + `bg_segment_item` | 탭 안의 탭 (역할 > 나누기 · 업무량 · 진행 · 팀장) | 선택된 칸에 "✓ 이름" |

### 4.5 아바타

```java
Ui.bindAvatar(holder.tvAvatar, member.name, member.color);   // 레이아웃에 36dp TextView 를 둔 경우
TextView a = Ui.avatar(context, name, color, 28);            // 코드에서 바로 만들 때 (작은 겹침 아바타)
```

레이아웃의 아바타 TextView 는 `layout_width/height=@dimen/avatar_size`, `gravity=center`, `textColor=@color/on_primary`, `textStyle=bold`, `textSize=@dimen/text_body` 로 둔다. 배경은 Ui 가 칠한다.

### 4.6 네 가지 상태 (마스터 6.1)

모든 목록 화면은 이 네 뷰를 같은 FrameLayout 안에 둔다. 대화 탭 `fragment_chat.xml` 48~121줄이 본보기다.

| id | 무엇 | 글 |
|---|---|---|
| `rv...` | 목록 | — |
| `progress...` | ProgressBar, 가운데 | — |
| `boxEmpty` | 세로 LinearLayout, 가운데, padding 32dp | 제목 `Text.CardTitle` + 안내 `Text.Caption`. **다음에 할 일**을 적는다 |
| `boxError` | 세로 LinearLayout, 가운데 | `Text.Body` "…을 불러오지 못했어요" + `Button.Outline` "다시 시도" |

빈 상태 글 예: "아직 맡은 업무가 없어요 / 주인 없는 업무에서 하나 가져가 보세요". "데이터가 없습니다" 는 쓰지 않는다.

### 4.7 입력칸

| 종류 | 배경 | 모양 |
|---|---|---|
| 라벨 있는 칸 (로그인 · 팀 이름) | `bg_input` | 위에 `Text.Label` 라벨, 아래 EditText `background=@null` |
| 대화 입력바 | `bg_chat_input` + `bg_send` | 둥근 칸 + 48dp 동그란 보내기 |
| 여섯 자리 코드 | `bg_code_box` / `bg_code_box_on` | 칸 여섯 개 |

힌트 색은 `@color/muted`, `importantForAutofill="no"` 를 둔다.

---

## 5. 없는 게 필요할 때

1. 단톡에 한 줄로 올린다: **"UI 요청 — 〈화면〉에 〈무엇〉이 필요해요. 이유: 〈한 줄〉"**
   예) "UI 요청 — 일정 탭 격자에 겹침 5단계 색이 필요해요. 이유: when2meet 처럼 진해져야 해서"
2. 강상준이 `colors.xml · dimens.xml · styles.xml · drawable/` 에 **더하고**(바꾸지 않고) 이 문서에 적어 커밋한다. 보통 당일.
3. 그 전까지는 가장 가까운 기존 이름으로 만들어 둔다. 나중에 이름만 바꾸면 되게.

기존 이름을 **바꾸거나 지우는 일은 없다.** 다른 화면이 같이 깨진다 (마스터 6.5).

---

## 6. 푸시 전 체크 — 30초

- [ ] `grep -rn "#" app/src/main/res/layout/<내 파일>` 결과가 없다 (색 코드 직접 쓴 곳 없음)
- [ ] `grep -n "sp\"" <내 파일>` 결과가 없다 (글자 크기 숫자 직접 쓴 곳 없음)
- [ ] 제목은 `Text.ScreenTitle`, 섹션은 `Text.Section`, 카드 제목은 `Text.CardTitle` 이다
- [ ] 카드는 `@style/Card`, 버튼은 `Button.Primary/Tonal/Outline` 중 하나다
- [ ] 화면에 Primary 버튼이 하나다
- [ ] 좌우 여백이 `@dimen/screen_margin` 이다
- [ ] 보이는 글이 전부 `strings.xml` 에 있고 높임말로 짧다 ("저장했어요")
- [ ] 빈 상태 · 오류 상태가 있고, 빈 상태 글이 다음 할 일을 알려 준다
- [ ] 에뮬레이터 캡처를 목업 PDF 옆에 놓고 비교했다

---

## 7. 고친 기록

| 판 | 날짜 | 무엇을 | 누가 |
|---|---|---|---|
| v1.2 | 2026-11-03 | 맨 위 이름 줄의 ▾ 와 프로젝트 바꾸기 메뉴는 몸통이 붙인다는 안내 추가(1절), `ic_caret_down` | 강상준 (AI 보조) |
| v1.1 | 2026-10-27 | 검토 문서의 열린 결정 5개를 정함 — ① 선택 카드는 흰 바탕 + primary 2dp 테두리 ② 요청 카드 1.5dp 예외 ③ `Button.*.Large` 56dp 는 하단 고정 전체 폭만 ④ 하단 탭 알약은 `NavIndicator` 스타일로, 테마는 M2 Light 유지 ⑤ `screen_margin_wide` 24dp 는 가운데 정렬 한 장 화면만. `Text.Bubble` · `bubble_max_width` · `bg_pill_date` 추가 | 강상준 (AI 보조) |
| v1.0 | 2026-10-27 | 처음 씀 — 마스터 6.3~6.5 와 `res/values` 실제 값을 쓰는 법 중심으로 정리. 간격 표, 버튼 셋 쓰임, 네 가지 상태 본보기, 요청 절차, 푸시 전 체크 | 강상준 (AI 보조) |
