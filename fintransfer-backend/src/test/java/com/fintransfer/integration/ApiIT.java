package com.fintransfer.integration;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** End-to-end HTTP tests: the same calls a client (or Swagger UI) makes. */
class ApiIT extends AbstractIntegrationTest {

    private ResultActions postJson(String url, Object body, String... headers) throws Exception {
        var request = post(url).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        for (int i = 0; i + 1 < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private long idOf(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private long createCustomerViaApi() throws Exception {
        return idOf(postJson("/api/customers", Map.of(
                "firstName", "Ayşe", "lastName", "Yılmaz",
                "email", "api-" + UUID.randomUUID() + "@example.com", "phone", "+905551112233"))
                .andExpect(status().isCreated()));
    }

    private long openAccountViaApi(long customerId) throws Exception {
        return idOf(mockMvc.perform(post("/api/customers/" + customerId + "/accounts"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location")));
    }

    private void depositViaApi(long accountId, String amount) throws Exception {
        postJson("/api/transactions/deposit", Map.of("accountId", accountId, "amount", amount))
                .andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ the delivery scenario

    @Test
    void fullScenario_customer_twoAccounts_deposit_withdraw_transfer_balances_history() throws Exception {
        long customerId = createCustomerViaApi();
        long first = openAccountViaApi(customerId);
        long second = openAccountViaApi(customerId);

        mockMvc.perform(get("/api/customers/" + customerId + "/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].customerId").value(customerId));

        depositViaApi(first, "500.00");
        postJson("/api/transactions/withdraw", Map.of("accountId", first, "amount", "100.00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.type").value("WITHDRAWAL"));

        postJson("/api/transactions/transfer",
                Map.of("sourceAccountId", first, "targetAccountId", second, "amount", "150.00"),
                "Idempotency-Key", "scenario-" + UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.reference").value(containsString("TXN-")));

        mockMvc.perform(get("/api/accounts/" + first + "/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(250.00));
        mockMvc.perform(get("/api/accounts/" + second + "/balance"))
                .andExpect(jsonPath("$.balance").value(150.00));

        mockMvc.perform(get("/api/accounts/" + first + "/transactions")
                        .param("type", "DEPOSIT").param("sort", "amount,asc").param("page", "0").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].amount").value(500.00));
        mockMvc.perform(get("/api/customers/" + customerId + "/transactions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    // ------------------------------------------------------------------ idempotency over HTTP

    @Test
    void repeatedTransferRequest_returns200WithReplayHeader_andMovesMoneyOnce() throws Exception {
        long customerId = createCustomerViaApi();
        long source = openAccountViaApi(customerId);
        long target = openAccountViaApi(customerId);
        depositViaApi(source, "100.00");
        String key = "retry-" + UUID.randomUUID();
        Map<String, Object> body = Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "40.00");

        String reference = objectMapper.readTree(postJson("/api/transactions/transfer", body, "Idempotency-Key", key)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .get("reference").asText();
        postJson("/api/transactions/transfer", body, "Idempotency-Key", key)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.reference").value(reference));

        mockMvc.perform(get("/api/accounts/" + source + "/balance")).andExpect(jsonPath("$.balance").value(60.00));
        mockMvc.perform(get("/api/accounts/" + target + "/balance")).andExpect(jsonPath("$.balance").value(40.00));
    }

    @Test
    void sameKeyWithDifferentBody_returns409() throws Exception {
        long customerId = createCustomerViaApi();
        long source = openAccountViaApi(customerId);
        long target = openAccountViaApi(customerId);
        depositViaApi(source, "100.00");
        String key = "conflict-" + UUID.randomUUID();
        postJson("/api/transactions/transfer",
                Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "40.00"),
                "Idempotency-Key", key).andExpect(status().isCreated());

        postJson("/api/transactions/transfer",
                Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "41.00"),
                "Idempotency-Key", key)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
    }

    @Test
    void transferWithoutIdempotencyKey_returns400() throws Exception {
        postJson("/api/transactions/transfer", Map.of("sourceAccountId", 1, "targetAccountId", 2, "amount", "1.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value(containsString("Idempotency-Key")));
    }

    // ------------------------------------------------------------------ error responses

    @Test
    void insufficientBalance_returns422_andIsStoredAsFailed() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi());
        depositViaApi(account, "10.00");

        postJson("/api/transactions/withdraw", Map.of("accountId", account, "amount", "50.00"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.path").value("/api/transactions/withdraw"));

        mockMvc.perform(get("/api/accounts/" + account + "/transactions").param("status", "FAILED"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].failureCode").value("INSUFFICIENT_BALANCE"));
        mockMvc.perform(get("/api/accounts/" + account + "/balance")).andExpect(jsonPath("$.balance").value(10.00));
    }

    @Test
    void inactiveAccount_returns422() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi());
        mockMvc.perform(patch("/api/accounts/" + account + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        postJson("/api/transactions/deposit", Map.of("accountId", account, "amount", "10.00"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNT_INACTIVE"));
    }

    @Test
    void invalidRequestBodies_return400WithFieldErrors() throws Exception {
        postJson("/api/transactions/deposit", Map.of("accountId", 1, "amount", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));
        postJson("/api/transactions/deposit", Map.of("accountId", 1, "amount", "-5.00"))
                .andExpect(status().isBadRequest());
        postJson("/api/transactions/deposit", Map.of("accountId", 1, "amount", "1.005"))
                .andExpect(status().isBadRequest());
        postJson("/api/transactions/deposit", Map.of("amount", "5.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("accountId"));
        postJson("/api/customers", Map.of("firstName", "", "lastName", "X", "email", "not-an-email"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
    }

    @Test
    void transferToTheSameAccount_returns400() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi());

        postJson("/api/transactions/transfer",
                Map.of("sourceAccountId", account, "targetAccountId", account, "amount", "1.00"),
                "Idempotency-Key", "same-" + UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SAME_ACCOUNT_TRANSFER"));
    }

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/transactions/deposit").contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void unknownResources_return404() throws Exception {
        mockMvc.perform(get("/api/accounts/-1")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        mockMvc.perform(get("/api/customers/-1")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
        mockMvc.perform(get("/api/transactions/-1")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
        mockMvc.perform(get("/api/transactions/reference/TXN-DOES-NOT-EXIST")).andExpect(status().isNotFound());
    }

    @Test
    void duplicateEmail_returns409() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> body = Map.of("firstName", "A", "lastName", "B", "email", email);
        postJson("/api/customers", body).andExpect(status().isCreated());

        postJson("/api/customers", body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
    }

    @Test
    void invalidQueryParameters_return400() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi());

        mockMvc.perform(get("/api/accounts/" + account + "/transactions").param("sort", "passwordHash,asc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/accounts/" + account + "/transactions").param("from", "not-a-date"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/accounts/" + account + "/transactions").param("type", "TELEPORT"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/reports/periodic").param("period", "HOURLY"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/reports/summary").param("from", "2026-02-01").param("to", "2026-01-01"))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ customers, reversal, reports

    @Test
    void customerCanBeUpdatedAndListed() throws Exception {
        long id = createCustomerViaApi();

        mockMvc.perform(put("/api/customers/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("firstName", "Yeni", "lastName", "Ad",
                                "email", "updated-" + UUID.randomUUID() + "@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Yeni"));
        mockMvc.perform(get("/api/customers").param("size", "5").param("sort", "id,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.size").value(5));
    }

    @Test
    void reversalOverHttp_createsACompensatingEntry() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi());
        depositViaApi(account, "100.00");
        long withdrawalId = idOf(postJson("/api/transactions/withdraw", Map.of("accountId", account, "amount", "30.00"))
                .andExpect(status().isCreated()));

        mockMvc.perform(post("/api/transactions/" + withdrawalId + "/reverse"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("REVERSAL"))
                .andExpect(jsonPath("$.reversalOfId").value(withdrawalId));
        mockMvc.perform(post("/api/transactions/" + withdrawalId + "/reverse"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_REVERSIBLE"));
        mockMvc.perform(get("/api/accounts/" + account + "/balance")).andExpect(jsonPath("$.balance").value(100.00));
        mockMvc.perform(get("/api/transactions/" + withdrawalId))
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    void reportsAreServedOverHttp() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi());
        depositViaApi(account, "100.00");

        mockMvc.perform(get("/api/reports/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").isNumber())
                .andExpect(jsonPath("$.totalInflow").isNumber());
        mockMvc.perform(get("/api/reports/periodic").param("period", "DAILY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("DAILY"))
                .andExpect(jsonPath("$.entries").isArray());
        mockMvc.perform(get("/api/reports/accounts/" + account))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCredited").value(100.00))
                .andExpect(jsonPath("$.currentBalance").value(100.00));
        mockMvc.perform(get("/api/reports/accounts/-1")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ documentation & health

    @Test
    void swaggerUiAndOpenApiDocumentAreAvailable() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/transactions/transfer")))
                .andExpect(content().string(containsString("/api/customers")))
                .andExpect(content().string(containsString("/api/reports/summary")))
                .andExpect(content().string(containsString("Idempotency-Key")));
    }

    @Test
    void healthEndpointReportsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
