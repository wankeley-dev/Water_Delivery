package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.Notification;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findTop30ByRecipientAndChannelOrderByCreatedAtDesc(Users recipient, Notification.Channel channel);

    long countByRecipientAndChannelAndReadAtIsNull(Users recipient, Notification.Channel channel);

    Page<Notification> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByChannelAndStatus(Notification.Channel channel, Notification.Status status);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.recipient = :user and n.readAt is null")
    int markAllRead(@Param("user") Users user, @Param("now") LocalDateTime now);
}
