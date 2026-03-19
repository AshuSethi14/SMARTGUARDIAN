package com.example.smartguardian;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;

public class UserDetailsActivity extends AppCompatActivity {

    private TextInputEditText etName, etParentContact, etAltNumber, etLocation, etPinCode;
    private TextInputEditText etParentCode, etAltCode;
    private RadioGroup rgProfileType, rgGender;
    private TextView tvGenderLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_user_details);

        rgProfileType = findViewById(R.id.rgProfileType);
        rgGender = findViewById(R.id.rgGender);
        tvGenderLabel = findViewById(R.id.tvGenderLabel);
        
        etName = findViewById(R.id.etUserName);
        etParentCode = findViewById(R.id.etParentCode);
        etParentContact = findViewById(R.id.etParentContact);
        etAltCode = findViewById(R.id.etAltCode);
        etAltNumber = findViewById(R.id.etAltNumber);
        etLocation = findViewById(R.id.etLocation);
        etPinCode = findViewById(R.id.etPinCode);
        Button btnSubmit = findViewById(R.id.btnSubmitDetails);

        rgProfileType.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rbSenior) {
                tvGenderLabel.setVisibility(View.VISIBLE);
                rgGender.setVisibility(View.VISIBLE);
            } else {
                tvGenderLabel.setVisibility(View.GONE);
                rgGender.setVisibility(View.GONE);
            }
        });

        btnSubmit.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            String pCode = etParentCode.getText().toString().trim();
            String parentPhone = etParentContact.getText().toString().trim();
            String aCode = etAltCode.getText().toString().trim();
            String altPhone = etAltNumber.getText().toString().trim();
            String location = etLocation.getText().toString().trim();
            String pin = etPinCode.getText().toString().trim();

            if (name.isEmpty() || parentPhone.isEmpty() || pin.isEmpty() || pCode.isEmpty()) {
                Toast.makeText(this, "Please fill required fields", Toast.LENGTH_SHORT).show();
                return;
            }

            String fullParentPhone = pCode + parentPhone;
            String fullAltPhone = aCode + altPhone;

            String profileType;
            int selectedProfileId = rgProfileType.getCheckedRadioButtonId();
            if (selectedProfileId == R.id.rbFemale) {
                profileType = "FEMALE";
            } else if (selectedProfileId == R.id.rbSenior) {
                profileType = "SENIOR";
            } else {
                profileType = "GENERAL";
            }

            String gender = "NOT_SPECIFIED";
            if (profileType.equals("SENIOR")) {
                int genderId = rgGender.getCheckedRadioButtonId();
                if (genderId == R.id.rbMale) gender = "MALE";
                else if (genderId == R.id.rbFemaleSenior) gender = "FEMALE";
                else if (genderId == R.id.rbNotToSay) gender = "NOT_TO_STAY";
            }

            // Save details locally
            SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit();
            editor.putString("userName", name);
            editor.putString("profileType", profileType);
            editor.putString("gender", gender);
            editor.putString("parentPhone", fullParentPhone);
            editor.putString("altPhone", fullAltPhone);
            editor.putString("location", location);
            editor.putString("pinCode", pin);
            editor.putBoolean("isLoggedIn", true);
            editor.apply();

            startActivity(new Intent(UserDetailsActivity.this, MainActivity.class));
            finish();
        });
    }
}