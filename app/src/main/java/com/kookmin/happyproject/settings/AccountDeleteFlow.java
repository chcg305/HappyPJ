package com.kookmin.happyproject.settings;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.auth.LoginActivity;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.AccountDeleteCheck;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/** 마이페이지와 설정에서 공유한다. 회전 중에도 한 번 시작한 삭제 결과를 잃지 않는다 (D-11~13). */
public class AccountDeleteFlow extends DialogFragment {
    private static final String TAG = "accountDelete";
    private boolean busy, checked, blocked, deleted;
    private String detail = "", error = "";
    private Context app;
    private View form;

    public static void show(FragmentManager manager) {
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        AccountDeleteFlow dialog = new AccountDeleteFlow();
        Bundle args = new Bundle();
        args.putString("uid", FirestoreRepo.get().currentUid());
        dialog.setArguments(args);
        dialog.show(manager, TAG);
    }
    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        // ViewModel 없이 실행 중인 비동기 작업의 소유자를 유지한다. 뷰는 회전 때 새로 바인딩한다.
        setRetainInstance(true);
        app = requireContext().getApplicationContext();
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_account_delete, null);
        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setTitle(R.string.account_delete)
                .setView(form).setNegativeButton(R.string.account_cancel, null).setPositiveButton(R.string.account_continue, null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (busy) return;
                if (deleted) finishLocal();
                else if (!checked) check();
                else if (!blocked) delete();
            });
            render();
        });
        return dialog;
    }
    @Override public void onDestroyView() { form = null; super.onDestroyView(); }

    private void render() {
        if (!isAdded() || form == null || !(getDialog() instanceof AlertDialog)) return;
        AlertDialog dialog = (AlertDialog) getDialog();
        ((TextView) form.findViewById(R.id.tvDeleteDetail)).setText(detail);
        ((TextView) form.findViewById(R.id.tvDeleteError)).setText(error);
        form.findViewById(R.id.tvDeleteError).setVisibility(error.isEmpty() ? View.GONE : View.VISIBLE);
        form.findViewById(R.id.etDeletePassword).setVisibility(checked && !blocked && !deleted ? View.VISIBLE : View.GONE);
        form.findViewById(R.id.etDeletePassword).setEnabled(!busy);
        form.findViewById(R.id.progressDelete).setVisibility(busy ? View.VISIBLE : View.GONE);
        form.findViewById(R.id.tvDeleteProgress).setVisibility(busy ? View.VISIBLE : View.GONE);
        setCancelable(!busy);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!busy);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!busy && !blocked);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(deleted ? R.string.account_retry : checked ? R.string.account_delete : R.string.account_continue);
    }

    private void check() {
        busy = true; error = ""; render();
        FirestoreRepo.get().loadAccountDeleteCheck(new RepoCallback<AccountDeleteCheck>() {
            @Override public void onResult(AccountDeleteCheck check) {
                busy = false; checked = true; blocked = !check.transferProjectNames.isEmpty();
                detail = blocked ? app.getString(R.string.account_delete_blocked, names(check.transferProjectNames))
                        : check.soloProjectNames.isEmpty() ? "" : app.getString(R.string.account_delete_solo, names(check.soloProjectNames));
                render();
            }
            @Override public void onError(Exception e) {
                busy = false;
                if (e instanceof com.kookmin.happyproject.data.RepoException
                        && ((com.kookmin.happyproject.data.RepoException) e).messageRes == R.string.account_delete_resume) {
                    checked = true;
                    detail = app.getString(R.string.account_delete_resume);
                } else error = Ui.errorText(app, e);
                render();
            }
        });
    }
    private String names(List<String> values) {
        List<String> names = new ArrayList<>();
        for (String value : values) names.add(value == null || value.trim().isEmpty() ? app.getString(R.string.account_project_unnamed) : value);
        return TextUtils.join(", ", names);
    }
    private void delete() {
        EditText input = form.findViewById(R.id.etDeletePassword);
        String password = input.getText().toString();
        if (password.isEmpty()) { input.setError(getString(R.string.account_delete_password)); return; }
        if (getArguments() == null || !FirestoreRepo.get().currentUid().equals(getArguments().getString("uid"))) {
            error = getString(R.string.err_need_login); render(); return;
        }
        busy = true; error = ""; input.setText(""); render();
        FirestoreRepo.get().deleteAccount(password, new RepoCallback<Void>() {
            @Override public void onResult(Void v) { deleted = true; busy = false; finishLocal(); }
            @Override public void onError(Exception e) {
                busy = false;
                // "남은 단계부터 이어서"는 정리가 시작된 뒤 멈췄을 때만 맞는 말이다. 비밀번호가 틀려 아무것도 지우지 않은
                // 경우에 붙이면 일부가 지워진 것처럼 읽힌다. (재인증은 모든 삭제보다 먼저 한다)
                boolean nothingStarted = e instanceof com.kookmin.happyproject.data.RepoException
                        && (((com.kookmin.happyproject.data.RepoException) e).messageRes == R.string.account_password_wrong
                        || ((com.kookmin.happyproject.data.RepoException) e).messageRes == R.string.account_delete_busy);
                error = nothingStarted ? Ui.errorText(app, e)
                        : Ui.errorText(app, e) + "\n" + app.getString(R.string.account_delete_retry);
                render();
            }
        });
    }
    public static boolean needsLocalCleanup(Context context) {
        return AccountLocalData.pending(context) && FirestoreRepo.get().currentUid().isEmpty();
    }

    public static boolean awaitingAuthDelete(Context context, String uid) {
        return !uid.isEmpty() && uid.equals(context.getSharedPreferences("account_cleanup", Context.MODE_PRIVATE)
                .getString("uid", ""));
    }

    public static void completeLocalCleanup(Context context, RepoCallback<Void> callback) {
        Context app = context.getApplicationContext();
        if (!FirestoreRepo.get().currentUid().isEmpty()) {
            callback.onError(new com.kookmin.happyproject.data.RepoException(R.string.account_delete_busy)); return;
        }
        if (!AccountLocalData.clear(app)) {
            callback.onError(new com.kookmin.happyproject.data.RepoException(R.string.account_delete_local_retry)); return;
        }
        FirestoreRepo.get().clearAccountLocalCache(new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                if (AccountLocalData.setPending(app, false)) callback.onResult(null);
                else callback.onError(new com.kookmin.happyproject.data.RepoException(R.string.account_delete_local_retry));
            }
            @Override public void onError(Exception e) { callback.onError(e); }
        });
    }

    private void finishLocal() {
        if (!AccountLocalData.setPending(app, true)) { error = app.getString(R.string.account_delete_local_retry); render(); return; }
        // 이전 화면과 초안을 먼저 종료한 뒤 로그인 화면에서 SDK 디스크 캐시까지 정리한다.
        if (getActivity() != null) getActivity().finish();
        Intent intent = new Intent(app, LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        app.startActivity(intent);
    }
}
