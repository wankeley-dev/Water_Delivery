package com.example.Learn.WaterDeliveryApp.web.forms;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RegistrationForm {
    @NotBlank(message = "Please enter your name")
    @Size(max = 120)
    private String fullName;

    @NotBlank(message = "Please enter your phone number")
    private String phone;

    @Email(message = "That e-mail address doesn't look right")
    @Size(max = 160)
    private String email;

    @NotBlank(message = "Please choose a password")
    @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
    private String password;

    @Pattern(regexp = "CUSTOMER|SUPPLIER")
    private String role = "CUSTOMER";

    @Pattern(regexp = "PERSONAL|BUSINESS")
    private String accountType = "PERSONAL";

    @Size(max = 160)
    private String businessName;
}
