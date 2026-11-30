package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanningWorkflow.Attempt;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import jakarta.validation.Valid;

// REST API for AI meal planning (MMF 3). All routes act on the caller's household.
@RestController
@RequestMapping("/api/meal-plans")
public class MealPlanController {

	// status is VALID or INVALID. An INVALID proposal is still a successful request: the UI
	// shows its violations so the user can adjust the constraints and try again.
	public record ProposalResponse(String status, MealPlan plan, List<Violation> violations, List<Attempt> attempts) {

		static ProposalResponse of(MealPlanningWorkflow.Result result) {
			return new ProposalResponse(result.valid() ? "VALID" : "INVALID", result.plan(), result.violations(), result.attempts());
		}

	}

	private final MealPlanningWorkflow workflow;
	private final HouseholdService households;

	public MealPlanController(MealPlanningWorkflow workflow, HouseholdService households) {
		this.workflow = workflow;
		this.households = households;
	}

	// Runs the propose -> validate -> repair workflow. The household check comes first, so a
	// user without a household never triggers a (paid) AI call.
	@PostMapping("/proposals")
	ProposalResponse propose(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody MealPlanRequest request) {
		households.requireHouseholdId(user.id());
		return ProposalResponse.of(workflow.run(request));
	}

	// Provider failures become problem details the UI can show as-is. The status says whether
	// trying again might help: 503 for setup or outages, 504 for timeouts, 422 for refusals.
	@ExceptionHandler(ProviderException.class)
	ProblemDetail providerFailed(ProviderException e) {
		HttpStatus status = switch (e.kind()) {
			case NOT_CONFIGURED, UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
			case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
			case REFUSED, MALFORMED_RESPONSE -> HttpStatus.UNPROCESSABLE_CONTENT;
		};
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
		problem.setProperty("reason", e.kind().name());
		return problem;
	}

}
