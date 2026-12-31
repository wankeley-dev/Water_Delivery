package com.example.Learn.WaterDeliveryApp.util;

/** A rule the user broke; the message is safe to show on screen. */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }
}
