package com.example.Learn.WaterDeliveryApp.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Ghanaian mobile numbers. Accepts 024 412 3456, 0244123456, +233 24 412 3456, 233244123456, 244123456.
 * Canonical form is E.164: +233244123456.
 */
public final class PhoneNumbers {

    private static final Pattern LOCAL_MOBILE = Pattern.compile("^0[25]\\d{8}$");

    private PhoneNumbers() {}

    public static Optional<String> normalize(String raw) {
        if (raw == null) return Optional.empty();
        String d = raw.replaceAll("[\\s\\-().]", "");
        if (d.startsWith("+233")) d = "0" + d.substring(4);
        else if (d.startsWith("00233")) d = "0" + d.substring(5);
        else if (d.startsWith("233") && d.length() == 12) d = "0" + d.substring(3);
        else if (d.length() == 9 && !d.startsWith("0")) d = "0" + d;
        if (!LOCAL_MOBILE.matcher(d).matches()) return Optional.empty();
        return Optional.of("+233" + d.substring(1));
    }

    public static boolean isValid(String raw) {
        return normalize(raw).isPresent();
    }

    /** All stored representations to try when looking up a legacy account by phone. */
    public static List<String> lookupForms(String raw) {
        List<String> forms = new ArrayList<>();
        normalize(raw).ifPresent(e164 -> {
            forms.add(e164);
            forms.add(toLocal(e164));
            forms.add(e164.substring(1));
        });
        return forms;
    }

    public static String toLocal(String e164) {
        if (e164 == null) return "";
        return normalize(e164).map(n -> "0" + n.substring(4)).orElse(e164);
    }

    /** 024 412 3456 */
    public static String display(String phone) {
        String local = toLocal(phone);
        if (local.length() != 10) return phone == null ? "" : phone;
        return local.substring(0, 3) + " " + local.substring(3, 6) + " " + local.substring(6);
    }

    /** 024 *** **56 – for admin lists, logs and shared group-order pages. */
    public static String mask(String phone) {
        String local = toLocal(phone);
        if (local.length() != 10) return "***";
        return local.substring(0, 3) + " *** **" + local.substring(8);
    }

    /** Digits without plus, as SMS gateways and WhatsApp links expect (233244123456). */
    public static String international(String phone) {
        return normalize(phone).map(n -> n.substring(1)).orElse("");
    }

    public static String network(String phone) {
        String local = toLocal(phone);
        if (local.length() != 10) return "";
        String p = local.substring(1, 3);
        return switch (p) {
            case "24", "54", "55", "59", "25", "53" -> "MTN";
            case "20", "50" -> "Telecel";
            case "26", "56", "27", "57" -> "AirtelTigo";
            case "23" -> "Glo";
            default -> "";
        };
    }
}
