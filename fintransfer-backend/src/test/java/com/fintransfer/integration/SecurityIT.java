package com.fintransfer.integration;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.fintransfer.dto.request.RegisterCustomerRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.service.CustomerAdminService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Who may do what: login, the two roles (MANAGER / CUSTOMER) and the rule that a customer
 * only ever reaches their own data and their own money.
 */
class SecurityIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "Password123";

    @Autowired
    private CustomerAdminService customerAdminService;
    @Autowired
    private JwtEncoder jwtEncoder;

    private record Person(long customerId, long accountId, String accountNumber, String email, String token) {
    }

    /** A customer with a login, one account holding {@code balance}, and a token for that login. */
    private Person person(String balance) throws Exception {
        String email = "sec-" + UUID.randomUUID() + "@example.com";
        CustomerResponse customer = customerAdminService.register(
                new RegisterCustomerRequest("Test", "User", email, null, PASSWORD));
        AccountResponse account = accountWithBalance(customer.id(), balance);
        return new Person(customer.id(), account.id(), account.accountNumber(), email, login(email, PASSWORD));
    }

    private MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer(token));
    }

    private ResultActions getAs(String token, String url) throws Exception {
        return mockMvc.perform(as(token, get(url)));
    }

    private ResultActions postAs(String token, String url, Object body, String... headers) throws Exception {
        var request = as(token, post(url)).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        for (int i = 0; i + 1 < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private ResultActions forbidden(ResultActions result) throws Exception {
        return result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ------------------------------------------------------------------ login

    @Test
    void login_returnsTokenRoleAndCustomerId() throws Exception {
        Person p = person("0");

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", p.email(), "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customerId").value(p.customerId()));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("email", MANAGER_EMAIL, "password", MANAGER_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.customerId").value(nullValue()));
    }

    @Test
    void login_isCaseInsensitiveForTheEmail() throws Exception {
        Person p = person("0");
        login(p.email().toUpperCase(), PASSWORD);
    }

    @Test
    void login_withWrongPasswordOrUnknownEmail_isRejectedWithTheSameAnswer() throws Exception {
        Person p = person("0");

        for (Map<String, String> body : new Map[] {
                Map.of("email", p.email(), "password", "wrong-password"),
                Map.of("email", "nobody-" + UUID.randomUUID() + "@example.com", "password", PASSWORD)}) {
            mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.message").value("Invalid email or password"));
        }
    }

    @Test
    void me_returnsTheCallersIdentity() throws Exception {
        Person p = person("0");

        getAs(p.token(), "/api/auth/me")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(p.email()))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customerId").value(p.customerId()));
    }

    // ------------------------------------------------------------------ authentication

    @Test
    void protectedEndpoints_withoutToken_return401InTheStandardFormat() throws Exception {
        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/api/customers"));
        mockMvc.perform(post("/api/transactions/deposit").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":1,\"amount\":\"1.00\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenForgedTokenAndExpiredToken_areRejected() throws Exception {
        getAs("not.a.jwt", "/api/customers").andExpect(status().isUnauthorized());

        // signed with a key the server does not know, claiming to be a manager
        SecretKey foreign = new SecretKeySpec("some-other-secret-some-other-secret".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256");
        String forged = new NimbusJwtEncoder(new ImmutableSecret<>(foreign)).encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject("1").issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(3600)).claim("role", "MANAGER").build()))
                .getTokenValue();
        getAs(forged, "/api/customers").andExpect(status().isUnauthorized());

        // correctly signed but expired (well beyond the allowed clock skew)
        String expired = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject("1").issuedAt(Instant.now().minusSeconds(7200))
                        .expiresAt(Instant.now().minusSeconds(3600)).claim("role", "MANAGER").build()))
                .getTokenValue();
        getAs(expired, "/api/customers").andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ customers see only their own data

    @Test
    void customer_canReadOwnCustomerAccountsBalanceAndHistory() throws Exception {
        Person p = person("100.00");

        getAs(p.token(), "/api/customers/" + p.customerId()).andExpect(status().isOk());
        getAs(p.token(), "/api/customers/" + p.customerId() + "/accounts").andExpect(status().isOk());
        getAs(p.token(), "/api/customers/" + p.customerId() + "/transactions").andExpect(status().isOk());
        getAs(p.token(), "/api/accounts/" + p.accountId()).andExpect(status().isOk());
        getAs(p.token(), "/api/accounts/" + p.accountId() + "/balance")
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(100.00));
        getAs(p.token(), "/api/accounts/" + p.accountId() + "/transactions").andExpect(status().isOk());
        getAs(p.token(), "/api/reports/accounts/" + p.accountId()).andExpect(status().isOk());
    }

    @Test
    void customer_cannotReadAnotherCustomersData() throws Exception {
        Person alice = person("100.00");
        Person bob = person("200.00");

        forbidden(getAs(alice.token(), "/api/customers/" + bob.customerId()));
        forbidden(getAs(alice.token(), "/api/customers/" + bob.customerId() + "/accounts"));
        forbidden(getAs(alice.token(), "/api/customers/" + bob.customerId() + "/transactions"));
        forbidden(getAs(alice.token(), "/api/accounts/" + bob.accountId()));
        forbidden(getAs(alice.token(), "/api/accounts/" + bob.accountId() + "/balance"));
        forbidden(getAs(alice.token(), "/api/accounts/" + bob.accountId() + "/transactions"));
        forbidden(getAs(alice.token(), "/api/reports/accounts/" + bob.accountId()));
    }

    @Test
    void customer_getsTheSameAnswerForForeignAndUnknownIds_soNothingLeaks() throws Exception {
        Person alice = person("0");

        forbidden(getAs(alice.token(), "/api/accounts/-1"));
        forbidden(getAs(alice.token(), "/api/customers/-1"));
    }

    @Test
    void customer_cannotReadSomeoneElsesTransactionButCanReadTheirOwn() throws Exception {
        Person alice = person("100.00");
        Person bob = person("0");
        Person carol = person("0");
        long transferId = objectMapper.readTree(transferAs(alice, bob.accountId(), "10.00")
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        String reference = objectMapper.readTree(getAs(alice.token(), "/api/transactions/" + transferId)
                .andReturn().getResponse().getContentAsString()).get("reference").asText();

        getAs(alice.token(), "/api/transactions/" + transferId).andExpect(status().isOk());
        getAs(bob.token(), "/api/transactions/" + transferId).andExpect(status().isOk());
        getAs(alice.token(), "/api/transactions/reference/" + reference).andExpect(status().isOk());
        forbidden(getAs(carol.token(), "/api/transactions/" + transferId));
        forbidden(getAs(carol.token(), "/api/transactions/reference/" + reference));
    }

    // ------------------------------------------------------------------ customers cannot use manager features

    @Test
    void customer_cannotUseManagerEndpoints() throws Exception {
        Person p = person("100.00");
        long transactionId = history(p.accountId()).get(0).id();

        forbidden(getAs(p.token(), "/api/customers"));
        forbidden(postAs(p.token(), "/api/customers", Map.of("firstName", "A", "lastName", "B",
                "email", "x-" + UUID.randomUUID() + "@example.com", "password", PASSWORD)));
        forbidden(mockMvc.perform(as(p.token(), put("/api/customers/" + p.customerId()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("firstName", "A", "lastName", "B",
                        "email", "y-" + UUID.randomUUID() + "@example.com")))));
        forbidden(mockMvc.perform(as(p.token(), put("/api/customers/" + p.customerId() + "/password"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("password", "NewPassword123")))));
        forbidden(mockMvc.perform(as(p.token(), patch("/api/accounts/" + p.accountId() + "/status"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}")));
        forbidden(mockMvc.perform(as(p.token(), post("/api/transactions/" + transactionId + "/reverse"))));
        forbidden(getAs(p.token(), "/api/reports/summary"));
        forbidden(getAs(p.token(), "/api/reports/periodic?period=DAILY"));

        // and nothing changed: the account is still ACTIVE
        getAs(p.token(), "/api/accounts/" + p.accountId()).andExpect(jsonPath("$.status").value("ACTIVE"));
    }
    @Test
    void customer_canOpenAnAccountForThemselvesButNotForSomeoneElse() throws Exception {
        Person alice = person("0");
        Person bob = person("0");

        mockMvc.perform(as(alice.token(), post("/api/customers/" + alice.customerId() + "/accounts")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(alice.customerId()))
                .andExpect(jsonPath("$.balance").value(0));
        getAs(alice.token(), "/api/customers/" + alice.customerId() + "/accounts")
                .andExpect(jsonPath("$.length()").value(2));

        forbidden(mockMvc.perform(as(alice.token(), post("/api/customers/" + bob.customerId() + "/accounts"))));
        getAs(bob.token(), "/api/customers/" + bob.customerId() + "/accounts")
                .andExpect(jsonPath("$.length()").value(1));
    }
    // ------------------------------------------------------------------ money movement

    @Test
    void manager_cannotMoveMoney() throws Exception {
        Person p = person("100.00");
        String manager = managerToken();

        forbidden(postAs(manager, "/api/transactions/deposit", Map.of("accountId", p.accountId(), "amount", "10.00")));
        forbidden(postAs(manager, "/api/transactions/withdraw", Map.of("accountId", p.accountId(), "amount", "10.00")));
        forbidden(postAs(manager, "/api/transactions/transfer",
                Map.of("sourceAccountId", p.accountId(), "targetAccountId", person("0").accountId(), "amount", "10.00"),
                "Idempotency-Key", UUID.randomUUID().toString()));

        org.junit.jupiter.api.Assertions.assertEquals(0, new BigDecimal("100.00").compareTo(balanceOf(p.accountId())));
    }

    @Test
    void customer_cannotMoveMoneyFromOrIntoSomeoneElsesAccountByDepositOrWithdraw() throws Exception {
        Person alice = person("100.00");
        Person bob = person("200.00");

        forbidden(postAs(alice.token(), "/api/transactions/withdraw",
                Map.of("accountId", bob.accountId(), "amount", "50.00")));
        forbidden(postAs(alice.token(), "/api/transactions/deposit",
                Map.of("accountId", bob.accountId(), "amount", "50.00")));
        forbidden(postAs(alice.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", bob.accountId(), "targetAccountId", alice.accountId(), "amount", "50.00"),
                "Idempotency-Key", UUID.randomUUID().toString()));

        org.junit.jupiter.api.Assertions.assertEquals(0, new BigDecimal("200.00").compareTo(balanceOf(bob.accountId())));
        org.junit.jupiter.api.Assertions.assertEquals(0, new BigDecimal("100.00").compareTo(balanceOf(alice.accountId())));
    }

    private ResultActions transferAs(Person from, long targetAccountId, String amount) throws Exception {
        return postAs(from.token(), "/api/transactions/transfer",
                Map.of("sourceAccountId", from.accountId(), "targetAccountId", targetAccountId, "amount", amount),
                "Idempotency-Key", UUID.randomUUID().toString()).andExpect(status().isCreated());
    }

    @Test
    void customer_canTransferToAnotherCustomer_butSeesOnlyTheirOwnBalanceInTheResult() throws Exception {
        Person alice = person("100.00");
        Person bob = person("50.00");

        // alice verifies the recipient by account number first
        getAs(alice.token(), "/api/accounts/lookup/" + bob.accountNumber())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bob.accountId()))
                .andExpect(jsonPath("$.ownerName").value("Test U."))
                .andExpect(jsonPath("$.balance").doesNotExist());

        transferAs(alice, bob.accountId(), "30.00")
                .andExpect(jsonPath("$.sourceBalanceAfter").value(70.00))
                .andExpect(jsonPath("$.targetBalanceAfter").value(nullValue()));

        getAs(alice.token(), "/api/accounts/" + alice.accountId() + "/balance")
                .andExpect(jsonPath("$.balance").value(70.00));
        getAs(bob.token(), "/api/accounts/" + bob.accountId() + "/balance")
                .andExpect(jsonPath("$.balance").value(80.00));

        // bob's history shows the incoming transfer, with his balance but without alice's
        getAs(bob.token(), "/api/accounts/" + bob.accountId() + "/transactions?type=TRANSFER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].targetBalanceAfter").value(80.00))
                .andExpect(jsonPath("$.content[0].sourceBalanceAfter").value(nullValue()));
    }

    @Test
    void lookup_requiresLogin_andReportsUnknownNumbers() throws Exception {
        Person p = person("0");

        mockMvc.perform(get("/api/accounts/lookup/" + p.accountNumber())).andExpect(status().isUnauthorized());
        getAs(p.token(), "/api/accounts/lookup/0000000000").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ managers

    @Test
    void manager_canSeeEverything_andManageCustomersAndAccounts() throws Exception {
        Person p = person("100.00");
        String manager = managerToken();

        getAs(manager, "/api/customers").andExpect(status().isOk());
        getAs(manager, "/api/customers/" + p.customerId()).andExpect(status().isOk());
        getAs(manager, "/api/customers/" + p.customerId() + "/accounts").andExpect(status().isOk());
        getAs(manager, "/api/customers/" + p.customerId() + "/transactions").andExpect(status().isOk());
        getAs(manager, "/api/accounts/" + p.accountId() + "/balance").andExpect(status().isOk());
        getAs(manager, "/api/accounts/" + p.accountId() + "/transactions").andExpect(status().isOk());
        getAs(manager, "/api/reports/summary").andExpect(status().isOk());
        getAs(manager, "/api/reports/accounts/" + p.accountId()).andExpect(status().isOk());
        mockMvc.perform(as(manager, post("/api/customers/" + p.customerId() + "/accounts")))
                .andExpect(status().isCreated());
        mockMvc.perform(as(manager, patch("/api/accounts/" + p.accountId() + "/status"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void manager_seesBothBalancesOfATransfer() throws Exception {
        Person alice = person("100.00");
        Person bob = person("50.00");
        long id = objectMapper.readTree(transferAs(alice, bob.accountId(), "30.00")
                .andReturn().getResponse().getContentAsString()).get("id").asLong();

        getAs(managerToken(), "/api/transactions/" + id)
                .andExpect(jsonPath("$.sourceBalanceAfter").value(70.00))
                .andExpect(jsonPath("$.targetBalanceAfter").value(80.00));
    }

    @Test
    void manager_canSetAPasswordForACustomerWithoutLogin_andResetItLater() throws Exception {
        String email = "nologin-" + UUID.randomUUID() + "@example.com";
        // created through the plain customer service: a customer record without any login
        CustomerResponse customer = customerService.create(
                new com.fintransfer.dto.request.CreateCustomerRequest("No", "Login", email, null));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(as(managerToken(), put("/api/customers/" + customer.id() + "/password"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());
        login(email, PASSWORD);

        mockMvc.perform(as(managerToken(), put("/api/customers/" + customer.id() + "/password"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", "AnotherPassword1"))))
                .andExpect(status().isNoContent());
        login(email, "AnotherPassword1");
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordsAreStoredAsHashes_neverInPlainText() throws Exception {
        Person p = person("0");

        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, p.email());
        org.junit.jupiter.api.Assertions.assertNotEquals(PASSWORD, stored);
        org.junit.jupiter.api.Assertions.assertTrue(stored.startsWith("$2"), "expected a BCrypt hash");
        getAs(p.token(), "/api/customers/" + p.customerId())
                .andExpect(content().string(not(containsString("password"))));
    }
}
