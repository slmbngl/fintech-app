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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * End-to-end HTTP tests: the same calls a client (or Swagger UI) makes, including the login.
 * Managers create customers and accounts and look at everything; customers move their own money.
 */
class ApiIT extends AbstractIntegrationTest {

    /** A customer created through the API together with a token obtained by logging in as that customer. */
    private record Cust(long id, String email, String password, String token) {
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer(token));
    }

    private ResultActions getAs(String token, String url) throws Exception {
        return mockMvc.perform(withToken(get(url), token));
    }

    private ResultActions postJson(String token, String url, Object body, String... headers) throws Exception {
        var request = withToken(post(url), token).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        for (int i = 0; i + 1 < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private long idOf(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private Cust createCustomerViaApi() throws Exception {
        String email = "api-" + UUID.randomUUID() + "@example.com";
        String password = "Password123";
        long id = idOf(postJson(managerToken(), "/api/customers", Map.of(
                "firstName", "Ayşe", "lastName", "Yılmaz", "email", email, "phone", "+905551112233",
                "password", password)).andExpect(status().isCreated()));
        return new Cust(id, email, password, login(email, password));
    }

    private long openAccountViaApi(long customerId) throws Exception {
        return idOf(mockMvc.perform(withToken(post("/api/customers/" + customerId + "/accounts"), managerToken()))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location")));
    }

    private void depositViaApi(Cust customer, long accountId, String amount) throws Exception {
        postJson(customer.token(), "/api/transactions/deposit", Map.of("accountId", accountId, "amount", amount))
                .andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ the delivery scenario

    @Test
    void fullScenario_customer_twoAccounts_deposit_withdraw_transfer_balances_history() throws Exception {
        Cust customer = createCustomerViaApi();
        long first = openAccountViaApi(customer.id());
        long second = openAccountViaApi(customer.id());

        getAs(customer.token(), "/api/customers/" + customer.id() + "/accounts")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].customerId").value(customer.id()));

        depositViaApi(customer, first, "500.00");
        postJson(customer.token(), "/api/transactions/withdraw", Map.of("accountId", first, "amount", "100.00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.type").value("WITHDRAWAL"));

        postJson(customer.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", first, "targetAccountId", second, "amount", "150.00"),
                "Idempotency-Key", "scenario-" + UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.reference").value(containsString("TXN-")));

        getAs(customer.token(), "/api/accounts/" + first + "/balance")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(250.00));
        getAs(customer.token(), "/api/accounts/" + second + "/balance")
                .andExpect(jsonPath("$.balance").value(150.00));

        mockMvc.perform(withToken(get("/api/accounts/" + first + "/transactions"), customer.token())
                        .param("type", "DEPOSIT").param("sort", "amount,asc").param("page", "0").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].amount").value(500.00));
        getAs(customer.token(), "/api/customers/" + customer.id() + "/transactions")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    // ------------------------------------------------------------------ idempotency over HTTP

    @Test
    void repeatedTransferRequest_returns200WithReplayHeader_andMovesMoneyOnce() throws Exception {
        Cust c = createCustomerViaApi();
        long source = openAccountViaApi(c.id());
        long target = openAccountViaApi(c.id());
        depositViaApi(c, source, "100.00");
        String key = "retry-" + UUID.randomUUID();
        Map<String, Object> body = Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "40.00");

        String reference = objectMapper.readTree(
                        postJson(c.token(), "/api/transactions/transfer", body, "Idempotency-Key", key)
                                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .get("reference").asText();
        postJson(c.token(), "/api/transactions/transfer", body, "Idempotency-Key", key)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.reference").value(reference));

        getAs(c.token(), "/api/accounts/" + source + "/balance").andExpect(jsonPath("$.balance").value(60.00));
        getAs(c.token(), "/api/accounts/" + target + "/balance").andExpect(jsonPath("$.balance").value(40.00));
    }

    @Test
    void sameKeyWithDifferentBody_returns409() throws Exception {
        Cust c = createCustomerViaApi();
        long source = openAccountViaApi(c.id());
        long target = openAccountViaApi(c.id());
        depositViaApi(c, source, "100.00");
        String key = "conflict-" + UUID.randomUUID();
        postJson(c.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "40.00"),
                "Idempotency-Key", key).andExpect(status().isCreated());

        postJson(c.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "41.00"),
                "Idempotency-Key", key)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
    }

    @Test
    void transferWithoutIdempotencyKey_returns400() throws Exception {
        Cust c = createCustomerViaApi();
        long source = openAccountViaApi(c.id());
        long target = openAccountViaApi(c.id());

        postJson(c.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", source, "targetAccountId", target, "amount", "1.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value(containsString("Idempotency-Key")));
    }

    // ------------------------------------------------------------------ error responses

    @Test
    void insufficientBalance_returns422_andIsStoredAsFailed() throws Exception {
        Cust c = createCustomerViaApi();
        long account = openAccountViaApi(c.id());
        depositViaApi(c, account, "10.00");

        postJson(c.token(), "/api/transactions/withdraw", Map.of("accountId", account, "amount", "50.00"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.path").value("/api/transactions/withdraw"));

        mockMvc.perform(withToken(get("/api/accounts/" + account + "/transactions"), c.token())
                        .param("status", "FAILED"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].failureCode").value("INSUFFICIENT_BALANCE"));
        getAs(c.token(), "/api/accounts/" + account + "/balance").andExpect(jsonPath("$.balance").value(10.00));
    }

    @Test
    void inactiveAccount_returns422() throws Exception {
        Cust c = createCustomerViaApi();
        long account = openAccountViaApi(c.id());
        mockMvc.perform(withToken(patch("/api/accounts/" + account + "/status"), managerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        postJson(c.token(), "/api/transactions/deposit", Map.of("accountId", account, "amount", "10.00"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNT_INACTIVE"));
    }

    @Test
    void invalidRequestBodies_return400WithFieldErrors() throws Exception {
        Cust c = createCustomerViaApi();
        long account = openAccountViaApi(c.id());
        String token = c.token();

        postJson(token, "/api/transactions/deposit", Map.of("accountId", account, "amount", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));
        postJson(token, "/api/transactions/deposit", Map.of("accountId", account, "amount", "-5.00"))
                .andExpect(status().isBadRequest());
        postJson(token, "/api/transactions/deposit", Map.of("accountId", account, "amount", "1.005"))
                .andExpect(status().isBadRequest());
        postJson(token, "/api/transactions/deposit", Map.of("amount", "5.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("accountId"));
        postJson(managerToken(), "/api/customers",
                Map.of("firstName", "", "lastName", "X", "email", "not-an-email", "password", "Password123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
        postJson(managerToken(), "/api/customers",
                Map.of("firstName", "A", "lastName", "B", "email", "short-pw@example.com", "password", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
    }

    @Test
    void transferToTheSameAccount_returns400() throws Exception {
        Cust c = createCustomerViaApi();
        long account = openAccountViaApi(c.id());

        postJson(c.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", account, "targetAccountId", account, "amount", "1.00"),
                "Idempotency-Key", "same-" + UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SAME_ACCOUNT_TRANSFER"));
    }

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(withToken(post("/api/transactions/deposit"), createCustomerViaApi().token())
                        .contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void unknownResources_return404_forManagers() throws Exception {
        String manager = managerToken();
        getAs(manager, "/api/accounts/-1").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        getAs(manager, "/api/customers/-1").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
        getAs(manager, "/api/transactions/-1").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
        getAs(manager, "/api/transactions/reference/TXN-DOES-NOT-EXIST").andExpect(status().isNotFound());
    }

    @Test
    void duplicateEmail_returns409() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> body = Map.of("firstName", "A", "lastName", "B", "email", email,
                "password", "Password123");
        postJson(managerToken(), "/api/customers", body).andExpect(status().isCreated());

        postJson(managerToken(), "/api/customers", body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
    }

    @Test
    void invalidQueryParameters_return400() throws Exception {
        long account = openAccountViaApi(createCustomerViaApi().id());
        String manager = managerToken();

        mockMvc.perform(withToken(get("/api/accounts/" + account + "/transactions"), manager)
                        .param("sort", "passwordHash,asc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(get("/api/accounts/" + account + "/transactions"), manager)
                        .param("from", "not-a-date"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(get("/api/accounts/" + account + "/transactions"), manager)
                        .param("type", "TELEPORT"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(get("/api/reports/periodic"), manager).param("period", "HOURLY"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withToken(get("/api/reports/summary"), manager)
                        .param("from", "2026-02-01").param("to", "2026-01-01"))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ customers, reversal, reports

    @Test
    void customerCanBeUpdatedAndListed_andTheLoginFollowsTheNewEmail() throws Exception {
        Cust c = createCustomerViaApi();
        String newEmail = "updated-" + UUID.randomUUID() + "@example.com";

        mockMvc.perform(withToken(put("/api/customers/" + c.id()), managerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("firstName", "Yeni", "lastName", "Ad",
                                "email", newEmail))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Yeni"));
        mockMvc.perform(withToken(get("/api/customers"), managerToken()).param("size", "5").param("sort", "id,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(c.id()))
                .andExpect(jsonPath("$.size").value(5));

        login(newEmail, c.password());   // the login email changed together with the customer email
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", c.email(), "password", c.password()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reversalOverHttp_createsACompensatingEntry() throws Exception {
        Cust c = createCustomerViaApi();
        long account = openAccountViaApi(c.id());
        depositViaApi(c, account, "100.00");
        long withdrawalId = idOf(postJson(c.token(), "/api/transactions/withdraw",
                Map.of("accountId", account, "amount", "30.00")).andExpect(status().isCreated()));
        String manager = managerToken();

        mockMvc.perform(withToken(post("/api/transactions/" + withdrawalId + "/reverse"), manager))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("REVERSAL"))
                .andExpect(jsonPath("$.reversalOfId").value(withdrawalId));
        mockMvc.perform(withToken(post("/api/transactions/" + withdrawalId + "/reverse"), manager))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_REVERSIBLE"));
        getAs(c.token(), "/api/accounts/" + account + "/balance").andExpect(jsonPath("$.balance").value(100.00));
        getAs(manager, "/api/transactions/" + withdrawalId).andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    void reportsAreServedOverHttp() throws Exception {
        Cust c = createCustomerViaApi();
        long account = openAccountViaApi(c.id());
        depositViaApi(c, account, "100.00");
        String manager = managerToken();

        getAs(manager, "/api/reports/summary")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").isNumber())
                .andExpect(jsonPath("$.totalInflow").isNumber());
        mockMvc.perform(withToken(get("/api/reports/periodic"), manager).param("period", "DAILY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("DAILY"))
                .andExpect(jsonPath("$.entries").isArray());
        getAs(manager, "/api/reports/accounts/" + account)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCredited").value(100.00))
                .andExpect(jsonPath("$.currentBalance").value(100.00));
        getAs(manager, "/api/reports/accounts/-1").andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ documentation & health

    @Test
    void swaggerUiAndOpenApiDocumentAreAvailable_withoutLogin() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/transactions/transfer")))
                .andExpect(content().string(containsString("/api/customers")))
                .andExpect(content().string(containsString("/api/reports/summary")))
                .andExpect(content().string(containsString("/api/auth/login")))
                .andExpect(content().string(containsString("Idempotency-Key")));
    }

    @Test
    void healthEndpointReportsUp_withoutLogin() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
