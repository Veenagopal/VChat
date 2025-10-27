package in.edu.vemana;

public class RegisterUserRequest {
    private String phone;
    private String name;

    public RegisterUserRequest(String phone, String name) {
        this.phone = phone;
        this.name = name;
    }

    // Getter and Setter (optional if using Gson)
}
