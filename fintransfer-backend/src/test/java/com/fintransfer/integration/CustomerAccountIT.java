package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import com.fintransfer.dto.request.CreateCustomerRequest;
import com.fintransfer.dto.request.UpdateCustomerRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.dto.response.PageResponse;
import com.fintransfer.enums.AccountStatus;
import com.fintransfer.exception.DuplicateEmailException;
import com.fintransfer.exception.ResourceNotFoundException;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class CustomerAccountIT extends AbstractIntegrationTest {

    @Test
    void createCustomer_storesItAndCanBeFetchedAgain() {
        String email = "ayse-" + UUID.randomUUID() + "@example.com";

        CustomerResponse created = customerService.create(
                new CreateCustomerRequest("Ayşe", "Yılmaz", email, "+905551112233"));

        assertThat(created.id()).isNotNull();
        assertThat(created.createdAt()).isNotNull();
        CustomerResponse fetched = customerService.getById(created.id());
        assertThat(fetched.email()).isEqualTo(email);
        assertThat(fetched.firstName()).isEqualTo("Ayşe");
    }

    @Test
    void createCustomer_withSameEmailInDifferentCase_isRejected() {
        String email = "dup-" + UUID.randomUUID() + "@example.com";
        customerService.create(new CreateCustomerRequest("A", "B", email, null));

        assertThatThrownBy(() -> customerService.create(
                new CreateCustomerRequest("C", "D", email.toUpperCase(), null)))
                .isInstanceOf(DuplicateEmailException.class);
    }

    @Test
    void updateCustomer_changesStoredData() {
        CustomerResponse customer = newCustomer();
        String newEmail = "changed-" + UUID.randomUUID() + "@example.com";

        CustomerResponse updated = customerService.update(customer.id(),
                new UpdateCustomerRequest("Yeni", "Soyad", newEmail, null));

        assertThat(updated.firstName()).isEqualTo("Yeni");
        assertThat(customerService.getById(customer.id()).email()).isEqualTo(newEmail);
        assertThat(customerService.getById(customer.id()).phone()).isNull();
    }

    @Test
    void updateCustomer_toEmailOfAnotherCustomer_isRejected() {
        CustomerResponse first = newCustomer();
        CustomerResponse second = newCustomer();

        assertThatThrownBy(() -> customerService.update(second.id(),
                new UpdateCustomerRequest("A", "B", first.email(), null)))
                .isInstanceOf(DuplicateEmailException.class);
    }

    @Test
    void customersAreListedPagedAndSorted() {
        newCustomer();
        newCustomer();
        newCustomer();

        PageResponse<CustomerResponse> page = customerService.list(PageRequest.of(0, 2, Sort.by("id").descending()));

        assertThat(page.content()).hasSize(2);
        assertThat(page.totalElements()).isGreaterThanOrEqualTo(3);
        assertThat(page.content().get(0).id()).isGreaterThan(page.content().get(1).id());
    }

    @Test
    void unknownCustomer_isNotFound() {
        assertThatThrownBy(() -> customerService.getById(-1L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void oneCustomerCanOpenSeveralAccounts_eachWithAUniqueNumber() {
        CustomerResponse customer = newCustomer();

        AccountResponse first = accountService.openAccount(customer.id());
        AccountResponse second = accountService.openAccount(customer.id());
        AccountResponse third = accountService.openAccount(customer.id());

        List<AccountResponse> accounts = accountService.getAccountsOfCustomer(customer.id());
        assertThat(accounts).extracting(AccountResponse::id)
                .containsExactly(first.id(), second.id(), third.id());
        assertThat(accounts).extracting(AccountResponse::accountNumber).doesNotHaveDuplicates();
        assertThat(accounts).allSatisfy(account -> {
            assertThat(account.customerId()).isEqualTo(customer.id());
            assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
            assertThat(account.balance()).isEqualByComparingTo("0.00");
        });
    }

    @Test
    void accountsOfDifferentCustomersAreNotMixedUp() {
        CustomerResponse one = newCustomer();
        CustomerResponse two = newCustomer();
        accountService.openAccount(one.id());
        accountService.openAccount(two.id());
        accountService.openAccount(two.id());

        assertThat(accountService.getAccountsOfCustomer(one.id())).hasSize(1);
        assertThat(accountService.getAccountsOfCustomer(two.id())).hasSize(2);
    }

    @Test
    void openingAnAccountForAnUnknownCustomer_isNotFound() {
        assertThatThrownBy(() -> accountService.openAccount(-1L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void accountStatusCanBeSwitchedBetweenActiveAndInactive() {
        AccountResponse account = accountWithBalance("0");

        assertThat(accountService.updateStatus(account.id(), AccountStatus.INACTIVE).status())
                .isEqualTo(AccountStatus.INACTIVE);
        assertThat(accountService.getById(account.id()).status()).isEqualTo(AccountStatus.INACTIVE);
        assertThat(accountService.updateStatus(account.id(), AccountStatus.ACTIVE).status())
                .isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void balanceQuery_returnsTheCurrentBalance() {
        AccountResponse account = accountWithBalance("125.40");

        assertThat(accountService.getBalance(account.id()).balance()).isEqualByComparingTo("125.40");
    }
}
