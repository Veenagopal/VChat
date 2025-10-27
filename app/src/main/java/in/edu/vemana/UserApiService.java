package in.edu.vemana;

import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Query;

public interface UserApiService {
    @GET("/get-user")
    Call<User> getUserByPhone(@Query("phone") String phone);
    @POST("/register-user")
    Call<ResponseBody> registerUser(@Body RegisterUserRequest request);
    @GET("/search-users")
    retrofit2.Call<UserListResponse> searchUsers(
            @Query("query") String query,
            @Query("exclude_phone") String excludePhone
    );


}
