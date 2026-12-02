package edu.gatech.cs3300.pantrypilot.mealplan;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanService.SavedPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanningWorkflow.Attempt;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

// REST API for AI meal planning (MMF 3). All routes act on the caller's household.
@RestController
@RequestMapping("/api/meal-plans")
public class MealPlanController {

	// A saved plan. createdByName/approvedByName are null if that account was deleted.
	public record MealPlanResponse(UUID id, MealPlanStatus status, MealPlanRequest request, MealPlan plan,
			String createdByName, Instant createdAt, String approvedByName, Instant approvedAt, Long version) {
	}

	// status is VALID or INVALID. A VALID proposal is saved as a draft right away and returned
	// in draft. An INVALID proposal is not saved, but it is still a successful request: the
	// UI shows its violations so the user can adjust the constraints and try again.
	public record ProposalResponse(String status, MealPlan plan, List<Violation> violations, List<Attempt> attempts,
			MealPlanResponse draft) {
	}

	// version is the plan version the user was looking at (from the last response).
	public record ApproveRequest(@NotNull Long version) {
	}

	private final MealPlanningWorkflow workflow;
	private final MealPlanService plans;
	private final HouseholdService households;

	public MealPlanController(MealPlanningWorkflow workflow, MealPlanService plans, HouseholdService households) {
		this.workflow = workflow;
		this.plans = plans;
		this.households = households;
	}

	// Runs the propose -> validate -> repair workflow. The household check comes first, so a
	// user without a household never triggers a (paid) AI call.
	@PostMapping("/proposals")
	ProposalResponse propose(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody MealPlanRequest request) {
		households.requireHouseholdId(user.id());
		MealPlanningWorkflow.Result result = workflow.run(request);
		if (!result.valid()) {
			return new ProposalResponse("INVALID", result.plan(), result.violations(), result.attempts(), null);
		}
		MealPlanResponse draft = response(plans.saveDraft(user.id(), request, result.plan()));
		return new ProposalResponse("VALID", result.plan(), result.violations(), result.attempts(), draft);
	}

	// Newest first. ?status=APPROVED lists only plans ready for shopping-list reconciliation.
	@GetMapping
	List<MealPlanResponse> list(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) MealPlanStatus status) {
		return responses(plans.list(user.id(), status));
	}

	@GetMapping("/{id}")
	MealPlanResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		return response(plans.get(user.id(), id));
	}

	@PostMapping("/{id}/approve")
	MealPlanResponse approve(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ApproveRequest body) {
		return response(plans.approve(user.id(), id, body.version()));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void discard(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		plans.discard(user.id(), id);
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

	private MealPlanResponse response(SavedPlan saved) {
		return responses(List.of(saved)).getFirst();
	}

	// Looks up every creator and approver name in one query.
	private List<MealPlanResponse> responses(List<SavedPlan> saved) {
		Map<UUID, String> names = households.displayNames(saved.stream()
			.flatMap(s -> Stream.of(s.stored().getCreatedBy(), s.stored().getApprovedBy()))
			.filter(Objects::nonNull).distinct().toList());
		return saved.stream().map(s -> new MealPlanResponse(s.stored().getId(), s.stored().getStatus(), s.request(), s.plan(),
			names.get(s.stored().getCreatedBy()), s.stored().getCreatedAt(),
			names.get(s.stored().getApprovedBy()), s.stored().getApprovedAt(), s.stored().getVersion())).toList();
	}

}
