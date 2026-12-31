package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.PaymentMethod;

import java.time.LocalDate;
import java.util.List;

/** Everything needed to create an order. Prices are never part of it – they are read from the DB. */
public record PlaceOrderCommand(
        Long supplierId,
        List<Line> lines,
        Long zoneId,
        String landmark,
        String addressDetails,
        String ghanaPostGps,
        Double latitude,
        Double longitude,
        LocalDate deliveryDate,
        String slot,
        String contactName,
        String contactPhone,
        String contactEmail,
        PaymentMethod paymentMethod,
        String customerNote,
        Long consumerUserId,
        Long subscriptionId,
        Long groupOrderId,
        boolean skipSlotCutoff) {

    public record Line(Long productId, int quantity) {}
}
