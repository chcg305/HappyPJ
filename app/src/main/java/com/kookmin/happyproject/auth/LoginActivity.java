package com.kookmin.happyproject.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.User;
import com.kookmin.happyproject.ui.Ui;

/** S-01 (G01) 로그인 · 회원가입.  담당 : 몸통(박재현) */
public class LoginActivity extends AppCompatActivity {

    private View boxName;
    private EditText etName, etEmail, etPw;
    private TextView btnLogin, btnToggle, tvToggleHint;
    private boolean signUpMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        boxName = findViewById(R.id.boxName);
        etName = findViewById(R.id.etName);
        etEmail = findViewById(R.id.etEmail);
        etPw = findViewById(R.id.etPw);
        btnLogin = findViewById(R.id.btnLogin);
        btnToggle = findViewById(R.id.btnToggle);
        tvToggleHint = findViewById(R.id.tvToggleHint);

        btnLogin.setOnClickListener(v -> submit());
        btnToggle.setOnClickListener(v -> setMode(!signUpMode));
        findViewById(R.id.btnForgot).setOnClickListener(v -> toast(getString(R.string.login_forgot_later)));
        // 구글 로그인은 Firebase 연동 단계에서 붙인다. 지금은 눌러도 흐름이 끊기지 않게만 둔다
        findViewById(R.id.btnGoogle).setOnClickListener(v -> toast(getString(R.string.login_google_later)));

        setMode(false);
    }

    private void setMode(boolean signUp) {
        signUpMode = signUp;
        boxName.setVisibility(signUp ? View.VISIBLE : View.GONE);
        btnLogin.setText(signUp ? R.string.login_btn_signup : R.string.login_btn_login);
        tvToggleHint.setText(signUp ? R.string.login_has_account : R.string.login_tv_toggle_hint);
        btnToggle.setText(signUp ? R.string.login_btn_login : R.string.login_btn_signup);
    }

    private void submit() {
        String email = etEmail.getText().toString().trim();
        String pw = etPw.getText().toString().trim();
        if (email.isEmpty() || pw.isEmpty()) { toast(getString(R.string.login_need_email_pw)); return; }

        RepoCallback<User> done = new RepoCallback<User>() {
            @Override public void onResult(User user) { goHome(); }
            @Override public void onError(Exception e) { toast(Ui.errorText(LoginActivity.this, e)); }
        };
        btnLogin.setEnabled(false);
        if (signUpMode) {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) { btnLogin.setEnabled(true); toast(getString(R.string.login_need_name)); return; }
            FirestoreRepo.get().signUp(name, email, pw, wrap(done));
        } else {
            FirestoreRepo.get().signIn(email, pw, wrap(done));
        }
    }

    // 실패하면 버튼을 다시 살린다. 두 번 눌러 계정이 두 개 생기는 일을 막으려고 보내는 동안은 꺼 둔다
    private RepoCallback<User> wrap(RepoCallback<User> inner) {
        return new RepoCallback<User>() {
            // 종료된 로그인 화면이 새 화면을 열지 않게 한다 (홈 F-01, S-01).
            @Override public void onResult(User u) {
                if (isFinishing() || isDestroyed()) return;
                inner.onResult(u);
            }
            @Override public void onError(Exception e) {
                if (isFinishing() || isDestroyed()) return;
                btnLogin.setEnabled(true);
                inner.onError(e);
            }
        };
    }

    /** 팀이 있든 없든 늘 홈으로 간다 (마스터 v1.1). 프로젝트가 없을 때의 길은 MainActivity가 정한다 */
    private void goHome() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
}
