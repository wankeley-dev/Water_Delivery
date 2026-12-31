package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.GroupOrder;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GroupOrderRepository extends JpaRepository<GroupOrder, Long> {
    @EntityGraph(attributePaths = {"entries", "entries.product", "supplier", "zone", "organizer"})
    Optional<GroupOrder> findByCode(String code);

    boolean existsByCode(String code);

    List<GroupOrder> findByOrganizerOrderByCreatedAtDesc(Users organizer);
}
