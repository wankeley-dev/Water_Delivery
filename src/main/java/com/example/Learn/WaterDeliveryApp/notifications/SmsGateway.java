package com.example.Learn.WaterDeliveryApp.notifications;

public interface SmsGateway {

    Result send(String e164Phone, String message);

    boolean isConfigured();

    String name();

    record Result(boolean sent, boolean skipped, String detail) {
        public static Result ok(String detail) { return new Result(true, false, detail); }
        public static Result failed(String detail) { return new Result(false, false, detail); }
        public static Result skipped(String detail) { return new Result(false, true, detail); }
    }
}
