package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.Role;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<Users, Long> {
    Optional<Users> findByEmail(String email);

    Optional<Users> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<Users> findByContactIn(Collection<String> contacts);

    boolean existsByContactIn(Collection<String> contacts);

    boolean existsByRole(Role role);

    long countByRole(Role role);

    List<Users> findByEmployerAndRoleOrderByFullNameAsc(Supplier employer, Role role);

    @Query("""
            select u from Users u
            where (:role is null or u.role = :role)
              and (:q is null or lower(u.fullName) like :q or lower(u.email) like :q or u.contact like :q)
            order by u.id desc""")
    Page<Users> search(@Param("role") Role role, @Param("q") String q, Pageable pageable);

    long countByRoleAndCreatedAtAfter(Role role, LocalDateTime after);
}
