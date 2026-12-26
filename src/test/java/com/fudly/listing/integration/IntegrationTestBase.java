package com.fudly.listing.integration;

import com.fudly.listing.integration.config.PostgresContainersConfig;
import com.fudly.listing.integration.config.TestSecurityConfig;
import com.fudly.listing.merchant.infrastructure.client.MerchantServiceClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;

@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresContainersConfig.class, TestSecurityConfig.class})
@AutoConfigureMockMvc
public abstract class IntegrationTestBase {
    @MockitoBean
    protected Clock clock;
    @MockitoBean
    protected MerchantServiceClient merchantServiceClient;
}
