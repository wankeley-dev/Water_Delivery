package com.example.Learn.WaterDeliveryApp;

import com.example.Learn.WaterDeliveryApp.Repository.DeliveryZoneRepository;
import com.example.Learn.WaterDeliveryApp.Repository.ProductRepository;
import com.example.Learn.WaterDeliveryApp.Repository.SupplierRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:aquaflow_seed_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "app.demo-data=true"
})
class DemoSeedTests {

    @Autowired MockMvc mvc;
    @Autowired DeliveryZoneRepository zoneRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;

    @Test
    void seedsSuppliersProductsAndZonesOnStartup() throws Exception {
        assertThat(zoneRepository.count()).isEqualTo(8);
        assertThat(supplierRepository.count()).isEqualTo(5);
        assertThat(productRepository.count()).isEqualTo(16);

        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Teshie Pure Springs Depot")))
                .andExpect(content().string(containsString("Ashaiman &amp; Tema Water Works")))
                .andExpect(content().string(containsString("Nungua Barrier Aqua Depot")))
                .andExpect(content().string(containsString("Spintex &amp; Baatsona Crystal Water")))
                .andExpect(content().string(containsString("Madina &amp; Adenta Tanker Supply")));
    }
}
