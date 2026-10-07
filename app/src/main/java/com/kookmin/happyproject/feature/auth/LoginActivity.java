package com.kookmin.happyproject.feature.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.Templates;
import com.kookmin.happyproject.core.data.Session;

/** G01 가입 · 로그인 — 앱을 켜면 가장 먼저 뜨는 화면 */
public class LoginActivity extends AppCompatActivity {

    private View boxName;
    private EditText etName, etEmail, etPw;
    private TextView btnLogin, btnToggle, tvToggleHint;
    private boolean signUpMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 이미 로그인돼 있으면 바로 넘어간다
        if (Session.uid(this) > 0) { goNext(); return; }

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

        findViewById(R.id.btnForgot).setOnClickListener(v ->
                toast("학교 이메일로 재설정 링크를 보내는 기능은 다음 단계에서 붙입니다"));

        // 구글 로그인은 Firebase 연동 단계에서 붙인다. 지금은 눌러도 흐름이 끊기지 않게만 둔다
        findViewById(R.id.btnGoogle).setOnClickListener(v ->
                toast("구글 로그인은 Firebase 연동 뒤에 동작합니다"));

        setMode(false);
    }

    private void setMode(boolean signUp) {
        signUpMode = signUp;
        boxName.setVisibility(signUp ? View.VISIBLE : View.GONE);
        btnLogin.setText(signUp ? "회원가입" : "로그인");
        tvToggleHint.setText(signUp ? "이미 계정이 있나요?" : "계정이 없나요?");
        btnToggle.setText(signUp ? "로그인" : "회원가입");
    }

    private void submit() {
        String email = etEmail.getText().toString().trim();
        String pw = etPw.getText().toString().trim();
        if (email.isEmpty() || pw.isEmpty()) { toast("이메일과 비밀번호를 입력해 주세요"); return; }

        if (signUpMode) {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) { toast("이름을 입력해 주세요"); return; }
            long uid = Repos.auth(this).signUp(name, email, pw);
            if (uid < 0) { toast("이미 가입된 이메일이에요"); return; }
            Session.setUid(this, uid);
            goNext();
        } else {
            long uid = Repos.auth(this).login(email, pw);
            if (uid < 0) { toast("이메일이나 비밀번호가 맞지 않아요"); return; }
            Session.setUid(this, uid);
            goNext();
        }
    }

    /** 팀이 있으면 메인으로, 없으면 곧바로 팀 만들기 화면으로 */
    private void goNext() {
        long teamId = Repos.team(this).myTeam(Session.uid(this));
        Session.setTeamId(this, teamId);
        startActivity(new Intent(this, teamId > 0 ? MainActivity.class : TeamCreateActivity.class));
        finish();
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
}
