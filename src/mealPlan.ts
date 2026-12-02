// Meal-plan types and form logic for the planning screen (MMF 3). The shapes match the backend
// records described in docs/meal-plan-contract.md, and the limits match MealPlanRequest's
// validation, so most mistakes are caught before a (slow, paid) AI call.

export const mealTypes = ['BREAKFAST', 'LUNCH', 'DINNER'] as const;
export type MealType = typeof mealTypes[number];
export const mealTypeLabels: Record<MealType, string> = { BREAKFAST: 'Breakfast', LUNCH: 'Lunch', DINNER: 'Dinner' };

export type MealPlanRequest = {
  servings: number; mealTypes: MealType[]; maxPrepMinutes: number; exclusions: string[]; cuisines: string[];
};
export type RecipeIngredient = { name: string; quantity: number; unit: string };
export type Recipe = {
  name: string; cuisine: string; prepMinutes: number; servings: number; ingredients: RecipeIngredient[]; steps: string[];
};
export type PlannedMeal = { mealType: MealType; recipe: Recipe };
export type PlannedDay = { day: number; meals: PlannedMeal[] };
export type MealPlan = { days: PlannedDay[] };
export type Violation = { path: string; message: string };
export type Attempt = { number: number; outcome: 'VALID' | 'INVALID' | 'MALFORMED'; violations: Violation[] };
export type MealPlanStatus = 'DRAFT' | 'APPROVED';
export type SavedMealPlan = {
  id: string; status: MealPlanStatus; request: MealPlanRequest; plan: MealPlan;
  createdByName: string | null; createdAt: string; approvedByName: string | null; approvedAt: string | null; version: number;
};
export type Proposal = {
  status: 'VALID' | 'INVALID'; plan: MealPlan | null; violations: Violation[]; attempts: Attempt[]; draft: SavedMealPlan | null;
};

export const limits = {
  servings: [1, 12], prepMinutes: [10, 240], exclusions: 20, exclusionLength: 40, cuisines: 5, cuisineLength: 30,
} as const;

export type PlanForm = {
  servings: string; mealTypes: MealType[]; maxPrepMinutes: string; exclusions: string; cuisines: string;
};
export const blankForm: PlanForm = { servings: '2', mealTypes: ['DINNER'], maxPrepMinutes: '45', exclusions: '', cuisines: '' };

// Splits a comma- or newline-separated field, trims entries, drops blanks, and removes
// repeats regardless of case (keeping the first spelling), the same cleanup the server does.
export function parseList(text: string): string[] {
  const seen = new Set<string>();
  return text.split(/[,\n]/).map(value => value.trim()).filter(value => {
    const key = value.toLowerCase();
    if (!value || seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function wholeNumber(text: string, [min, max]: readonly [number, number], label: string): number | string {
  const value = Number(text.trim());
  if (!text.trim() || !Number.isInteger(value)) return `${label} must be a whole number.`;
  if (value < min || value > max) return `${label} must be between ${min} and ${max}.`;
  return value;
}

// Turns the form into a request, or returns every problem found so they can all be shown at once.
export function buildRequest(form: PlanForm): { request: MealPlanRequest } | { errors: string[] } {
  const errors: string[] = [];
  const servings = wholeNumber(form.servings, limits.servings, 'Servings');
  const maxPrepMinutes = wholeNumber(form.maxPrepMinutes, limits.prepMinutes, 'Maximum prep time');
  if (typeof servings === 'string') errors.push(servings);
  if (typeof maxPrepMinutes === 'string') errors.push(maxPrepMinutes);
  if (form.mealTypes.length === 0) errors.push('Choose at least one meal.');
  const exclusions = parseList(form.exclusions);
  const cuisines = parseList(form.cuisines);
  if (exclusions.length > limits.exclusions) errors.push(`List at most ${limits.exclusions} foods to avoid.`);
  const longExclusion = exclusions.find(value => value.length > limits.exclusionLength);
  if (longExclusion) errors.push(`"${longExclusion}" is too long; keep each food to avoid under ${limits.exclusionLength + 1} characters.`);
  if (cuisines.length > limits.cuisines) errors.push(`List at most ${limits.cuisines} cuisines.`);
  const longCuisine = cuisines.find(value => value.length > limits.cuisineLength);
  if (longCuisine) errors.push(`"${longCuisine}" is too long; keep each cuisine under ${limits.cuisineLength + 1} characters.`);
  if (errors.length > 0 || typeof servings === 'string' || typeof maxPrepMinutes === 'string') return { errors };
  const chosen = mealTypes.filter(type => form.mealTypes.includes(type));
  return { request: { servings, mealTypes: chosen, maxPrepMinutes, exclusions, cuisines } };
}

// Fills the form from a saved request, e.g. to plan again with the same constraints.
export const formFromRequest = (request: MealPlanRequest): PlanForm => ({
  servings: String(request.servings), mealTypes: [...request.mealTypes], maxPrepMinutes: String(request.maxPrepMinutes),
  exclusions: request.exclusions.join(', '), cuisines: request.cuisines.join(', '),
});

// Turns a validator path such as "days[2].meals[0].recipe.prepMinutes" into
// "Day 3, meal 1" so a person can find the problem in the plan.
export function describePath(path: string): string {
  const day = /days\[(\d+)]/.exec(path);
  const meal = /meals\[(\d+)]/.exec(path);
  if (!day) return 'Whole plan';
  return `Day ${Number(day[1]) + 1}${meal ? `, meal ${Number(meal[1]) + 1}` : ''}`;
}

export const describeViolation = (violation: Violation) => `${describePath(violation.path)}: ${violation.message}`;

// Quantities arrive as JSON numbers; show at most 2 decimals without trailing zeros.
export const formatQuantity = (quantity: number) => String(Math.round(quantity * 100) / 100);

export const formatIngredient = (ingredient: RecipeIngredient) =>
  `${formatQuantity(ingredient.quantity)} ${ingredient.unit === 'each' ? '×' : ingredient.unit} ${ingredient.name}`;

// One line describing a saved plan's constraints, e.g. "2 servings · Dinner · ≤ 45 min · no peanut".
export function summarizeRequest(request: MealPlanRequest): string {
  const parts = [
    `${request.servings} serving${request.servings === 1 ? '' : 's'}`,
    request.mealTypes.map(type => mealTypeLabels[type]).join(', '),
    `≤ ${request.maxPrepMinutes} min`,
  ];
  if (request.cuisines.length > 0) parts.push(request.cuisines.join(', '));
  if (request.exclusions.length > 0) parts.push(`no ${request.exclusions.join(', ')}`);
  return parts.join(' · ');
}

// How the propose-validate-repair run went, for the line above a proposal.
export function describeAttempts(attempts: Attempt[]): string {
  const last = attempts[attempts.length - 1];
  if (!last) return '';
  if (last.outcome !== 'VALID') return `The AI tried ${attempts.length} time${attempts.length === 1 ? '' : 's'} and could not meet every constraint.`;
  if (attempts.length === 1) return 'The AI\'s first plan passed every check.';
  const first = attempts[0];
  const problem = first.outcome === 'MALFORMED' ? 'The first answer could not be read'
    : `The first plan broke ${first.violations.length} rule${first.violations.length === 1 ? '' : 's'}`;
  return `${problem}; the AI fixed it on attempt ${attempts.length}.`;
}
