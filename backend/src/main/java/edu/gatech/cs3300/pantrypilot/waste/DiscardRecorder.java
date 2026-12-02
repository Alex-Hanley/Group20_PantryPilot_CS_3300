package edu.gatech.cs3300.pantrypilot.waste;

import java.time.Instant;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import edu.gatech.cs3300.pantrypilot.inventory.ItemDiscardedEvent;

// Observer: records every discard for waste analytics. Like the activity log, a plain
// @EventListener runs inside the inventory transaction, so the stock change, the history
// entry, and this record are saved together or not at all. The inventory code does not
// depend on this package.
@Component
class DiscardRecorder {

	private final DiscardRepository discards;

	DiscardRecorder(DiscardRepository discards) {
		this.discards = discards;
	}

	@EventListener
	void onItemDiscarded(ItemDiscardedEvent event) {
		discards.save(new Discard(event, Instant.now()));
	}

}
