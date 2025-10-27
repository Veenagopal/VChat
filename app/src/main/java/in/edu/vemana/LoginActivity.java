package in.edu.vemana;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

public class LoginActivity extends AppCompatActivity {

    EditText editPhone;
    Button btnLogin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO); // ← Force light theme

        setContentView(R.layout.activity_login);

        editPhone = findViewById(R.id.editPhone);
        btnLogin = findViewById(R.id.btnLogin);

        btnLogin.setOnClickListener(v -> {
            String phone = editPhone.getText().toString().trim();
            phone = "+91"+phone;
            if (phone.isEmpty()) {
                Toast.makeText(this, "Enter phone number", Toast.LENGTH_SHORT).show();
                return;
            }

            // Save to SharedPreferences
            SharedPreferences prefs = getSharedPreferences("USER", MODE_PRIVATE);
            prefs.edit()
                    .putString("phone", phone)
                    .apply();

            // Navigate to HomeActivity
            startActivity(new Intent(this, HomeActivity.class));
            finish();
        });
    }
}

