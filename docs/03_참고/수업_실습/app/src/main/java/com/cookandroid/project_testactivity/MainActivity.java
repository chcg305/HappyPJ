package com.cookandroid.project_testactivity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

/** 3주차 실습 목차. 버튼을 누르면 각 실습 액티비티를 Intent로 호출한다. */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        link(R.id.btn01, BaseAppActivity.class);
        link(R.id.btn02, TestActivityMain.class);
        link(R.id.btn03, ViewAttrActivity.class);
        link(R.id.btn04, TextViewActivity.class);
        link(R.id.btn05, SwitchToggleActivity.class);
        link(R.id.btn06, ImageViewActivity.class);
        link(R.id.btn07, LinearLayoutActivity.class);
        link(R.id.btn08, RelativeLayoutActivity.class);
        link(R.id.btn09, TableLayoutActivity.class);
        link(R.id.btn10, GridLayoutActivity.class);
        link(R.id.btn11, FrameLayoutActivity.class);
        link(R.id.btn12, ConstraintLayoutActivity.class);
    }

    private void link(int buttonId, final Class<?> target) {
        Button button = (Button) findViewById(buttonId);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(getApplicationContext(), target);
                startActivity(intent);
            }
        });
    }
}
