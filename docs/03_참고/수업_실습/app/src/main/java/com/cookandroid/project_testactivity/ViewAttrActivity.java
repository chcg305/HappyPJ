package com.cookandroid.project_testactivity;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** 3주차_2 p44~p53 : 모든 뷰가 공통으로 갖는 XML 속성을 한 화면에서 비교한다. */
public class ViewAttrActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_view_attr);

        Button btnEnabled = (Button) findViewById(R.id.btnEnabled);
        btnEnabled.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(getApplicationContext(),
                        "enabled=true 라서 클릭됩니다", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
