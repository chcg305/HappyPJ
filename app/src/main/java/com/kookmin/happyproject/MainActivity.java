package com.kookmin.happyproject;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.kookmin.happyproject.feature.doc.DocFragment;
import com.kookmin.happyproject.feature.home.HomeFragment;
import com.kookmin.happyproject.feature.news.NewsFragment;
import com.kookmin.happyproject.feature.role.RoleFragment;
import com.kookmin.happyproject.feature.schedule.ScheduleFragment;

/**
 * 다섯 화면을 갈아 끼우는 자리.  담당 : 몸통(공통) — 이 파일은 고치지 않는다.
 *
 * 화면을 더 넣고 싶으면 몸통 담당자에게 말한다.
 * 각 화면 안에서 일어나는 일은 그 화면 담당자가 정한다.
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);

        BottomNavigationView nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) return show(new HomeFragment());
            if (id == R.id.nav_schedule) return show(new ScheduleFragment());
            if (id == R.id.nav_role) return show(new RoleFragment());
            if (id == R.id.nav_doc) return show(new DocFragment());
            if (id == R.id.nav_news) return show(new NewsFragment());
            return false;
        });

        if (saved == null) nav.setSelectedItemId(R.id.nav_home);
    }

    private boolean show(Fragment f) {
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.container, f)
                .commit();
        return true;
    }
}
