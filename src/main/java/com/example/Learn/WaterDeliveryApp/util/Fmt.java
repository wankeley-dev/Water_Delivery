package com.example.Learn.WaterDeliveryApp.util;

import com.example.Learn.WaterDeliveryApp.Entity.DeliverySlot;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** View helpers, available in templates as {@code ${@fmt.money(x)}}. */
@Component("fmt")
public class Fmt {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK);
    private static final DateTimeFormatter DATE_LONG = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.UK);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.UK);

    public String money(BigDecimal amount) {
        BigDecimal v = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
        DecimalFormat df = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.UK));
        return "GH₵ " + df.format(v);
    }

    public String money(Double amount) {
        return money(amount == null ? null : BigDecimal.valueOf(amount));
    }

    public String money(double amount) {
        return money(BigDecimal.valueOf(amount));
    }

    public String phone(String phone) { return PhoneNumbers.display(phone); }

    public String maskPhone(String phone) { return PhoneNumbers.mask(phone); }

    public String network(String phone) { return PhoneNumbers.network(phone); }

    public String tel(String phone) {
        return PhoneNumbers.normalize(phone).map(p -> "tel:" + p).orElse("tel:" + (phone == null ? "" : phone));
    }

    public String whatsapp(String phone, String text) {
        String number = PhoneNumbers.international(phone);
        String base = number.isEmpty() ? "https://wa.me/" : "https://wa.me/" + number;
        return text == null ? base : base + "?text=" + UriUtils.encodeQueryParam(text, StandardCharsets.UTF_8);
    }

    public String shareWhatsapp(String text) {
        return "https://wa.me/?text=" + UriUtils.encodeQueryParam(text, StandardCharsets.UTF_8);
    }

    public String maps(Double lat, Double lng) {
        if (lat == null || lng == null) return null;
        return "https://www.google.com/maps/search/?api=1&query=" + lat + "," + lng;
    }

    public String mapsQuery(String query) {
        return "https://www.google.com/maps/search/?api=1&query=" + UriUtils.encodeQueryParam(query == null ? "" : query, StandardCharsets.UTF_8);
    }

    public String date(LocalDate d) { return d == null ? "" : DATE.format(d); }

    public String dateLong(LocalDate d) { return d == null ? "" : DATE_LONG.format(d); }

    public String dateTime(LocalDateTime d) { return d == null ? "" : DATE_TIME.format(d); }

    public String time(LocalDateTime d) { return d == null ? "" : TIME.format(d); }

    public String slot(String code) { return DeliverySlot.labelFor(code); }

    public String friendlyDate(LocalDate d, LocalDate today) {
        if (d == null) return "";
        if (d.equals(today)) return "Today";
        if (d.equals(today.plusDays(1))) return "Tomorrow";
        return date(d);
    }

    /** Percentage width (0-100) for simple CSS bar charts. */
    public long pct(BigDecimal value, BigDecimal max) {
        if (value == null || max == null || max.signum() <= 0) return 0;
        return Math.max(value.signum() > 0 ? 2 : 0,
                value.multiply(BigDecimal.valueOf(100)).divide(max, 0, RoundingMode.HALF_UP).longValue());
    }

    public long pct(long value, long max) {
        if (max <= 0) return 0;
        return Math.max(value > 0 ? 2 : 0, Math.round(value * 100.0 / max));
    }
}
