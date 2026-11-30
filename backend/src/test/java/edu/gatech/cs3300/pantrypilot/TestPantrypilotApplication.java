package edu.gatech.cs3300.pantrypilot;

import org.springframework.boot.SpringApplication;

// Runs the app against a throwaway Testcontainers database: `./mvnw spring-boot:test-run`.
public class TestPantrypilotApplication {

	public static void main(String[] args) {
		SpringApplication.from(PantrypilotApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
