package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.NotFoundException;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final ReviewRepository reviewRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final FileStorageService fileStorage;
    private final Clock clock;

    public SupplierService(SupplierRepository supplierRepository, ProductRepository productRepository,
                           ReviewRepository reviewRepository, DeliveryZoneRepository zoneRepository,
                           FileStorageService fileStorage, Clock clock) {
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
        this.zoneRepository = zoneRepository;
        this.fileStorage = fileStorage;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Supplier require(Long id) {
        return supplierRepository.findById(id).orElseThrow(() -> new NotFoundException("Supplier not found"));
    }

    @Transactional(readOnly = true)
    public Supplier requireForUser(Long userId) {
        return supplierRepository.findByUsersId(userId)
                .orElseThrow(() -> new NotFoundException("Supplier profile not found"));
    }

    /**
     * Lists approved suppliers with ratings and minimum prices attached in 2 aggregate queries (no N+1).
     */
    @Transactional(readOnly = true)
    public List<SupplierCard> browse(Long zoneId, String query, boolean includeOffline) {
        List<Supplier> suppliers = includeOffline ? supplierRepository.findListed() : supplierRepository.findOrderable();
        DeliveryZone zone = zoneId == null ? null : zoneRepository.findById(zoneId).orElse(null);
        String q = query == null || query.isBlank() ? null : query.trim().toLowerCase(Locale.ROOT);

        Map<Long, double[]> ratings = new HashMap<>();
        for (Object[] row : reviewRepository.ratingSummary()) {
            ratings.put((Long) row[0], new double[]{((Number) row[1]).doubleValue(), ((Number) row[2]).longValue()});
        }
        Map<Long, BigDecimal> minPrices = new HashMap<>();
        for (Object[] row : productRepository.minPriceBySupplier()) {
            minPrices.put((Long) row[0], (BigDecimal) row[1]);
        }

        List<SupplierCard> cards = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now(clock);
        for (Supplier s : suppliers) {
            if (zone != null && !s.servesZone(zone)) continue;
            if (q != null && !matches(s, q)) continue;
            double[] r = ratings.get(s.getId());
            double avg = r == null ? 0.0 : Math.round(r[0] * 10.0) / 10.0;
            long count = r == null ? 0L : (long) r[1];
            s.setAverageRating(avg);
            s.setReviewCount(count);
            BigDecimal fromPrice = minPrices.get(s.getId());
            if (fromPrice == null && s.getPricing() > 0) {
                fromPrice = BigDecimal.valueOf(s.getPricing()).setScale(2, RoundingMode.HALF_UP);
            }
            cards.add(new SupplierCard(s, avg, count, fromPrice, s.hasActivePromotion(now)));
        }
        return cards;
    }

    private boolean matches(Supplier s, String q) {
        if (s.getName() != null && s.getName().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.getLocation() != null && s.getLocation().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.getZones() != null) {
            return s.getZones().stream().anyMatch(z -> z.getName().toLowerCase(Locale.ROOT).contains(q));
        }
        return false;
    }

    @Transactional
    public void updateProfile(Long userId, String name, String location, String contactDetails,
                              String description, double deliveryRadiusKm, List<Long> zoneIds,
                              String promotionCode, Double promotionDiscount, LocalDateTime promotionExpiry,
                              MultipartFile image) {
        Supplier supplier = requireForUser(userId);
        if (name == null || name.isBlank()) throw new BusinessException("Business name is required.");
        if (location == null || location.isBlank()) throw new BusinessException("Location is required.");
        if (deliveryRadiusKm < 0 || deliveryRadiusKm > 200) throw new BusinessException("Enter a realistic delivery radius (0–200 km).");

        supplier.setName(name.trim());
        supplier.setLocation(location.trim());
        if (contactDetails != null && !contactDetails.isBlank()) {
            supplier.setContactDetails(PhoneNumbers.normalize(contactDetails).map(PhoneNumbers::display).orElse(contactDetails.trim()));
        }
        supplier.setDescription(description == null ? "" : description.trim());
        supplier.setDeliveryRadiusKm(deliveryRadiusKm);

        Set<DeliveryZone> zones = new HashSet<>();
        if (zoneIds != null && !zoneIds.isEmpty()) {
            zones.addAll(zoneRepository.findAllById(zoneIds));
        }
        supplier.setZones(zones);

        if (promotionCode != null && !promotionCode.isBlank()) {
            double pct = promotionDiscount == null ? 0 : promotionDiscount;
            if (pct <= 0 || pct > 50) throw new BusinessException("Promotion discount must be between 1% and 50%.");
            if (promotionExpiry == null || !promotionExpiry.isAfter(LocalDateTime.now(clock))) {
                throw new BusinessException("Promotion expiry must be in the future.");
            }
            supplier.setPromotionCode(promotionCode.trim().toUpperCase(Locale.ROOT));
            supplier.setPromotionDiscount(pct);
            supplier.setPromotionExpiry(promotionExpiry);
        } else {
            supplier.setPromotionCode(null);
            supplier.setPromotionDiscount(0);
            supplier.setPromotionExpiry(null);
        }

        if (image != null && !image.isEmpty()) {
            supplier.setImagePath(fileStorage.storeImage(image));
        }
        supplierRepository.save(supplier);
    }

    @Transactional
    public boolean toggleAvailability(Long userId) {
        Supplier supplier = requireForUser(userId);
        if (!supplier.isApproved() && !supplier.isAvailable()) {
            throw new BusinessException("Your depot is awaiting admin approval before you can go online.");
        }
        boolean next = !supplier.isAvailable();
        supplier.setIsAvailable(next);
        supplierRepository.save(supplier);
        return next;
    }

    @Transactional
    public void setApproved(Long supplierId, boolean approved) {
        Supplier supplier = require(supplierId);
        supplier.setVerified(approved);
        if (!approved) supplier.setIsAvailable(false);
        supplierRepository.save(supplier);
    }

    @Transactional
    public Product saveProduct(Long userId, Long productId, String name, ProductCategory category,
                               String unitLabel, BigDecimal unitPrice, BigDecimal volumeLitres,
                               Integer stockQuantity, Integer lowStockThreshold, String description, boolean active) {
        Supplier supplier = requireForUser(userId);
        if (name == null || name.isBlank()) throw new BusinessException("Product name is required.");
        if (unitLabel == null || unitLabel.isBlank()) throw new BusinessException("Unit description is required (e.g. 'bag of 30 sachets').");
        if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) <= 0) throw new BusinessException("Price must be greater than GH₵ 0.");
        if (stockQuantity != null && stockQuantity < 0) throw new BusinessException("Stock cannot be negative.");
        if (lowStockThreshold != null && lowStockThreshold < 0) throw new BusinessException("Low-stock alert cannot be negative.");

        LocalDateTime now = LocalDateTime.now(clock);
        Product product;
        if (productId != null) {
            product = productRepository.findByIdAndSupplier(productId, supplier)
                    .orElseThrow(() -> new NotFoundException("Product not found"));
        } else {
            product = new Product();
            product.setSupplier(supplier);
            product.setCreatedAt(now);
        }
        product.setName(name.trim());
        product.setCategory(category == null ? ProductCategory.OTHER : category);
        product.setUnitLabel(unitLabel.trim());
        product.setUnitPrice(unitPrice.setScale(2, RoundingMode.HALF_UP));
        product.setVolumeLitres(volumeLitres);
        product.setStockQuantity(stockQuantity);
        product.setLowStockThreshold(stockQuantity == null ? null : lowStockThreshold);
        product.setDescription(description == null ? null : description.trim());
        product.setActive(active);
        product.setUpdatedAt(now);
        return productRepository.save(product);
    }

    @Transactional
    public void adjustStock(Long userId, Long productId, int delta) {
        Supplier supplier = requireForUser(userId);
        Product product = productRepository.findByIdAndSupplier(productId, supplier)
                .orElseThrow(() -> new NotFoundException("Product not found"));
        if (product.getStockQuantity() == null) {
            throw new BusinessException("This product is set to unlimited stock. Edit the product to track stock.");
        }
        int next = Math.max(0, product.getStockQuantity() + delta);
        product.setStockQuantity(next);
        product.setUpdatedAt(LocalDateTime.now(clock));
        productRepository.save(product);
    }

    @Transactional(readOnly = true)
    public List<Product> activeProducts(Supplier supplier) {
        return productRepository.findBySupplierAndActiveTrueOrderByCategoryAscUnitPriceAsc(supplier);
    }

    @Transactional(readOnly = true)
    public List<Product> allProducts(Supplier supplier) {
        return productRepository.findBySupplierOrderByActiveDescCategoryAscNameAsc(supplier);
    }

    public record SupplierCard(Supplier supplier, double averageRating, long reviewCount,
                               BigDecimal startingPrice, boolean hasPromo) {}
}
