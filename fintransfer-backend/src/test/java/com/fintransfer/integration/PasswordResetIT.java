package com.fintransfer.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fintransfer.dto.request.RegisterCustomerRequest;
import com.fintransfer.entity.PasswordResetToken;
import com.fintransfer.repository.PasswordResetTokenRepository;
import com.fintransfer.repository.UserRepository;
import com.fintransfer.service.CustomerAdminService;
import com.fintransfer.service.PasswordResetNotifier;
import com.fintransfer.service.PasswordResetService;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The "forgot password" flow. The notifier is mocked so the test can read the
 * link that would have been sent.
 */
class PasswordResetIT extends AbstractIntegrationTest {

    private static final String OLD_PASSWORD = "OldPassword1";
    private static final String NEW_PASSWORD = "NewPassword1";

    @Autowired
    private CustomerAdminService customerAdminService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordResetTokenRepository tokenRepository;
    @MockitoBean
    private PasswordResetNotifier notifier;

    private String registerLogin() {
        return registerLogin(null);
    }

    private String registerLogin(String phone) {
        String email = "reset-" + UUID.randomUUID() + "@example.com";
        customerAdminService.register(new RegisterCustomerRequest("Test", "User", email, phone, OLD_PASSWORD));
        return email;
    }

    private ResultActions json(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions forgot(String email) throws Exception {
        return json("/api/auth/forgot-password", Map.of("email", email));
    }

    private ResultActions reset(String token, String newPassword) throws Exception {
        return json("/api/auth/reset-password", Map.of("token", token, "newPassword", newPassword));
    }

    private ResultActions reset(String token, String newPassword, String phoneLast4) throws Exception {
        return json("/api/auth/reset-password",
                Map.of("token", token, "newPassword", newPassword, "phoneLast4", phoneLast4));
    }

    private ResultActions check(String token) throws Exception {
        return json("/api/auth/reset-password/check", Map.of("token", token));
    }

    private ResultActions loginAttempt(String email, String password) throws Exception {
        return json("/api/auth/login", Map.of("email", email, "password", password));
    }

    /** Requests a link and returns the token inside the most recently sent link. */
    private String requestToken(String email) throws Exception {
        forgot(email).andExpect(status().isOk());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(notifier, atLeastOnce()).sendResetLink(eq(email), link.capture(), any(Instant.class));
        List<String> links = link.getAllValues();
        String last = links.get(links.size() - 1);
        assertTrue(last.contains("/reset-password?token="), last);
        return last.substring(last.indexOf("token=") + "token=".length());
    }

    @Test
    void forgotPassword_answersTheSameWhetherOrNotTheEmailExists() throws Exception {
        String known = registerLogin();
        String unknown = "nobody-" + UUID.randomUUID() + "@example.com";

        String forKnown = forgot(known).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String forUnknown = forgot(unknown).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertEquals(forKnown, forUnknown);
        verify(notifier).sendResetLink(eq(known), any(String.class), any(Instant.class));
        verify(notifier, never()).sendResetLink(eq(unknown), any(String.class), any(Instant.class));
    }

    @Test
    void resetPassword_changesThePasswordAndTheLinkWorksOnlyOnce() throws Exception {
        String email = registerLogin();
        String token = requestToken(email);

        reset(token, NEW_PASSWORD).andExpect(status().isOk());

        loginAttempt(email, NEW_PASSWORD).andExpect(status().isOk());
        loginAttempt(email, OLD_PASSWORD).andExpect(status().isUnauthorized());
        reset(token, "AnotherPassword1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
        loginAttempt(email, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void newRequest_invalidatesTheEarlierLink() throws Exception {
        String email = registerLogin();
        String first = requestToken(email);
        String second = requestToken(email);

        reset(first, NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
        reset(second, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void expiredLink_isRejectedAndLeavesThePasswordAlone() throws Exception {
        String email = registerLogin();
        Long userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        Instant now = Instant.now();
        String expiredToken = "expired-" + java.util.UUID.randomUUID();   // unique per run: the test DB is reused
        tokenRepository.save(new PasswordResetToken(userId, PasswordResetService.hash(expiredToken),
                now.minusSeconds(60), now.minusSeconds(1800)));

        reset(expiredToken, NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
        loginAttempt(email, OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void unknownToken_andTooShortPassword_areRejected() throws Exception {
        String email = registerLogin();
        String token = requestToken(email);

        reset("this-token-does-not-exist", NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
        reset(token, "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // a rejected attempt must not burn the link
        reset(token, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void onlyTheHashOfTheTokenIsStored() throws Exception {
        String email = registerLogin();
        String token = requestToken(email);

        assertTrue(tokenRepository.findByTokenHash(PasswordResetService.hash(token)).isPresent());
        assertTrue(tokenRepository.findByTokenHash(token).isEmpty());
    }

        @Test
    void customerWithAPhone_mustAnswerTheLastFourDigits() throws Exception {
        String email = registerLogin("+90 555 123 45 67");
        String token = requestToken(email);

        check(token).andExpect(status().isOk()).andExpect(jsonPath("$.phoneCheckRequired").value(true));

        reset(token, NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHONE_CHECK_FAILED"));
        reset(token, NEW_PASSWORD, "0000").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHONE_CHECK_FAILED"));
        loginAttempt(email, OLD_PASSWORD).andExpect(status().isOk());   // nothing changed yet

        reset(token, NEW_PASSWORD, "45 67").andExpect(status().isOk());   // spaces are ignored
        loginAttempt(email, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void threeWrongPhoneAnswers_burnTheLink() throws Exception {
        String email = registerLogin("+905551234567");
        String token = requestToken(email);

        reset(token, NEW_PASSWORD, "1111").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHONE_CHECK_FAILED"));
        reset(token, NEW_PASSWORD, "2222").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHONE_CHECK_FAILED"));
        reset(token, NEW_PASSWORD, "3333").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

        // even the right answer is too late now
        reset(token, NEW_PASSWORD, "4567").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
        loginAttempt(email, OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void noPhoneCheck_forCustomersWithoutPhone_andForManagers() throws Exception {
        String noPhone = registerLogin();
        check(requestToken(noPhone)).andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneCheckRequired").value(false));

        // only asks for a link and checks it; the manager's password is not changed
        check(requestToken(MANAGER_EMAIL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneCheckRequired").value(false));
    }

    @Test
    void checkingAnUnknownLink_isRejected() throws Exception {
        check("this-token-does-not-exist").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
    }
}