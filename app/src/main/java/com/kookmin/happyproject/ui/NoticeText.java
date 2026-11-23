package com.kookmin.happyproject.ui;
import android.content.Context;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Notice;
import java.util.regex.*;
/** 알려진 소식 형식만 표시 변환한다. 원문과 사용자 작성 내용은 저장된 그대로 보존한다. */
public final class NoticeText {
    private NoticeText() {}
    private static final String[][] FORMATS = {{"팀장확정","^(.+)님이 팀장이 되었어요$"},
{"담당해제","^팀장이 (.+) 담당을 풀었어요$"},
{"업무확정","^팀장이 (.+)을\\(를\\) 확정했어요$"},
{"수정승인","^(.+) 수정이 승인됐어요$"},
{"수정승인","^(.+) 되돌리기가 승인됐어요$"},
{"수정요청","^(.+)님이 (.+) 수정을 요청했어요$"},
{"수정요청","^(.+)님이 (.+) 되돌리기를 요청했어요$"},
{"지연요청","^(.+)님이 (.+) 기한 조정을 요청했어요$"},
{"문서등록","^(.+)님이 (.+)을 올렸어요$"}};
    private static final int[] LABELS = {R.string.display_notice_leader,R.string.display_notice_unassign,R.string.display_notice_confirm,R.string.display_notice_approved,R.string.display_notice_release_approved,R.string.display_notice_edit,R.string.display_notice_release,R.string.display_notice_delay,R.string.display_notice_document};
    public static String body(Context c, Notice n) {
        String raw = n.body == null ? "" : n.body;
        if (raw.startsWith("__account_deleted__")) raw = c.getString(R.string.account_deleted_user) + raw.substring("__account_deleted__".length());
        for (int i = 0; i < FORMATS.length; i++) {
            if (!FORMATS[i][0].equals(n.type)) continue;
            Matcher m = Pattern.compile(FORMATS[i][1]).matcher(raw);
            if (!m.matches()) continue;
            Object[] args = new Object[m.groupCount()];
            for (int j = 0; j < args.length; j++) args[j] = m.group(j + 1);
            return c.getString(LABELS[i], args);
        }
        return raw;
    }
}
