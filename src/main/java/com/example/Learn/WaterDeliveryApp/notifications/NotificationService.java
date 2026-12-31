package com.example.Learn.WaterDeliveryApp.notifications;

import com.example.Learn.WaterDeliveryApp.Entity.Notification;
import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.NotificationRepository;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Every notification is persisted. SMS are sent asynchronously after the business transaction
 * commits, so a slow SMS gateway never blocks or rolls back an order.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    public record SmsQueued(Long notificationId) {}

    private final NotificationRepository repository;
    private final ApplicationEventPublisher events;
    private final SmsGateway smsGateway;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, ApplicationEventPublisher events,
                               SmsGateway smsGateway, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.smsGateway = smsGateway;
        this.clock = clock;
    }

    /** In-app message for a registered user, optionally also by SMS. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void notifyUser(Users user, String message, Order order, boolean alsoSms) {
        if (user == null) return;
        Notification n = base(message, order);
        n.setRecipient(user);
        n.setChannel(Notification.Channel.IN_APP);
        n.setStatus(Notification.Status.DELIVERED_IN_APP);
        repository.save(n);
        if (alsoSms) sms(user, user.getContact(), message, order);
    }

    /** SMS to a phone number (guests, group participants, riders). */
    @Transactional(propagation = Propagation.REQUIRED)
    public void sms(Users user, String phone, String message, Order order) {
        var normalized = PhoneNumbers.normalize(phone);
        if (normalized.isEmpty()) return;
        Notification n = base(message, order);
        n.setRecipient(user);
        n.setPhone(normalized.get());
        n.setChannel(Notification.Channel.SMS);
        n.setStatus(Notification.Status.QUEUED);
        repository.save(n);
        events.publishEvent(new SmsQueued(n.getId()));
    }

    @Transactional(readOnly = true)
    public List<Notification> inbox(Users user) {
        return repository.findTop30ByRecipientAndChannelOrderByCreatedAtDesc(user, Notification.Channel.IN_APP);
    }

    @Transactional(readOnly = true)
    public long unread(Users user) {
        return repository.countByRecipientAndChannelAndReadAtIsNull(user, Notification.Channel.IN_APP);
    }

    @Transactional
    public void markAllRead(Users user) {
        repository.markAllRead(user, LocalDateTime.now(clock));
    }

    public boolean smsEnabled() {
        return smsGateway.isConfigured();
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void dispatch(SmsQueued event) {
        repository.findById(event.notificationId()).ifPresent(n -> {
            SmsGateway.Result result;
            try {
                result = smsGateway.send(n.getPhone(), n.getMessage());
            } catch (RuntimeException e) {
                result = SmsGateway.Result.failed(e.getClass().getSimpleName());
            }
            n.setStatus(result.sent() ? Notification.Status.SENT
                    : result.skipped() ? Notification.Status.SKIPPED : Notification.Status.FAILED);
            n.setErrorDetail(result.sent() ? null : truncate(result.detail(), 250));
            repository.save(n);
            if (!result.sent() && !result.skipped()) {
                log.warn("SMS {} to {} failed: {}", n.getId(), PhoneNumbers.mask(n.getPhone()), result.detail());
            }
        });
    }

    private Notification base(String message, Order order) {
        Notification n = new Notification();
        n.setMessage(truncate(message, 640));
        n.setOrder(order);
        n.setCreatedAt(LocalDateTime.now(clock));
        return n;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
