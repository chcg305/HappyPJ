/**
 * 해피프로젝트 설문지 수정 2 — 섹션 종료 지점을 바로잡는다
 *
 * 구글 폼의 규칙: 페이지 나누기에 건 "다음 이동" 설정은
 *   그 페이지 나누기 "앞" 섹션이 끝난 뒤의 행동을 정한다.
 * 그래서 한국어를 제출로 끝내려면 '영어 섹션이 시작되는 페이지 나누기'에 제출을 걸어야 한다.
 *
 * 쓰는 법: 새 프로젝트에 붙여넣기 → fixSurvey2 실행 → 로그 확인
 */
var FORM_ID = '1LjWGqNyjIkjESGnrAvitSO8EAXzhUYQGVI242LdGFAk';
var EN_START = 'HappyProject Team Project Survey (English)';

function fixSurvey2() {
  var form = FormApp.openById(FORM_ID);
  var pbs = form.getItems(FormApp.ItemType.PAGE_BREAK);

  pbs.forEach(function (item) {
    var pb = item.asPageBreakItem();
    if (pb.getTitle().indexOf(EN_START) === 0) {
      // 이 페이지 앞 = 한국어 마지막 섹션 → 제출로 끝
      pb.setGoToPage(FormApp.PageNavigationType.SUBMIT);
    } else {
      // 나머지는 모두 다음 섹션으로 그대로 진행
      pb.setGoToPage(FormApp.PageNavigationType.CONTINUE);
    }
  });

  form.setProgressBar(false);

  Logger.log('── 섹션별 종료 설정 ──');
  form.getItems(FormApp.ItemType.PAGE_BREAK).forEach(function (item, i) {
    var pb = item.asPageBreakItem();
    var go = pb.getGoToPage();
    Logger.log((i + 1) + '. [' + pb.getTitle() + '] 앞 섹션이 끝나면 → ' +
      (go ? '섹션 이동: ' + go.getTitle() : pb.getPageNavigationType()));
  });

  Logger.log('── 답변 분기 확인 ──');
  form.getItems(FormApp.ItemType.MULTIPLE_CHOICE).forEach(function (item) {
    var mc = item.asMultipleChoiceItem();
    mc.getChoices().forEach(function (c) {
      var p = c.getGotoPage();
      if (p) Logger.log(mc.getTitle().slice(0, 28) + ' … [' + c.getValue() + '] → ' + p.getTitle());
    });
  });
  Logger.log('응답 링크: ' + form.getPublishedUrl());
}
