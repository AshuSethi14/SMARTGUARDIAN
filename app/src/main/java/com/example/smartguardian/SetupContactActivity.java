package com.example.smartguardian;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class SetupContactActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "EmergencyPrefs";
    private static final String KEY_PHONE = "EmergencyPhone";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_setup_contact);

        EditText etPhoneNumber = findViewById(R.id.etPhoneNumber);
        Button btnSaveContact = findViewById(R.id.btnSaveContact);
        Button btnBack = findViewById(R.id.btnBack);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String savedPhone = prefs.getString(KEY_PHONE, "");
        etPhoneNumber.setText(savedPhone);

        btnSaveContact.setOnClickListener(v -> {
            String phone = etPhoneNumber.getText().toString().trim();
            if (!phone.isEmpty()) {
                SharedPreferences.Editor editor = prefs.edit();
                editor.putString(KEY_PHONE, phone);
                editor.apply();
                Toast.makeText(this, "Phone number saved", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Please enter a valid number", Toast.LENGTH_SHORT).show();
            }
        });

        btnBack.setOnClickListener(v -> finish());
    }
}