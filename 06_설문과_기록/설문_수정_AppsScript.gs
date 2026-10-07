/**
 * 해피프로젝트 설문지 수정 — 감사 섹션을 맨 끝으로 옮겨 제출로 끝나게 한다
 * 대상 폼: https://forms.gle/rGSCTCG2vdZnYNoz6
 *
 * 쓰는 법
 *  1) script.google.com 새 프로젝트에 이 코드 붙여넣기
 *  2) 함수 fixSurvey 선택 → 실행 (권한 승인)
 *  3) 실행 로그에 전체 문항 목록이 찍힘 → 그대로 복사해서 확인 요청
 */
var FORM_ID = '1LjWGqNyjIkjESGnrAvitSO8EAXzhUYQGVI242LdGFAk';

function fixSurvey() {
  var form = FormApp.openById(FORM_ID);

  // 1) 감사 섹션(페이지 나누기 + 안내 문구)을 맨 끝으로 이동
  var items = form.getItems();
  var thanksIdx = -1;
  for (var i = 0; i < items.length; i++) {
    if (items[i].getType() === FormApp.ItemType.PAGE_BREAK && items[i].getTitle().indexOf('감사합니다') === 0) {
      thanksIdx = i;
      break;
    }
  }
  if (thanksIdx < 0) throw new Error('감사 섹션을 찾지 못했습니다.');

  var thanks = items[thanksIdx];
  var header = items[thanksIdx + 1];          // '설문이 끝났습니다' 안내
  form.moveItem(thanks, form.getItems().length - 1);
  form.moveItem(header, form.getItems().length - 1);
  thanks.asPageBreakItem().setGoToPage(FormApp.PageNavigationType.SUBMIT);

  // 2) 한국어 마지막 섹션(D)은 영어로 넘어가지 않고 제출로 끝
  form.getItems(FormApp.ItemType.PAGE_BREAK).forEach(function (pb) {
    if (pb.getTitle() === 'D. 기능 필요도') {
      pb.asPageBreakItem().setGoToPage(FormApp.PageNavigationType.SUBMIT);
    }
  });

  // 3) 진행률 표시줄 끄기 (섹션 14개라 한국어만 하면 절반처럼 보임)
  form.setProgressBar(false);

  // 4) 전체 문항 점검 로그
  Logger.log('── 문항 점검 ──');
  form.getItems().forEach(function (it, i) {
    var extra = '';
    if (it.getType() === FormApp.ItemType.GRID) {
      var g = it.asGridItem();
      extra = '  [행 ' + g.getRows().length + '개 / 열 ' + g.getColumns().length + '개]';
    } else if (it.getType() === FormApp.ItemType.MULTIPLE_CHOICE) {
      extra = '  [선택지 ' + it.asMultipleChoiceItem().getChoices().length + '개]';
    } else if (it.getType() === FormApp.ItemType.CHECKBOX) {
      extra = '  [선택지 ' + it.asCheckboxItem().getChoices().length + '개]';
    }
    Logger.log(i + ' | ' + it.getType() + ' | ' + it.getTitle() + extra);
  });
  Logger.log('응답 링크: ' + form.getPublishedUrl());
}
