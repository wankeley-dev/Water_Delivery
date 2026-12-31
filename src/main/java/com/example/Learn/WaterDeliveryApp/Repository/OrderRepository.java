package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByReference(String reference);

    Optional<Order> findByPaymentReference(String paymentReference);

    boolean existsByReference(String reference);

    List<Order> findByConsumerOrderByOrderDateDesc(Users consumer);

    List<Order> findByConsumerAndOrderStatusOrderByOrderDateDesc(Users consumer, OrderStatus status);

    List<Order> findTop5ByConsumerOrderByOrderDateDesc(Users consumer);

    Optional<Order> findFirstByConsumerOrderByOrderDateDesc(Users consumer);

    List<Order> findByConsumerAndOrderStatusInOrderByOrderDateDesc(Users consumer, Collection<OrderStatus> statuses);

    List<Order> findByConsumerAndSupplierAndOrderStatus(Users consumer, Supplier supplier, OrderStatus orderStatus);

    List<Order> findByConsumerAndOrderStatus(Users consumer, OrderStatus orderStatus);

    @Query("""
            select o from Order o
            where o.consumer = :consumer and o.orderDate >= :from and o.orderDate < :to
            order by o.orderDate""")
    List<Order> findForStatement(@Param("consumer") Users consumer, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    Page<Order> findBySupplierOrderByOrderDateDesc(Supplier supplier, Pageable pageable);

    Page<Order> findBySupplierAndOrderStatusInOrderByOrderDateDesc(Supplier supplier, Collection<OrderStatus> statuses, Pageable pageable);

    List<Order> findByDriverAndOrderStatusInOrderByDeliveryDateAscOrderDateAsc(Users driver, Collection<OrderStatus> statuses);

    List<Order> findTop30ByDriverAndOrderStatusOrderByDeliveredAtDesc(Users driver, OrderStatus status);

    int countBySupplierId(Long supplierId);

    int countBySupplierIdAndOrderStatus(Long supplierId, OrderStatus orderStatus);

    long countByContactPhoneAndGuestTrueAndOrderStatus(String contactPhone, OrderStatus status);

    @Query("""
            select o from Order o
            where (:status is null or o.orderStatus = :status)
              and (:supplierId is null or o.supplier.id = :supplierId)
              and o.orderDate >= :from and o.orderDate < :to
              and (:q is null or o.reference like :q or o.contactPhone like :q or lower(o.contactName) like :q)
            order by o.orderDate desc""")
    Page<Order> adminSearch(@Param("status") OrderStatus status,
                            @Param("supplierId") Long supplierId,
                            @Param("from") LocalDateTime from,
                            @Param("to") LocalDateTime to,
                            @Param("q") String q,
                            Pageable pageable);

    @Query("""
            select o from Order o left join fetch o.supplier left join fetch o.zone
            where o.orderDate >= :from and o.orderDate < :to
            order by o.orderDate""")
    List<Order> findInPeriod(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("""
            select o from Order o left join fetch o.zone
            where o.supplier = :supplier and o.orderDate >= :from and o.orderDate < :to
            order by o.orderDate""")
    List<Order> findInPeriodForSupplier(@Param("supplier") Supplier supplier,
                                        @Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to);

    /** Paid revenue by payment date (used for "money actually received"). */
    @Query("""
            select coalesce(sum(o.totalAmount), 0) from Order o
            where o.paymentStatus = :paid and o.paidAt >= :from and o.paidAt < :to
              and (:supplier is null or o.supplier = :supplier)""")
    BigDecimal sumPaidBetween(@Param("paid") PaymentStatus paid,
                              @Param("from") LocalDateTime from,
                              @Param("to") LocalDateTime to,
                              @Param("supplier") Supplier supplier);

    /** Delivered cash orders where the money has not been recorded as collected. */
    @Query("""
            select coalesce(sum(o.totalAmount), 0) from Order o
            where o.orderStatus = :delivered and o.paymentMethod = :cash and o.paymentStatus = :unpaid
              and (:supplier is null or o.supplier = :supplier)""")
    BigDecimal sumUncollectedCash(@Param("delivered") OrderStatus delivered,
                                  @Param("cash") PaymentMethod cash,
                                  @Param("unpaid") PaymentStatus unpaid,
                                  @Param("supplier") Supplier supplier);

    @Query("select o.orderStatus, count(o) from Order o where (:supplier is null or o.supplier = :supplier) group by o.orderStatus")
    List<Object[]> countByStatus(@Param("supplier") Supplier supplier);

    List<Order> findByPaymentStatusOrderByOrderDateDesc(PaymentStatus status);
}
