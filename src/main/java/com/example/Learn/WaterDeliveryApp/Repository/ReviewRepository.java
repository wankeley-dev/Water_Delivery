package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.Review;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    /** Derived query (v1 had a custom @Query here that ignored the limit). */
    List<Review> findTop5BySupplierIdOrderByCreatedAtDesc(Long supplierId);

    List<Review> findTop10BySupplierOrderByCreatedAtDesc(Supplier supplier);

    List<Review> findByUsers(Users users);

    boolean existsByUsersAndOrder(Users users, Order order);

    boolean existsByOrder(Order order);

    /** [supplierId, avgRating, count] */
    @Query("select r.supplier.id, avg(r.rating), count(r) from Review r group by r.supplier.id")
    List<Object[]> ratingSummary();
}
