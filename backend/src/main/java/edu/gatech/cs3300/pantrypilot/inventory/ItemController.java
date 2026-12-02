package edu.gatech.cs3300.pantrypilot.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.auth.CurrentUser;
import edu.gatech.cs3300.pantrypilot.common.Dates;
import edu.gatech.cs3300.pantrypilot.inventory.InventoryService.ItemFields;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// REST API for the shared inventory (MMF 1). All routes act on the caller's household.
@RestController
@RequestMapping("/api/items")
public class ItemController {

	public record ItemRequest(
		@NotBlank @Size(max = 100) String name,
		@NotNull @DecimalMin(value = "0", message = "must be zero or more")
		@Digits(integer = 12, fraction = 6, message = "must have at most 12 whole digits and 6 decimal places") BigDecimal quantity,
		@NotBlank @Size(max = 30) String unit,
		@Size(max = 50) String category,
		@NotBlank @Size(max = 50) String location,
		// Optional YYYY-MM-DD; blank or missing means undated.
		String bestBy) {

		ItemFields fields() {
			return new ItemFields(name, quantity, unit, category, location,
				Dates.optional(bestBy, "Enter a valid best-by date (YYYY-MM-DD), or leave it blank."));
		}
	}

	// version is the item version the user started editing from (from the last response).
	public record UpdateItemRequest(@Valid @NotNull ItemRequest item, @NotNull Long version) {
	}

	// Positivity is checked by StockRules so the messages match the frontend's.
	public record AmountRequest(@NotNull BigDecimal amount) {
	}

	// reason is expired, spoiled, leftovers, or other. cost is the optional estimated value in
	// dollars; leave it out (or null) when it is not known.
	public record DiscardRequest(@NotNull BigDecimal amount, String reason, BigDecimal cost) {
	}

	// until is the YYYY-MM-DD date the item comes back to the action queue.
	public record SnoozeRequest(String until) {
	}

	// bestBy and snoozedUntil are YYYY-MM-DD dates, or null.
	public record ItemResponse(UUID id, String name, BigDecimal quantity, String unit, String category, String location,
			String bestBy, String snoozedUntil, Long version, Instant updatedAt) {

		static ItemResponse of(Item item) {
			return new ItemResponse(item.getId(), item.getName(), item.getQuantity().stripTrailingZeros(), item.getUnit(),
				item.getCategory(), item.getLocation(), text(item.getBestBy()), text(item.getSnoozedUntil()),
				item.getVersion(), item.getUpdatedAt());
		}

		private static String text(Object date) {
			return date == null ? null : date.toString();
		}
	}

	private final InventoryService inventory;

	public ItemController(InventoryService inventory) {
		this.inventory = inventory;
	}

	@GetMapping
	List<ItemResponse> list(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) String query) {
		return inventory.list(user.id(), query).stream().map(ItemResponse::of).toList();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	ItemResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ItemRequest body) {
		return ItemResponse.of(inventory.create(user.id(), body.fields()));
	}

	@PutMapping("/{id}")
	ItemResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @Valid @RequestBody UpdateItemRequest body) {
		return ItemResponse.of(inventory.update(user.id(), id, body.item().fields(), body.version()));
	}

	@PostMapping("/{id}/consume")
	ItemResponse consume(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @Valid @RequestBody AmountRequest body) {
		return ItemResponse.of(inventory.consume(user.id(), id, body.amount()));
	}

	@PostMapping("/{id}/restore")
	ItemResponse restore(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @Valid @RequestBody AmountRequest body) {
		return ItemResponse.of(inventory.restore(user.id(), id, body.amount()));
	}

	@PostMapping("/{id}/discard")
	ItemResponse discard(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @Valid @RequestBody DiscardRequest body) {
		return ItemResponse.of(inventory.discard(user.id(), id, body.amount(), body.reason(), body.cost()));
	}

	@PostMapping("/{id}/snooze")
	ItemResponse snooze(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id, @RequestBody SnoozeRequest body) {
		return ItemResponse.of(inventory.snooze(user.id(), id,
			Dates.required(body.until(), "Enter the date to snooze until (YYYY-MM-DD).")));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void remove(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		inventory.remove(user.id(), id);
	}

}
