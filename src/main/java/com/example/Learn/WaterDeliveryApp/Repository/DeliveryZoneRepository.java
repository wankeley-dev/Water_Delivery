package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.DeliveryZone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryZoneRepository extends JpaRepository<DeliveryZone, Long> {
    List<DeliveryZone> findByActiveTrueOrderBySortOrderAscNameAsc();

    List<DeliveryZone> findAllByOrderBySortOrderAscNameAsc();

    Optional<DeliveryZone> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);
}
