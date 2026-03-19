package com.example.smartguardian;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class SafetyCheckInActivity extends AppCompatActivity {

    private CountDownTimer countDownTimer;
    private TextView tvCountdown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_safety_check_in);

        tvCountdown = findViewById(R.id.tvCheckInCountdown);
        Button btnYes = findViewById(R.id.btnYes);
        Button btnNo = findViewById(R.id.btnNo);

        btnYes.setOnClickListener(v -> {
            countDownTimer.cancel();
            Toast.makeText(this, "Great! Stay safe.", Toast.LENGTH_SHORT).show();
            finish();
        });

        btnNo.setOnClickListener(v -> {
            countDownTimer.cancel();
            triggerEmergency();
        });

        startCountdown();
    }

    private void startCountdown() {
        countDownTimer = new CountDownTimer(30000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                tvCountdown.setText(String.valueOf(millisUntilFinished / 1000));
            }

            @Override
            public void onFinish() {
                triggerEmergency();
            }
        }.start();
    }

    private void triggerEmergency() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("TRIGGER_SOS", true);
        intent.putExtra("SOS_TYPE", "Safety Timer Expired - No Response");
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        super.onDestroy();
    }
}