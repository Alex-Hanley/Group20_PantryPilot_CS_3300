package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.List;

import org.springframework.stereotype.Component;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;

// Checks a generated plan against the request's hard constraints. This is the deterministic
// gate in the planning workflow: AI output is never trusted until it passes every rule.
//
// Strategy pattern: each constraint is a PlanRule; the validator only runs them in order and
// combines their results. An empty list means the plan is valid.
@Component
public class MealPlanValidator {

	private final List<PlanRule> rules;

	public MealPlanValidator() {
		this(List.of(new StructureRule(), new RecipeDetailsRule(), new ServingsRule(), new PrepTimeRule(), new ExclusionRule()));
	}

	MealPlanValidator(List<PlanRule> rules) {
		this.rules = List.copyOf(rules);
	}

	public List<Violation> validate(MealPlanRequest request, MealPlan plan) {
		if (plan == null) {
			return List.of(new Violation("plan", "is missing"));
		}
		return rules.stream().flatMap(rule -> rule.check(request, plan).stream()).toList();
	}

}
