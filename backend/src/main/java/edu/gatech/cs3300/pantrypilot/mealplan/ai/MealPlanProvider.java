package edu.gatech.cs3300.pantrypilot.mealplan.ai;

import java.util.List;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;

// The port the planning workflow uses to get plans from an AI model. The rest of the app
// depends only on this interface, never on a vendor's API, so the provider can be swapped
// (or mocked in tests) without touching the workflow.
//
// Implementations return the plan exactly as the model produced it. They do not check
// constraints; MealPlanValidator does that. Every failure is a ProviderException.
public interface MealPlanProvider {

	// A first proposal for the request.
	MealPlan propose(MealPlanRequest request);

	// A corrected proposal. previousResponse is the model's earlier answer (a plan as JSON,
	// or the raw text if it could not be read) and violations are what was wrong with it.
	MealPlan repair(MealPlanRequest request, String previousResponse, List<Violation> violations);

}
