package edu.gatech.cs3300.pantrypilot.mealplan;

import static edu.gatech.cs3300.pantrypilot.mealplan.TestPlans.withRecipe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanningWorkflow.Outcome;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException.Kind;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.MealPlanValidator;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import tools.jackson.databind.json.JsonMapper;

// White-box tests for the propose -> validate -> repair loop, with a scripted provider and
// the real validator. They pin down the bound (never more than 2 provider calls), what the
// repair call receives, and which failures end the workflow immediately.
class MealPlanningWorkflowTests {

	private final JsonMapper json = JsonMapper.builder().build();
	private final ScriptedProvider provider = new ScriptedProvider();
	private final MealPlanningWorkflow workflow = new MealPlanningWorkflow(provider, new MealPlanValidator(), json);

	private final MealPlanRequest request = TestPlans.request();
	private final MealPlan valid = TestPlans.validFor(request);
	// Breaks one rule: the first recipe takes 45 minutes but the limit is 30.
	private final MealPlan tooSlow = withRecipe(valid, 0, 0, r -> new Recipe(r.name(), r.cuisine(), 45, r.servings(), r.ingredients(), r.steps()));
	private final Violation tooSlowViolation = new Violation("days[0].meals[0].recipe.prepMinutes", "is 45 minutes; the limit is 30");

	@Test
	void aValidFirstProposalNeedsNoRepair() {
		provider.thenReturn(valid);

		MealPlanningWorkflow.Result result = workflow.run(request);

		assertThat(result.valid()).isTrue();
		assertThat(result.plan()).isEqualTo(valid);
		assertThat(result.violations()).isEmpty();
		assertThat(result.attempts()).extracting(MealPlanningWorkflow.Attempt::outcome).containsExactly(Outcome.VALID);
		assertThat(provider.calls()).extracting(ScriptedProvider.Call::kind).containsExactly("propose");
	}

	@Test
	void anInvalidProposalIsRepairedOnceWithItsViolations() {
		provider.thenReturn(tooSlow).thenReturn(valid);

		MealPlanningWorkflow.Result result = workflow.run(request);

		assertThat(result.valid()).isTrue();
		assertThat(result.plan()).isEqualTo(valid);
		assertThat(result.attempts()).extracting(MealPlanningWorkflow.Attempt::outcome).containsExactly(Outcome.INVALID, Outcome.VALID);
		assertThat(result.attempts().get(0).violations()).containsExactly(tooSlowViolation);

		ScriptedProvider.Call repair = provider.calls().get(1);
		assertThat(repair.kind()).isEqualTo("repair");
		assertThat(repair.violations()).containsExactly(tooSlowViolation);
		assertThat(json.readValue(repair.previousResponse(), MealPlan.class)).isEqualTo(tooSlow);
	}

	@Test
	void stopsAfterOneFailedRepairAndReportsTheLastPlan() {
		MealPlan stillWrong = new MealPlan(valid.days().subList(0, 4));
		provider.thenReturn(tooSlow).thenReturn(stillWrong);

		MealPlanningWorkflow.Result result = workflow.run(request);

		assertThat(result.valid()).isFalse();
		assertThat(result.plan()).isEqualTo(stillWrong);
		assertThat(result.violations()).containsExactly(new Violation("days", "must contain exactly 5 days, found 4"));
		assertThat(result.attempts()).extracting(MealPlanningWorkflow.Attempt::outcome).containsExactly(Outcome.INVALID, Outcome.INVALID);
		assertThat(provider.calls()).hasSize(MealPlanningWorkflow.MAX_ATTEMPTS);
	}

	@Test
	void aMalformedAnswerIsRepairedUsingTheRawText() {
		provider.thenFail(new ProviderException(Kind.MALFORMED_RESPONSE, "The AI provider's plan was not in the expected format.", "Sure! Monday: tacos", null))
			.thenReturn(valid);

		MealPlanningWorkflow.Result result = workflow.run(request);

		assertThat(result.valid()).isTrue();
		assertThat(result.attempts()).extracting(MealPlanningWorkflow.Attempt::outcome).containsExactly(Outcome.MALFORMED, Outcome.VALID);
		ScriptedProvider.Call repair = provider.calls().get(1);
		assertThat(repair.previousResponse()).isEqualTo("Sure! Monday: tacos");
		assertThat(repair.violations()).containsExactly(new Violation("response", "The AI provider's plan was not in the expected format."));
	}

	@Test
	void twoMalformedAnswersEndWithNoPlan() {
		provider.thenFail(Kind.MALFORMED_RESPONSE, "The AI provider's reply did not contain a plan.")
			.thenFail(Kind.MALFORMED_RESPONSE, "The AI provider's plan was cut off before it was complete.");

		MealPlanningWorkflow.Result result = workflow.run(request);

		assertThat(result.valid()).isFalse();
		assertThat(result.plan()).isNull();
		assertThat(result.violations()).containsExactly(new Violation("response", "The AI provider's plan was cut off before it was complete."));
		assertThat(provider.calls()).hasSize(2);
	}

	@Test
	void aMalformedRepairKeepsTheLastReadablePlan() {
		provider.thenReturn(tooSlow).thenFail(Kind.MALFORMED_RESPONSE, "The AI provider's reply was not JSON.");

		MealPlanningWorkflow.Result result = workflow.run(request);

		assertThat(result.valid()).isFalse();
		assertThat(result.plan()).isEqualTo(tooSlow);
		assertThat(result.violations()).containsExactly(new Violation("response", "The AI provider's reply was not JSON."));
	}

	@ParameterizedTest
	@EnumSource(value = Kind.class, names = { "NOT_CONFIGURED", "TIMEOUT", "UNAVAILABLE", "REFUSED" })
	void failuresThatFeedbackCannotFixEndTheWorkflowAtOnce(Kind kind) {
		provider.thenFail(kind, "failed");

		assertThatThrownBy(() -> workflow.run(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(kind));
		assertThat(provider.calls()).hasSize(1);
	}

	@Test
	void aProviderFailureDuringRepairIsReportedToo() {
		provider.thenReturn(tooSlow).thenFail(Kind.TIMEOUT, "The AI provider did not answer in time. Try again shortly.");

		assertThatThrownBy(() -> workflow.run(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TIMEOUT));
		assertThat(provider.calls()).extracting(ScriptedProvider.Call::kind).containsExactly("propose", "repair");
	}

	@Test
	void theResultIsOnlyValidWhenTheLastAttemptPassed() {
		assertThat(new MealPlanningWorkflow.Result(null, List.of(), List.of()).valid()).isFalse();
	}

}
