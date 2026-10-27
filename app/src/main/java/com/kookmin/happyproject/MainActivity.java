package com.kookmin.happyproject;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.kookmin.happyproject.auth.LoginActivity;
import com.kookmin.happyproject.auth.TeamCreateActivity;
import com.kookmin.happyproject.chat.ChatFragment;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.doc.DocFragment;
import com.kookmin.happyproject.home.HomeFragment;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.role.RoleFragment;
import com.kookmin.happyproject.schedule.ScheduleFragment;

import java.util.List;

/** 몸통 — 하단 탭 다섯 개.  담당 : 박재현 */
public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;
    // 상태 저장 뒤에 도착한 화면 전환. 버리면 탭이 빈 채로 남으므로 화면이 다시 보일 때 붙인다
    private Fragment pending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 앱 실행 → 로그인한 적 있나? (마스터 5.2)
        if (FirestoreRepo.get().currentUid().isEmpty()) {
            go(LoginActivity.class);
            return;
        }

        setContentView(R.layout.activity_main);
        bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) showFragment(new HomeFragment());
            else if (id == R.id.nav_chat) showFragment(new ChatFragment());
            else if (id == R.id.nav_role) showFragment(new RoleFragment());
            else if (id == R.id.nav_doc) showFragment(new DocFragment());
            else if (id == R.id.nav_schedule) showFragment(new ScheduleFragment());
            else return false;
            return true;
        });

        // 저장된 상태가 있어도 프래그먼트가 비어 있을 수 있다(첫 응답이 오기 전에 화면이 다시 만들어진 경우). 그래서 상태가 아니라 실제로 붙은 화면을 본다
        if (getSupportFragmentManager().findFragmentById(R.id.fragmentContainer) == null) pickProjectThenShowHome();
    }

    /**
     * 네 탭은 "지금 보는 프로젝트" 하나만 다룬다. 그래서 탭을 열기 전에 그 값이 내 프로젝트 중 하나인지 맞춰 둔다.
     * 나간 팀이나 다른 계정의 팀이 남아 있으면 탭마다 "프로젝트를 찾지 못했어요"가 뜨기 때문이다.
     */
    private void pickProjectThenShowHome() {
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override
            public void onResult(List<Team> teams) {
                if (teams.isEmpty()) {
                    // TODO(홈 담당) v1.1 — 홈이 "프로젝트가 없어요" 빈 상태를 갖추면 여기서 팀 만들기로 보내지 않고 홈을 보여 준다
                    go(TeamCreateActivity.class);
                    return;
                }
                String current = CurrentProject.get(MainActivity.this);
                boolean stillMine = false;
                for (Team t : teams) if (t.teamId.equals(current)) stillMine = true;
                if (!stillMine) CurrentProject.set(MainActivity.this, teams.get(0).teamId);
                showFragment(new HomeFragment());
            }

            @Override
            public void onError(Exception e) {
                showFragment(new HomeFragment());
            }
        });
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if (pending != null) showFragment(pending);
    }

    private void go(Class<?> screen) {
        Intent i = new Intent(this, screen);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void showFragment(Fragment fragment) {
        FragmentManager fm = getSupportFragmentManager();
        if (isFinishing()) return;
        // 저장소 콜백은 나중에 오므로 그사이 상태가 저장됐을 수 있다. 그때 commit 하면 예외가 나니 미뤘다가 onPostResume 에서 붙인다
        if (fm.isStateSaved()) { pending = fragment; return; }
        pending = null;
        fm.beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }
}
