package edu.gatech.cs3300.pantrypilot.mealplan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

import edu.gatech.cs3300.pantrypilot.mealplan.ai.MealPlanProvider;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;

// A fake AI provider for tests: plays back a script of answers (plans or failures) in
// order and records every call, so tests can check exactly what the workflow asked for.
public class ScriptedProvider implements MealPlanProvider {

	public record Call(String kind, String previousResponse, List<Violation> violations) {
	}

	private final Deque<Supplier<MealPlan>> script = new ArrayDeque<>();
	private final List<Call> calls = new ArrayList<>();

	public ScriptedProvider thenReturn(MealPlan plan) {
		script.add(() -> plan);
		return this;
	}

	public ScriptedProvider thenFail(ProviderException.Kind kind, String message) {
		return thenFail(new ProviderException(kind, message));
	}

	public ScriptedProvider thenFail(ProviderException failure) {
		script.add(() -> {
			throw failure;
		});
		return this;
	}

	public List<Call> calls() {
		return calls;
	}

	public void reset() {
		script.clear();
		calls.clear();
	}

	@Override
	public MealPlan propose(MealPlanRequest request) {
		calls.add(new Call("propose", null, List.of()));
		return next();
	}

	@Override
	public MealPlan repair(MealPlanRequest request, String previousResponse, List<Violation> violations) {
		calls.add(new Call("repair", previousResponse, violations));
		return next();
	}

	private MealPlan next() {
		if (script.isEmpty()) {
			throw new AssertionError("The workflow called the provider more times than the test scripted.");
		}
		return script.poll().get();
	}

}
