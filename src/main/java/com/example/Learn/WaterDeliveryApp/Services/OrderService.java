package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.OrderStatus;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.OrderRepository;
import com.example.Learn.WaterDeliveryApp.Repository.SupplierRepository;
import com.example.Learn.WaterDeliveryApp.Repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final SupplierRepository supplierRepository;
    private static final Logger logger = LoggerFactory.getLogger(OrderService.class);

    @Transactional
    public void updateOrderStatus(Long id, OrderStatus newStatus) {
        Optional<Order> optionalOrder = orderRepository.findById(id);
        if (optionalOrder.isPresent()) {
            Order order = optionalOrder.get();
            logger.info("Updating order ID {} from {} to {}", id, order.getOrderStatus(), newStatus);
            order.setOrderStatus(newStatus);
            orderRepository.save(order);
            logger.info("Order status updated successfully.");
        } else {
            logger.warn("Order ID {} not found!", id);
        }
    }

    @Transactional(readOnly = true)
    public List<Order> getCustomerOrders(Long consumerId) {
        return userRepository.findById(consumerId)
                .map(orderRepository::findByConsumer)
                .orElseThrow(() -> new RuntimeException("Consumer not found"));
    }

    @Transactional(readOnly = true)
    public List<Order> getSupplierOrders(Long supplierId) {
        return supplierRepository.findById(supplierId)
                .map(orderRepository::findBySupplier)
                .orElseThrow(() -> new RuntimeException("Supplier not found"));
    }

    @Transactional(readOnly = true)
    public List<Order> getPendingDeliveries(Long userId) {
        logger.info("Fetching pending deliveries for userId: {}", userId);
        Users user = userRepository.findById(userId)
                .orElseThrow(() -> {
                    logger.error("User not found for userId: {}", userId);
                    return new RuntimeException("User not found");
                });
        logger.info("Found user: {}, role: {}", user.getEmail(), user.getRole());

        Supplier supplier = supplierRepository.findByUsersId(userId)
                .orElseThrow(() -> {
                    logger.error("Supplier not found for usersId: {}", userId);
                    return new RuntimeException("Supplier not found");
                });
        logger.info("Found supplier: {} (users_id: {})", supplier.getName(), userId);

        List<Order> pendingOrders = orderRepository.findBySupplierAndOrderStatusNot(supplier, OrderStatus.DELIVERED);
        logger.info("Retrieved {} pending orders for supplier: {}", pendingOrders.size(), supplier.getName());
        return pendingOrders;
    }


    @Transactional
    public Order placeOrder(Order order, Long supplierId, Long consumerUserId) {
        logger.info("Attempting to place order for consumerUserId: {}, supplierId: {}", consumerUserId, supplierId);

        Users consumer = userRepository.findById(consumerUserId)
                .orElseThrow(() -> {
                    logger.error("Consumer not found for userId: {}", consumerUserId);
                    return new RuntimeException("Consumer not found");
                });
        logger.info("Found consumer: {}", consumer.getEmail());

        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> {
                    logger.error("Supplier not found for supplierId: {}", supplierId);
                    return new RuntimeException("Supplier not found");
                });
        logger.info("Found supplier: {} (users_id: {})", supplier.getName(), supplier.getUsers().getId());

        if (!supplier.isAvailable()) {
            logger.warn("Supplier {} is not available", supplier.getName());
            throw new RuntimeException("Supplier is not available");
        }

        order.setConsumer(consumer);
        order.setSupplier(supplier);
        order.setOrderStatus(OrderStatus.PENDING);
        order.setConfirmed(false);
        logger.info("Order set with consumer: {}, supplier: {}, status: PENDING, confirmed: false",
                consumer.getEmail(), supplier.getName());

        // Apply promotion discount if available
        if (supplier.getPromotionCode() != null && supplier.getPromotionExpiry() != null &&
                supplier.getPromotionExpiry().isAfter(LocalDateTime.now())) {
            double discount = supplier.getPromotionDiscount() / 100.0;
            order.setTotalPrice(order.getQuantity() * order.getPricePerLitre() * (1 - discount));
            logger.info("Applied promotion {} with {}% discount to order. Total price: {}",
                    supplier.getPromotionCode(), supplier.getPromotionDiscount(), order.getTotalPrice());
        } else {
            order.setTotalPrice(order.getQuantity() * order.getPricePerLitre());
            logger.info("No promotion applied. Total price: {}", order.getTotalPrice());
        }

        Order savedOrder = orderRepository.save(order);
        logger.info("Order saved successfully with ID: {}", savedOrder.getId());
        return savedOrder;
    }



    @Transactional(readOnly = true)
    public List<Order> getOrdersByTotalPrice(Long totalPrice) {
        return orderRepository.findByTotalPriceGreaterThanEqual(totalPrice);
    }

    @Transactional(readOnly = true)
    public int countSupplierOrders(Long supplierId) {
        return orderRepository.countBySupplierId(supplierId);
    }

    @Transactional(readOnly = true)
    public int countOrdersByStatus(Long supplierId, OrderStatus status) {
        return orderRepository.countBySupplierIdAndOrderStatus(supplierId, status);
    }

    // ✅ New Method: Confirm Order
    @Transactional
    public void confirmOrder(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));
        order.setConfirmed(true);
        order.setOrderStatus(OrderStatus.CONFIRMED);
        orderRepository.save(order);
        logger.info("Order ID {} confirmed by supplier.", orderId);
    }
}