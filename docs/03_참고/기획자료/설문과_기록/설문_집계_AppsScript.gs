/**
 * 해피프로젝트 설문 응답 집계 — 실행하면 로그에 숫자가 정리되어 나옵니다.
 * 그 로그를 그대로 복사해서 Claude에게 주면 기획안 수치를 고쳐 줍니다.
 *
 * 쓰는 법: script.google.com → 새 프로젝트 → 붙여넣기 → summarize 실행 → [실행 로그] 전체 복사
 */
var FORM_ID = '1LjWGqNyjIkjESGnrAvitSO8EAXzhUYQGVI242LdGFAk';

function summarize() {
  var form = FormApp.openById(FORM_ID);
  var responses = form.getResponses();
  var out = [];
  out.push('■ 전체 응답 ' + responses.length + '명');
  if (!responses.length) { Logger.log(out.join('\n')); return; }

  var counts = {};   // 문항 → {선택지: 수}
  var scales = {};   // 문항 → [숫자들]
  var texts = {};    // 주관식 → [답변]

  responses.forEach(function (r) {
    r.getItemResponses().forEach(function (ir) {
      var item = ir.getItem();
      var title = item.getTitle();
      var type = item.getType();
      var ans = ir.getResponse();

      if (type === FormApp.ItemType.GRID) {
        var rows = item.asGridItem().getRows();
        (ans || []).forEach(function (v, i) {
          if (!v) return;
          var key = title + ' ▸ ' + rows[i];
          counts[key] = counts[key] || {};
          counts[key][v] = (counts[key][v] || 0) + 1;
        });
      } else if (type === FormApp.ItemType.SCALE) {
        scales[title] = scales[title] || [];
        scales[title].push(Number(ans));
      } else if (type === FormApp.ItemType.PARAGRAPH_TEXT || type === FormApp.ItemType.TEXT) {
        if (String(ans).trim()) {
          texts[title] = texts[title] || [];
          texts[title].push(String(ans).trim());
        }
      } else {
        var list = Array.isArray(ans) ? ans : [ans];
        counts[title] = counts[title] || {};
        list.forEach(function (v) {
          if (!v) return;
          counts[title][v] = (counts[title][v] || 0) + 1;
        });
      }
    });
  });

  var n = responses.length;
  out.push('');
  out.push('■ 객관식 · 복수응답 (응답 수 / 비율)');
  Object.keys(counts).forEach(function (q) {
    out.push('');
    out.push('· ' + q);
    var pairs = Object.keys(counts[q]).map(function (k) { return [k, counts[q][k]]; });
    pairs.sort(function (a, b) { return b[1] - a[1]; });
    pairs.forEach(function (p) {
      out.push('   - ' + p[0] + ' : ' + p[1] + '명 (' + Math.round(p[1] / n * 100) + '%)');
    });
  });

  out.push('');
  out.push('■ 5점 척도 (평균 / 분포)');
  Object.keys(scales).forEach(function (q) {
    var arr = scales[q];
    var sum = arr.reduce(function (a, b) { return a + b; }, 0);
    var dist = [0, 0, 0, 0, 0];
    arr.forEach(function (v) { if (v >= 1 && v <= 5) dist[v - 1]++; });
    out.push('');
    out.push('· ' + q);
    out.push('   평균 ' + (sum / arr.length).toFixed(2) + '  |  1점 ' + dist[0] + ' · 2점 ' + dist[1] +
             ' · 3점 ' + dist[2] + ' · 4점 ' + dist[3] + ' · 5점 ' + dist[4]);
  });

  out.push('');
  out.push('■ 주관식');
  Object.keys(texts).forEach(function (q) {
    out.push('');
    out.push('· ' + q + ' (' + texts[q].length + '건)');
    texts[q].slice(0, 20).forEach(function (t) { out.push('   - ' + t.replace(/\n/g, ' ')); });
  });

  Logger.log(out.join('\n'));
}

/** 응답을 스프레드시트로 내보내고 싶을 때 (CSV 다운로드용) */
function linkToSheet() {
  var form = FormApp.openById(FORM_ID);
  var ss = SpreadsheetApp.create('해피프로젝트 설문 응답');
  form.setDestination(FormApp.DestinationType.SPREADSHEET, ss.getId());
  Logger.log('스프레드시트: ' + ss.getUrl());
  Logger.log('이후 [파일 → 다운로드 → CSV]로 받아서 전달하면 됩니다.');
}
