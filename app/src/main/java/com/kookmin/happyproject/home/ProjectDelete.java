package com.kookmin.happyproject.home;

import android.content.Context;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.chat.ChatPrefs;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.RepoException;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.HashSet;
import java.util.Set;

/**
 * 프로젝트 삭제의 확인 창과 뒷정리 (홈 카드 ⋮, 11/16). 삭제를 부르는 화면이 늘어도 같은 흐름을 쓰도록 한곳에 둔다.
 * 팀장인지는 저장소가 다시 확인하므로 여기서는 묻지 않는다.
 */
public final class ProjectDelete {

    /** 삭제를 부른 화면. 응답이 올 때 화면이 살아 있는지와, 지운 뒤 할 일(목록 다시 읽기)을 알려 준다 */
    interface Host {
        boolean alive();
        void onDeleted();
    }

    // 지우는 중인 팀. 삭제는 배치를 여러 번 커밋해 오래 걸릴 수 있어서, 그사이 다시 눌러도 겹쳐 돌지 않게 한다
    private static final Set<String> busy = new HashSet<>();

    // 지금 화면에 떠 있는 홈. 삭제를 시작한 홈이 화면 회전 등으로 다시 만들어졌으면, 끝났다는 것을 새 홈이 받아야 지운 카드가 남지 않는다
    private static Runnable watcher;

    private ProjectDelete() {}

    /** 홈이 보일 때 등록하고 멈출 때 unwatch 로 뺀다 */
    static void watch(Runnable onDeleted) { watcher = onDeleted; }

    static void unwatch(Runnable onDeleted) { if (watcher == onDeleted) watcher = null; }

    /**
     * 확인 창을 띄운다. 화면이 멈출 때 닫을 수 있게 창을 돌려준다(이미 지우는 중이면 null).
     * nextTeamId 는 지운 것이 "보는 중"이던 프로젝트일 때 대신 고를 팀. 남는 팀이 없으면 "".
     */
    static AlertDialog confirm(Context context, Team team, String nextTeamId, Host host) {
        if (busy.contains(team.teamId)) {
            Toast.makeText(context, R.string.project_delete_running, Toast.LENGTH_SHORT).show();
            return null;
        }
        String message = context.getString(R.string.project_delete_message, team.name)
                + "\n\n" + context.getString(R.string.project_delete_files);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.project_delete_title)
                .setMessage(message)
                .setPositiveButton(R.string.project_delete_confirm, null)
                .setNegativeButton(R.string.project_delete_cancel, null)
                .create();
        dialog.show();
        // 기본 동작은 누르자마자 창을 닫는다. 지우는 동안 창을 남겨 두 번 누르기를 막고, 실패하면 그 자리에서 다시 누를 수 있게 직접 닫는다
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!busy.add(team.teamId)) return;
            setRunning(dialog, true, message);
            // 응답은 화면이 사라진 뒤에 올 수 있다. 기기 값 정리와 토스트는 앱 컨텍스트로 한다
            Context app = context.getApplicationContext();
            FirestoreRepo.get().deleteTeam(team.teamId, new RepoCallback<Void>() {
                @Override public void onResult(Void value) {
                    busy.remove(team.teamId);
                    forget(app, team.teamId, nextTeamId);
                    if (dialog.isShowing()) dialog.dismiss();
                    if (host.alive()) {
                        Toast.makeText(app, R.string.project_deleted, Toast.LENGTH_SHORT).show();
                        host.onDeleted();
                    } else if (watcher != null) {
                        watcher.run();
                    }
                }
                @Override public void onError(Exception e) {
                    busy.remove(team.teamId);
                    if (dialog.isShowing()) setRunning(dialog, false, message);
                    if (!host.alive()) return;
                    Toast.makeText(app, Ui.errorText(app, e), Toast.LENGTH_SHORT).show();
                }
            });
        });
        return dialog;
    }

    /**
     * 지운 프로젝트가 이 기기에 남긴 값을 치운다. 화면이 사라졌어도 한다.
     * "보는 중"은 지운 것이 바로 그 프로젝트일 때만 바꾼다 — 지우는 사이 다른 카드를 골랐다면 그 선택을 그대로 둔다.
     * 팀별로 기기에 값을 두는 곳이 늘면(예: 대화의 마지막 채팅방) 여기에 한 줄을 더한다.
     */
    public static boolean isDeleting(String teamId) { return busy.contains(teamId); }

    /** 혼자 남은 프로젝트에서 나가려 했는지. 저장소가 이 오류로 돌려보내면 화면은 지워진다는 것을 알린 뒤 leaveOrDeleteLast 를 부른다 (11/24) */
    static boolean isLastMember(Exception e) {
        return e instanceof RepoException && ((RepoException) e).messageRes == R.string.err_leave_last;
    }

    /** 혼자 남은 프로젝트에서 나갈 때의 확인 글. 프로젝트 삭제 창과 같은 안내를 덧붙인다 */
    static String leaveLastMessage(Context context, String teamName) {
        return context.getString(R.string.settings_leave_last_dialog, teamName)
                + "\n\n" + context.getString(R.string.project_delete_files);
    }

    public static void forget(Context app, String teamId, String nextTeamId) {
        HomePrefs.clear(app, teamId);
        ChatPrefs.clear(app, teamId);
        if (teamId.equals(CurrentProject.get(app))) CurrentProject.set(app, nextTeamId);
    }

    private static void setRunning(AlertDialog dialog, boolean running, String message) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!running);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!running);
        dialog.setCancelable(!running);
        dialog.setCanceledOnTouchOutside(!running);
        // 실패해서 돌아오면 무엇을 지우려던 것인지 다시 보여 준다
        dialog.setMessage(running ? dialog.getContext().getString(R.string.project_delete_running) : message);
    }
}
