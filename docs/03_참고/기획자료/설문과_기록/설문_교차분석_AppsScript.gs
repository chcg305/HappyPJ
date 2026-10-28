/**
 * 해피프로젝트 설문 교차 분석 — 문항끼리 엮어서 봅니다.
 * 실행: script.google.com 새 프로젝트에 붙여넣기 → crossTabs 실행 → 실행 로그 복사
 *
 * 나오는 것
 *  1) 역할(팀장·팀원) × 가장 어려운 점
 *  2) 기한 위험 경험 × 기한 조정 필요도
 *  3) "지금 방식으로 충분" × 사용 의향
 *  4) 언어(한국어·영어) × 쓰는 앱 · 하나만 만든다면
 *  5) 사유 공개 부담 × 사유 고르기 방식 수용성
 */
var FORM_ID = '1LjWGqNyjIkjESGnrAvitSO8EAXzhUYQGVI242LdGFAk';

var SCALE = {
  '전혀 그렇지 않다': 1, '그렇지 않다': 2, '보통': 3, '그렇다': 4, '매우 그렇다': 5,
  'Strongly disagree': 1, 'Disagree': 2, 'Neutral': 3, 'Agree': 4, 'Strongly agree': 5,
  '전혀 필요 없다': 1, '필요 없다': 2, '필요하다': 4, '매우 필요하다': 5,
  'Not needed at all': 1, 'Not needed': 2, 'Needed': 4, 'Strongly needed': 5
};

function crossTabs() {
  var form = FormApp.openById(FORM_ID);
  var rows = form.getResponses().map(toRow).filter(function (r) { return r.진행; });
  var out = ['■ 교차 분석 (본 설문을 진행한 ' + rows.length + '명)'];

  out.push('', '── 1. 역할 × 가장 어려운 점');
  out.push(table(rows, '역할', '가장어려운점'));

  out.push('', '── 2. 기한 위험 경험 × 기한 조정 필요도(평균)');
  out.push(avgBy(rows, function (r) { return r.기한위험 ? '기한 위험 있었다' : '없었다'; }, '기한조정필요도'));

  out.push('', '── 3. "지금 방식으로 충분" × 사용 의향(평균)');
  out.push(avgBy(rows, function (r) { return band(r.충분하다); }, '사용의향'));

  out.push('', '── 4-1. 언어 × 쓰는 앱');
  out.push(multiTable(rows, '언어', '쓰는앱'));
  out.push('', '── 4-2. 언어 × 하나만 만든다면');
  out.push(table(rows, '언어', '하나만'));

  out.push('', '── 5. 사유 공개 부담 × 사유 고르기 방식');
  out.push(table(rows, function (r) { return band(r.사유공개부담); }, '사유방식'));

  Logger.log(out.join('\n'));
}

function toRow(resp) {
  var r = { 진행: false, 쓰는앱: [] };
  resp.getItemResponses().forEach(function (ir) {
    var t = ir.getItem().getTitle(), a = ir.getResponse(), type = ir.getItem().getType();
    if (t.indexOf('언어를') === 0) r.언어 = (a === '한국어' ? '한국어' : 'English');
    else if (/^1\./.test(t)) r.진행 = (a === '예' || a === 'Yes');
    else if (/^3\./.test(t)) r.역할 = norm(a, { '팀장': '팀장', 'Team leader': '팀장', '팀원': '팀원', 'Team member': '팀원' }, '그때그때');
    else if (/^5\./.test(t)) r.쓰는앱 = Array.isArray(a) ? a : [a];
    else if (/^6\./.test(t) && type === FormApp.ItemType.GRID) {
      var rowsG = ir.getItem().asGridItem().getRows();
      (a || []).forEach(function (v, i) {
        if (/충분|good enough/i.test(rowsG[i])) r.충분하다 = SCALE[v];
      });
    } else if (/^7\./.test(t)) r.가장어려운점 = shorten(a);
    else if (/^9\./.test(t)) r.기한위험 = !(a === '그런 적 없다' || a === 'Never happened');
    else if (/^12\./.test(t) && type === FormApp.ItemType.GRID) {
      var rows12 = ir.getItem().asGridItem().getRows();
      (a || []).forEach(function (v, i) {
        if (/기한 조정|Deadline change/i.test(rows12[i])) r.기한조정필요도 = SCALE[v];
      });
    } else if (/^13\./.test(t)) r.하나만 = shorten(a);
    else if (/^14\./.test(t)) r.사유방식 = shorten(a);
    else if (/^15\./.test(t) && type === FormApp.ItemType.GRID) {
      var rows15 = ir.getItem().asGridItem().getRows();
      (a || []).forEach(function (v, i) {
        if (/사유가 팀 전체|reason for being late/i.test(rows15[i])) r.사유공개부담 = SCALE[v];
      });
    } else if (/^16\./.test(t)) r.사용의향 = Number(a);
  });
  return r;
}

function norm(v, map, def) { return map[v] || def; }
function shorten(v) { return String(v).length > 18 ? String(v).slice(0, 18) + '…' : String(v); }
function band(v) { return v >= 4 ? '동의(4~5)' : (v <= 2 ? '비동의(1~2)' : '보통(3)'); }

function table(rows, keyA, keyB) {
  var fa = typeof keyA === 'function' ? keyA : function (r) { return r[keyA]; };
  var m = {};
  rows.forEach(function (r) {
    var a = fa(r), b = r[keyB];
    if (!a || !b) return;
    m[a] = m[a] || {}; m[a][b] = (m[a][b] || 0) + 1;
  });
  var lines = [];
  Object.keys(m).forEach(function (a) {
    var tot = 0; Object.keys(m[a]).forEach(function (b) { tot += m[a][b]; });
    lines.push('  [' + a + '] 총 ' + tot + '명');
    Object.keys(m[a]).sort(function (x, y) { return m[a][y] - m[a][x]; }).forEach(function (b) {
      lines.push('    - ' + b + ' : ' + m[a][b] + '명 (' + Math.round(m[a][b] / tot * 100) + '%)');
    });
  });
  return lines.join('\n');
}

function multiTable(rows, keyA, keyMulti) {
  var m = {};
  rows.forEach(function (r) {
    var a = r[keyA]; if (!a) return;
    m[a] = m[a] || { _n: 0 }; m[a]._n++;
    (r[keyMulti] || []).forEach(function (v) { m[a][v] = (m[a][v] || 0) + 1; });
  });
  var lines = [];
  Object.keys(m).forEach(function (a) {
    lines.push('  [' + a + '] 응답자 ' + m[a]._n + '명');
    Object.keys(m[a]).filter(function (k) { return k !== '_n'; })
      .sort(function (x, y) { return m[a][y] - m[a][x]; })
      .forEach(function (k) { lines.push('    - ' + k + ' : ' + m[a][k] + '명 (' + Math.round(m[a][k] / m[a]._n * 100) + '%)'); });
  });
  return lines.join('\n');
}

function avgBy(rows, fkey, valueKey) {
  var m = {};
  rows.forEach(function (r) {
    var k = fkey(r), v = r[valueKey];
    if (!k || !v) return;
    m[k] = m[k] || []; m[k].push(v);
  });
  return Object.keys(m).map(function (k) {
    var arr = m[k], sum = arr.reduce(function (a, b) { return a + b; }, 0);
    return '  [' + k + '] n=' + arr.length + ' 평균 ' + (sum / arr.length).toFixed(2);
  }).join('\n');
}
