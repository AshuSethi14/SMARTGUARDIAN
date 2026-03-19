package com.example.smartguardian;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class EmergencyActivity extends AppCompatActivity {

    private TextView tvCountdown;
    private CountDownTimer countDownTimer;
    private String severity;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_emergency);

        tvCountdown = findViewById(R.id.tvCountdownTimer);
        Button btnCancel = findViewById(R.id.btnCancelEmergency);

        severity = getIntent().getStringExtra("SEVERITY");

        btnCancel.setOnClickListener(v -> {
            countDownTimer.cancel();
            finish();
        });

        startCountdown();
    }

    private void startCountdown() {
        countDownTimer = new CountDownTimer(5000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                tvCountdown.setText(String.valueOf(millisUntilFinished / 1000 + 1));
            }

            @Override
            public void onFinish() {
                Intent intent = new Intent(EmergencyActivity.this, EmergencyAlertActivity.class);
                intent.putExtra("SEVERITY", severity);
                startActivity(intent);
                finish();
            }
        }.start();
    }
}