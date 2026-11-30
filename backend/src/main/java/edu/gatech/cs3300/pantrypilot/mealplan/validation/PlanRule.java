package edu.gatech.cs3300.pantrypilot.mealplan.validation;

import java.util.List;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;

// Strategy: one independent check of a generated plan against the request. MealPlanValidator
// runs every rule and collects their violations, so a constraint can be added, removed, or
// tested on its own without touching the others.
//
// Rules must not throw on incomplete plans (null days, meals, or recipes). Reporting
// missing pieces is StructureRule's job; the other rules skip what is not there.
public interface PlanRule {

	List<Violation> check(MealPlanRequest request, MealPlan plan);

}
