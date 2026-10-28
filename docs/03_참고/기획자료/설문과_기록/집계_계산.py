"""한국어·영어 응답을 합쳐 실제 수치를 계산한다 (2026-09-26 집계 로그 기준, 전체 26명)"""
KR, EN = {}, {}
KR['n'], EN['n'] = 13, 13
# 1번: 팀플 경험
KR['q1'] = {'예': 11, '아니요': 2}; EN['q1'] = {'예': 12, '아니요': 1}
VALID = KR['q1']['예'] + EN['q1']['예']          # 23명이 본 설문 진행

def merge(a, b):
    out = dict(a)
    for k, v in b.items(): out[k] = out.get(k, 0) + v
    return out

def pct(d, n):
    return sorted([(k, v, round(v / n * 100)) for k, v in d.items()], key=lambda x: -x[1])

Q = {}
Q['2 팀 인원'] = (merge({'4~5명': 9, '2~3명': 2}, {'2~3명': 6, '4~5명': 4, '6명 이상': 2}), VALID)
Q['3 맡은 역할'] = (merge({'그때그때 다름': 4, '팀장': 4, '팀원': 3}, {'팀원': 8, '그때그때 다름': 3, '팀장': 1}), VALID)
Q['4 스마트폰'] = (merge({'아이폰': 9, '안드로이드': 2}, {'아이폰': 10, '안드로이드': 2}), VALID)
Q['5 쓰는 앱(복수)'] = (merge({'카카오톡': 10, '노션': 6, '구글 드라이브·문서': 4, '슬랙': 3, '대면·종이만': 3, 'when2meet': 2, '에브리타임': 1, '기타': 2},
                        {'구글 드라이브·문서': 8, '카카오톡': 6, '대면·종이만': 6, '슬랙': 4, '구글 캘린더': 3, '노션': 3, '에브리타임': 1, '기타': 2}), VALID)
Q['7 가장 어려운 점(1순위)'] = (merge({'역할·업무량 불균형': 4, '자료가 흩어짐': 2, '늦는다는 말 꺼내기': 2, '회의 시간 맞추기': 1, '어려움 없음': 1, '진행 상황 파악': 1},
                            {'진행 상황 파악': 4, '역할·업무량 불균형': 4, '회의 시간 맞추기': 3, '자료가 흩어짐': 1}), VALID)
Q['8 그다음 어려운 점(복수)'] = (merge({'회의 시간 맞추기': 5, '진행 상황 파악': 5, '역할·업무량 불균형': 3, '자료가 흩어짐': 3, '늦는다는 말 꺼내기': 1, '어려움 없음': 1},
                            {'회의 시간 맞추기': 5, '역할·업무량 불균형': 4, '진행 상황 파악': 3, '자료가 흩어짐': 2, '늦는다는 말 꺼내기': 1, '어려움 없음': 1}), VALID)
Q['9 기한 위험 이유'] = (merge({'알바·대외활동': 3, '그런 적 없다': 3, '앞 단계 대기': 2, '다른 과목 시험·과제': 2, '양이 많았음': 1},
                        {'다른 과목 시험·과제': 4, '알바·대외활동': 3, '앞 단계 대기': 2, '그런 적 없다': 1, '건강·개인': 1, '양이 많았음': 1}), VALID)
Q['13 하나만 만든다면'] = (merge({'회의 시간 맞추기': 4, '단계별 제출판': 3, '익명 컨디션': 1, '기한 조정 요청': 1, '업무량 비교': 1},
                        {'단계별 제출판': 4, '회의 시간 맞추기': 3, '업무량 비교': 3, '익명 컨디션': 2}), 22)
Q['14 사유 고르기 방식'] = (merge({'직접 쓰는 것보다 편할 것 같다': 5, '차이 없을 것 같다': 3, '오히려 부담스럽다': 2},
                        {'차이 없을 것 같다': 4, '잘 모르겠다': 3, '오히려 부담스럽다': 3, '직접 쓰는 것보다 편할 것 같다': 2}), 22)
Q['17 전원 사용 걸림돌(복수)'] = (merge({'팀원을 설득하기 어려움': 4, '앱을 또 깔기 싫음': 4, '카톡이면 충분': 3, '걸림돌 없음': 3},
                            {'입력이 귀찮음': 6, '팀원을 설득하기 어려움': 3, '카톡이면 충분': 2, '걸림돌 없음': 2, '앱을 또 깔기 싫음': 1}), 22)

SC = {'전혀 그렇지 않다': 1, '그렇지 않다': 2, '보통': 3, '그렇다': 4, '매우 그렇다': 5,
      'Strongly disagree': 1, 'Disagree': 2, 'Neutral': 3, 'Agree': 4, 'Strongly agree': 5,
      '전혀 필요 없다': 1, '필요 없다': 2, '필요하다': 4, '매우 필요하다': 5,
      'Not needed at all': 1, 'Not needed': 2, 'Needed': 4, 'Strongly needed': 5}

def grid(krd, end):
    d = merge(krd, end); tot = sum(d.values())
    avg = sum(SC[k] * v for k, v in d.items()) / tot
    agree = sum(v for k, v in d.items() if SC[k] >= 4)
    dis = sum(v for k, v in d.items() if SC[k] <= 2)
    return round(avg, 2), tot, agree, round(agree / tot * 100), dis, round(dis / tot * 100)

G = {}
G['6a 여러 앱을 오간다'] = grid({'보통': 4, '그렇다': 3, '매우 그렇다': 2, '그렇지 않다': 1, '전혀 그렇지 않다': 1},
                        {'Agree': 5, 'Neutral': 4, 'Strongly disagree': 1, 'Strongly agree': 1, 'Disagree': 1})
G['6b 최신 파일이 헷갈린다'] = grid({'그렇다': 4, '매우 그렇다': 3, '그렇지 않다': 2, '보통': 1, '전혀 그렇지 않다': 1},
                          {'Neutral': 4, 'Disagree': 3, 'Agree': 3, 'Strongly agree': 1, 'Strongly disagree': 1})
G['6c 지금 방식으로 충분하다'] = grid({'보통': 4, '그렇지 않다': 3, '매우 그렇다': 2, '전혀 그렇지 않다': 1, '그렇다': 1},
                           {'Agree': 5, 'Neutral': 4, 'Disagree': 3})
G['12 회의 시간 맞추기'] = grid({'필요하다': 4, '매우 필요하다': 3, '보통': 2, '필요 없다': 1},
                        {'Strongly needed': 5, 'Neutral': 4, 'Needed': 2, 'Not needed': 1})
G['12 업무량 비교'] = grid({'필요하다': 3, '매우 필요하다': 3, '보통': 2, '필요 없다': 1, '전혀 필요 없다': 1},
                      {'Neutral': 5, 'Needed': 4, 'Strongly needed': 2, 'Not needed': 1})
G['12 기한 조정 요청'] = grid({'매우 필요하다': 4, '필요하다': 4, '보통': 2},
                        {'Neutral': 5, 'Needed': 5, 'Strongly needed': 2})
G['12 단계별 제출판'] = grid({'보통': 3, '매우 필요하다': 3, '필요하다': 2, '필요 없다': 2},
                       {'Needed': 7, 'Neutral': 3, 'Strongly needed': 1, 'Not needed': 1})
G['12 익명 컨디션'] = grid({'보통': 4, '필요하다': 3, '전혀 필요 없다': 2, '필요 없다': 1},
                      {'Neutral': 5, 'Strongly needed': 3, 'Needed': 2, 'Not needed': 2})
G['15a 업무량 공개가 부담'] = grid({'그렇지 않다': 5, '보통': 3, '전혀 그렇지 않다': 1, '그렇다': 1},
                          {'Neutral': 7, 'Agree': 2, 'Strongly disagree': 2, 'Disagree': 1})
G['15b 지연 사유 공개가 부담'] = grid({'그렇다': 4, '보통': 2, '그렇지 않다': 2, '전혀 그렇지 않다': 1, '매우 그렇다': 1},
                            {'Neutral': 7, 'Agree': 4, 'Strongly disagree': 1})
G['15c 익명이 지켜진다고 느낀다'] = grid({'그렇다': 4, '그렇지 않다': 3, '보통': 1, '매우 그렇다': 1, '전혀 그렇지 않다': 1},
                             {'Neutral': 7, 'Agree': 3, 'Disagree': 1, 'Strongly disagree': 1})

lines = []
lines.append('# 설문 집계 (한국어 + 영어 합산)\n')
lines.append(f'- 전체 응답 26명 (한국어 13 · 영어 13)')
lines.append(f'- 팀 프로젝트 경험 있음 {VALID}명 → 본 설문 진행 (없음 3명은 바로 종료)\n')
lines.append('## 선택형\n')
for k, (d, n) in Q.items():
    lines.append(f'**{k}** (n={n})')
    for name, cnt, p in pct(d, n): lines.append(f'- {name} : {cnt}명 ({p}%)')
    lines.append('')
lines.append('## 5점 척도 (평균 / 동의 비율)\n')
lines.append('| 항목 | 평균 | 응답 | 4~5점 | 1~2점 |')
lines.append('|---|---|---|---|---|')
for k, (avg, tot, ag, agp, di, dip) in G.items():
    lines.append(f'| {k} | {avg} | {tot} | {ag}명 ({agp}%) | {di}명 ({dip}%) |')
lines.append('')
lines.append('## 단일 척도')
lines.append('- 10. 늦어진다고 말하기 어려웠나 — 한국어 평균 3.63(8명) · 영어 3.27(11명) → 합산 3.42 (19명), 4~5점 9명(47%)')
lines.append('- 16. 한 앱에 모이면 쓸 의향 — 한국어 평균 3.90(10명) · 영어는 로그가 잘려 미확인')
open('설문결과/집계_결과.md', 'w', encoding='utf-8').write('\n'.join(lines))
print('\n'.join(lines[-22:]))
