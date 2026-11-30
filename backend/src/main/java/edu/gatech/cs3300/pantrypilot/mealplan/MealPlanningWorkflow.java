package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import edu.gatech.cs3300.pantrypilot.mealplan.ai.MealPlanProvider;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.MealPlanValidator;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import tools.jackson.databind.json.JsonMapper;

// The bounded agentic planning loop (MMF 3):
//
//   1. propose: ask the AI provider for a plan
//   2. validate: check it with MealPlanValidator (deterministic, never skipped)
//   3. repair: if it broke any rule, or was not a readable plan, send the problems back
//      once and validate the corrected plan
//
// The loop is bounded: at most MAX_ATTEMPTS provider calls per request, so a model that
// keeps getting it wrong costs a known, small amount of time and money. Provider failures
// that a retry with feedback cannot fix (no key, timeout, outage, refusal) end the workflow
// immediately as a ProviderException.
@Service
public class MealPlanningWorkflow {

	// One proposal plus one repair.
	public static final int MAX_ATTEMPTS = 2;

	public enum Outcome {
		// Passed every hard constraint.
		VALID,
		// Readable plan that broke at least one hard constraint.
		INVALID,
		// The provider's answer was not a readable plan.
		MALFORMED
	}

	public record Attempt(int number, Outcome outcome, List<Violation> violations) {
	}

	// plan is the last readable plan (null if none was readable). violations are the
	// problems with the final attempt; empty exactly when valid() is true.
	public record Result(MealPlan plan, List<Violation> violations, List<Attempt> attempts) {

		public boolean valid() {
			return !attempts.isEmpty() && attempts.getLast().outcome() == Outcome.VALID;
		}

	}

	private static final Logger log = LoggerFactory.getLogger(MealPlanningWorkflow.class);

	private final MealPlanProvider provider;
	private final MealPlanValidator validator;
	private final JsonMapper json;

	public MealPlanningWorkflow(MealPlanProvider provider, MealPlanValidator validator, JsonMapper json) {
		this.provider = provider;
		this.validator = validator;
		this.json = json;
	}

	public Result run(MealPlanRequest request) {
		List<Attempt> attempts = new ArrayList<>();
		MealPlan lastReadable = null;
		String previousResponse = null;
		List<Violation> problems = List.of();

		for (int number = 1; number <= MAX_ATTEMPTS; number++) {
			MealPlan plan;
			try {
				plan = number == 1 ? provider.propose(request) : provider.repair(request, previousResponse, problems);
			} catch (ProviderException e) {
				if (e.kind() != ProviderException.Kind.MALFORMED_RESPONSE) {
					log.info("Meal planning attempt {} failed: {}", number, e.kind());
					throw e;
				}
				problems = List.of(new Violation("response", e.getMessage()));
				previousResponse = e.rawResponse();
				attempts.add(new Attempt(number, Outcome.MALFORMED, problems));
				log.info("Meal planning attempt {}: {}", number, Outcome.MALFORMED);
				continue;
			}

			problems = validator.validate(request, plan);
			Outcome outcome = problems.isEmpty() ? Outcome.VALID : Outcome.INVALID;
			attempts.add(new Attempt(number, outcome, problems));
			log.info("Meal planning attempt {}: {} ({} violations)", number, outcome, problems.size());
			lastReadable = plan;
			if (outcome == Outcome.VALID) {
				break;
			}
			previousResponse = json.writeValueAsString(plan);
		}
		return new Result(lastReadable, problems, List.copyOf(attempts));
	}

}
