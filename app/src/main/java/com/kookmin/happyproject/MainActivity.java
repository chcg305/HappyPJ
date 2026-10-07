package com.kookmin.happyproject;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import android.os.Bundle;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.kookmin.happyproject.doc.DocFragment;
import com.kookmin.happyproject.home.HomeFragment;
import com.kookmin.happyproject.news.NewsFragment;
import com.kookmin.happyproject.role.RoleFragment;
import com.kookmin.happyproject.schedule.ScheduleFragment;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);

        if (savedInstanceState == null) {
            showFragment(new HomeFragment());
        }

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                showFragment(new HomeFragment());
                return true;
            } else if (id == R.id.nav_schedule) {
                showFragment(new ScheduleFragment());
                return true;
            } else if (id == R.id.nav_role) {
                showFragment(new RoleFragment());
                return true;
            } else if (id == R.id.nav_doc) {
                showFragment(new DocFragment());
                return true;
            } else if (id == R.id.nav_news) {
                showFragment(new NewsFragment());
                return true;
            }
            return false;
        });
    }

    private void showFragment(Fragment fragment) {
        FragmentManager fm = getSupportFragmentManager();
        fm.beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }
}
