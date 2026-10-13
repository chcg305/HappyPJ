# 설계 도식 (PRD v1.3 기준, 2026-10-14)

| 파일 | 내용 |
|---|---|
| uml_usecase.png | 유스케이스 — 팀원/팀장 권한 분리(확정은 팀장만), 업무 만들기·진행 확인·대화 포함 |
| uml_class.png | 데이터 모델 — users.teamIds · Task.priority · Message · MeetingVote(saveMySlots) 반영 |
| uml_sequence.png | 기한 조정 요청 흐름 — 서버 코드 없이 Firestore 리스너로 |
| menu.png | 메뉴 구조 — 탭 순서 홈·대화·역할·문서·일정과 그 근거 |
| system.png | 시스템 구성 — Firebase 무료 범위, 1차는 링크(Storage 2차) |

생성 스크립트: 기획안 폴더의 make_diagrams_v2.py (강상준 보관). 수정 요청은 단톡으로.
