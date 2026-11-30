package edu.gatech.cs3300.pantrypilot.shopping;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.shopping.ShoppingListService.LineDraft;
import edu.gatech.cs3300.pantrypilot.shopping.ShoppingListService.SavedList;

// Shopping lists for the caller's household. A list is built from a validated meal plan
// plus any extra items, and another household's id is not found.
@RestController
@RequestMapping("/api/shopping-lists")
public class ShoppingListController {

	public record ExtraRequest(String name, BigDecimal quantity, String unit) {
	}

	public record CreateRequest(MealPlanRequest request, MealPlan plan, List<ExtraRequest> extras) {
	}

	public record PurchaseRequest(String submissionId, List<UUID> lineIds) {
	}

	public record LineResponse(UUID id, String name, BigDecimal quantity, String unit, String source,
			String conversionIssue, int position) {

		static LineResponse of(ShoppingLine line) {
			return new LineResponse(line.getId(), line.getName(), line.getQuantity().stripTrailingZeros(), line.getUnit(),
				line.getSource().code(), line.getConversionIssue(), line.getPosition());
		}
	}

	public record ListResponse(UUID id, String submissionId, List<LineResponse> lines) {

		static ListResponse of(SavedList saved) {
			return new ListResponse(saved.list().getId(), saved.list().getSubmissionId(),
				saved.lines().stream().map(LineResponse::of).toList());
		}
	}

	private final ShoppingListService shopping;

	public ShoppingListController(ShoppingListService shopping) {
		this.shopping = shopping;
	}

	@GetMapping
	ResponseEntity<ListResponse> current(@AuthenticationPrincipal CurrentUser user) {
		SavedList saved = shopping.latest(user.id());
		return saved == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(ListResponse.of(saved));
	}

	@GetMapping("/{id}")
	ListResponse one(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		return ListResponse.of(shopping.view(user.id(), id));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	ListResponse create(@AuthenticationPrincipal CurrentUser user, @RequestBody CreateRequest body) {
		List<LineDraft> extras = body.extras() == null ? List.of() : body.extras().stream()
			.map(extra -> new LineDraft(extra.name(), extra.quantity(), extra.unit(), LineSource.EXTRA, null))
			.toList();
		return ListResponse.of(shopping.reconcile(user.id(), body.request(), body.plan(), extras));
	}

	@PostMapping("/{id}/purchase")
	ListResponse purchase(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @RequestBody PurchaseRequest body) {
		return ListResponse.of(shopping.purchase(user.id(), id, body.submissionId(), body.lineIds()));
	}

	@PostMapping("/{id}/lines")
	@ResponseStatus(HttpStatus.CREATED)
	LineResponse addLine(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @RequestBody ExtraRequest body) {
		ShoppingLine line = shopping.addLine(user.id(), id, new LineDraft(body.name(), body.quantity(), body.unit(), LineSource.EXTRA, null));
		return LineResponse.of(line);
	}

}
