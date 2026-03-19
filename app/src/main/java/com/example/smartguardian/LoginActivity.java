package com.example.smartguardian;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.FirebaseException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;

import java.util.concurrent.TimeUnit;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";
    private TextInputEditText etPhone, etOtp, etCountryCode;
    private View tilOtp, layoutPhone;
    private RadioGroup rgGender;
    private TextView tvGenderLabel;
    private Button btnAction;
    private boolean isOtpSent = false;
    private boolean isMockMode = false;
    private String mVerificationId;
    private PhoneAuthProvider.ForceResendingToken mResendToken;
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // Auto-login check
        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        if (prefs.getBoolean("isLoggedIn", false)) {
            startActivity(new Intent(LoginActivity.this, MainActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_login);

        mAuth = FirebaseAuth.getInstance();

        rgGender = findViewById(R.id.rgLoginGender);
        tvGenderLabel = findViewById(R.id.tvGenderLabel);
        etCountryCode = findViewById(R.id.etCountryCode);
        etPhone = findViewById(R.id.etLoginPhone);
        etOtp = findViewById(R.id.etOtp);
        tilOtp = findViewById(R.id.tilOtp);
        layoutPhone = findViewById(R.id.layoutPhone);
        btnAction = findViewById(R.id.btnLoginAction);

        btnAction.setOnClickListener(v -> {
            if (!isOtpSent) {
                attemptSendOtp();
            } else {
                attemptVerifyOtp();
            }
        });

        // If user wants to change number after OTP is sent
        layoutPhone.setOnLongClickListener(v -> {
            if (isOtpSent) resetLoginUI();
            return true;
        });
    }

    private void attemptSendOtp() {
        String code = etCountryCode.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        
        if (code.isEmpty() || !code.startsWith("+")) {
            Toast.makeText(this, "Enter valid country code (e.g. +91)", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (phone.length() < 10) {
            Toast.makeText(this, "Enter a valid phone number", Toast.LENGTH_SHORT).show();
            return;
        }

        saveGenderPreference();
        String fullPhoneNumber = code + phone;
        
        // Whitelist check
        if (fullPhoneNumber.equals("+918307666724") || fullPhoneNumber.equals("+918950612751")) {
            isMockMode = false;
            sendVerificationCode(fullPhoneNumber);
        } else {
            isMockMode = true;
            isOtpSent = true;
            
            tilOtp.setVisibility(View.VISIBLE);
            layoutPhone.setVisibility(View.GONE);
            rgGender.setVisibility(View.GONE);
            if (tvGenderLabel != null) tvGenderLabel.setVisibility(View.GONE);
            
            btnAction.setText("Verify OTP");
            Toast.makeText(this, "Developer Mode: Enter any 6-digit OTP", Toast.LENGTH_LONG).show();
        }
    }

    private void attemptVerifyOtp() {
        String otp = etOtp.getText().toString().trim();
        if (otp.length() < 6) {
            Toast.makeText(this, "Enter the 6-digit OTP", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (isMockMode) {
            Intent intent = new Intent(LoginActivity.this, UserDetailsActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        } else if (mVerificationId != null) {
            verifyCode(otp);
        }
    }

    private void saveGenderPreference() {
        String gender = "NOT_SPECIFIED";
        int checkedId = rgGender.getCheckedRadioButtonId();
        
        if (checkedId == R.id.rbLoginFemale) gender = "FEMALE";
        else if (checkedId == R.id.rbLoginMale) gender = "MALE";
        else if (checkedId == R.id.rbLoginPreferNot) gender = "PREFER_NOT_TO_SAY";

        getSharedPreferences("UserPrefs", MODE_PRIVATE).edit().putString("gender", gender).apply();
    }

    private void sendVerificationCode(String fullPhoneNumber) {
        btnAction.setEnabled(false);
        btnAction.setText("Requesting OTP...");

        PhoneAuthOptions options = PhoneAuthOptions.newBuilder(mAuth)
                .setPhoneNumber(fullPhoneNumber)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(this)
                .setCallbacks(new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    @Override
                    public void onVerificationCompleted(@NonNull PhoneAuthCredential credential) {
                        signInWithCredential(credential);
                    }

                    @Override
                    public void onVerificationFailed(@NonNull FirebaseException e) {
                        btnAction.setEnabled(true);
                        btnAction.setText("Get OTP");
                        Log.e(TAG, "OTP Fail", e);
                        
                        if (e instanceof FirebaseAuthInvalidCredentialsException) {
                            Toast.makeText(LoginActivity.this, "Invalid Format", Toast.LENGTH_SHORT).show();
                        } else if (e instanceof FirebaseTooManyRequestsException) {
                            Toast.makeText(LoginActivity.this, "Quota exceeded. Try later.", Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(LoginActivity.this, "Error: " + e.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onCodeSent(@NonNull String verificationId, @NonNull PhoneAuthProvider.ForceResendingToken token) {
                        mVerificationId = verificationId;
                        mResendToken = token;
                        isOtpSent = true;
                        
                        tilOtp.setVisibility(View.VISIBLE);
                        layoutPhone.setVisibility(View.GONE);
                        rgGender.setVisibility(View.GONE);
                        if (tvGenderLabel != null) tvGenderLabel.setVisibility(View.GONE);
                        
                        btnAction.setEnabled(true);
                        btnAction.setText("Verify OTP");
                        Toast.makeText(LoginActivity.this, "OTP Sent", Toast.LENGTH_SHORT).show();
                    }
                })
                .build();
        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    private void resetLoginUI() {
        isOtpSent = false;
        isMockMode = false;
        tilOtp.setVisibility(View.GONE);
        layoutPhone.setVisibility(View.VISIBLE);
        rgGender.setVisibility(View.VISIBLE);
        if (tvGenderLabel != null) tvGenderLabel.setVisibility(View.VISIBLE);
        btnAction.setText("Get OTP");
    }

    private void verifyCode(String code) {
        btnAction.setEnabled(false);
        btnAction.setText("Verifying...");
        PhoneAuthCredential credential = PhoneAuthProvider.getCredential(mVerificationId, code);
        signInWithCredential(credential);
    }

    private void signInWithCredential(PhoneAuthCredential credential) {
        mAuth.signInWithCredential(credential)
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful()) {
                        Intent intent = new Intent(LoginActivity.this, UserDetailsActivity.class);
                        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                        finish();
                    } else {
                        btnAction.setEnabled(true);
                        btnAction.setText("Verify OTP");
                        String error = task.getException() != null ? task.getException().getMessage() : "Unknown Error";
                        Toast.makeText(LoginActivity.this, "Verification Failed: " + error, Toast.LENGTH_SHORT).show();
                    }
                });
    }
}