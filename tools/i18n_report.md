# 문자열 번역 검토

## 용어집
|한국어|영어|일본어|중국어 간체|베트남어|인도네시아어|스페인어|이탈리아어|
|---|---|---|---|---|---|---|---|
|홈|Home|ホーム|首页|Trang chủ|Beranda|Inicio|Home|
|대화|Chat|チャット|聊天|Trò chuyện|Obrolan|Chat|Chat|
|할당|Assignments|割り当て|分配|Phân công|Penugasan|Asignaciones|Assegnazioni|
|문서|Documents|ドキュメント|文档|Tài liệu|Dokumen|Documentos|Documenti|
|일정|Schedule|予定|日程|Lịch|Jadwal|Calendario|Calendario|
|크레딧|Credits|貢献度|贡献|Đóng góp|Kontribusi|Contribuciones|Contributi|
|팀장|Team leader|チームリーダー|组长|Trưởng nhóm|Ketua tim|Líder del equipo|Responsabile del team|
|팀원|Team member|チームメンバー|组员|Thành viên|Anggota tim|Miembro del equipo|Membro del team|
|업무|Task|タスク|任务|Công việc|Tugas|Tarea|Attività|
|단계|Phase|段階|阶段|Giai đoạn|Tahap|Fase|Fase|

## 원문 유지
- `schedule_poll_title_default`: ScheduleFragment의 createPoll 인자로 전달되어 회의 제목으로 저장됨.
- `delay_reason_exam`, `delay_reason_job`, `delay_reason_personal`, `delay_reason_wait`: DelayRequestActivity.bindReasonChips가 TextView.getText()를 선택·비교하고 요청의 reason으로 저장함.
- 우선순위·난이도는 CreateTaskSheet에서 저장 값 배열과 표시 리소스가 분리되어 번역함. 알림 범위도 한국어 상수로 저장하고 표시 리소스는 별도라 번역함.

## 코드에 남는 제약
- Ui.formatKo, ChatAdapter, ScheduleRowAdapter는 Locale.KOREAN 고정. 월은 숫자 패턴을 사용했으며, 요일(E/EEEE)과 영어의 오전/오후(a)는 한국어가 남을 수 있음.
- 회의 요일은 한국어 slotKey에서 전달됨. Firestore에 저장된 상태·단계·역할·소식 본문도 리소스 번역만으로 바뀌지 않음.
- 한국어 조사 리소스 role_josa_i/role_josa_ga는 번역에서 빈 문자열로 처리하여 문장 조합 시 한국어 조사가 끼지 않게 함.
- join_text7의 성적 사용 안내는 최신 PRD의 크레딧 설명과 충돌하지만 원문 의미를 유지함. 원문 정책 문구 정리는 별도 작업 필요.
- 원어민 검수 및 화면 길이 검증은 하지 않음. 특히 베트남어·인도네시아어와 크레딧/기여도 용어는 제품 문맥의 원어민 검수 권장.
- 사용자 지시에 따라 Gradle 빌드·앱 실행·git add/commit/push/브랜치 변경 없음. dropbox_config.xml 열람 없음.

## 저장 파일 및 검사 결과

- `app/src/main/res/values-{en,ja,zh-rCN,vi,in,es,it}/`의 `strings.xml`(596개), `strings_delay.xml`(35개), `strings_doc.xml`(72개): 21개 파일, 언어별 703개, 합계 4,921개.
- `schedule_day_header_date` 1개는 `translatable="false"`이므로 제외.
- 언어별 파일 저장 직후 기존 `check_strings.py`의 `check()`로 검사. XML 파싱, 키·개수·순서, 중복, 자리표시자의 종류와 출현 횟수, 줄바꿈, 주요 기호·이모지, 따옴표 이스케이프 모두 오류 0개.
- 날짜·시간 패턴 13개 × 7개 언어 = 91개를 Java SimpleDateFormat 생성 및 실제 날짜 포맷으로 검증: 오류 0개. Android 앱 실행 검증은 하지 않음.
- 원문 유지 대상 5개 키의 원문 일치 및 나머지 문자열의 한국어 잔존 검사: 오류 0개.
- 구분자 원문의 바깥 큰따옴표는 Android의 공백 보존 문법이므로, 번역 파일에서는 공백을 `\u0020`으로 보존함. 실제 문장 속 따옴표는 이스케이프함.
- 작업 중 다른 언어 담당의 `tools/check_strings.py` 변경을 확인하여 그 버전을 그대로 사용함. CLI 기본 언어 목록이 다른 언어들이므로 이번 7개 언어 재검사는 아래처럼 기존 함수를 호출함.

```bash
PYTHONDONTWRITEBYTECODE=1 python3 - <<'CHECK'
import sys
sys.path.insert(0, 'tools')
from check_strings import check
sys.exit(bool(sum(check(x) for x in ('en', 'ja', 'zh-rCN', 'vi', 'in', 'es', 'it'))))
CHECK
```

이번 작업의 최종 파일은 위 XML 21개와 이 검토 문서다. 공용 검사 스크립트는 다른 작업의 현행 버전을 유지했다. 다른 언어 XML과 `i18n_glossary.md`는 수정하지 않았다.
