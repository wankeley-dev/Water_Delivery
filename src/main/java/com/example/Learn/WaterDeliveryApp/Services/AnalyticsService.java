package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Real, database-backed metrics for admin and supplier dashboards. Never fabricates figures. */
@Service
public class AnalyticsService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final NotificationRepository notificationRepository;
    private final Clock clock;

    public AnalyticsService(OrderRepository orderRepository, UserRepository userRepository,
                            SupplierRepository supplierRepository, ProductRepository productRepository,
                            SubscriptionRepository subscriptionRepository, NotificationRepository notificationRepository,
                            Clock clock) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.notificationRepository = notificationRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardMetrics compute(Supplier supplier, int days) {
        int window = Math.max(7, Math.min(90, days));
        LocalDate today = LocalDate.now(clock);
        LocalDate startDay = today.minusDays(window - 1L);
        LocalDateTime from = startDay.atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        List<Order> periodOrders = supplier == null
                ? orderRepository.findInPeriod(from, to)
                : orderRepository.findInPeriodForSupplier(supplier, from, to);

        Map<OrderStatus, Long> statusCounts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus s : OrderStatus.values()) statusCounts.put(s, 0L);
        for (Object[] row : orderRepository.countByStatus(supplier)) {
            statusCounts.put((OrderStatus) row[0], ((Number) row[1]).longValue());
        }

        // Daily series for the selected window
        Map<LocalDate, BigDecimal> dailyRevenue = new LinkedHashMap<>();
        Map<LocalDate, Long> dailyOrderCount = new LinkedHashMap<>();
        for (int i = 0; i < window; i++) {
            LocalDate d = startDay.plusDays(i);
            dailyRevenue.put(d, BigDecimal.ZERO);
            dailyOrderCount.put(d, 0L);
        }

        BigDecimal grossOrderValue = BigDecimal.ZERO;
        BigDecimal momoRevenue = BigDecimal.ZERO;
        BigDecimal cashRevenue = BigDecimal.ZERO;
        long deliveredInPeriod = 0;
        long cancelledInPeriod = 0;
        Map<String, ZoneStat> zoneMap = new LinkedHashMap<>();
        Map<String, SupplierStat> supplierMap = new LinkedHashMap<>();

        for (Order o : periodOrders) {
            if (o.getOrderDate() == null) continue;
            LocalDate d = o.getOrderDate().toLocalDate();
            if (o.getOrderStatus() == OrderStatus.CANCELLED) {
                cancelledInPeriod++;
                continue;
            }
            BigDecimal amount = o.getGrandTotal();
            grossOrderValue = grossOrderValue.add(amount);
            dailyOrderCount.merge(d, 1L, Long::sum);
            dailyRevenue.merge(d, amount, BigDecimal::add);

            if (o.getOrderStatus() == OrderStatus.DELIVERED) deliveredInPeriod++;
            if (o.isPaid()) {
                if (o.getPaymentMethodOrDefault() == PaymentMethod.MOBILE_MONEY) momoRevenue = momoRevenue.add(amount);
                else cashRevenue = cashRevenue.add(amount);
            }

            String zoneName = o.getZone() != null ? o.getZone().getName() : "Other / Legacy";
            zoneMap.compute(zoneName, (k, v) -> v == null
                    ? new ZoneStat(k, 1, amount)
                    : new ZoneStat(k, v.orders() + 1, v.revenue().add(amount)));

            if (supplier == null && o.getSupplier() != null) {
                String sName = o.getSupplier().getName();
                supplierMap.compute(sName, (k, v) -> v == null
                        ? new SupplierStat(k, 1, amount)
                        : new SupplierStat(k, v.orders() + 1, v.revenue().add(amount)));
            }
        }

        BigDecimal paidReceived = orderRepository.sumPaidBetween(PaymentStatus.PAID, from, to, supplier);
        BigDecimal uncollectedCash = orderRepository.sumUncollectedCash(OrderStatus.DELIVERED, PaymentMethod.CASH_ON_DELIVERY, PaymentStatus.UNPAID, supplier);

        List<DayPoint> series = new ArrayList<>();
        BigDecimal maxDayRevenue = BigDecimal.ZERO;
        for (Map.Entry<LocalDate, BigDecimal> e : dailyRevenue.entrySet()) {
            if (e.getValue().compareTo(maxDayRevenue) > 0) maxDayRevenue = e.getValue();
            series.add(new DayPoint(e.getKey(), dailyOrderCount.get(e.getKey()), e.getValue()));
        }

        List<ZoneStat> topZones = zoneMap.values().stream()
                .sorted(Comparator.comparing(ZoneStat::orders).reversed())
                .limit(8).toList();
        List<SupplierStat> topSuppliers = supplierMap.values().stream()
                .sorted(Comparator.comparing(SupplierStat::revenue).reversed())
                .limit(8).toList();

        List<Product> lowStock = productRepository.findLowStock(supplier);
        long activeSubscriptions = supplier == null
                ? subscriptionRepository.countByStatus(Subscription.Status.ACTIVE)
                : subscriptionRepository.countBySupplierAndStatus(supplier, Subscription.Status.ACTIVE);

        long totalCustomers = supplier == null ? userRepository.countByRole(Role.CUSTOMER) : 0;
        long pendingApprovals = supplier == null ? supplierRepository.findAwaitingApproval().size() : 0;
        long refundsDue = supplier == null ? orderRepository.findByPaymentStatusOrderByOrderDateDesc(PaymentStatus.REFUND_DUE).size() : 0;
        long smsSent = supplier == null ? notificationRepository.countByChannelAndStatus(Notification.Channel.SMS, Notification.Status.SENT) : 0;
        long smsFailed = supplier == null ? notificationRepository.countByChannelAndStatus(Notification.Channel.SMS, Notification.Status.FAILED) : 0;

        return new DashboardMetrics(
                window, periodOrders.size(), deliveredInPeriod, cancelledInPeriod,
                statusCounts.get(OrderStatus.PENDING),
                statusCounts.get(OrderStatus.CONFIRMED),
                statusCounts.get(OrderStatus.OUT_FOR_DELIVERY),
                statusCounts.get(OrderStatus.DELIVERED),
                grossOrderValue, paidReceived, momoRevenue, cashRevenue, uncollectedCash,
                series, maxDayRevenue, topZones, topSuppliers, lowStock,
                activeSubscriptions, totalCustomers, pendingApprovals, refundsDue, smsSent, smsFailed);
    }

    public record DayPoint(LocalDate date, long orders, BigDecimal revenue) {}
    public record ZoneStat(String zoneName, long orders, BigDecimal revenue) {}
    public record SupplierStat(String supplierName, long orders, BigDecimal revenue) {}

    public record DashboardMetrics(
            int days,
            long ordersInPeriod,
            long deliveredInPeriod,
            long cancelledInPeriod,
            long pendingNow,
            long confirmedNow,
            long outForDeliveryNow,
            long deliveredAllTime,
            BigDecimal grossOrderValue,
            BigDecimal paidReceived,
            BigDecimal momoRevenue,
            BigDecimal cashRevenue,
            BigDecimal uncollectedCash,
            List<DayPoint> dailySeries,
            BigDecimal maxDayRevenue,
            List<ZoneStat> topZones,
            List<SupplierStat> topSuppliers,
            List<Product> lowStockProducts,
            long activeSubscriptions,
            long totalCustomers,
            long pendingSupplierApprovals,
            long refundsDue,
            long smsSent,
            long smsFailed) {}
}
