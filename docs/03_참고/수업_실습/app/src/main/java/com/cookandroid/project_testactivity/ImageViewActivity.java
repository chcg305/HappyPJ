package com.cookandroid.project_testactivity;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** 3주차_3 p3~p7 : drawable 폴더의 그림을 이미지뷰·이미지버튼으로 출력한다. */
public class ImageViewActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_imageview);

        ImageButton imgBtn = (ImageButton) findViewById(R.id.imgBtn);
        imgBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(getApplicationContext(),
                        "이미지버튼을 눌렀어요", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
