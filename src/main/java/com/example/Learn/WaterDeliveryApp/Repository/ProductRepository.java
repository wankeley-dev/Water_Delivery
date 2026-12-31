package com.example.Learn.WaterDeliveryApp.Repository;

import com.example.Learn.WaterDeliveryApp.Entity.Product;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    List<Product> findBySupplierAndActiveTrueOrderByCategoryAscUnitPriceAsc(Supplier supplier);

    List<Product> findBySupplierOrderByActiveDescCategoryAscNameAsc(Supplier supplier);

    Optional<Product> findByIdAndSupplier(Long id, Supplier supplier);

    long countBySupplier(Supplier supplier);

    List<Product> findByIdIn(Collection<Long> ids);

    @Query("""
            select p from Product p join fetch p.supplier
            where p.active = true and p.stockQuantity is not null and p.lowStockThreshold is not null
              and p.stockQuantity <= p.lowStockThreshold
              and (:supplier is null or p.supplier = :supplier)
            order by p.stockQuantity""")
    List<Product> findLowStock(@Param("supplier") Supplier supplier);

    /** [supplierId, min unit price] of active products, for "from GH₵ x" on supplier cards. */
    @Query("select p.supplier.id, min(p.unitPrice) from Product p where p.active = true group by p.supplier.id")
    List<Object[]> minPriceBySupplier();
}
