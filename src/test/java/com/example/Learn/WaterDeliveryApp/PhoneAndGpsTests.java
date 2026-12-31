package com.example.Learn.WaterDeliveryApp;

import com.example.Learn.WaterDeliveryApp.util.GhanaPostGps;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneAndGpsTests {

    @Test
    void normalizesGhanaPhoneNumbers() {
        assertThat(PhoneNumbers.normalize("024 412 3456")).contains("+233244123456");
        assertThat(PhoneNumbers.normalize("+233 54-111-2233")).contains("+233541112233");
        assertThat(PhoneNumbers.normalize("233203334455")).contains("+233203334455");
        assertThat(PhoneNumbers.normalize("551234567")).contains("+233551234567");
        assertThat(PhoneNumbers.normalize("0123456789")).isEmpty();
        assertThat(PhoneNumbers.normalize("abc")).isEmpty();
    }

    @Test
    void formatsMasksAndDetectsNetworks() {
        assertThat(PhoneNumbers.display("+233244123456")).isEqualTo("024 412 3456");
        assertThat(PhoneNumbers.mask("+233244123456")).isEqualTo("024 *** **56");
        assertThat(PhoneNumbers.network("+233244123456")).isEqualTo("MTN");
        assertThat(PhoneNumbers.network("020 111 2222")).isEqualTo("Telecel");
        assertThat(PhoneNumbers.network("027 111 2222")).isEqualTo("AirtelTigo");
    }

    @Test
    void normalizesGhanaPostGps() {
        assertThat(GhanaPostGps.normalize("gz-183-8164")).contains("GZ-183-8164");
        assertThat(GhanaPostGps.normalize("GT01234567")).contains("GT-0123-4567");
        assertThat(GhanaPostGps.normalize("invalid")).isEmpty();
    }
}
