package com.fintransfer.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.fintransfer.dto.request.CreateCustomerRequest;
import com.fintransfer.dto.request.UpdateCustomerRequest;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.entity.Customer;
import com.fintransfer.exception.DuplicateEmailException;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.mapper.CustomerMapper;
import com.fintransfer.repository.CustomerRepository;
import com.fintransfer.service.CustomerService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    private CustomerService service;

    @BeforeEach
    void setUp() {
        service = new CustomerService(customerRepository, new CustomerMapper());
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void create_normalizesAndStoresCustomer() {
        CustomerResponse response = service.create(
                new CreateCustomerRequest(" Ayşe ", " Yılmaz ", "  Ayse.Yilmaz@Example.COM ", " +905551112233 "));

        assertThat(response.firstName()).isEqualTo("Ayşe");
        assertThat(response.lastName()).isEqualTo("Yılmaz");
        assertThat(response.email()).isEqualTo("ayse.yilmaz@example.com");
        assertThat(response.phone()).isEqualTo("+905551112233");
    }

    @Test
    void create_withBlankPhone_storesNull() {
        CustomerResponse response = service.create(new CreateCustomerRequest("A", "B", "a@b.com", "  "));

        assertThat(response.phone()).isNull();
    }

    @Test
    void create_withExistingEmail_isRejected() {
        when(customerRepository.existsByEmailIgnoreCase("a@b.com")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateCustomerRequest("A", "B", "A@B.com", null)))
                .isInstanceOf(DuplicateEmailException.class);

        verify(customerRepository, never()).saveAndFlush(any());
    }

    @Test
    void update_changesFields() {
        Customer existing = Fixtures.customer(7);
        when(customerRepository.findById(7L)).thenReturn(Optional.of(existing));

        CustomerResponse response = service.update(7L,
                new UpdateCustomerRequest("New", "Name", "new@example.com", null));

        assertThat(response.firstName()).isEqualTo("New");
        assertThat(response.lastName()).isEqualTo("Name");
        assertThat(response.email()).isEqualTo("new@example.com");
    }

    @Test
    void update_withEmailOfAnotherCustomer_isRejected() {
        when(customerRepository.findById(7L)).thenReturn(Optional.of(Fixtures.customer(7)));
        when(customerRepository.existsByEmailIgnoreCaseAndIdNot("taken@example.com", 7L)).thenReturn(true);

        assertThatThrownBy(() -> service.update(7L,
                new UpdateCustomerRequest("A", "B", "taken@example.com", null)))
                .isInstanceOf(DuplicateEmailException.class);
    }

    @Test
    void getById_ofUnknownCustomer_isNotFound() {
        assertThatThrownBy(() -> service.getById(404L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
