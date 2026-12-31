package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.SavedAddress;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SavedAddressRepository extends JpaRepository<SavedAddress, Long> {
    List<SavedAddress> findByUserOrderByCreatedAtDesc(Users user);

    Optional<SavedAddress> findByIdAndUser(Long id, Users user);

    boolean existsByUserAndLandmarkIgnoreCase(Users user, String landmark);
}
