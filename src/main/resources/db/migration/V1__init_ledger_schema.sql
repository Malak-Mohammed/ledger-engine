-- 1. Accounts Table
CREATE TABLE accounts (
                          id UUID PRIMARY KEY,
                          name VARCHAR(255) NOT NULL,
                          type VARCHAR(20) NOT NULL CHECK (type IN ('ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'EXPENSE')),
                          currency VARCHAR(3) NOT NULL,
                          created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

-- 2. Transactions Table
CREATE TABLE transactions (
                              id UUID PRIMARY KEY,
                              description VARCHAR(500),
                              reference_id VARCHAR(255),
                              idempotency_key VARCHAR(255) NOT NULL UNIQUE,
                              posted_at TIMESTAMP WITH TIME ZONE NOT NULL,
                              created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

-- 3. Journal Entries Table
CREATE TABLE journal_entries (
                                 id UUID PRIMARY KEY,
                                 transaction_id UUID NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
                                 account_id UUID NOT NULL REFERENCES accounts(id),
                                 amount NUMERIC(18, 4) NOT NULL,
                                 direction VARCHAR(6) NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
                                 created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

-- Indexing for fast financial lookups
CREATE INDEX idx_journal_entries_account ON journal_entries(account_id);
CREATE INDEX idx_journal_entries_transaction ON journal_entries(transaction_id);
CREATE INDEX idx_transactions_posted_at ON transactions(posted_at);