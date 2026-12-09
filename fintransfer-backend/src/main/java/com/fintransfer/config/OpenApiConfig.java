package com.fintransfer.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.tags.Tag;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI fintransferOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("FinTransfer API")
                        .version("1.0.0")
                        .description("""
                                Financial transaction and money transfer backend.

                                Money amounts are decimals with at most 2 fraction digits.
                                Deposit / withdraw / transfer / reversal accept an optional `Idempotency-Key` header
                                (required for transfers): repeating a request with the same key never moves money twice.
                                Dates in filters and reports are interpreted in UTC."""))
                .addTagsItem(new Tag().name("Customers").description("Customer management"))
                .addTagsItem(new Tag().name("Accounts").description("Account management and balance"))
                .addTagsItem(new Tag().name("Transactions").description("Deposit, withdraw, transfer, reversal"))
                .addTagsItem(new Tag().name("Reports").description("Financial reports"));
    }
}
