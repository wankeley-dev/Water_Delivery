package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.OrderStatus;
import com.example.Learn.WaterDeliveryApp.Entity.Review;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.OrderRepository;
import com.example.Learn.WaterDeliveryApp.Repository.ReviewRepository;
import com.example.Learn.WaterDeliveryApp.Repository.UserRepository;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public ReviewService(ReviewRepository reviewRepository, OrderRepository orderRepository, UserRepository userRepository) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    /**
     * Reviews are always tied to a delivered order that belongs to the customer, preventing fake
     * reviews and duplicate reviews of the same delivery.
     */
    @Transactional
    public Review submitForOrder(Long customerUserId, Long orderId, int rating, String content) {
        if (rating < 1 || rating > 5) throw new BusinessException("Rating must be between 1 and 5 stars.");
        if (content == null || content.trim().length() < 4) throw new BusinessException("Please write a short comment (at least 4 characters).");

        Users user = userRepository.findById(customerUserId).orElseThrow(() -> new BusinessException("Account not found."));
        Order order = orderRepository.findById(orderId).orElseThrow(() -> new BusinessException("Order not found."));

        if (order.getConsumer() == null || !order.getConsumer().getId().equals(customerUserId)) {
            throw new BusinessException("You can only review your own delivered orders.");
        }
        if (order.getOrderStatus() != OrderStatus.DELIVERED) {
            throw new BusinessException("You can leave a review once your water has been delivered.");
        }
        if (reviewRepository.existsByOrder(order)) {
            throw new BusinessException("You have already reviewed this order.");
        }

        Review review = new Review();
        review.setUsers(user);
        review.setSupplier(order.getSupplier());
        review.setOrder(order);
        review.setRating(rating);
        review.setContent(content.trim());
        review.setVerified(true);
        return reviewRepository.save(review);
    }

    /** Delivered orders of this customer that haven't been reviewed yet. */
    @Transactional(readOnly = true)
    public List<Order> reviewableOrders(Users user) {
        return orderRepository.findByConsumerAndOrderStatusOrderByOrderDateDesc(user, OrderStatus.DELIVERED)
                .stream()
                .filter(o -> !reviewRepository.existsByOrder(o))
                .toList();
    }
}
