package com.subharjun.paymentservice.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.subharjun.paymentservice.domain.Account;
import com.subharjun.paymentservice.web.dto.AccountDtos.OpenAccountRequest;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

class AccountApiIT extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    @Test
    @DisplayName("POST /accounts opens an account and returns 201 with a Location header")
    void opensAccount() throws Exception {
        OpenAccountRequest request =
                new OpenAccountRequest("ACC000000001", "Subharjun Bose", "INR", new BigDecimal("5000.00"));

        mockMvc.perform(post("/api/v1/accounts")
                        .with(httpBasic(API_USER, API_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.accountNumber").value("ACC000000001"))
                .andExpect(jsonPath("$.balance").value(5000.00))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(accountRepository.findByAccountNumber("ACC000000001")).isPresent();
    }

    @Test
    @DisplayName("the opening balance is stored in minor units, not as a float")
    void storesBalanceInMinorUnits() throws Exception {
        OpenAccountRequest request = new OpenAccountRequest("ACC000000002", "Owner", "INR", new BigDecimal("1234.56"));

        mockMvc.perform(post("/api/v1/accounts")
                        .with(httpBasic(API_USER, API_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isCreated());

        Account saved = accountRepository.findByAccountNumber("ACC000000002").orElseThrow();
        assertThat(saved.getBalanceMinor()).isEqualTo(123_456L);
    }

    @Test
    @DisplayName("a duplicate account number returns 409 with a stable error code")
    void rejectsDuplicateAccountNumber() throws Exception {
        givenAccount("ACC000000003", 1_000L);
        OpenAccountRequest request =
                new OpenAccountRequest("ACC000000003", "Someone Else", "INR", new BigDecimal("10.00"));

        mockMvc.perform(post("/api/v1/accounts")
                        .with(httpBasic(API_USER, API_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_ACCOUNT_NUMBER"));
    }

    @Test
    @DisplayName("an invalid body returns 400 listing every bad field at once")
    void rejectsInvalidBody() throws Exception {
        String badRequest = """
                {"accountNumber":"bad!","ownerName":"","currency":"rupees","openingBalance":-5}
                """;

        mockMvc.perform(post("/api/v1/accounts")
                        .with(httpBasic(API_USER, API_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.accountNumber").exists())
                .andExpect(jsonPath("$.fieldErrors.ownerName").exists())
                .andExpect(jsonPath("$.fieldErrors.currency").exists());
    }

    @Test
    @DisplayName("an unauthenticated request is rejected")
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());
    }

    @Test
    void getsAccountById() throws Exception {
        Account account = givenAccount("ACC000000004", 250_000L);

        mockMvc.perform(get("/api/v1/accounts/{id}", account.getId()).with(httpBasic(API_USER, API_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(2500.00))
                .andExpect(jsonPath("$.accountNumber").value("ACC000000004"));
    }

    @Test
    void returns404ForUnknownAccount() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/{id}", UUID.randomUUID()).with(httpBasic(API_USER, API_PASSWORD)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void listsAccounts() throws Exception {
        givenAccount("ACC000000005", 1_000L);
        givenAccount("ACC000000006", 2_000L);

        mockMvc.perform(get("/api/v1/accounts").with(httpBasic(API_USER, API_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("a new account has an empty statement")
    void returnsEmptyStatement() throws Exception {
        Account account = givenAccount("ACC000000007", 1_000L);

        mockMvc.perform(get("/api/v1/accounts/{id}/statement", account.getId()).with(httpBasic(API_USER, API_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("health is reachable without credentials so Kubernetes probes work")
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("metrics require operator credentials, unlike health")
    void metricsAreProtected() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics").with(httpBasic(API_USER, API_PASSWORD)))
                .andExpect(status().isForbidden());
    }
}
