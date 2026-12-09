package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.fintransfer.dto.request.TransactionFilterRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.dto.response.PageResponse;
import com.fintransfer.dto.response.TransactionResponse;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;
import com.fintransfer.exception.InsufficientBalanceException;
import com.fintransfer.exception.InvalidRequestException;
import com.fintransfer.exception.ResourceNotFoundException;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class TransactionHistoryIT extends AbstractIntegrationTest {

    private static final Pageable ALL = PageRequest.of(0, 100);

    /** Account with: deposit 100, deposit 50, withdrawal 30, failed withdrawal 1000 (balance is 120). */
    private AccountResponse accountWithMixedHistory() {
        AccountResponse account = accountWithBalance("0");
        deposit(account.id(), "100.00");
        deposit(account.id(), "50.00");
        withdraw(account.id(), "30.00");
        assertThatThrownBy(() -> withdraw(account.id(), "1000.00")).isInstanceOf(InsufficientBalanceException.class);
        return account;
    }

    private static TransactionFilterRequest filter(LocalDate from, LocalDate to, TransactionType type,
                                                   TransactionStatus status, String min, String max) {
        return new TransactionFilterRequest(from, to, type, status,
                min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max));
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private List<Integer> amounts(PageResponse<TransactionResponse> page) {
        return page.content().stream().map(t -> t.amount().intValue()).toList();
    }

    @Test
    void accountHistory_containsEverythingIncludingFailedAttempts() {
        AccountResponse account = accountWithMixedHistory();

        PageResponse<TransactionResponse> page = queryService.getAccountHistory(
                account.id(), TransactionFilterRequest.none(), ALL);

        assertThat(page.totalElements()).isEqualTo(4);
        assertThat(page.content()).extracting(TransactionResponse::status)
                .containsOnly(TransactionStatus.SUCCESS, TransactionStatus.FAILED);
    }

    @Test
    void accountHistory_isNewestFirstByDefault() {
        AccountResponse account = accountWithMixedHistory();

        List<TransactionResponse> content = queryService
                .getAccountHistory(account.id(), TransactionFilterRequest.none(), PageRequest.of(0, 10)).content();

        assertThat(content).isSortedAccordingTo(
                (x, y) -> y.createdAt().compareTo(x.createdAt()) != 0
                        ? y.createdAt().compareTo(x.createdAt()) : y.id().compareTo(x.id()));
        assertThat(content.get(0).status()).isEqualTo(TransactionStatus.FAILED);   // the last thing that happened
    }

    @Test
    void filterByType() {
        AccountResponse account = accountWithMixedHistory();

        PageResponse<TransactionResponse> deposits = queryService.getAccountHistory(account.id(),
                filter(null, null, TransactionType.DEPOSIT, null, null, null), ALL);
        PageResponse<TransactionResponse> withdrawals = queryService.getAccountHistory(account.id(),
                filter(null, null, TransactionType.WITHDRAWAL, null, null, null), ALL);

        assertThat(deposits.totalElements()).isEqualTo(2);
        assertThat(withdrawals.totalElements()).isEqualTo(2);   // one SUCCESS, one FAILED
    }

    @Test
    void filterByStatus() {
        AccountResponse account = accountWithMixedHistory();

        PageResponse<TransactionResponse> failed = queryService.getAccountHistory(account.id(),
                filter(null, null, null, TransactionStatus.FAILED, null, null), ALL);

        assertThat(failed.content()).singleElement()
                .satisfies(t -> assertThat(t.amount()).isEqualByComparingTo("1000.00"));
    }

    @Test
    void filterByMinAndMaxAmount() {
        AccountResponse account = accountWithMixedHistory();

        assertThat(amounts(queryService.getAccountHistory(account.id(),
                filter(null, null, null, null, "60.00", "120.00"), ALL))).containsExactly(100);
        assertThat(amounts(queryService.getAccountHistory(account.id(),
                filter(null, null, null, null, "50.00", "100.00"), PageRequest.of(0, 10, Sort.by("amount"))))
        ).containsExactly(50, 100);                                    // bounds are inclusive
        assertThat(amounts(queryService.getAccountHistory(account.id(),
                filter(null, null, null, null, "500.00", null), ALL))).containsExactly(1000);
        assertThat(amounts(queryService.getAccountHistory(account.id(),
                filter(null, null, null, null, null, "30.00"), ALL))).containsExactly(30);
    }

    @Test
    void filterByDateRange() {
        AccountResponse account = accountWithMixedHistory();
        LocalDate today = today();

        assertThat(queryService.getAccountHistory(account.id(),
                filter(today, today, null, null, null, null), ALL).totalElements()).isEqualTo(4);
        assertThat(queryService.getAccountHistory(account.id(),
                filter(today.minusDays(7), today.plusDays(7), null, null, null, null), ALL).totalElements())
                .isEqualTo(4);
        assertThat(queryService.getAccountHistory(account.id(),
                filter(today.plusDays(1), null, null, null, null, null), ALL).totalElements()).isZero();
        assertThat(queryService.getAccountHistory(account.id(),
                filter(null, today.minusDays(1), null, null, null, null), ALL).totalElements()).isZero();
    }

    @Test
    void combinedFilters_areAppliedTogether() {
        AccountResponse account = accountWithMixedHistory();

        PageResponse<TransactionResponse> page = queryService.getAccountHistory(account.id(),
                filter(today(), today(), TransactionType.WITHDRAWAL, TransactionStatus.SUCCESS, "10.00", "100.00"),
                ALL);

        assertThat(amounts(page)).containsExactly(30);
    }

    @Test
    void invalidFilters_areRejected() {
        AccountResponse account = accountWithMixedHistory();

        assertThatThrownBy(() -> queryService.getAccountHistory(account.id(),
                filter(today().plusDays(1), today(), null, null, null, null), ALL))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> queryService.getAccountHistory(account.id(),
                filter(null, null, null, null, "100.00", "10.00"), ALL))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void sortingByAmount_ascendingAndDescending() {
        AccountResponse account = accountWithMixedHistory();

        assertThat(amounts(queryService.getAccountHistory(account.id(), TransactionFilterRequest.none(),
                PageRequest.of(0, 10, Sort.by("amount").ascending())))).containsExactly(30, 50, 100, 1000);
        assertThat(amounts(queryService.getAccountHistory(account.id(), TransactionFilterRequest.none(),
                PageRequest.of(0, 10, Sort.by("amount").descending())))).containsExactly(1000, 100, 50, 30);
    }

    @Test
    void sortingByAnUnknownProperty_isRejected() {
        AccountResponse account = accountWithMixedHistory();

        assertThatThrownBy(() -> queryService.getAccountHistory(account.id(), TransactionFilterRequest.none(),
                PageRequest.of(0, 10, Sort.by("passwordHash"))))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void pagination_splitsTheResultIntoStablePages() {
        AccountResponse account = accountWithMixedHistory();
        Sort byAmount = Sort.by("amount").ascending();

        PageResponse<TransactionResponse> first = queryService.getAccountHistory(account.id(),
                TransactionFilterRequest.none(), PageRequest.of(0, 3, byAmount));
        PageResponse<TransactionResponse> second = queryService.getAccountHistory(account.id(),
                TransactionFilterRequest.none(), PageRequest.of(1, 3, byAmount));

        assertThat(first.totalElements()).isEqualTo(4);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.first()).isTrue();
        assertThat(first.last()).isFalse();
        assertThat(amounts(first)).containsExactly(30, 50, 100);
        assertThat(second.last()).isTrue();
        assertThat(amounts(second)).containsExactly(1000);
    }

    @Test
    void accountHistory_ofUnknownAccount_isNotFound() {
        assertThatThrownBy(() -> queryService.getAccountHistory(-1L, TransactionFilterRequest.none(), ALL))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void accountHistory_onlyContainsTheAccountsOwnTransactions() {
        AccountResponse mine = accountWithBalance("100.00");
        AccountResponse stranger = accountWithBalance("100.00");
        withdraw(stranger.id(), "10.00");

        assertThat(history(mine.id())).hasSize(1);   // just the seed deposit
    }

    @Test
    void transfer_appearsInTheHistoryOfBothAccounts() {
        AccountResponse source = accountWithBalance("100.00");
        AccountResponse target = accountWithBalance("0");
        TransactionResponse tx = transfer(source.id(), target.id(), "10.00").transaction();

        assertThat(history(source.id())).extracting(TransactionResponse::id).contains(tx.id());
        assertThat(history(target.id())).extracting(TransactionResponse::id).contains(tx.id());
    }

    @Test
    void customerHistory_coversAllAccountsOfTheCustomer_andListsInternalTransfersOnce() {
        CustomerResponse customer = newCustomer();
        CustomerResponse other = newCustomer();
        AccountResponse checking = accountWithBalance(customer.id(), "100.00");     // seed deposit  (1)
        AccountResponse savings = accountWithBalance(customer.id(), "0");
        AccountResponse stranger = accountWithBalance(other.id(), "0");
        transfer(checking.id(), savings.id(), "10.00");                              // internal      (2)
        transfer(checking.id(), stranger.id(), "5.00");                              // outgoing      (3)
        deposit(savings.id(), "7.00");                                               //               (4)

        PageResponse<TransactionResponse> mine = queryService.getCustomerHistory(
                customer.id(), TransactionFilterRequest.none(), ALL);
        PageResponse<TransactionResponse> theirs = queryService.getCustomerHistory(
                other.id(), TransactionFilterRequest.none(), ALL);

        assertThat(mine.totalElements()).isEqualTo(4);
        assertThat(mine.content()).extracting(TransactionResponse::id).doesNotHaveDuplicates();
        assertThat(theirs.totalElements()).isEqualTo(1);   // only the incoming transfer
    }

    @Test
    void customerHistory_supportsFilters() {
        CustomerResponse customer = newCustomer();
        AccountResponse account = accountWithBalance(customer.id(), "100.00");
        withdraw(account.id(), "20.00");

        PageResponse<TransactionResponse> page = queryService.getCustomerHistory(customer.id(),
                filter(null, null, TransactionType.WITHDRAWAL, null, null, null), ALL);

        assertThat(amounts(page)).containsExactly(20);
    }

    @Test
    void customerHistory_ofUnknownCustomer_isNotFound() {
        assertThatThrownBy(() -> queryService.getCustomerHistory(-1L, TransactionFilterRequest.none(), ALL))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
