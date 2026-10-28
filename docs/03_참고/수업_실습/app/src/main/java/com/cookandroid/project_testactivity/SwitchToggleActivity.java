package com.cookandroid.project_testactivity;

import android.os.Bundle;
import android.widget.CompoundButton;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.ToggleButton;

import androidx.appcompat.app.AppCompatActivity;

/** 3주차_3 p2 : 스위치와 토글버튼은 모양만 다를 뿐 용도는 거의 같다. */
public class SwitchToggleActivity extends AppCompatActivity {

    TextView tvState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_switch_toggle);

        tvState = (TextView) findViewById(R.id.tvState);
        Switch switch1 = (Switch) findViewById(R.id.switch1);
        ToggleButton toggle1 = (ToggleButton) findViewById(R.id.toggle1);

        CompoundButton.OnCheckedChangeListener listener =
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        tvState.setText(isChecked ? "켜짐(true)" : "꺼짐(false)");
                    }
                };
        switch1.setOnCheckedChangeListener(listener);
        toggle1.setOnCheckedChangeListener(listener);
    }
}
