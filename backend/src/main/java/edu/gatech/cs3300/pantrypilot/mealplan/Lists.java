package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Lists {

	private Lists() {
	}

	// An unmodifiable copy that treats null as empty. Unlike List.copyOf it keeps null
	// elements, so the validator can report them instead of a constructor throwing.
	static <T> List<T> orEmpty(List<T> list) {
		return list == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(list));
	}

}
