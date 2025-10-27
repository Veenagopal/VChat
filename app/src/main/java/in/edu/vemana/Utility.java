package in.edu.vemana;

import static android.content.Context.MODE_PRIVATE;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class Utility {
    public static String getLoggedInUserPhoneNo(Context c) {
        String loggedInUser = "";
        SharedPreferences prefs = c.getSharedPreferences("USER", MODE_PRIVATE);
        loggedInUser = prefs.getString("phone", null);
        return loggedInUser;
    }



    // Call this after login
//    public String getLoggedInUserPhoneNo() {
//        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
//        if (user != null) {
//            String phoneNumber = user.getPhoneNumber();
//            Log.d("FirebaseAuth", "Phone number: " + phoneNumber);
//            return phoneNumber;
//        } else {
//            Log.d("FirebaseAuth", "No user logged in");
//            return null;
//        }
//    }


}
