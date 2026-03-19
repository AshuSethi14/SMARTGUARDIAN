package com.example.smartguardian;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;

public class ProfileActivity extends AppCompatActivity {

    private TextInputEditText etName, etCountryCode, etParentContact, etAltNumber, etLocation, etPinCode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        etName = findViewById(R.id.etProfileName);
        etCountryCode = findViewById(R.id.etProfileCountryCode);
        etParentContact = findViewById(R.id.etProfileParentContact);
        etAltNumber = findViewById(R.id.etProfileAltNumber);
        etLocation = findViewById(R.id.etProfileLocation);
        etPinCode = findViewById(R.id.etProfilePinCode);
        Button btnSave = findViewById(R.id.btnUpdateProfile);
        Button btnLogout = findViewById(R.id.btnLogout);

        // Load existing data
        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        etName.setText(prefs.getString("userName", ""));
        etCountryCode.setText(prefs.getString("countryCode", "+91"));
        etParentContact.setText(prefs.getString("parentPhone", ""));
        etAltNumber.setText(prefs.getString("altPhone", ""));
        etLocation.setText(prefs.getString("location", ""));
        etPinCode.setText(prefs.getString("pinCode", ""));

        btnSave.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            String countryCode = etCountryCode.getText().toString().trim();
            String parentPhone = etParentContact.getText().toString().trim();
            String altPhone = etAltNumber.getText().toString().trim();
            String location = etLocation.getText().toString().trim();
            String pin = etPinCode.getText().toString().trim();

            if (name.isEmpty() || parentPhone.isEmpty() || pin.isEmpty()) {
                Toast.makeText(this, "Please fill required fields", Toast.LENGTH_SHORT).show();
                return;
            }

            if (!countryCode.startsWith("+")) {
                countryCode = "+" + countryCode;
            }

            SharedPreferences.Editor editor = prefs.edit();
            editor.putString("userName", name);
            editor.putString("countryCode", countryCode);
            editor.putString("parentPhone", parentPhone);
            editor.putString("altPhone", altPhone);
            editor.putString("location", location);
            editor.putString("pinCode", pin);
            editor.apply();

            // Also update the emergency contact (combined number)
            getSharedPreferences("EmergencyPrefs", MODE_PRIVATE)
                    .edit()
                    .putString("EmergencyPhone", countryCode + parentPhone)
                    .apply();

            Toast.makeText(this, "Profile Updated", Toast.LENGTH_SHORT).show();
            finish();
        });

        btnLogout.setOnClickListener(v -> {
            SharedPreferences.Editor editor = prefs.edit();
            editor.clear();
            editor.putBoolean("isLoggedIn", false);
            editor.apply();

            Intent intent = new Intent(ProfileActivity.this, LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }
}