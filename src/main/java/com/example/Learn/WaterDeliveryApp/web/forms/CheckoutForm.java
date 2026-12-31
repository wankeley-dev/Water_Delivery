package com.example.Learn.WaterDeliveryApp.web.forms;

import com.example.Learn.WaterDeliveryApp.Entity.PaymentMethod;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Getter
@Setter
public class CheckoutForm {
    @NotBlank(message = "Who should the rider ask for?")
    @Size(max = 120)
    private String contactName;

    @NotBlank(message = "We need a phone number the rider can call")
    private String contactPhone;

    @Email(message = "That e-mail address doesn't look right")
    @Size(max = 160)
    private String contactEmail;

    @NotNull(message = "Choose your area")
    private Long zoneId;

    @NotBlank(message = "Describe a landmark so the rider can find you")
    @Size(max = 300)
    private String landmark;

    @Size(max = 300)
    private String addressDetails;

    @Size(max = 20)
    private String ghanaPostGps;

    @DecimalMin("4.0") @DecimalMax("12.0")
    private Double latitude;

    @DecimalMin("-4.0") @DecimalMax("2.0")
    private Double longitude;

    @NotNull(message = "Choose a delivery day")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate deliveryDate;

    @NotBlank(message = "Choose a delivery time")
    private String slot = "ASAP";

    @NotNull(message = "Choose how you will pay")
    private PaymentMethod paymentMethod = PaymentMethod.CASH_ON_DELIVERY;

    @Size(max = 500)
    private String customerNote;

    private boolean saveAddress;
}
