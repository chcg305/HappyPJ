/**
 * 해피프로젝트 팀플 설문지 자동 생성 (Google Apps Script) — v3
 * 한국어 · 영어 두 섹션, 언어 선택 분기, 팀플 경험 없으면 바로 종료, 각 18문항
 * v4: 섹션 종료 규칙 수정(감사 섹션 맨 끝 · 영어 시작 페이지에 제출)
 * v3 추가: 스마트폰 OS, when2meet 선택지, 기능 우선순위 강제 선택, 사유 고르기 방식 수용성, 공개 민감도 그리드
 *
 * 쓰는 법
 *  1) script.google.com → [새 프로젝트]
 *  2) 이 파일 내용을 전부 붙여넣기 (기존 내용 지우고)
 *  3) 함수 목록에서 makeSurvey 선택 → [실행] → 처음 한 번 권한 승인
 *  4) [실행 로그]에 편집 링크 · 응답 링크가 찍힘. 응답 링크를 배포
 *
 * 만들어진 뒤 손으로 확인할 것
 *  - 설정 → 응답: '이메일 주소 수집' 꺼짐, '응답 1회로 제한' 꺼짐
 *  - 설정 → 응답: 조직(국민대) 사용자로 제한이 켜져 있으면 끄기 → 외부 응답 가능
 */
function makeSurvey() {
  var form = FormApp.create('해피프로젝트 팀플 설문 / HappyProject Team Project Survey');
  form.setDescription(
    '안녕하세요! 국민대학교 모바일프로그래밍 수업 팀 "해피프로젝트"입니다.\n' +
    '대학생 팀 프로젝트(팀플)에서 쓰는 도구와 어려운 점을 알아보고, 저희가 만들 팀플 앱의 핵심 기능 우선순위를 정하기 위한 설문입니다.\n' +
    '· 대상: 이번 학기 또는 지난 학기에 팀 프로젝트를 한 대학생\n' +
    '· 소요 시간: 약 4분 (18문항, 대부분 객관식)\n' +
    '· 응답은 익명이며 수업 과제 목적으로만 사용합니다. 학과·학번·이메일은 받지 않습니다.\n\n' +
    'Hello! We are team "HappyProject" from the Mobile Programming course at Kookmin University.\n' +
    'This survey asks which tools you use for team projects and what makes them hard, so we can prioritize the features of the app we are building.\n' +
    '· Who: university students who did a team project this or last semester\n' +
    '· Time: about 4 minutes (18 questions, mostly multiple choice)\n' +
    '· Responses are anonymous and used only for this course assignment. We do not collect your major, student ID or email.'
  );
  form.setCollectEmail(false);
  form.setProgressBar(true);
  form.setShuffleQuestions(false);
  form.setAllowResponseEdits(false);
  form.setLimitOneResponsePerUser(false);
  try { form.setRequireLogin(false); } catch (e) {}
  form.setConfirmationMessage('응답해 주셔서 감사합니다! 좋은 팀플 되세요.\nThank you for your response!');

  var AGREE_KR = ['전혀 그렇지 않다', '그렇지 않다', '보통', '그렇다', '매우 그렇다'];
  var AGREE_EN = ['Strongly disagree', 'Disagree', 'Neutral', 'Agree', 'Strongly agree'];
  var NEED_KR = ['전혀 필요 없다', '필요 없다', '보통', '필요하다', '매우 필요하다'];
  var NEED_EN = ['Not needed at all', 'Not needed', 'Neutral', 'Needed', 'Strongly needed'];
  var HARD_KR = ['자료가 여러 곳에 흩어짐', '역할 · 업무량 불균형', '회의 시간 맞추기', '늦어진다는 말 꺼내기', '진행 상황 파악', '특별한 어려움 없었다'];
  var HARD_EN = ['Files scattered across apps', 'Uneven roles / workload', 'Finding a meeting time', 'Telling the team I will be late', 'Tracking progress', 'No particular difficulty'];
  var APP_KR = '해피프로젝트는 카톡 · 노션 · 드라이브에 흩어진 팀플의 일정 조율 · 역할 분담 · 일정 관련 연락 · 문서 제출을 한 앱에 모으고, ' +
               '마감을 못 지킬 때는 어색한 메시지 대신 사유를 골라 기한 조정을 요청하는 안드로이드 앱입니다.';
  var APP_EN = 'HappyProject is an Android app that brings scheduling, role sharing, schedule-related messages and document submission into one place, ' +
               'and lets you request a deadline change by picking a reason instead of writing an awkward message.';

  // 언어 선택 (선택지는 페이지를 다 만든 뒤에 연결)
  var lang = form.addMultipleChoiceItem()
    .setTitle('언어를 선택해 주세요 / Please choose your language')
    .setRequired(true);

  // ─────────────────────────────── 한국어
  var krA = form.addPageBreakItem().setTitle('해피프로젝트 팀플 설문 (한국어)').setHelpText('A. 팀플 경험');

  // 분기가 섹션 단위로 걸리므로 1번은 이 섹션에 혼자 둔다
  var q1kr = form.addMultipleChoiceItem()
    .setTitle('1. 최근 1년 동안 팀 프로젝트를 한 적이 있나요?')
    .setRequired(true);

  form.addPageBreakItem().setTitle('A. 팀플 경험');

  form.addMultipleChoiceItem()
    .setTitle('2. 주로 몇 명이 한 팀이었나요?')
    .setChoiceValues(['2~3명', '4~5명', '6명 이상'])
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('3. 팀에서 주로 맡은 역할은 무엇이었나요?')
    .setChoiceValues(['팀장', '팀원', '그때그때 다름'])
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('4. 평소 쓰는 스마트폰은 무엇인가요?')
    .setChoiceValues(['안드로이드', '아이폰', '둘 다 씀'])
    .setRequired(true);

  form.addPageBreakItem().setTitle('B. 쓰는 도구');

  form.addCheckboxItem()
    .setTitle('5. 팀플 때 쓰는 앱을 모두 골라 주세요.')
    .setChoiceValues(['카카오톡', '노션', '구글 드라이브 · 문서', '구글 캘린더', 'when2meet (웬투밋)', '에브리타임', '슬랙', '대면 · 종이 회의만'])
    .showOtherOption(true)
    .setRequired(true);

  form.addGridItem()
    .setTitle('6. 다음 내용에 얼마나 동의하나요?')
    .setRows([
      '자료를 찾으려고 여러 앱을 오갈 때가 많다',
      '어떤 파일이 최신인지 헷갈린 적이 있다',
      '지금 쓰는 방식(카톡 · 노션 등)으로 충분하다'
    ])
    .setColumns(AGREE_KR)
    .setRequired(true);

  form.addPageBreakItem().setTitle('C. 어려운 점');

  form.addMultipleChoiceItem()
    .setTitle('7. 팀플에서 가장 어려운 점 한 가지는 무엇인가요?')
    .setChoiceValues(HARD_KR)
    .showOtherOption(true)
    .setRequired(true);

  form.addCheckboxItem()
    .setTitle('8. 그다음으로 어려운 점을 최대 2개 골라 주세요.')
    .setHelpText('없으면 넘어가도 됩니다.')
    .setChoiceValues(HARD_KR)
    .setValidation(FormApp.createCheckboxValidation().requireSelectAtMost(2).build());

  var q8kr = form.addMultipleChoiceItem()
    .setTitle('9. 맡은 일을 기한 안에 못 할 것 같았던 적이 있나요? 있다면 가장 큰 이유는 무엇이었나요?')
    .setRequired(true);

  var krC2 = form.addPageBreakItem().setTitle('C. 어려운 점 (이어서)');

  form.addScaleItem()
    .setTitle('10. 그때 팀원에게 늦어진다고 말하기 어려웠나요?')
    .setBounds(1, 5)
    .setLabels('전혀 어렵지 않았다', '매우 어려웠다')
    .setRequired(true);

  form.addParagraphTextItem()
    .setTitle('11. 한 사람에게 일이 몰렸던 경험이 있나요? 그때 어떻게 했는지 적어 주세요. (선택)');

  var krD = form.addPageBreakItem().setTitle('D. 기능 필요도').setHelpText(APP_KR);

  form.addGridItem()
    .setTitle('12. 각 기능이 얼마나 필요하다고 생각하나요?')
    .setHelpText(
      '· 회의 시간 맞추기: 각자 가능한 시간을 칠하면 겹치는 시간을 찾아 줌\n' +
      '· 업무량 비교: 사람별로 맡은 일의 양을 막대로 비교해 몰린 사람이 보임\n' +
      '· 기한 조정 요청: 마감을 못 지킬 때 새 기한과 사유만 골라 팀에 알림\n' +
      '· 단계별 제출판: 프로젝트 단계별 제출 칸에 문서를 모아 최종본을 한눈에 확인\n' +
      '· 익명 컨디션: 이번 주 버거운 정도를 익명으로 팀에 알림'
    )
    .setRows(['회의 시간 맞추기', '업무량 비교', '기한 조정 요청', '단계별 제출판', '익명 컨디션'])
    .setColumns(NEED_KR)
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('13. 위 기능 중 하나만 만든다면 무엇을 고르시겠어요?')
    .setHelpText('가장 먼저 필요한 것 하나만 골라 주세요.')
    .setChoiceValues(['회의 시간 맞추기', '업무량 비교', '기한 조정 요청', '단계별 제출판', '익명 컨디션'])
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('14. 마감을 못 지킬 때, 직접 메시지를 쓰는 대신 정해진 사유를 골라 팀에 알리는 방식은 어떤가요?')
    .setChoiceValues([
      '직접 쓰는 것보다 편할 것 같다',
      '사유가 정해져 있으면 오히려 부담스럽다',
      '직접 쓰는 것과 별 차이 없을 것 같다',
      '잘 모르겠다'
    ])
    .setRequired(true);

  form.addGridItem()
    .setTitle('15. 다음 내용에 얼마나 동의하나요?')
    .setRows([
      '내가 맡은 일의 양이 팀 전체에 보이는 것은 부담스럽다',
      '늦어지는 사유가 팀 전체에 보이는 것은 부담스럽다',
      '4명짜리 팀에서도 익명 응답이 정말 익명으로 지켜진다고 느낄 것 같다'
    ])
    .setColumns(AGREE_KR)
    .setRequired(true);

  form.addScaleItem()
    .setTitle('16. 이런 기능들이 한 앱에 모인다면 팀플에 쓸 것 같나요?')
    .setBounds(1, 5)
    .setLabels('전혀 쓰지 않을 것 같다', '꼭 쓰고 싶다')
    .setRequired(true);

  form.addCheckboxItem()
    .setTitle('17. 팀원 전원이 같이 써야 한다면, 걸림돌이 될 것 같은 점은 무엇인가요?')
    .setChoiceValues(['팀원을 설득하기 어려움', '앱을 또 깔기 싫음', '카카오톡이면 충분함', '입력하는 게 귀찮음', '걸림돌 없을 것 같음'])
    .showOtherOption(true)
    .setRequired(true);

  form.addParagraphTextItem()
    .setTitle('18. 팀플 앱에 바라는 점이나 걱정되는 점을 자유롭게 적어 주세요. (선택)');

  // ─────────────────────────────── English
  var enA = form.addPageBreakItem().setTitle('HappyProject Team Project Survey (English)').setHelpText('A. Team project experience');

  var q1en = form.addMultipleChoiceItem()
    .setTitle('1. Have you worked on a team project in the last 12 months?')
    .setRequired(true);

  form.addPageBreakItem().setTitle('A. Team project experience');

  form.addMultipleChoiceItem()
    .setTitle('2. How many people were usually on your team?')
    .setChoiceValues(['2-3', '4-5', '6 or more'])
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('3. What role did you usually take?')
    .setChoiceValues(['Team leader', 'Team member', 'It varied'])
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('4. Which phone do you use?')
    .setChoiceValues(['Android', 'iPhone', 'Both'])
    .setRequired(true);

  form.addPageBreakItem().setTitle('B. Tools you use');

  form.addCheckboxItem()
    .setTitle('5. Which apps do you use for team projects? (select all)')
    .setChoiceValues(['KakaoTalk', 'Notion', 'Google Drive / Docs', 'Google Calendar', 'when2meet', 'Everytime', 'Slack', 'Only in-person / paper'])
    .showOtherOption(true)
    .setRequired(true);

  form.addGridItem()
    .setTitle('6. How much do you agree with each statement?')
    .setRows([
      'I often move between several apps to find a file',
      'I have been unsure which file is the latest version',
      'The way we work now (chat + Notion, etc.) is good enough'
    ])
    .setColumns(AGREE_EN)
    .setRequired(true);

  form.addPageBreakItem().setTitle('C. What is hard');

  form.addMultipleChoiceItem()
    .setTitle('7. What is the single hardest part of a team project for you?')
    .setChoiceValues(HARD_EN)
    .showOtherOption(true)
    .setRequired(true);

  form.addCheckboxItem()
    .setTitle('8. What comes next? (choose up to 2)')
    .setHelpText('You can skip this.')
    .setChoiceValues(HARD_EN)
    .setValidation(FormApp.createCheckboxValidation().requireSelectAtMost(2).build());

  var q8en = form.addMultipleChoiceItem()
    .setTitle('9. Have you ever been at risk of missing your deadline? If so, what was the main reason?')
    .setRequired(true);

  var enC2 = form.addPageBreakItem().setTitle('C. What is hard (continued)');

  form.addScaleItem()
    .setTitle('10. How hard was it to tell your team that you would be late?')
    .setBounds(1, 5)
    .setLabels('Not hard at all', 'Very hard')
    .setRequired(true);

  form.addParagraphTextItem()
    .setTitle('11. Has work ever piled up on one person? What did the team do? (optional)');

  var enD = form.addPageBreakItem().setTitle('D. Feature needs').setHelpText(APP_EN);

  form.addGridItem()
    .setTitle('12. How much do you need each feature?')
    .setHelpText(
      '· Find a meeting time: everyone paints their free hours, the app finds the overlap\n' +
      '· Compare workload: bars show how much each person carries\n' +
      '· Deadline change request: pick a new date and a reason, the team is notified\n' +
      '· Stage-by-stage submission board: one slot per deliverable, filled as files arrive\n' +
      '· Anonymous check-in: tell the team how heavy this week feels, anonymously'
    )
    .setRows(['Find a meeting time', 'Compare workload', 'Deadline change request', 'Stage-by-stage submission board', 'Anonymous check-in'])
    .setColumns(NEED_EN)
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('13. If we could build only one of these, which should it be?')
    .setHelpText('Pick the one you would need first.')
    .setChoiceValues(['Find a meeting time', 'Compare workload', 'Deadline change request', 'Stage-by-stage submission board', 'Anonymous check-in'])
    .setRequired(true);

  form.addMultipleChoiceItem()
    .setTitle('14. When you cannot meet a deadline, how would you feel about picking a preset reason instead of writing a message yourself?')
    .setChoiceValues([
      'Easier than writing it myself',
      'Preset reasons would feel more uncomfortable',
      'About the same as writing it myself',
      'Not sure'
    ])
    .setRequired(true);

  form.addGridItem()
    .setTitle('15. How much do you agree with each statement?')
    .setRows([
      'It feels uncomfortable if my workload is visible to the whole team',
      'It feels uncomfortable if my reason for being late is visible to the whole team',
      'Even in a team of four, I would trust that anonymous answers stay anonymous'
    ])
    .setColumns(AGREE_EN)
    .setRequired(true);

  form.addScaleItem()
    .setTitle('16. If these features were in one app, would you use it for team projects?')
    .setBounds(1, 5)
    .setLabels('Definitely not', 'Definitely yes')
    .setRequired(true);

  form.addCheckboxItem()
    .setTitle('17. If the whole team had to use it, what would get in the way?')
    .setChoiceValues(['Hard to convince teammates', 'Do not want another app installed', 'Chat app is enough', 'Entering data is a chore', 'Nothing in particular'])
    .showOtherOption(true)
    .setRequired(true);

  form.addParagraphTextItem()
    .setTitle('18. Anything you would want, or worry about, in a team-project app? (optional)');

  // 마무리 섹션은 반드시 폼 맨 끝에 (여기가 마지막이라 제출로 끝난다)
  var thanks = form.addPageBreakItem().setTitle('감사합니다 / Thank you');
  form.addSectionHeaderItem()
    .setTitle('설문이 끝났습니다 / The survey is complete')
    .setHelpText('아래 [제출] 버튼을 눌러 주세요. / Please press Submit below.');

  // ─────────────────────────────── 분기 연결
  lang.setChoices([
    lang.createChoice('한국어', krA),
    lang.createChoice('English', enA)
  ]);

  // 팀플 경험 없으면 마무리로
  q1kr.setChoices([
    q1kr.createChoice('예', FormApp.PageNavigationType.CONTINUE),
    q1kr.createChoice('아니요', thanks)
  ]);
  q1en.setChoices([
    q1en.createChoice('Yes', FormApp.PageNavigationType.CONTINUE),
    q1en.createChoice('No', thanks)
  ]);

  // 기한을 못 지킬 뻔한 적이 없으면 9번(말하기 어려움)을 건너뜀
  q8kr.setChoices([
    q8kr.createChoice('그런 적 없다', krD),
    q8kr.createChoice('다른 과목 시험 · 과제', FormApp.PageNavigationType.CONTINUE),
    q8kr.createChoice('알바 · 대외활동', FormApp.PageNavigationType.CONTINUE),
    q8kr.createChoice('건강 · 개인 사정', FormApp.PageNavigationType.CONTINUE),
    q8kr.createChoice('앞 단계 업무를 기다림', FormApp.PageNavigationType.CONTINUE),
    q8kr.createChoice('맡은 양이 너무 많았음', FormApp.PageNavigationType.CONTINUE)
  ]);
  q8en.setChoices([
    q8en.createChoice('Never happened', enD),
    q8en.createChoice('Exams / assignments in other courses', FormApp.PageNavigationType.CONTINUE),
    q8en.createChoice('Part-time job / activities', FormApp.PageNavigationType.CONTINUE),
    q8en.createChoice('Health / personal reasons', FormApp.PageNavigationType.CONTINUE),
    q8en.createChoice('Waiting for an earlier task', FormApp.PageNavigationType.CONTINUE),
    q8en.createChoice('The workload was too large', FormApp.PageNavigationType.CONTINUE)
  ]);

  // 구글 폼에서 '다음 이동' 설정은 그 페이지 나누기 앞 섹션에 적용된다.
  // 따라서 영어 섹션이 시작되는 페이지에 제출을 걸어야 한국어가 제출로 끝난다.
  enA.setGoToPage(FormApp.PageNavigationType.SUBMIT);

  Logger.log('편집 링크: ' + form.getEditUrl());
  Logger.log('응답 링크: ' + form.getPublishedUrl());
  try { Logger.log('짧은 링크: ' + form.shortenFormUrl(form.getPublishedUrl())); } catch (e) {}
}

/**
 * 이미 만든 폼의 문항 목록을 로그로 뽑는다.
 * 기존 폼을 직접 고치고 싶을 때, 이 결과를 상준이 붙여 주면 어디를 고칠지 정확히 짚을 수 있다.
 * 사용: FORM_ID를 편집 URL의 /d/ 와 /edit 사이 문자열로 바꾸고 실행
 */
function listItems() {
  var FORM_ID = '여기에_폼_ID';
  var form = FormApp.openById(FORM_ID);
  form.getItems().forEach(function (it, i) {
    Logger.log(i + ' | ' + it.getType() + ' | ' + it.getTitle());
  });
}
