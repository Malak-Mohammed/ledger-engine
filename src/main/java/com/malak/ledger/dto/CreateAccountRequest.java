package com.malak.ledger.dto;

import com.malak.ledger.model.Account.AccountType;
import java.math.BigDecimal;

public record CreateAccountRequest(
        String name,
        AccountType type,
        String currency,
        BigDecimal initialBalance // Optional: To seed money into the account on creation
) {}