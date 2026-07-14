package com.malak.ledger;

import org.springframework.boot.SpringApplication;

public class TestLedgerEngineApplication {

	public static void main(String[] args) {
		SpringApplication.from(LedgerEngineApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
