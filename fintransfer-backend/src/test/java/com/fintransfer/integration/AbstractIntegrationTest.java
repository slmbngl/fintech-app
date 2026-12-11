package com.fintransfer.integration;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fintransfer.dto.request.CreateCustomerRequest;
import com.fintransfer.dto.request.DepositRequest;
import com.fintransfer.dto.request.TransactionFilterRequest;
import com.fintransfer.dto.request.TransferRequest;
import com.fintransfer.dto.request.WithdrawRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.service.AccountService;
import com.fintransfer.service.CustomerService;
import com.fintransfer.service.ReportService;
import com.fintransfer.service.TransactionQueryService;
import com.fintransfer.service.TransactionResult;
import com.fintransfer.service.TransactionService;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base class of all integration tests. They run against a REAL PostgreSQL (no H2): row locks, constraints,
 * triggers and date_trunc must behave exactly like in production.
 *
 * <p>Database selection (see {@link TestDatabase}; no environment variable is needed in the normal case):
 * <ul>
 *   <li>{@code TEST_DB_URL} (+ {@code TEST_DB_USERNAME} / {@code TEST_DB_PASSWORD}), if set, selects any database;</li>
 *   <li>otherwise the PostgreSQL started by {@code docker compose up -d postgres} is used, with its own database
 *       {@code fintransfer_test} that is created automatically;</li>
 *   <li>if neither is reachable, a throw-away container is started with Testcontainers (needs a working Docker).</li>
 * </ul>
 * Flyway creates the schema on first start. Tests never assume an empty database: every test creates its own
 * customers and accounts.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    private static final TestDatabase.Settings EXISTING_DATABASE = TestDatabase.resolve();
    private static final PostgreSQLContainer<?> CONTAINER =
            EXISTING_DATABASE == null ? startContainer() : null;

    private static PostgreSQLContainer<?> startContainer() {
        try {
            PostgreSQLContainer<?> container = new PostgreSQLContainer<>("postgres:16-alpine");
            container.start();
            return container;
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalStateException("""

                    No PostgreSQL for the integration tests.
                    Start the project database first and run the tests again:
                        docker compose up -d postgres
                    (port 5432 taken? start it with POSTGRES_PORT=5433 and run the tests with the same value),
                    or point TEST_DB_URL at any PostgreSQL. Testcontainers could not start a container either.""", e);
        }
    }

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        if (EXISTING_DATABASE != null) {
            registry.add("spring.datasource.url", EXISTING_DATABASE::url);
            registry.add("spring.datasource.username", EXISTING_DATABASE::username);
            registry.add("spring.datasource.password", EXISTING_DATABASE::password);
        } else {
            registry.add("spring.datasource.url", CONTAINER::getJdbcUrl);
            registry.add("spring.datasource.username", CONTAINER::getUsername);
            registry.add("spring.datasource.password", CONTAINER::getPassword);
        }
    }

    @Autowired
    protected CustomerService customerService;
    @Autowired
    protected AccountService accountService;
    @Autowired
    protected TransactionService transactionService;
    @Autowired
    protected TransactionQueryService queryService;
    @Autowired
    protected ReportService reportService;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;

    // ------------------------------------------------------------------ login helpers

    /** The manager created at startup from the application.yml defaults (MANAGER_EMAIL / MANAGER_PASSWORD). */
    protected static final String MANAGER_EMAIL = "manager@fintransfer.local";
    protected static final String MANAGER_PASSWORD = "Manager123!";

    protected String login(String email, String password) throws Exception {
        String body = mockMvc.perform(MockMvcRequestBuilders.post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password))))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    protected String managerToken() throws Exception {
        return login(MANAGER_EMAIL, MANAGER_PASSWORD);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    // ------------------------------------------------------------------ test data helpers

    protected CustomerResponse newCustomer() {
        String unique = UUID.randomUUID().toString();
        return customerService.create(
                new CreateCustomerRequest("Test", "User", "user-" + unique + "@example.com", "+905551112233"));
    }

    /** Opens an account for the customer and, if the balance is positive, funds it with a seed deposit. */
    protected AccountResponse accountWithBalance(Long customerId, String balance) {
        AccountResponse account = accountService.openAccount(customerId);
        BigDecimal amount = new BigDecimal(balance);
        if (amount.signum() > 0) {
            deposit(account.id(), balance);
        }
        return account;
    }

    /** Account of a brand new customer. */
    protected AccountResponse accountWithBalance(String balance) {
        return accountWithBalance(newCustomer().id(), balance);
    }

    protected BigDecimal balanceOf(Long accountId) {
        return accountService.getBalance(accountId).balance();
    }

    protected TransactionResponse deposit(Long accountId, String amount) {
        return transactionService.deposit(new DepositRequest(accountId, new BigDecimal(amount), null), null)
                .transaction();
    }

    protected TransactionResponse withdraw(Long accountId, String amount) {
        return transactionService.withdraw(new WithdrawRequest(accountId, new BigDecimal(amount), null), null)
                .transaction();
    }

    protected TransactionResult transfer(Long sourceId, Long targetId, String amount, String idempotencyKey) {
        return transactionService.transfer(
                new TransferRequest(sourceId, targetId, new BigDecimal(amount), null), idempotencyKey);
    }

    protected TransactionResult transfer(Long sourceId, Long targetId, String amount) {
        return transfer(sourceId, targetId, amount, UUID.randomUUID().toString());
    }

    protected List<TransactionResponse> history(Long accountId) {
        return queryService.getAccountHistory(accountId, TransactionFilterRequest.none(), PageRequest.of(0, 100))
                .content();
    }

    protected long countTransactions(String whereClause, Object... args) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM transactions WHERE " + whereClause, Long.class, args);
        return count == null ? 0 : count;
    }
}