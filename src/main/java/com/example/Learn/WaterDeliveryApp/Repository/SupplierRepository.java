package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    /** Suppliers a customer may order from: online, approved, account enabled. */
    @Query("""
            select distinct s from Supplier s join fetch s.users u left join fetch s.zones
            where s.isAvailable = true
              and (s.verified is null or s.verified = true)
              and (u.enabled is null or u.enabled = true)
            order by s.name""")
    List<Supplier> findOrderable();

    /** All approved suppliers with enabled accounts (including those currently offline). */
    @Query("""
            select distinct s from Supplier s join fetch s.users u left join fetch s.zones
            where (s.verified is null or s.verified = true)
              and (u.enabled is null or u.enabled = true)
            order by s.isAvailable desc, s.name""")
    List<Supplier> findListed();

    @Query("select s from Supplier s where lower(s.location) like lower(concat('%', :location, '%')) and s.isAvailable = true")
    List<Supplier> searchByLocation(@Param("location") String location);

    Optional<Supplier> findByUsersId(Long usersId);

    Optional<Supplier> findByUsers(Users users);

    List<Supplier> findAllByOrderByNameAsc();

    @Query("select s from Supplier s where s.verified = false order by s.createdAt")
    List<Supplier> findAwaitingApproval();
}
