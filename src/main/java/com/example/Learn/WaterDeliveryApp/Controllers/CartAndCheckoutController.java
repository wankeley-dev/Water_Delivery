package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.Services.OrderService;
import com.example.Learn.WaterDeliveryApp.Services.PlaceOrderCommand;
import com.example.Learn.WaterDeliveryApp.payments.PaymentService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.GhanaPostGps;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import com.example.Learn.WaterDeliveryApp.web.Cart;
import com.example.Learn.WaterDeliveryApp.web.forms.CheckoutForm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Controller
public class CartAndCheckoutController {

    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final SavedAddressRepository addressRepository;
    private final UserRepository userRepository;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final Clock clock;

    public CartAndCheckoutController(SupplierRepository supplierRepository, ProductRepository productRepository,
                                     DeliveryZoneRepository zoneRepository, SavedAddressRepository addressRepository,
                                     UserRepository userRepository, OrderService orderService,
                                     PaymentService paymentService, Clock clock) {
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.zoneRepository = zoneRepository;
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.clock = clock;
    }

    @PostMapping("/cart/add")
    public String addToCart(@RequestParam Long productId,
                            @RequestParam(defaultValue = "1") int quantity,
                            @RequestParam(required = false) String redirect,
                            HttpSession session,
                            RedirectAttributes ra) {
        Product product = productRepository.findById(productId)
                .filter(Product::isActive)
                .orElse(null);
        if (product == null || !product.getSupplier().isAvailable() || !product.getSupplier().isApproved()) {
            ra.addFlashAttribute("error", "That product is currently unavailable.");
            return "redirect:/";
        }
        if (product.isOutOfStock()) {
            ra.addFlashAttribute("error", product.getName() + " is currently out of stock.");
            return "redirect:/suppliers/" + product.getSupplier().getId();
        }
        Cart cart = getOrCreateCart(session);
        boolean switched = cart.add(product.getSupplier().getId(), product.getId(), quantity, product.getMaxOrderQuantity());
        String msg = "Added " + quantity + " × " + product.getName() + " to your cart.";
        if (switched) msg += " (Cart switched to " + product.getSupplier().getName() + " because each delivery comes from one supplier.)";
        ra.addFlashAttribute("success", msg);
        if ("cart".equals(redirect)) return "redirect:/cart";
        if ("checkout".equals(redirect)) return "redirect:/checkout";
        return "redirect:/suppliers/" + product.getSupplier().getId();
    }

    @PostMapping("/cart/update")
    public String updateCart(@RequestParam Long productId,
                             @RequestParam int quantity,
                             HttpSession session) {
        Cart cart = getOrCreateCart(session);
        int max = productRepository.findById(productId).map(Product::getMaxOrderQuantity).orElse(0);
        cart.setQuantity(productId, quantity, max);
        return "redirect:/cart";
    }

    @PostMapping("/cart/clear")
    public String clearCart(HttpSession session, RedirectAttributes ra) {
        getOrCreateCart(session).clear();
        ra.addFlashAttribute("success", "Cart cleared.");
        return "redirect:/cart";
    }

    @GetMapping("/cart")
    @Transactional(readOnly = true)
    public String viewCart(HttpSession session, Model model) {
        CartView view = buildCartView(getOrCreateCart(session));
        model.addAttribute("cart", view);
        return "cart";
    }

    @GetMapping("/checkout")
    @Transactional(readOnly = true)
    public String showCheckout(HttpSession session,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               Model model,
                               RedirectAttributes ra) {
        CartView view = buildCartView(getOrCreateCart(session));
        if (view.lines().isEmpty()) {
            ra.addFlashAttribute("error", "Add water to your cart before checking out.");
            return "redirect:/";
        }
        CheckoutForm form = new CheckoutForm();
        form.setDeliveryDate(LocalDate.now(clock));
        form.setSlot(DeliverySlot.ASAP.getCode());
        if (principal != null) {
            userRepository.findById(principal.getId()).ifPresent(u -> {
                form.setContactName(u.getFullName());
                form.setContactPhone(PhoneNumbers.display(u.getContact()));
                form.setContactEmail(u.getEmail());
                if (u.getPreferredDeliveryTime() != null) form.setSlot(u.getPreferredDeliveryTime());
                List<SavedAddress> saved = addressRepository.findByUserOrderByCreatedAtDesc(u);
                if (!saved.isEmpty()) {
                    SavedAddress first = saved.get(0);
                    if (first.getZone() != null) form.setZoneId(first.getZone().getId());
                    form.setLandmark(first.getLandmark());
                    form.setAddressDetails(first.getAddressDetails());
                    form.setGhanaPostGps(first.getGhanaPostGps());
                    form.setLatitude(first.getLatitude());
                    form.setLongitude(first.getLongitude());
                }
            });
        }
        populateCheckoutModel(model, view, principal);
        model.addAttribute("form", form);
        return "checkout";
    }

    @PostMapping("/checkout/place")
    public String placeOrder(@Valid @ModelAttribute("form") CheckoutForm form,
                             BindingResult binding,
                             HttpSession session,
                             HttpServletRequest request,
                             @AuthenticationPrincipal AppUserPrincipal principal,
                             Model model,
                             RedirectAttributes ra) {
        Cart cart = getOrCreateCart(session);
        CartView view = buildCartView(cart);
        if (view.lines().isEmpty()) {
            ra.addFlashAttribute("error", "Your cart is empty.");
            return "redirect:/";
        }
        if (binding.hasErrors()) {
            populateCheckoutModel(model, view, principal);
            return "checkout";
        }
        try {
            List<PlaceOrderCommand.Line> lines = view.lines().stream()
                    .map(l -> new PlaceOrderCommand.Line(l.product().getId(), l.quantity()))
                    .toList();
            Order order = orderService.placeOrder(new PlaceOrderCommand(
                    view.supplier().getId(), lines, form.getZoneId(),
                    form.getLandmark(), form.getAddressDetails(), form.getGhanaPostGps(),
                    form.getLatitude(), form.getLongitude(),
                    form.getDeliveryDate(), form.getSlot(),
                    form.getContactName(), form.getContactPhone(), form.getContactEmail(),
                    form.getPaymentMethod(), form.getCustomerNote(),
                    principal == null ? null : principal.getId(),
                    null, null, false));

            if (form.isSaveAddress() && principal != null) {
                saveAddressIfNew(principal.getId(), form);
            }
            cart.clear();

            if (order.getPaymentMethodOrDefault() == PaymentMethod.MOBILE_MONEY) {
                try {
                    String baseUrl = requestBaseUrl(request);
                    String authUrl = paymentService.startMobileMoneyPayment(order, baseUrl);
                    return "redirect:" + authUrl;
                } catch (RuntimeException e) {
                    ra.addFlashAttribute("error", "Order " + order.getReference()
                            + " was saved, but Mobile Money could not start (" + e.getMessage()
                            + "). You can retry payment below or switch to Cash on Delivery.");
                    return "redirect:/track/" + order.getReference() + "?t=" + order.getTrackingToken();
                }
            }

            ra.addFlashAttribute("success", "Order " + order.getReference() + " placed! Save this reference to track your delivery.");
            return "redirect:/track/" + order.getReference() + "?t=" + order.getTrackingToken();
        } catch (BusinessException e) {
            model.addAttribute("error", e.getMessage());
            populateCheckoutModel(model, view, principal);
            return "checkout";
        }
    }

    private void saveAddressIfNew(Long userId, CheckoutForm form) {
        userRepository.findById(userId).ifPresent(user -> {
            if (addressRepository.existsByUserAndLandmarkIgnoreCase(user, form.getLandmark().trim())) return;
            SavedAddress addr = new SavedAddress();
            addr.setUser(user);
            addr.setLabel(form.getZoneId() != null
                    ? zoneRepository.findById(form.getZoneId()).map(DeliveryZone::getName).orElse("Home")
                    : "Home");
            addr.setZone(form.getZoneId() == null ? null : zoneRepository.findById(form.getZoneId()).orElse(null));
            addr.setLandmark(form.getLandmark().trim());
            addr.setAddressDetails(form.getAddressDetails());
            GhanaPostGps.normalize(form.getGhanaPostGps()).ifPresent(addr::setGhanaPostGps);
            addr.setLatitude(form.getLatitude());
            addr.setLongitude(form.getLongitude());
            addr.setCreatedAt(LocalDateTime.now(clock));
            addressRepository.save(addr);
        });
    }

    private void populateCheckoutModel(Model model, CartView view, AppUserPrincipal principal) {
        List<DeliveryZone> allZones = zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc();
        List<DeliveryZone> zones = allZones.stream().filter(z -> view.supplier().servesZone(z)).toList();
        model.addAttribute("cart", view);
        model.addAttribute("zones", zones);
        model.addAttribute("slots", DeliverySlot.values());
        model.addAttribute("minDate", LocalDate.now(clock));
        model.addAttribute("maxDate", LocalDate.now(clock).plusDays(14));
        if (principal != null) {
            userRepository.findById(principal.getId()).ifPresent(u ->
                    model.addAttribute("savedAddresses", addressRepository.findByUserOrderByCreatedAtDesc(u)));
        }
    }

    private CartView buildCartView(Cart cart) {
        if (cart.isEmpty() || cart.getSupplierId() == null) {
            return new CartView(null, List.of(), BigDecimal.ZERO, BigDecimal.ZERO, false);
        }
        Supplier supplier = supplierRepository.findById(cart.getSupplierId()).orElse(null);
        if (supplier == null) {
            cart.clear();
            return new CartView(null, List.of(), BigDecimal.ZERO, BigDecimal.ZERO, false);
        }
        Map<Long, Product> products = new HashMap<>();
        for (Product p : productRepository.findByIdIn(cart.getItems().keySet())) {
            if (p.isActive() && p.getSupplier().getId().equals(supplier.getId())) {
                products.put(p.getId(), p);
            }
        }
        List<CartLine> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> e : cart.getItems().entrySet()) {
            Product p = products.get(e.getKey());
            if (p == null) continue;
            BigDecimal lineTotal = p.getUnitPrice().multiply(BigDecimal.valueOf(e.getValue())).setScale(2, RoundingMode.HALF_UP);
            lines.add(new CartLine(p, e.getValue(), lineTotal));
            subtotal = subtotal.add(lineTotal);
        }
        boolean hasPromo = supplier.hasActivePromotion(LocalDateTime.now(clock));
        BigDecimal discount = hasPromo
                ? subtotal.multiply(BigDecimal.valueOf(supplier.getPromotionDiscount()))
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        return new CartView(supplier, lines, subtotal, discount, hasPromo);
    }

    public static Cart getOrCreateCart(HttpSession session) {
        Cart cart = (Cart) session.getAttribute(Cart.SESSION_KEY);
        if (cart == null) {
            cart = new Cart();
            session.setAttribute(Cart.SESSION_KEY, cart);
        }
        return cart;
    }

    public static String requestBaseUrl(HttpServletRequest req) {
        String scheme = req.getScheme();
        String host = req.getServerName();
        int port = req.getServerPort();
        boolean defaultPort = ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
        return scheme + "://" + host + (defaultPort ? "" : ":" + port) + req.getContextPath();
    }

    public record CartLine(Product product, int quantity, BigDecimal lineTotal) {}

    public record CartView(Supplier supplier, List<CartLine> lines, BigDecimal subtotal,
                           BigDecimal discount, boolean hasPromo) {
        public BigDecimal subtotalAfterDiscount() {
            return subtotal.subtract(discount).max(BigDecimal.ZERO);
        }
    }
}
