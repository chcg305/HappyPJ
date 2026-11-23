package com.kookmin.happyproject.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Patterns;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.AccountPolicy;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.RepoException;
import com.kookmin.happyproject.legal.LegalSheet;
import com.kookmin.happyproject.model.User;
import com.kookmin.happyproject.ui.Ui;
import com.kookmin.happyproject.settings.AccountDeleteFlow;

/** S-01 로그인 · 회원가입. 출시 계정 요구사항 A·B. */
public class LoginActivity extends AppCompatActivity {
    static final String EXTRA_RESUME_UID = "accountDeleteResumeUid";
    private String resumeUid = "";
    private EditText etName, etEmail, etPw;
    private TextView btnLogin, btnToggle, tvToggleHint, tvGuard;
    private CheckBox cbAll, cbTerms, cbPrivacy, cbAge;
    private boolean signUpMode, busy, updatingConsent, cleaning;
    private String cleanupError = "";
    private AuthGuard guard;
    private AlertDialog resetDialog;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!busy && !resumeUid.isEmpty() && !resumeUid.equals(FirestoreRepo.get().currentUid())) {
                restartLogin(); return;
            }
            updateButton(); main.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_login);
        guard = new AuthGuard(this);
        etName = findViewById(R.id.etName); etEmail = findViewById(R.id.etEmail); etPw = findViewById(R.id.etPw);
        btnLogin = findViewById(R.id.btnLogin); btnToggle = findViewById(R.id.btnToggle);
        tvToggleHint = findViewById(R.id.tvToggleHint); tvGuard = findViewById(R.id.tvAuthGuard);
        cbAll = findViewById(R.id.cbConsentAll); cbTerms = findViewById(R.id.cbConsentTerms);
        cbPrivacy = findViewById(R.id.cbConsentPrivacy); cbAge = findViewById(R.id.cbConsentAge);
        cbAll.setOnCheckedChangeListener((button, checked) -> {
            if (updatingConsent) return;
            updatingConsent = true;
            cbTerms.setChecked(checked); cbPrivacy.setChecked(checked); cbAge.setChecked(checked);
            updatingConsent = false; updateButton();
        });
        for (CheckBox box : new CheckBox[]{cbTerms, cbPrivacy, cbAge}) box.setOnCheckedChangeListener((b, checked) -> {
            if (updatingConsent) return;
            updatingConsent = true; cbAll.setChecked(consented()); updatingConsent = false; updateButton();
        });
        btnLogin.setOnClickListener(v -> submit());
        btnToggle.setOnClickListener(v -> {
            if (resumeUid.isEmpty()) setMode(!signUpMode);
            else if (!busy) {
                if (resumeUid.equals(FirestoreRepo.get().currentUid())) FirestoreRepo.get().signOut();
                restartLogin();
            }
        });
        findViewById(R.id.btnForgot).setOnClickListener(v -> passwordReset());
        findViewById(R.id.btnTerms).setOnClickListener(v -> legal(LegalSheet.TERMS));
        findViewById(R.id.btnPrivacy).setOnClickListener(v -> legal(LegalSheet.PRIVACY));
        findViewById(R.id.btnConsentTerms).setOnClickListener(v -> legal(LegalSheet.TERMS));
        findViewById(R.id.btnConsentPrivacy).setOnClickListener(v -> legal(LegalSheet.PRIVACY));
        setMode(state != null && state.getBoolean("signUpMode"));
        cleaning = AccountDeleteFlow.needsLocalCleanup(this);
        if (cleaning) { busy = true; updateButton(); main.post(this::cleanDeletedAccount); }
        else {
            String uid = FirestoreRepo.get().currentUid();
            String target = getIntent().getStringExtra(EXTRA_RESUME_UID);
            if (!uid.isEmpty() && (uid.equals(target) || AccountDeleteFlow.awaitingAuthDelete(this, uid)))
                showResume(uid);
        }
    }

    @Override protected void onStart() { super.onStart(); main.post(tick); }
    @Override protected void onStop() { main.removeCallbacks(tick); super.onStop(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("signUpMode", signUpMode); super.onSaveInstanceState(state);
    }
    @Override protected void onDestroy() {
        if (resetDialog != null) resetDialog.dismiss();
        super.onDestroy();
    }
    private boolean alive() { return !isFinishing() && !isDestroyed(); }
    private void legal(String kind) { LegalSheet.open(getSupportFragmentManager(), kind); }
    private boolean consented() { return cbTerms.isChecked() && cbPrivacy.isChecked() && cbAge.isChecked(); }

    private void setMode(boolean signUp) {
        if (busy || cleaning) return;
        signUpMode = signUp;
        findViewById(R.id.boxName).setVisibility(signUp ? View.VISIBLE : View.GONE);
        findViewById(R.id.llConsent).setVisibility(signUp ? View.VISIBLE : View.GONE);
        findViewById(R.id.tvPasswordRule).setVisibility(signUp ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnForgot).setVisibility(signUp ? View.GONE : View.VISIBLE);
        btnLogin.setText(signUp ? R.string.login_btn_signup : R.string.login_btn_login);
        tvToggleHint.setText(signUp ? R.string.login_has_account : R.string.login_tv_toggle_hint);
        btnToggle.setText(signUp ? R.string.login_btn_login : R.string.login_btn_signup);
        updateButton();
    }

    private void updateButton() {
        if (cleaning) {
            btnLogin.setText(R.string.account_retry); btnLogin.setEnabled(!busy);
            btnToggle.setEnabled(false); findViewById(R.id.btnForgot).setEnabled(false); etEmail.setEnabled(false); etPw.setEnabled(false); etName.setEnabled(false);
            findViewById(R.id.progressAccount).setVisibility(busy ? View.VISIBLE : View.GONE);
            tvGuard.setVisibility(View.VISIBLE);
            tvGuard.setText(cleanupError.isEmpty() ? getString(R.string.account_processing) : cleanupError);
            return;
        }
        if (!resumeUid.isEmpty()) {
            btnLogin.setEnabled(!busy);
            btnToggle.setEnabled(!busy);
            etEmail.setEnabled(false);
            etPw.setEnabled(!busy);
            findViewById(R.id.progressAccount).setVisibility(busy ? View.VISIBLE : View.GONE);
            tvGuard.setVisibility(View.VISIBLE);
            tvGuard.setText(R.string.account_delete_resume);
            return;
        }
        long left = guard.remaining(System.currentTimeMillis());
        tvGuard.setVisibility(!signUpMode && left > 0 ? View.VISIBLE : View.GONE);
        if (left > 0) {
            long seconds = (left + 999) / 1000;
            tvGuard.setText(getString(R.string.account_login_locked, seconds / 60, seconds % 60));
        }
        btnLogin.setEnabled(!busy && (signUpMode ? consented() : left == 0));
        btnToggle.setEnabled(!busy);
        findViewById(R.id.btnForgot).setEnabled(!busy);
        etEmail.setEnabled(!busy); etPw.setEnabled(!busy); etName.setEnabled(!busy);
        for (CheckBox box : new CheckBox[]{cbAll, cbTerms, cbPrivacy, cbAge}) box.setEnabled(!busy);
        findViewById(R.id.progressAccount).setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void submit() {
        if (cleaning) { if (!busy) cleanDeletedAccount(); return; }
        if (!resumeUid.isEmpty()) { if (!busy) finishDeletion(); return; }
        if (busy || !signUpMode && guard.remaining(System.currentTimeMillis()) > 0) return;
        String email = etEmail.getText().toString().trim(), password = etPw.getText().toString();
        if (email.isEmpty() || password.isEmpty()) { toast(getString(R.string.login_need_email_pw)); return; }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) { etEmail.setError(getString(R.string.account_email_invalid)); return; }
        String name = etName.getText().toString().trim();
        if (signUpMode) {
            if (name.isEmpty()) { etName.setError(getString(R.string.login_need_name)); return; }
            if (!consented()) { toast(getString(R.string.account_consent_needed)); return; }
            if (!AccountPolicy.validNewPassword(password)) { etPw.setError(getString(R.string.account_password_rule)); return; }
        }
        final boolean signup = signUpMode;
        busy = true; updateButton();
        // 회전 후에도 실패 횟수는 기록한다. 화면을 만지는 콜백만 수명 확인 뒤에 실행한다.
        RepoCallback<User> done = new RepoCallback<User>() {
            @Override public void onResult(User user) {
                guard.clear();
                if (!alive()) return;
                busy = false;
                etPw.setText("");
                goHome();
            }
            @Override public void onError(Exception e) {
                int res = e instanceof RepoException ? ((RepoException) e).messageRes : R.string.err_unknown;
                if (!signup) {
                    if (res == R.string.account_too_many) guard.lock(System.currentTimeMillis());
                    else if (res == R.string.account_login_wrong || res == R.string.err_wrong_login) guard.failed(System.currentTimeMillis());
                }
                if (!alive()) return;
                busy = false;
                if (res == R.string.account_delete_resume) {
                    guard.clear();
                    showResume(FirestoreRepo.get().currentUid());
                } else {
                    updateButton(); toast(Ui.errorText(LoginActivity.this, e));
                }
            }
        };
        if (signup) FirestoreRepo.get().signUpWithConsent(name, email, password, getString(R.string.legal_terms_version), done);
        else FirestoreRepo.get().signInForAccount(email, password, done);
    }

    private void showResume(String uid) {
        if (!AccountDeleteFlow.awaitingAuthDelete(this, uid) || !uid.equals(FirestoreRepo.get().currentUid())) {
            restartLogin(); return;
        }
        setMode(false);
        resumeUid = uid;
        getIntent().putExtra(EXTRA_RESUME_UID, uid);
        etEmail.setText(FirestoreRepo.get().currentEmail());
        etPw.setText("");
        btnLogin.setText(R.string.account_finish_delete);
        btnToggle.setText(R.string.account_other_login);
        tvToggleHint.setVisibility(View.GONE);
        findViewById(R.id.btnForgot).setVisibility(View.GONE);
        updateButton();
    }

    private void finishDeletion() {
        FirestoreRepo repo = FirestoreRepo.get();
        if (!resumeUid.equals(repo.currentUid())) { restartLogin(); return; }
        String password = etPw.getText().toString();
        if (password.isEmpty()) { etPw.setError(getString(R.string.account_delete_password)); return; }
        busy = true;
        etPw.setText("");
        updateButton();
        repo.deleteAccount(password, new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (alive()) restartLogin();
            }
            @Override public void onError(Exception e) {
                if (!alive()) return;
                busy = false;
                if (!resumeUid.equals(repo.currentUid())) { restartLogin(); return; }
                updateButton();
                toast(Ui.errorText(LoginActivity.this, e));
            }
        });
    }

    private void restartLogin() {
        startActivity(new Intent(this, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    private void cleanDeletedAccount() {
        if (!alive()) return;
        busy = true; cleanupError = ""; updateButton();
        AccountDeleteFlow.completeLocalCleanup(this, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                if (!alive()) return;
                busy = false; cleaning = false; setMode(false);
                toast(getString(R.string.account_device_cleaned));
            }
            @Override public void onError(Exception e) {
                if (!alive()) return;
                busy = false; cleanupError = getString(R.string.account_delete_local_retry); updateButton();
            }
        });
    }

    private void passwordReset() {
        if (resetDialog != null && resetDialog.isShowing()) return;
        View form = getLayoutInflater().inflate(R.layout.dialog_account_input, null);
        EditText email = form.findViewById(R.id.etAccountInput);
        email.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setHint(R.string.login_et_email_hint); email.setText(etEmail.getText());
        email.setSaveEnabled(false);
        TextView error = form.findViewById(R.id.tvAccountInputError);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.account_reset_title).setView(form)
                .setNegativeButton(R.string.account_cancel, null).setPositiveButton(R.string.account_reset_send, null).create();
        resetDialog = dialog;
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = email.getText().toString().trim();
            if (value.isEmpty()) { email.setError(getString(R.string.account_email_empty)); return; }
            if (!Patterns.EMAIL_ADDRESS.matcher(value).matches()) { email.setError(getString(R.string.account_email_invalid)); return; }
            v.setEnabled(false); email.setEnabled(false); error.setVisibility(View.GONE);
            form.findViewById(R.id.progressAccountInput).setVisibility(View.VISIBLE);
            FirestoreRepo.get().sendPasswordReset(value, new RepoCallback<Void>() {
                @Override public void onResult(Void ignored) {
                    if (!alive() || !dialog.isShowing()) return;
                    dialog.dismiss(); toast(getString(R.string.account_reset_sent));
                }
                @Override public void onError(Exception e) {
                    if (!alive() || !dialog.isShowing()) return;
                    v.setEnabled(true); email.setEnabled(true);
                    form.findViewById(R.id.progressAccountInput).setVisibility(View.GONE);
                    error.setText(Ui.errorText(LoginActivity.this, e)); error.setVisibility(View.VISIBLE);
                }
            });
        }));
        dialog.show();
    }

    private void goHome() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent); finish();
    }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}
