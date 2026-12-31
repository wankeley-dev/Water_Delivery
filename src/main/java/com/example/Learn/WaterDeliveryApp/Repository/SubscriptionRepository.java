package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.Subscription;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
    List<Subscription> findByCustomerOrderByCreatedAtDesc(Users customer);

    Optional<Subscription> findByIdAndCustomer(Long id, Users customer);

    @Query("select s.id from Subscription s where s.status = :status and s.nextDeliveryDate <= :date")
    List<Long> findDueIds(@Param("status") Subscription.Status status, @Param("date") LocalDate date);

    long countByStatus(Subscription.Status status);

    long countBySupplierAndStatus(Supplier supplier, Subscription.Status status);
}
