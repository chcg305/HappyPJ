# 번역 용어집 및 검토 메모

| 원문 | de | ru | kk | mn | uz | ne | my |
|---|---|---|---|---|---|---|---|
| 홈 | Start | Главная | Басты бет | Нүүр | Bosh sahifa | गृह | ပင်မ |
| 대화 | Chat | Чат | Чат | Чат | Chat | च्याट | စကားပြော |
| 할당 | Zuweisung | Назначения | Тағайындау | Хуваарилалт | Taqsimlash | जिम्मेवारी | တာဝန်ခွဲဝေမှု |
| 문서 | Dokumente | Документы | Құжаттар | Баримт бичиг | Hujjatlar | कागजात | စာရွက်စာတမ်းများ |
| 일정 | Kalender | Расписание | Кесте | Хуваарь | Jadval | समयतालिका | အချိန်ဇယား |
| 크레딧 | Beiträge | Вклад | Үлес | Хувь нэмэр | Hissa | योगदान | ပါဝင်ကူညီမှု |
| 팀장 | Teamleiter | Руководитель | Топ жетекшісі | Багийн ахлагч | Jamoa rahbari | टोली प्रमुख | အဖွဲ့ခေါင်းဆောင် |
| 팀원 | Teammitglied | Участник | Топ мүшесі | Багийн гишүүн | Jamoa aʼzosi | टोली सदस्य | အဖွဲ့ဝင် |
| 업무 | Aufgabe | Задача | Тапсырма | Даалгавар | Vazifa | कार्य | လုပ်ငန်း |
| 프로젝트 | Projekt | Проект | Жоба | Төсөл | Loyiha | परियोजना | ပရောဂျက် |

문장 안에서는 각 언어의 격·복수형 등 문법적 활용을 허용합니다. 앱 이름은 모두 `Happy Project`입니다.

## 파일과 검사

- `values-de`, `values-ru`, `values-kk`, `values-mn`, `values-uz`, `values-ne`, `values-my`에 각각 `strings.xml` 596개, `strings_delay.xml` 35개, `strings_doc.xml` 72개를 저장했습니다. 언어당 703개, 전체 4,921개입니다.
- `schedule_day_header_date`는 `translatable="false"`이므로 제외했습니다.
- `python3 tools/check_strings.py`: XML 파싱, 키·개수·순서, 중복, 자리표시자별 출현 횟수, 줄바꿈, 주요 기호·이모지, 따옴표 이스케이프 검사 모두 통과했습니다.
- 13개 날짜·시간 키 × 7개 언어의 91개 패턴을 Java `SimpleDateFormat` 생성 및 날짜 포맷 호출로 검증했습니다.
- Gradle 빌드와 앱 실행은 하지 않았습니다. git 커밋·푸시·브랜치 변경도 하지 않았습니다. `dropbox_config.xml`은 열거나 수정하지 않았습니다.

## 원문 유지 키

| 키 | 이유 |
|---|---|
| `schedule_poll_title_default` | `schedule/ScheduleFragment.java:319`에서 `getString()` 결과를 `createPoll()`에 전달하여 회의 제목으로 저장합니다. |
| `delay_reason_exam` | `DelayRequestActivity.java:209–213`에서 표시 문구를 비교·선택하고 `:262`에서 `req.reason`에 저장합니다. |
| `delay_reason_job` | 위와 동일합니다. |
| `delay_reason_personal` | 위와 동일합니다. |
| `delay_reason_wait` | 위와 동일합니다. |

- 범위(`delay_scope_*`)는 저장값이 한국어 상수로 별도 지정되므로 표시 문구를 번역했습니다.
- 우선순위는 `PRIORITY_VALUES`와 표시용 `PRIORITY_LABELS`가 분리되어 있고, 난이도는 정수로 저장하므로 표시 문구를 번역했습니다.

## 검토 한계

- 한국어 원문의 뜻을 정리한 영어 중간문과 자동 번역 초안을 사용하고, 버튼·수식·승인 안내·잔존 영어 등을 보정했습니다. 원어민의 전수 검수는 하지 않았습니다.
- 특히 카자흐어·몽골어·우즈베크어·네팔어·미얀마어의 긴 설명, 격변화와 정중한 문체는 추가 원어민 검토가 필요합니다. 독일어·러시아어도 화면 길이와 문맥 검토가 필요합니다.
- 우즈베크어는 라틴 문자, 카자흐어·몽골어는 키릴 문자, 미얀마어는 유니코드로 작성했습니다.
- `Ui.formatKo()`, `ChatAdapter`, `ScheduleRowAdapter` 등에 한국어 Locale이 고정되어 있습니다. 번역 패턴이 유효해도 `E`/`EEEE` 요일은 한국어로 나올 수 있습니다. Java 코드는 작업 범위 밖이라 변경하지 않았습니다.
- 저장소의 상태·역할·템플릿 이름 및 코드 내부 한국어 상수도 이번 리소스 번역만으로 현지화되지는 않습니다.
- 한국어 조사 전용 `role_josa_i`, `role_josa_ga`는 다른 언어에 필요하지 않아 빈 문자열로 두고 문장 형식에서 처리했습니다.
- 앱을 실행하지 않았으므로 화면 잘림·글꼴·미얀마어 조합문자 렌더링은 확인하지 않았습니다.
